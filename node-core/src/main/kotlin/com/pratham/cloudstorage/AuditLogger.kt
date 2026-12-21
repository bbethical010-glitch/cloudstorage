package com.pratham.cloudstorage

import java.util.UUID
import java.util.ArrayDeque
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class AuditAction {
    FILE_UPLOAD,
    FILE_DOWNLOAD,
    FILE_DELETE,
    FILE_RENAME,
    FOLDER_CREATE,
    FOLDER_DELETE,
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    SHARE_CREATED,
    SHARE_REVOKED
}

enum class AuditStatus {
    SUCCESS,
    FAILURE
}

data class AuditEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val actor: String,
    val action: AuditAction,
    val path: String,
    val sizeBytes: Long?,
    val durationMs: Long?,
    val status: AuditStatus
)

object AuditLogger {
    private const val MAX_EVENTS = 1000
    private val ringBuffer = ArrayDeque<AuditEvent>(MAX_EVENTS)
    private val lock = Any()

    private val _eventsFlow = MutableSharedFlow<AuditEvent>(extraBufferCapacity = 50)
    val eventsFlow = _eventsFlow.asSharedFlow()

    fun emit(event: AuditEvent) {
        synchronized(lock) {
            if (ringBuffer.size >= MAX_EVENTS) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(event)
        }
        _eventsFlow.tryEmit(event)
    }

    fun query(from: Long?, to: Long?, action: String?, limit: Int?): List<AuditEvent> {
        synchronized(lock) {
            return ringBuffer.filter { event ->
                (from == null || event.timestamp >= from) &&
                (to == null || event.timestamp <= to) &&
                (action == null || event.action.name.equals(action, ignoreCase = true))
            }.takeLast(limit ?: MAX_EVENTS).reversed() // Return newest first
        }
    }

    fun exportCsv(): String {
        synchronized(lock) {
            val sb = java.lang.StringBuilder()
            sb.append("id,timestamp,actor,action,path,sizeBytes,durationMs,status\n")
            ringBuffer.forEach { event ->
                val escapedPath = event.path.replace("\"", "\"\"")
                sb.append("${event.id},${event.timestamp},${event.actor},${event.action.name},\"$escapedPath\",${event.sizeBytes ?: ""},${event.durationMs ?: ""},${event.status.name}\n")
            }
            return sb.toString()
        }
    }
}
