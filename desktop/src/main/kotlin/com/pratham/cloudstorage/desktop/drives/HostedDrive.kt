package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

/** What the owner put online: a drive, by its own identity, and the folder on it ("" for the whole drive). */
data class DriveChoice(val driveId: String, val folder: String, val name: String) {
    /** Stays the same under another letter or path, so links, uploads and the Bin still belong to this drive. */
    val rootId: String get() = "drive:$driveId/$folder"

    fun save(store: KeyValueStore): Boolean =
        store.edit().putString("drive_id", driveId).putString("drive_folder", folder).putString("drive_name", name).commit()

    companion object {
        fun load(store: KeyValueStore): DriveChoice? {
            val id = store.getString("drive_id", null)?.takeIf { it.isNotBlank() } ?: return null
            return DriveChoice(id, store.getString("drive_folder", null).orEmpty(), store.getString("drive_name", null).orEmpty())
        }

        /** The choice for a whole [drive], or for one [folder] on it. Throws [DriveNotHostable] saying why not. */
        fun of(drive: DriveInfo, folder: Path? = null): DriveChoice {
            if (!drive.recognisable) throw DriveNotHostable(DriveNotHostable.Reason.NO_IDENTITY)
            val mount = Paths.get(drive.mountPoint).toRealPath()
            val chosen = (folder ?: mount).toRealPath()
            if (!chosen.startsWith(mount) || !Files.isDirectory(chosen)) throw DriveNotHostable(DriveNotHostable.Reason.NOT_ON_DRIVE)
            val names = mount.relativize(chosen).map { it.toString() }.filter { it.isNotEmpty() }
            if (names.isEmpty() && isSystemDrive(drive)) throw DriveNotHostable(DriveNotHostable.Reason.WHOLE_SYSTEM_DISK)
            if (names.firstOrNull()?.let(DriveNames::isSystemFolder) == true) throw DriveNotHostable(DriveNotHostable.Reason.SYSTEM_FOLDER)
            val relative = names.joinToString("/", transform = DriveNames::normal)
            if (runCatching { CanonicalStoragePath.parse(relative).relative }.getOrNull() != relative) throw DriveNotHostable(DriveNotHostable.Reason.NOT_ON_DRIVE)
            return DriveChoice(drive.id, relative, if (names.isEmpty()) drive.name else names.last())
        }

        private fun isSystemDrive(drive: DriveInfo): Boolean =
            if (DriveNames.onWindows) drive.mountPoint.trimEnd('\\').equals(System.getenv("SystemDrive") ?: "C:", ignoreCase = true) // Not a drive mounted in a folder on it.
            else drive.mountPoint == "/"
    }
}

class DriveNotHostable(val reason: Reason) : IllegalArgumentException(reason.name) {
    enum class Reason {
        /** Nothing tells this drive from another one, so another drive could end up online in its place. */
        NO_IDENTITY,
        /** The disk the computer runs from: a folder on it can go online, never all of it. */
        WHOLE_SYSTEM_DISK, SYSTEM_FOLDER, NOT_ON_DRIVE,
    }
}

enum class DriveState {
    ONLINE,
    /** Not plugged in. Comes back by itself when the same drive does. */
    UNPLUGGED,
    /** The drive is here, the chosen folder isn't. */
    FOLDER_MISSING,
    /** The drive is here, but the system doesn't let Enablit read it: on a Mac, the answer to its question was "Don't Allow". */
    NOT_ALLOWED,
    /** Finishing up before the drive is let go. */
    EJECTING,
    /** Let go on the owner's request. Stays so until the drive was taken out and put back. */
    EJECTED,
}

/** Proof, cheap enough to ask for on every read and write, that a folder is still the one that was checked. */
fun interface VolumeStamp {
    fun of(root: Path): String

    companion object {
        /**
         * macOS and Linux: the device number and the folder's own number. Windows: the volume's serial number. A drive
         * that is pulled out can leave its folder behind on the computer's own disk, or its letter to another drive.
         */
        val system = VolumeStamp { root ->
            if (DriveNames.onWindows) "vsn:" + Files.getFileStore(root).getAttribute("volume:vsn")
            else Files.readAttributes(root, "unix:dev,ino", LinkOption.NOFOLLOW_LINKS).let { "${it["dev"]}:${it["ino"]}" }
        }
    }
}

/**
 * The chosen drive, wherever it is plugged in right now. [place] is the only way to its files: it answers with the
 * folder only while that folder is known to be on this very drive.
 *
 * A failed check ends the place at once. Only [refresh], which asks the operating system for the drive's identity, gives
 * it a new one: device numbers and letters are handed out again and prove nothing by themselves.
 */
