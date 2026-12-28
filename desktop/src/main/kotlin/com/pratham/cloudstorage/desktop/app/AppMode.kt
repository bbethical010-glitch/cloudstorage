package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.desktop.drives.DriveEjector
import com.pratham.cloudstorage.desktop.drives.DriveInfo
import com.pratham.cloudstorage.desktop.drives.DriveLister
import com.pratham.cloudstorage.desktop.drives.DriveLook
import com.pratham.cloudstorage.desktop.drives.Drives
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.WifiRadio
import com.pratham.cloudstorage.desktop.host.ComputerNode
import com.pratham.cloudstorage.desktop.host.ComputerRadio
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.desktop.secrets.OwnerAnswer
import com.pratham.cloudstorage.desktop.secrets.PrivateFiles
import com.pratham.cloudstorage.desktop.secrets.SecretSlot
import com.pratham.cloudstorage.desktop.secrets.askOwner
import com.pratham.cloudstorage.desktop.secrets.systemSecret
import java.awt.Window
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/**
 * What this run of the app may touch. Only the installed app uses the owner's data folder, their Keychain, the live
 * relay, real drives and the reports service. Started any other way (Gradle, an editor), it is for practice: a folder
 * under `build/`, a key in a file there, a relay on this computer, and folders that stand in for drives. The installed app
 * does that too when it is started with `--practice=<folder>`.
 */
class AppMode(
    val practice: Boolean,
    val folder: Path,
    val key: (Path) -> SecretSlot,
    val relay: String,
    val drives: DriveLister,
    val ejector: DriveEjector,
    /** Where reports go; null: they are only written down here. */
    val reportsTo: String?,
    /** The control service ([com.pratham.cloudstorage.desktop.host.CheckIns]); null: this computer never checks in. */
    val control: String? = null,
    /** Where the key for the sign-ins to other devices is. */
    val devicesKey: (Path) -> SecretSlot,
    /** Where files from other devices are saved. Only the installed app writes to the owner's own Downloads. */
    val downloads: () -> Path,
    /** Whether it is really the owner who sits here. Tests bring an answer of their own; without one it is a no. */
    val owner: (Window?) -> OwnerAnswer,
    /** How this computer finds others on the same Wi-Fi, and is found; null: it doesn't. */
    val radio: () -> WifiRadio? = { null },
) {
    companion object {
        internal const val SERVICE = "https://easy-storage-control-api.pratham07work.workers.dev"

        fun current(): AppMode {
            val practice = System.getProperty("enablit.practice")
            return if (practice == null && installed()) live() else practice(File(practice ?: "build/practice").absoluteFile, owner = ::askOwner)
        }

        /** jpackage's own launcher sets this; nothing else does. */
        private fun installed() = System.getProperty("jpackage.app-path") != null

        private fun live() = AppMode(false, ComputerData.defaultFolder(), { systemSecret("node-key", it) },
            ComputerNode.LIVE_RELAY, Drives.forThisOs(), DriveEjector.forThisOs(), SERVICE, SERVICE,
            devicesKey = { systemSecret("devices-key", it) }, downloads = ThisComputer::downloads, owner = ::askOwner, radio = { ComputerRadio() })

        fun practice(base: File, relay: String = System.getenv("ENABLIT_PRACTICE_RELAY") ?: "http://127.0.0.1:8787", control: String? = System.getenv("ENABLIT_PRACTICE_CONTROL"), owner: (Window?) -> OwnerAnswer = { OwnerAnswer.NO },
                     radio: () -> WifiRadio? = { if (System.getenv("ENABLIT_PRACTICE_WIFI") == "1") ComputerRadio() else null }): AppMode {
            for (address in listOfNotNull(relay, control)) require(URI(address).host in setOf("127.0.0.1", "localhost")) { "Practising uses services on this computer" }
            val drives = File(base, "drives").apply { mkdirs() }
            return AppMode(true, base.toPath().resolve("data"), { FileSecret(it.resolve("practice-key")) }, relay,
                FolderDrives(drives), { EjectResult.SAFE_TO_UNPLUG }, reportsTo = null, control = control,
                devicesKey = { FileSecret(it.resolve("practice-devices-key")) }, downloads = { File(base, "downloads").toPath() }, owner = owner, radio = radio)
        }
    }
}

/** Every folder in [parent] is a drive that is plugged in. Moving one out of it takes that drive out. */
class FolderDrives(private val parent: File) : DriveLister {
    override fun look() = DriveLook(folders().map {
        DriveInfo("practice-${it.name}", it.name, it.path, "exFAT", 2_000_000_000_000, 1_200_000_000_000, true, "USB")
    })
    override fun fingerprint() = folders().joinToString("\n") { it.name }
    private fun folders() = parent.canonicalFile.listFiles { file -> file.isDirectory && !file.name.startsWith(".") }.orEmpty().sortedBy { it.name }
}

/** For practice only: a key anyone who can read the folder can read. */
private class FileSecret(private val file: Path) : SecretSlot {
    override fun read(): ByteArray? = if (Files.exists(file)) Files.readAllBytes(file) else null
    override fun create(secret: ByteArray) = PrivateFiles.write(file, secret, replace = false)
    override fun delete() { Files.deleteIfExists(file) }
}
