package com.pratham.cloudstorage.desktop.drives

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Kernel32Util
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.ptr.IntByReference
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A mounted volume the desktop app could keep online. [id] names the drive itself (a volume UUID on macOS, a
 * volume GUID on Windows), so the same pen drive is recognised when it comes back under a new letter or path.
 */
data class DriveInfo(
    val id: String,
    val name: String,
    val mountPoint: String,
    val fileSystem: String,
    val totalBytes: Long,
    val freeBytes: Long,
    /** Plugged in rather than built in: USB pen drives, SD cards, external SSDs and hard drives. */
    val external: Boolean,
    /** How it is attached, when the OS says: "USB", "Secure Digital", "PCI-Express"… */
    val bus: String?,
) {
    /** FAT32 can't hold a file of 4 GB or more; uploads must be refused up front (DESKTOP_PLAN §5). */
    val maxFileBytes: Long? get() = if (fileSystem.contains("FAT32", true) || fileSystem.equals("msdos", true) || fileSystem.equals("FAT", true)) 4L * 1024 * 1024 * 1024 - 1 else null
}

fun interface DriveLister {
    fun list(): List<DriveInfo>
}

object Drives {
    fun forThisOs(): DriveLister {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            os.startsWith("mac") -> MacDrives
            os.startsWith("windows") -> WindowsDrives
            else -> DriveLister { emptyList() }
        }
    }
}

/** What changed between two listings, by drive identity. */
data class DriveChanges(val pluggedIn: List<DriveInfo>, val removed: List<DriveInfo>)

fun diffDrives(before: List<DriveInfo>, after: List<DriveInfo>): DriveChanges {
    val beforeIds = before.map { it.id }.toSet()
    val afterIds = after.map { it.id }.toSet()
    return DriveChanges(after.filter { it.id !in beforeIds }, before.filter { it.id !in afterIds })
}

// ---- macOS: /Volumes plus `diskutil info -plist` ----

private val MAC_SYSTEM_VOLUMES = setOf("Recovery", "Preboot", "VM", "Update", "xarts", "iSCPreboot", "Hardware")

object MacDrives : DriveLister {
    override fun list(): List<DriveInfo> {
        val mounts = listOf(File("/")) + (File("/Volumes").listFiles()?.filter { it.isDirectory } ?: emptyList())
        return mounts.mapNotNull { mount ->
            val info = runCatching { DiskutilPlist.parse(run("diskutil", "info", "-plist", mount.absolutePath)) }.getOrNull()
                ?: return@mapNotNull null
            fromDiskutil(info, mount)
        }.distinctBy { it.id }
    }

    internal fun fromDiskutil(info: Map<String, Any>, mount: File): DriveInfo? {
        val mountPoint = info["MountPoint"] as? String ?: return null
        if (mountPoint.isBlank()) return null
        val id = (info["VolumeUUID"] as? String)?.takeIf { it.isNotBlank() }
            ?: (info["DiskUUID"] as? String)?.takeIf { it.isNotBlank() }
            ?: "path:$mountPoint"
        val internal = info["Internal"] as? Boolean ?: true
        // macOS's own hidden APFS volumes are never something to keep online.
        if (internal && mountPoint != "/" && (info["VolumeName"] as? String) in MAC_SYSTEM_VOLUMES) return null
        // An opened .dmg (say, an app installer) mounts as an ejectable volume, but it's a file, not a plugged-in drive.
        if ((info["BusProtocol"] as? String).equals("Disk Image", ignoreCase = true)) return null
        val ejectable = info["Ejectable"] as? Boolean ?: false
        val removable = (info["RemovableMedia"] as? Boolean ?: false) || (info["Removable"] as? Boolean ?: false)
        return DriveInfo(
            id = id,
            name = (info["VolumeName"] as? String)?.ifBlank { null } ?: mount.name.ifBlank { "This Mac" },
            mountPoint = mountPoint,
            fileSystem = (info["FilesystemName"] as? String) ?: (info["FilesystemType"] as? String) ?: "unknown",
            totalBytes = mount.totalSpace,
            freeBytes = mount.usableSpace,
            external = !internal || ejectable || removable,
            bus = info["BusProtocol"] as? String,
        )
    }