class HostedDrive(
    val choice: DriveChoice,
    private val lister: DriveLister,
    private val stamps: VolumeStamp = VolumeStamp.system,
    private val nanos: () -> Long = System::nanoTime,
) {
    class Place(val root: Path, val stamp: String, val drive: DriveInfo)

    private val states = MutableStateFlow(DriveState.UNPLUGGED)
    val state: StateFlow<DriveState> = states.asStateFlow()

    private val lock = Any()
    @Volatile private var current: Place? = null
    @Volatile private var checkedAt = 0L
    private var ejectedAndGone = false

    /** Whether requests may use the drive. Asked before and after every piece of a transfer. */
    fun accepting(): Boolean = states.value == DriveState.ONLINE && place(fresh = false) != null

    /** Where the drive's files are, or null when it isn't here. Also answers while [DriveState.EJECTING], for tidying up. */
    fun place(fresh: Boolean = true): Place? {
        val known = current ?: return null
        val now = nanos()
        if (!fresh && now - checkedAt in 0 until STILL_TRUE_NANOS) return known
        val same = try { stamps.of(known.root) == known.stamp } catch (_: Exception) { false }
        if (same) { checkedAt = now; return known }
        synchronized(lock) { if (current === known) lost() }
        return null
    }

    private fun lost() {
        current = null
        if (states.value == DriveState.ONLINE || states.value == DriveState.EJECTING) states.value = DriveState.UNPLUGGED
    }

    /** Whether [refresh] has to be called even though nothing seems to have been plugged in or out. */
    val needsLook: Boolean get() = current == null && states.value != DriveState.EJECTED

    /** Takes in what is plugged in now. Call from one place at a time, off the UI thread: it may wait for the system. */
    fun refresh(look: DriveLook) {
        if (states.value == DriveState.EJECTING) return
        val here = find(look)
        synchronized(lock) {
            if (states.value == DriveState.EJECTED) {
                if (here == null) { if (!wasUnanswered(look)) ejectedAndGone = true; return }
                if (!ejectedAndGone) return
            }
        }
        val known = current
        if (here == null) {
            // Not answering is not the same as gone: a sleeping disk can take longer than the system tool waits.
            if (known != null && known.drive.mountPoint in look.unanswered && place() != null) return
            synchronized(lock) { current = null; if (states.value != DriveState.EJECTED) states.value = DriveState.UNPLUGGED }
            return
        }
        if (known != null && known.drive.mountPoint == here.mountPoint && place() != null) return
        val (place, state) = settle(here)
        synchronized(lock) {
            if (states.value == DriveState.EJECTING) return
            current = place; checkedAt = nanos(); ejectedAndGone = false
            states.value = state
        }
        if (state == DriveState.ONLINE) NodeLog.i("Drive", "The chosen drive is here")
    }

    /** The folder on [drive], taken as ours only if the drive is still the same one after its stamp was read. */
    private fun settle(drive: DriveInfo): Pair<Place?, DriveState> = try {
        val mount = Paths.get(drive.mountPoint).toRealPath()
        var folder = mount
        for (name in choice.folder.split('/').filter { it.isNotEmpty() }) folder = folder.resolve(name)
        val real = try { folder.toRealPath() } catch (gone: java.nio.file.NoSuchFileException) { null }
        if (real == null || !sameSpelling(real, folder) || !Files.isDirectory(real)) null to DriveState.FOLDER_MISSING
        else {
            // Opened to ask: macOS lets a folder's name and size be read even where it keeps its content back.
            Files.newDirectoryStream(real).close()
            val stamp = stamps.of(real)
            val again = lister.look().drives.any { it.id == choice.driveId && it.mountPoint == drive.mountPoint }
            if (again && stamps.of(real) == stamp) Place(real, stamp, drive) to DriveState.ONLINE else null to DriveState.UNPLUGGED
        }
    } catch (failure: Exception) {
        NodeLog.w("Drive", "The drive could not be opened (${failure::class.simpleName})")
        val denied = failure is java.nio.file.AccessDeniedException || (failure as? java.nio.file.FileSystemException)?.reason == "Operation not permitted"
        null to if (denied) DriveState.NOT_ALLOWED else DriveState.UNPLUGGED
    }

    private fun find(look: DriveLook): DriveInfo? {
        val same = look.drives.filter { it.id == choice.driveId && it.recognisable }
        // Two drives with one identity: a drive and its exact copy. Stay with the one in use, and never pick one of them.
        return same.singleOrNull() ?: same.firstOrNull { it.mountPoint == current?.drive?.mountPoint }
    }

    private fun wasUnanswered(look: DriveLook) = look.unanswered.isNotEmpty()

    /** Stops new requests; running transfers end at their next check. False when the drive isn't online. */
    internal fun beginEject(): Boolean = synchronized(lock) {
        (states.value == DriveState.ONLINE).also { if (it) states.value = DriveState.EJECTING }
    }

    internal fun endEject(released: Boolean) = synchronized(lock) {
        if (released) { current = null; ejectedAndGone = false; states.value = DriveState.EJECTED }
        else if (states.value == DriveState.EJECTING) states.value = DriveState.ONLINE
    }

    companion object {
        /** A transfer asks twice for every 64 KB; within this time the last answer stands. */
        private const val STILL_TRUE_NANOS = 50_000_000L

        /** Whether the drive itself spells [asked] like [real]. Unlike the drive, this never ignores upper and lower case. */
        internal fun sameSpelling(real: Path, asked: Path): Boolean = DriveNames.normal(real.toString()) == DriveNames.normal(asked.toString())
    }
}
