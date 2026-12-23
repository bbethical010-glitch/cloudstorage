package com.pratham.cloudstorage.desktop.secrets

import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeIdentityMaterial
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.NodeSigner
import java.io.Closeable
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

/** Enablit already runs in this computer account. Two of them would undo each other's changes and share one address. */
class AlreadyRunning : IOException("Enablit is already running")

/** Some things could not be deleted; the rest is gone. */
class ForgetIncomplete(val problems: List<Throwable>) : IOException("Not everything could be deleted", problems.first())

/**
 * Everything Enablit keeps on this computer, for the signed-in computer account only: accounts, settings, share links,
 * unfinished uploads and the node's key. Never the files on the owner's drive. Reading the key may put a question on
 * the screen (macOS), so not from the window's own thread.
 */
class ComputerData private constructor(
    private val folder: Path, private val lock: FileChannel, private val key: SecretSlot
) : Closeable {
    // The same two stores under the same names as on the phone.
    private val accountsFile = FileStore(folder.resolve(NodeSecurity.PREFS_NAME + ".json"))
    private val settingsFile = FileStore(folder.resolve("cloud_storage_app.json"))
    private val vault = ComputerKeyVault(key) { settings }

    /** Accounts, sessions and invitations, for [NodeSecurity]. Throws [StoreDamaged]: don't offer a new setup then. */
    val accounts: KeyValueStore get() = accountsFile.usable()
    /** Settings, share links and the chosen drive. Throws [StoreDamaged]. */
    val settings: KeyValueStore get() = settingsFile.usable()
    val signer = NodeSigner(vault)

    /** Unfinished uploads. */
    val uploads: Path get() = work("uploads")
    /** Uploads on their way through the tunnel. */
    val cache: Path get() = work("cache")
    private fun work(name: String) = folder.resolve(name).also(PrivateFiles::folder)

    /**
     * A new key and so a new address, also when the old key is lost: every link and phone that knows the old address
     * stops working. Accounts and files stay. Hosting has to stop first, as the relay knows this node by the old key.
     */
    fun newAddress(stopHosting: () -> Unit): NodeIdentityMaterial { stopHosting(); return signer.rotate() }

    /**
     * Forget this computer: its key, accounts, sessions, links, settings and unfinished uploads. The files on the drive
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
        part { accountsFile.clear(); NodeSecurity.resetLocalOwner(accountsFile) }
        for (name in listOf("uploads", "cache")) part { deleteTree(folder.resolve(name)) }
        if (problems.isNotEmpty()) throw ForgetIncomplete(problems.distinctBy { it.message })
    }

    override fun close() = lock.close()

    companion object {
        /** Opens the data of this computer account, or throws [AlreadyRunning]. */
        fun open(folder: Path = defaultFolder(), key: (Path) -> SecretSlot = { systemSecret("node-key", it) }): ComputerData {
            PrivateFiles.folder(folder)
            val lock = FileChannel.open(folder.resolve("in-use"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            try {
                val held = try { lock.tryLock() } catch (_: OverlappingFileLockException) { null }
                if (held == null) throw AlreadyRunning()
                return ComputerData(folder, lock, key(folder))
            } catch (error: Throwable) { lock.close(); throw error }
        }

        /** Not `%LOCALAPPDATA%\Enablit`: the Windows installer may put the program itself there. */
        fun defaultFolder(): Path {
            val home = Paths.get(System.getProperty("user.home"))
            return if (System.getProperty("os.name").orEmpty().startsWith("Windows"))
                (System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { Paths.get(it) } ?: home.resolve("AppData").resolve("Local")).resolve("Enablit Data")
            else home.resolve("Library").resolve("Application Support").resolve("Enablit")
        }

        /** Doesn't follow links, so it can't leave Enablit's own folder. */
        private fun deleteTree(path: Path) {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) Files.newDirectoryStream(path).use { it.forEach(::deleteTree) }
            Files.delete(path)
        }
    }
}
