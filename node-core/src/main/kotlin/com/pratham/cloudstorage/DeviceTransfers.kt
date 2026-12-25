package com.pratham.cloudstorage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Where a file from another device is kept on this device. It counts as kept only after [keep]. */
interface SavedFile {
    fun open(): OutputStream
    fun keep()
    fun drop()
    /** Where to find it again later (its address), or null if this app won't be allowed to look. */
    val place: String? get() = null
}

/**
 * Files on their way between this device and another one. They go on when the screen is left, and end with the app. On the
 * phone the cloud's own notification keeps the app running while the cloud is on, nothing else does.
 */
class DeviceTransfers(
    private val tracker: TransferTracker = TransferManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis
) {
    /** More at once only makes each one slower. */
    private val turns = Semaphore(2)
    private val running = ConcurrentHashMap.newKeySet<Job>()

    /** Stops everything, and comes back when nothing unfinished is left lying around. */
    suspend fun stopAll() { val all = running.toList(); all.forEach { it.cancel() }; all.joinAll() }

    private fun start(name: String, size: Long, saving: Boolean, destination: String?, device: String?, failed: (Exception) -> Unit, work: suspend ((Long) -> Unit) -> Long): Job {
        val id = "device-${UUID.randomUUID()}"
        lateinit var job: Job
        fun show() = tracker.startTransfer(id, name, size, isDownload = saving, source = TransferSource.OTHER_DEVICE, cancel = { job.cancel() }, scope = TransferScope(destination = destination, device = device))
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                turns.withPermit {
                    show() // Of a very long row not all were shown yet.
                    NodeActivity.begin().use {
                        var told = 0L
                        val count = work { sent -> clock().let { if (it - told >= PROGRESS_MS) { told = it; tracker.updateProgress(id, sent) } } }
                        // Checked already, against what the other device says.
                        tracker.finish(id, TransferStatus.COMPLETED, 200, count, null, validateCompletion = false)
                    }
                }
            } catch (stopped: CancellationException) { throw stopped }
            catch (error: Exception) {
                DebugEventLogger.failure(if (saving) "OTHER_DEVICE_SAVE" else "OTHER_DEVICE_SEND", error)
                tracker.finish(id, TransferStatus.FAILED)
                failed(error)
            }
        }
        // Also when it is stopped before its turn came.
        running += job
        job.invokeOnCompletion { running -= job; if (it is CancellationException) tracker.finish(id, TransferStatus.CANCELLED) }
        show()
        job.start()
        return job
    }

    /** Fetches the file at [path] from [cloud] into [into]. [destination] says where that is, when this app chose it. */
    fun save(cloud: OtherCloud, path: CanonicalStoragePath, name: String, size: Long?, into: () -> SavedFile, destination: String?, device: String? = null, saved: (place: String?) -> Unit = {}, failed: (Exception) -> Unit): Job =
        start(name, size ?: -1, saving = true, destination, device, failed) { progress ->
            fun <T> here(work: () -> T): T = try { work() } catch (error: Exception) { throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, error.javaClass.simpleName, error) }
            val file = here(into)
            var kept = false
            try {
                val out = here { file.open() }
                val count = out.use { cloud.download(path, size ?: 0, it, counted = true, progress = progress) }
                here { file.keep() }
                kept = true
                saved(file.place)
                count
            } finally { if (!kept) runCatching { file.drop() }.onFailure { DebugEventLogger.failure("OTHER_DEVICE_SAVE_CLEANUP", it) } }
        }

    /** Sends [file] into [folder] on the other device. */
    fun send(cloud: OtherCloud, file: FileToSend, size: Long, folder: CanonicalStoragePath, device: String? = null, arrived: () -> Unit, failed: (Exception) -> Unit): Job =
        start(file.name, size, saving = false, null, device, failed) { progress ->
            var whole = 0L
            cloud.upload(file, folder, { sent, total -> whole = total; progress(sent) })
            arrived()
            whole
        }

    companion object {
        private const val PROGRESS_MS = 200L
        /** One for the whole app, so leaving the screen stops nothing. */
        val shared by lazy { DeviceTransfers() }
    }
}
