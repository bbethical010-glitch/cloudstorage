package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.NodeLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** The chosen drive as the node uses it: its files, its search, whether it is here, and letting go of it. */
class DriveHosting(
    choice: DriveChoice,
    dataFolder: File,
    private val scope: CoroutineScope,
    /** The node's own: no file changes while the drive is being let go. */
    private val fileMutex: Mutex,
    private val lister: DriveLister = Drives.forThisOs(),
    private val ejector: DriveEjector = DriveEjector.forThisOs(),
    stamps: VolumeStamp = VolumeStamp.system,
) {
    private val drive = HostedDrive(choice, lister, stamps)
    val storage = DriveStorage(drive, dataFolder)
    val search = DriveSearch(storage, scope)
    val state: StateFlow<DriveState> = drive.state
    val choice: DriveChoice get() = drive.choice
    /** The drive as last seen, also after it left: its size and whether it can be taken out. */
    @Volatile var lastSeen: DriveInfo? = null
        private set
    /** Counts the looks taken, so that "not plugged in" can be told from "not looked yet". */
    private val looks = MutableStateFlow(0)
    val looked: StateFlow<Int> = looks.asStateFlow()

    private var seen: String? = null
    private var lookAgain = true
    private var quietLooks = 0

    /** Watches for the drive leaving and coming back until the scope or the job ends. */
    fun watch(everyMillis: Long = 2_000): Job = scope.launch(Dispatchers.IO) {
        while (isActive) {
            try { check() } catch (stopped: kotlinx.coroutines.CancellationException) { throw stopped }
                catch (failure: Exception) { lookAgain = true; NodeLog.w("Drive", "Drives could not be read (${failure::class.simpleName})") }
            delay(everyMillis)
        }
    }

    /**
     * One look. Asking the system about every drive starts a program each time, so that happens only when something was
     * plugged in or out, when the drive stopped answering, and now and then while it is away.
     */
    @Synchronized internal fun check() {
        val was = state.value
        val here = drive.place() != null
        val now = lister.fingerprint()
        val due = now != seen || lookAgain || (was == DriveState.ONLINE && !here) || (!here && ++quietLooks >= LOOKS_BETWEEN)
        if (!due) return
        quietLooks = 0
        val look = lister.look()
        drive.refresh(look)
        drive.place(fresh = false)?.let { lastSeen = it.drive }
        looks.value++
        seen = now
        lookAgain = look.unanswered.isNotEmpty() && drive.needsLook
        if (was != DriveState.ONLINE && state.value == DriveState.ONLINE) scope.launch(Dispatchers.IO) {
            runCatching { storage.tidyUp() }.onFailure { NodeLog.w("Drive", "Tidying up failed (${it::class.simpleName})") }
            search.buildIndex()
        }
    }

    /**
     * Lets go of the drive so that it can be taken out: no new requests, the change being made to the files ends,
     * everything open is closed, and the system writes out the rest. If any of that fails the drive stays online.
     */
    suspend fun eject(): EjectResult = withContext(Dispatchers.IO) {
        val place = drive.place()?.takeIf { it.drive.external } ?: return@withContext EjectResult.NOT_EJECTABLE
        if (!drive.beginEject()) return@withContext EjectResult.NOT_EJECTABLE
        var result = EjectResult.STILL_WORKING
        var locked = false // Set inside: the time can run out just after the lock was taken.
        try {
            withTimeoutOrNull(FINISH_WITHIN_MS) { fileMutex.lock(); locked = true }
            if (locked) {
                Media.letGo(place.root)
                storage.closeFiles(CLOSE_WITHIN_MS)
                result = ejector.eject(place.drive)
            }
        } finally {
            if (locked) fileMutex.unlock()
            drive.endEject(released = result == EjectResult.SAFE_TO_UNPLUG || result == EjectResult.RELEASED)
        }
        result
    }

    private companion object {
        const val FINISH_WITHIN_MS = 20_000L
        const val CLOSE_WITHIN_MS = 3_000L
        const val LOOKS_BETWEEN = 15
    }
}
