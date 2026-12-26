package com.pratham.cloudstorage

// ── Peer Roles ───────────────────────────────────────────────────────────────
object PeerRole {
    const val VIEWER = "VIEWER"
    const val EDITOR = "EDITOR"
    const val CONTRIBUTOR = EDITOR
    const val MANAGER = "MANAGER"
    const val OWNER = "OWNER"
    const val ADMIN = OWNER

    val ALL = setOf(VIEWER, CONTRIBUTOR, MANAGER, ADMIN)
    fun normalize(role: String?): String = VaultRole.fromName(role).roleName
    fun isValid(role: String): Boolean = normalize(role) in ALL
}

/**
 * Metadata about a connected browser peer, exposed to the UI.
 */
data class PeerInfo(
    val browserId: String,
    val connectedAt: Long,
    val displayName: String,
    val role: String = PeerRole.VIEWER
)

/**
 * Lifecycle event emitted when a peer joins or leaves.
 */
sealed class PeerEvent {
    data class Joined(val peer: PeerInfo) : PeerEvent()
    data class Left(val browserId: String, val displayName: String) : PeerEvent()
}

// ── Activity Event ───────────────────────────────────────────────────────────

/**
 * Represents a file-system activity performed on the node.
 */
data class ActivityEvent(
    val action: String,      // "upload", "delete", "rename", "create_folder", "bulk_delete", "bulk_move"
    val fileName: String,    // Primary file/folder name affected
    val actor: String,       // Display name of the user who performed the action
    val timestamp: Long = System.currentTimeMillis(),
    val details: String = "", // Optional extra info (e.g., "renamed to X", "3 items")
    val authorizationPaths: List<String>? = null // null = unknown/legacy scope, owner-only
)

/**
 * Thread-safe ring buffer for recent activity events.
 */
class ActivityRingBuffer(private val capacity: Int = 50) {
    private val buffer = arrayOfNulls<ActivityEvent>(capacity)
    private var head = 0
    private var size = 0

    @Synchronized
    fun add(event: ActivityEvent) {
        buffer[head] = event
        head = (head + 1) % capacity
        if (size < capacity) size++
    }

    @Synchronized
    fun getAll(): List<ActivityEvent> {
        if (size == 0) return emptyList()
        val result = mutableListOf<ActivityEvent>()
        val start = if (size < capacity) 0 else head
        for (i in 0 until size) {
            val idx = (start + i) % capacity
            buffer[idx]?.let { result.add(it) }
        }
        // Turned round first, so that of two in the same millisecond the later one is on top.
        return result.asReversed().sortedByDescending { it.timestamp }
    }

    @Synchronized
    fun clear() {
        buffer.fill(null)
        head = 0
        size = 0
    }
}

/** The direct browser connections a host may offer next to the relay ([DirectPeers]). */
interface PeerSignaling {
    fun handleSignalingMessage(json: String)
    fun updateIceServers(servers: List<Map<String, String>>)
    fun destroy()
}