    private fun run(vararg command: String): ByteArray {
        val process = ProcessBuilder(*command).redirectErrorStream(false).start()
        val out = process.inputStream.readBytes()
        if (!process.waitFor(10, TimeUnit.SECONDS)) { process.destroyForcibly(); error("timeout") }
        check(process.exitValue() == 0) { "diskutil exit ${process.exitValue()}" }
        return out
    }
}

/** A minimal, safe reader for the flat <dict> that `diskutil info -plist` prints (no DTD or network access). */
object DiskutilPlist {
    fun parse(xml: ByteArray): Map<String, Any> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isExpandEntityReferences = false
            isNamespaceAware = false
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
        val dict = doc.documentElement.childElements().firstOrNull { it.tagName == "dict" } ?: return emptyMap()
        val children = dict.childElements()
        val out = LinkedHashMap<String, Any>()
        var i = 0
        while (i + 1 < children.size) {
            val key = children[i]
            val value = children[i + 1]
            if (key.tagName == "key") {
                when (value.tagName) {
                    "string" -> out[key.textContent] = value.textContent
                    "integer" -> value.textContent.trim().toLongOrNull()?.let { out[key.textContent] = it }
                    "true" -> out[key.textContent] = true
                    "false" -> out[key.textContent] = false
                }
            }
            i += 2
        }
        return out
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
}

// ---- Windows: drive letters, volume GUIDs, drive types (JNA), bus type (PowerShell) ----

object WindowsDrives : DriveLister {
    private const val DRIVE_REMOVABLE = 2
    private const val DRIVE_FIXED = 3

    override fun list(): List<DriveInfo> {
        val busByLetter = runCatching { busTypes() }.getOrDefault(emptyMap())
        return Kernel32Util.getLogicalDriveStrings().mapNotNull { root ->
            val type = Kernel32.INSTANCE.GetDriveType(root)
            if (type != DRIVE_REMOVABLE && type != DRIVE_FIXED) return@mapNotNull null
            val name = CharArray(WinBase.MAX_PATH + 1)
            val fs = CharArray(WinBase.MAX_PATH + 1)
            val serial = IntByReference()
            val ok = Kernel32.INSTANCE.GetVolumeInformation(root, name, name.size, serial, IntByReference(), IntByReference(), fs, fs.size)
            if (!ok) return@mapNotNull null // e.g. an empty SD card reader
            val guid = CharArray(64)
            val id = if (Kernel32.INSTANCE.GetVolumeNameForVolumeMountPoint(root, guid, guid.size)) String(guid).trimEnd('\u0000')
                else "serial:%08X".format(serial.value)
            val letter = root.first().uppercaseChar()
            val bus = busByLetter[letter]
            val file = File(root)
            DriveInfo(
                id = id,
                name = String(name).trimEnd('\u0000').ifBlank { "Drive $letter:" },
                mountPoint = root,
                fileSystem = String(fs).trimEnd('\u0000'),
                totalBytes = file.totalSpace,
                freeBytes = file.usableSpace,
                // Pen drives and SD cards report REMOVABLE; USB SSDs and hard drives report FIXED with a USB bus.
                external = type == DRIVE_REMOVABLE || bus.equals("USB", true) || bus.equals("SD", true),
                bus = bus,
            )
        }
    }

    /** Drive letter → bus type ("USB", "SD", "NVMe", "SATA"…), from the Storage module in one PowerShell call. */
    private fun busTypes(): Map<Char, String> {
        val script = "Get-Partition | Where-Object DriveLetter | ForEach-Object { \"\$(\$_.DriveLetter)|\$((Get-Disk -Number \$_.DiskNumber).BusType)\" }"
        val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script).start()
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(15, TimeUnit.SECONDS)) { process.destroyForcibly(); return emptyMap() }
        return parseBusTypes(out)
    }

    internal fun parseBusTypes(out: String): Map<Char, String> = out.lineSequence()
        .mapNotNull { line -> line.trim().split('|').takeIf { it.size == 2 && it[0].length == 1 && it[1].isNotBlank() } }
        .associate { it[0].first().uppercaseChar() to it[1].trim() }
}
