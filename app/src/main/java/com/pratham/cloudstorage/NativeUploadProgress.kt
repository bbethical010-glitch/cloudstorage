package com.pratham.cloudstorage

/** v1 chunk acceptance and final publication are distinct states in the shared native tracker. */
class NativeUploadProgress(private val tracker: TransferTracker = TransferManager,
    private val current: () -> Boolean = { true },
    private val cancel: ((UploadRecord) -> Unit)? = null) {
    fun observe(row: UploadRecord, status: TransferStatus, bytes: Long) {
        if (!current()) return
        val id = "upload:${row.id}"
        val old = tracker.snapshot.value.items.singleOrNull { it.id == id }
        if (old?.status == status && status.terminal) return
        if (old == null || old.status.terminal) tracker.startTransfer(id, row.spec.path.substringAfterLast('/'),
            row.spec.size, isDownload = false, source = TransferSource.HOST_API,
            cancel = cancel?.let { action -> { action(row) } }, restart = true)
        if (!status.terminal) tracker.phase(id, status)
        tracker.updateProgress(id, bytes)
        if (status.terminal) tracker.finish(id, status)
    }
}
