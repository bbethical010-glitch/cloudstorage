package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeIdentityMaterial
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.NodeSigner
import com.pratham.cloudstorage.OtherDeviceStore
import com.pratham.cloudstorage.RouteTraffic
import com.pratham.cloudstorage.SavedFiles
import java.io.Closeable
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/** Enablit already runs in this computer account. Two of them would undo each other's changes and share one address. */
class AlreadyRunning : IOException("Enablit is already running")

/** Some things could not be deleted; the rest is gone. */
class ForgetIncomplete(val problems: List<Throwable>) : IOException("Not everything could be deleted", problems.first())

/**
 * Everything Enablit keeps on this computer, for the signed-in computer account only: accounts, settings, share links,
 * unfinished uploads, notes about drives and the node's key. Never the files on the owner's drive. Reading the key may put a question on
 * the screen (macOS), so not from the window's own thread.
 */
class ComputerData private constructor(
    private val folder: Path, private val lock: FileChannel, private val key: SecretSlot, private val devicesKey: SecretSlot?
) : Closeable {
    // The same two stores under the same names as on the phone.
    private val accountsFile = FileStore(folder.resolve(NodeSecurity.PREFS_NAME + ".json"))
    private val settingsFile = FileStore(folder.resolve("cloud_storage_app.json"))
    private val vault = ComputerKeyVault(key) { settings }
    private val trafficFile = FileStore(folder.resolve("route_traffic.json"))
    private val savedFile = FileStore(folder.resolve("saved_files.json"))

    /** Accounts, sessions and invitations, for [NodeSecurity]. Throws [StoreDamaged]: don't offer a new setup then. */
    val accounts: KeyValueStore get() = accountsFile.usable()
    /** Settings, share links and the chosen drive. Throws [StoreDamaged]. */
    val settings: KeyValueStore get() = settingsFile.usable()
    val signer = NodeSigner(vault)
    /** Only counters: a file that can't be read starts again at nothing. In a file of its own, as it is written while files move. */
    val traffic: RouteTraffic by lazy {
        try { trafficFile.usable() } catch (_: StoreDamaged) { trafficFile.clear() }
        RouteTraffic(trafficFile)
    }

    private var knownDevices: OtherDeviceStore? = null
    /** The other devices this computer opens, with their sign-ins sealed under a key of their own. Reading them asks for no key. */
    val devices: OtherDeviceStore get() = synchronized(this) { knownDevices ?: OtherDeviceStore(work("devices").toFile(), SlotTokenSeal { devicesKey ?: error("No place for that key") }).also { knownDevices = it } }
    /** Which of their files were saved on this computer already. Only a convenience: a file that can't be read starts again empty. */
    val savedFiles: SavedFiles by lazy {
        try { savedFile.usable() } catch (_: StoreDamaged) { savedFile.clear() }
        SavedFiles(savedFile)
    }

    /** Unfinished uploads. */
    val uploads: Path get() = work("uploads")
    /** Uploads on their way through the tunnel. */
    val cache: Path get() = work("cache")
    /** The list of recent transfers. */
    val transfers: Path get() = work("transfers")
    /** Who did what on the drive. It names files, so it never goes into a report. */
    val history: Path get() = work("history")
    /** What Enablit notes about each drive it had online: the Bin's index, unfinished files. */
    val driveNotes: Path get() = work("drives")
    private fun work(name: String) = folder.resolve(name).also(PrivateFiles::folder)

    /**
     * A new key and so a new address, also when the old key is lost: every link and phone that knows the old address
     * stops working. Accounts and files stay. Hosting has to stop first, as the relay knows this node by the old key.
     */
    fun newAddress(stopHosting: () -> Unit): NodeIdentityMaterial { stopHosting(); return signer.rotate() }

    /**
     * Forget this computer: its key, accounts, sessions, links, settings, unfinished uploads and problem reports that wait to be sent, and the other devices it opens. The files on the drive
     * are not touched. Each part is tried even if another fails, and [ForgetIncomplete] says so.
     */
    fun forget(stopHosting: () -> Unit) {
        stopHosting()
        val problems = mutableListOf<Throwable>()
        fun part(delete: () -> Unit) { try { delete() } catch (error: Exception) { problems += error } }
        part { key.delete() }
        // Emptied through the store, not by deleting its file: what is in memory has to go too.
        part { settingsFile.clear() }
        part { vault.delete() }
        part { traffic.forget(); trafficFile.clear() }
        part { devicesKey?.delete() }
        part { savedFile.clear() }
        part { accountsFile.clear(); NodeSecurity.resetLocalOwner(accountsFile) }
        part { PrivateFiles.removeLeftovers(folder) }
        for (name in listOf("uploads", "cache", "transfers", "history", "drives", "devices", LAST_RUN, REPORTS)) part { deleteTree(folder.resolve(name)) }
        synchronized(this) { knownDevices = null }
        if (problems.isNotEmpty()) throw ForgetIncomplete(problems.distinctBy { it.message })
    }

    override fun close() = synchronized(openHere) { lock.close(); openHere.remove(folder); Unit }

    companion object {
        /** What is known about how the last run ended ([com.pratham.cloudstorage.desktop.app.LastCrash]). */
        const val LAST_RUN = "last-run"
        /** Problem reports that wait for internet ([com.pratham.cloudstorage.desktop.app.Reports]). */
        const val REPORTS = "reports"

        /** Opens the data of this computer account, or throws [AlreadyRunning]. Without a [devicesKey] no other device can be added. */
        fun open(folder: Path = defaultFolder(), devicesKey: ((Path) -> SecretSlot)? = null, key: (Path) -> SecretSlot = { systemSecret("node-key", it) }): ComputerData {
            PrivateFiles.folder(folder)
            val here = folder.toRealPath()
            synchronized(openHere) {
                // Before touching the lock file: on macOS, closing it a second time in this process would free the lock.
                if (here in openHere) throw AlreadyRunning()
                val lock = FileChannel.open(here.resolve("in-use"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                try {
                    lock.tryLock() ?: throw AlreadyRunning()
                    PrivateFiles.removeLeftovers(here)
                    return ComputerData(here, lock, key(here), devicesKey?.invoke(here)).also { openHere.add(here) }
                } catch (error: Throwable) { lock.close(); throw error }
            }
        }

        private val openHere = HashSet<Path>()

        /** Not `%LOCALAPPDATA%\Enablit`: the Windows installer may put the program itself there. */
        fun defaultFolder(): Path {
            val home = Paths.get(System.getProperty("user.home"))
            return if (System.getProperty("os.name").orEmpty().startsWith("Windows"))
                (System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { Paths.get(it) } ?: home.resolve("AppData").resolve("Local")).resolve("Enablit Data")
            else home.resolve("Library").resolve("Application Support").resolve("Enablit")
        }

        /** Doesn't follow links, so it can't leave Enablit's own folder. Java calls a Windows junction a folder, but also "other". */
        private fun deleteTree(path: Path) {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return
            val kind = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (kind.isDirectory && !kind.isOther) Files.newDirectoryStream(path).use { it.forEach(::deleteTree) }
            Files.delete(path)
        }
    }
}
