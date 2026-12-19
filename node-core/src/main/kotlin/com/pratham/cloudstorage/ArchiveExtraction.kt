package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Event emitted when a background extraction task completes.
 */
data class ExtractionEvent(
    val batchId: String,
    val success: Boolean,
    val error: String? = null
)

object ArchiveExtraction {
    /** Results of unpacking uploaded archives, awaited by the upload that sent each one. */
    val events = MutableSharedFlow<ExtractionEvent>(extraBufferCapacity = 64)
}
