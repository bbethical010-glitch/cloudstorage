package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

// ──────────────────────────────────────────────────────────────────────────────
// Peer Manager — Multi-User Connection Lifecycle Tracker
//
// Wraps the existing WebRTCPeer (which already manages a ConcurrentHashMap of
// PeerConnections internally) and adds an observability layer:
//
//   • connectedPeers: StateFlow<List<PeerInfo>>  — for dashboard UI
//   • peerEvents:     SharedFlow<PeerEvent>       — for toast notifications
//
// This class does NOT replace WebRTCPeer's internal connection management.
// It simply listens to peer connect/disconnect callbacks and maintains a
// parallel registry of metadata (display names, timestamps) for the UI.
// ──────────────────────────────────────────────────────────────────────────────

private const val TAG = "PeerManager"

class PeerManager(
    private val context: Context,
    private val rootUri: Uri,
    private val onSignal: suspend (String) -> Unit
) : PeerSignaling {
    private val peerCounter = AtomicInteger(0)
    private val peerRegistry = ConcurrentHashMap<String, PeerInfo>()

    // Fix 5: Reconnection tracking to detect flapping connections
    private val reconnectionCounts = ConcurrentHashMap<String, AtomicInteger>()
    // Fix 5: Stale peer cleanup jobs
    private val staleCleanupJobs = ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _connectedPeers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val connectedPeers: StateFlow<List<PeerInfo>> = _connectedPeers.asStateFlow()

    private val _peerEvents = MutableSharedFlow<PeerEvent>(extraBufferCapacity = 32)
    val peerEvents: SharedFlow<PeerEvent> = _peerEvents.asSharedFlow()

    /**
     * The underlying WebRTCPeer instance that handles actual PeerConnection
     * and DataChannel management. Created with lifecycle callbacks that
     * feed into this PeerManager's observability layer.
     */
    private val destroyed = java.util.concurrent.atomic.AtomicBoolean(false)

    val webRTCPeer: WebRTCPeer = WebRTCPeer(
        context = context,
        rootUri = rootUri,
        onSignal = onSignal,
        onPeerConnected = { browserId -> onPeerConnected(browserId) },
        onPeerDisconnected = { browserId -> onPeerDisconnected(browserId) }
    )

    /**
     * Forward a signaling message to the underlying WebRTCPeer.
     */
    override fun handleSignalingMessage(json: String) {
        webRTCPeer.handleSignalingMessage(json)
    }

    /**
     * Forward updateIceServers to the underlying WebRTCPeer.
     */
    override fun updateIceServers(servers: List<Map<String, String>>) {
        webRTCPeer.updateIceServers(servers)
    }

    /**
     * Returns the set of currently connected browser IDs.
     */
    fun getConnectedPeerIds(): Set<String> = peerRegistry.keys.toSet()

    /**
     * Returns the current peer count.
     */
    fun getPeerCount(): Int = peerRegistry.size

    /**
     * Update a connected peer's role. Returns true if the peer was found and updated.
     */
    fun updatePeerRole(browserId: String, role: String): Boolean {
        val existing = peerRegistry[browserId] ?: return false
        if (!PeerRole.isValid(role)) return false
        val updated = existing.copy(role = PeerRole.normalize(role))
        peerRegistry[browserId] = updated
        publishState()
        Log.i(TAG, "Role updated: ${updated.displayName} ($browserId) → $role")
        return true
    }

    /**
     * Get a peer's role. Returns null if peer not found.
     */
    fun getPeerRole(browserId: String): String? = peerRegistry[browserId]?.role

    /**
     * Get peer info by browserId.
     */
    fun getPeerInfo(browserId: String): PeerInfo? = peerRegistry[browserId]

    private fun onPeerConnected(browserId: String) {
        // Fix 5: Cancel any pending stale cleanup for this peer
        staleCleanupJobs.remove(browserId)?.cancel()

        // Fix 5: Track reconnections
        val counter = reconnectionCounts.getOrPut(browserId) { AtomicInteger(0) }
        val reconnectCount = counter.incrementAndGet()
        if (reconnectCount > 1) {
            Log.i(TAG, "Peer $browserId reconnected (attempt #$reconnectCount)")
        }
        if (reconnectCount > 5) {
            Log.w(TAG, "Peer $browserId appears to be flapping — $reconnectCount reconnections")
        }

        val displayName = "User ${peerCounter.incrementAndGet()}"
        val info = PeerInfo(
            browserId = browserId,
            connectedAt = System.currentTimeMillis(),
            displayName = displayName,
            role = PeerRole.VIEWER
        )
        peerRegistry[browserId] = info
        publishState()
        _peerEvents.tryEmit(PeerEvent.Joined(info))
        Log.i(TAG, "Peer connected: $displayName ($browserId) — total: ${peerRegistry.size}")
    }

    private fun onPeerDisconnected(browserId: String) {
        val removed = peerRegistry.remove(browserId)
        if (removed != null) {
            publishState()
            _peerEvents.tryEmit(PeerEvent.Left(browserId, removed.displayName))
            Log.i(TAG, "Peer disconnected: ${removed.displayName} ($browserId) — total: ${peerRegistry.size}")

            // Fix 5: Start stale cleanup timer (30s)
            staleCleanupJobs[browserId] = scope.launch {
                kotlinx.coroutines.delay(30_000)
                if (!peerRegistry.containsKey(browserId)) {
                    reconnectionCounts.remove(browserId)
                    staleCleanupJobs.remove(browserId)
                    Log.i(TAG, "Cleaned up stale peer resources for $browserId")
                }
            }
        }
    }

    private fun publishState() {
        _connectedPeers.value = peerRegistry.values.toList()
            .sortedBy { it.connectedAt }
    }

    /**
     * Clean up all connections and reset state.
     */
    override fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        webRTCPeer.destroy()
        peerRegistry.clear()
        reconnectionCounts.clear()
        staleCleanupJobs.values.forEach { it.cancel() }
        staleCleanupJobs.clear()
        scope.cancel()
        _connectedPeers.value = emptyList()
        Log.i(TAG, "PeerManager destroyed")
    }
}

/** The phone's peer connections for this tunnel, while a relay session is active. */
fun RelayTunnelClient.getPeerManager(): PeerManager? = peers as? PeerManager
