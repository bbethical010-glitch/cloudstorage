package com.pratham.cloudstorage.desktop.drives

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Kernel32Util
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinError
import com.sun.jna.ptr.IntByReference
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A mounted volume the desktop app could keep online. [id] names the file system on the drive (its volume UUID on
 * macOS, its serial number on Windows), so the same pen drive is recognised under a new letter or path, and another
 * SD card in the same reader is not taken for it.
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
    /** False for a drive without an identity of its own: it can't be told from another one, so it is never picked up again by itself. */
    val recognisable: Boolean get() = !id.startsWith(NO_IDENTITY)

    /** FAT32 can't hold a file of 4 GB or more; uploads must be refused up front (DESKTOP_PLAN §5). */
    val maxFileBytes: Long? get() = if (fileSystem.contains("FAT32", true) || fileSystem.equals("msdos", true) || fileSystem.equals("FAT", true)) 4L * 1024 * 1024 * 1024 - 1 else null

    companion object { const val NO_IDENTITY = "path:" }
}

/** What is plugged in. [unanswered]: mounted places that could not be asked right now, which is not the same as gone. */
data class DriveLook(val drives: List<DriveInfo>, val unanswered: Set<String> = emptySet())

fun interface DriveLister {
    fun look(): DriveLook
    fun list(): List<DriveInfo> = look().drives
    /** Changes whenever a volume comes, goes or is swapped. Cheap, so it can be read every two seconds; [look] is not. */
    fun fingerprint(): String = System.nanoTime().toString()
}

object Drives {
    fun forThisOs(): DriveLister {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            os.startsWith("mac") -> MacDrives
            os.startsWith("windows") -> WindowsDrives
            else -> DriveLister { DriveLook(emptyList()) }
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
    private val VOLUMES = File("/Volumes")
    private val NETWORK = setOf("smbfs", "nfs", "afpfs", "webdav", "ftp", "autofs")

    override fun look(): DriveLook = look(listOf(File("/")) + mounted(), ::askDiskutil, ::fromDiskutil)

    /** Folders in /Volumes where a volume is really mounted: a leftover folder or a link to "/" has the same device as its parent or "/". */
    private fun mounted(): List<File> {
        val own = setOfNotNull(device(File("/")), device(VOLUMES))
        return VOLUMES.listFiles().orEmpty().filter { device(it)?.let { dev -> dev !in own } ?: false }
            .filter { runCatching { Files.getFileStore(it.toPath()).type() }.getOrNull() !in NETWORK }
    }

    private fun device(file: File): Any? = runCatching { Files.getAttribute(file.toPath(), "unix:dev") }.getOrNull()

    override fun fingerprint(): String = VOLUMES.listFiles().orEmpty().map { "${it.name}=${device(it)}" }.sorted().joinToString("\n")

    internal fun look(mounts: List<File>, ask: (File) -> Map<String, Any>?, read: (Map<String, Any>, File) -> DriveInfo?): DriveLook {
        val unanswered = mutableSetOf<String>()
        val drives = mounts.mapNotNull { mount ->
            val info = ask(mount) ?: run { if (mount.exists()) unanswered += mount.path; return@mapNotNull null }
            read(info, mount)
        }
        return DriveLook(drives.distinctBy { it.id to it.mountPoint }, unanswered)
    }

    internal fun askDiskutil(mount: File): Map<String, Any>? = runCatching {
        val info = DiskutilPlist.parse(run("diskutil", "info", "-plist", mount.absolutePath))
        // "/" is a sealed system volume without anyone's files; they live on its Data volume.
        val data = if (mount.path == "/") runCatching { DiskutilPlist.parse(run("diskutil", "info", "-plist", "/System/Volumes/Data")) }.getOrNull() else null
        data?.get("VolumeUUID")?.let { info + ("VolumeUUID" to it) } ?: info
    }.getOrNull()

    internal fun fromDiskutil(info: Map<String, Any>, mount: File): DriveInfo? {
        val mountPoint = info["MountPoint"] as? String ?: return null
        if (mountPoint.isBlank()) return null
        val id = (info["VolumeUUID"] as? String)?.takeIf { it.isNotBlank() }
            ?: (info["DiskUUID"] as? String)?.takeIf { it.isNotBlank() }
            ?: "${DriveInfo.NO_IDENTITY}$mountPoint"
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

    private fun run(vararg command: String): ByteArray = SystemCommand.run(10, *command).also { check(it.exit == 0) { "${command[0]} exit ${it.exit}" } }.out
}

/** Runs an operating system tool and never waits longer than asked: a drive that stopped answering can hang one. */
internal object SystemCommand {
    class Result(val exit: Int, val out: ByteArray, val errors: String)

    fun run(seconds: Long, vararg command: String): Result {
        val process = ProcessBuilder(*command).start()
        process.outputStream.close()
        val out = CompletableFuture.supplyAsync { runCatching { process.inputStream.readBytes() }.getOrDefault(ByteArray(0)) }
        val errors = CompletableFuture.supplyAsync { runCatching { process.errorStream.bufferedReader().readText() }.getOrDefault("") }
        if (!process.waitFor(seconds, TimeUnit.SECONDS)) { process.destroyForcibly(); throw IOException("${command[0]} did not answer in $seconds s") }
        return Result(process.exitValue(), out.get(5, TimeUnit.SECONDS), errors.get(5, TimeUnit.SECONDS))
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

// ---- Windows: drive letters, volume serials, drive types (JNA), bus type (PowerShell) ----

object WindowsDrives : DriveLister {
    private const val DRIVE_REMOVABLE = 2
    private const val DRIVE_FIXED = 3

    private class Volume(val root: String, val type: Int, val name: String, val fileSystem: String, val serial: Int)

    /** Every letter with a volume in it. Null in place of a volume: the letter is there but did not answer. */
    private fun volumes(): List<Pair<String, Volume?>> = Kernel32Util.getLogicalDriveStrings().mapNotNull { root ->
        val type = Kernel32.INSTANCE.GetDriveType(root)
        if (type != DRIVE_REMOVABLE && type != DRIVE_FIXED) return@mapNotNull null
        val name = CharArray(WinBase.MAX_PATH + 1)
        val fs = CharArray(WinBase.MAX_PATH + 1)
        val serial = IntByReference()
        val ok = Kernel32.INSTANCE.GetVolumeInformation(root, name, name.size, serial, IntByReference(), IntByReference(), fs, fs.size)
        // An empty card slot, or a pen drive after "Eject": the letter stays, and nothing is in it.
        if (!ok && Native.getLastError() == WinError.ERROR_NOT_READY) return@mapNotNull null
        root to if (ok) Volume(root, type, text(name), text(fs), serial.value) else null
    }

    private fun text(chars: CharArray) = String(chars).substringBefore('\u0000')

    override fun fingerprint(): String = volumes().joinToString("\n") { (root, volume) -> "$root=${volume?.let { "${it.serial}/${it.fileSystem}/${it.name}" }}" }

    override fun look(): DriveLook {
        val found = volumes()
        val busByLetter = runCatching { busTypes() }.getOrDefault(emptyMap())
        val drives = found.mapNotNull { it.second }.map { volume ->
            val letter = volume.root.first().uppercaseChar()
            val bus = busByLetter[letter]
            val file = File(volume.root)
            DriveInfo(
                id = identity(volume.serial, volume.fileSystem, volume.root),
                name = volume.name.ifBlank { "Drive $letter:" },
                mountPoint = volume.root,
                fileSystem = volume.fileSystem,
                totalBytes = file.totalSpace,
                freeBytes = file.usableSpace,
                // Pen drives and SD cards report REMOVABLE; USB SSDs and hard drives report FIXED with a USB bus.
                external = volume.type == DRIVE_REMOVABLE || bus.equals("USB", true) || bus.equals("SD", true),
                bus = bus,
            )
        }
        return DriveLook(drives, found.filter { it.second == null }.map { it.first }.toSet())
    }

    /**
     * The serial number written when the drive was formatted. Not the volume GUID: Windows gives that to the slot of a
     * removable drive, so two SD cards put into the same reader would share it.
     */
    internal fun identity(serial: Int, fileSystem: String, root: String): String =
        if (serial == 0) "${DriveInfo.NO_IDENTITY}$root" else "serial:%08X:%s".format(serial, fileSystem.uppercase())

    /** Drive letter → bus type ("USB", "SD", "NVMe", "SATA"…), from the Storage module in one PowerShell call. */
    private fun busTypes(): Map<Char, String> {
        val script = "Get-Partition | Where-Object DriveLetter | ForEach-Object { \"\$(\$_.DriveLetter)|\$((Get-Disk -Number \$_.DiskNumber).BusType)\" }"
        val out = String(SystemCommand.run(15, "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script).out)
        return parseBusTypes(out)
    }

    internal fun parseBusTypes(out: String): Map<Char, String> = out.lineSequence()
        .mapNotNull { line -> line.trim().split('|').takeIf { it.size == 2 && it[0].length == 1 && it[1].isNotBlank() } }
        .associate { it[0].first().uppercaseChar() to it[1].trim() }
}
