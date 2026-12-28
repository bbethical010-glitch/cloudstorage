package com.pratham.cloudstorage

import android.app.Notification
import com.pratham.cloudstorage.ui_v2.components.weather.notificationGlyph
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.ktor.server.engine.ApplicationEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.collectLatest

data class InviteRecord(
    val code: String,
    val role: String,
    val createdAt: Long,
    val expiresAt: Long,
    val redemptionLimit: Int,
    @Volatile var redemptionCount: Int = 0
) {
    val isSingleUse: Boolean
        get() = redemptionLimit == 1
}

class ServerService : Service() {
    private val fileOpMutex = Mutex()

    private val mediaTokens = java.util.concurrent.ConcurrentHashMap<String, SessionMediaToken>()

    private val serverLifecycleLock = Any()
    @Volatile private var server: ApplicationEngine? = null
    private var relayTunnelClient: RelayTunnelClient? = null
    /** Owns the per-tunnel loops (heartbeat, peer forwarding) so stopping a tunnel stops them too. */
    private var relayTunnelJob: kotlinx.coroutines.Job? = null
    /** Last requested tunnel config, kept so the operator's remote-access switch can resume it. */
    @Volatile private var relayTunnelParams: Triple<String, String, Uri>? = null
    private val wakeLockController by lazy {
        NodeWakeLockController(this, tunnelStatusFlow, serviceRunning = { isServiceRunning })
    }
    private val relayStatusRevision = java.util.concurrent.atomic.AtomicLong()
    private var uploadNotificationManager: UploadNotificationManager? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signInLimiter = SignInLimiter()

    override fun onCreate() {
        super.onCreate()
        CrashRecorder.install(this)
        installAndroidNodeLog()
        TransferManager.attachJournal(FileTransferJournal(filesDir))
        AuditLogger.attachJournal(FileAuditJournal(filesDir))
        uploadNotificationManager = UploadNotificationManager(this)
    }

    companion object {
        const val ACTION_START_SERVER = "ACTION_START_SERVER"
        const val ACTION_STOP_SERVER = "ACTION_STOP_SERVER"
        const val EXTRA_URI = "EXTRA_URI"
        const val EXTRA_SHARE_CODE = "EXTRA_SHARE_CODE"
        const val EXTRA_RELAY_BASE_URL = "EXTRA_RELAY_BASE_URL"
        const val EXTRA_CONSOLE_PASSWORD = "EXTRA_CONSOLE_PASSWORD"
        private const val CHANNEL_ID = "ServerChannelId"

        @Volatile var isServiceRunning = false
        val tunnelStatusFlow = kotlinx.coroutines.flow.MutableStateFlow(TunnelStatus.Offline)
        val relayPingMsFlow = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)

        /**
         * Live list of connected peers, observed by MainActivity for WebView state.
         */
        val connectedPeersFlow = kotlinx.coroutines.flow.MutableStateFlow<List<PeerInfo>>(emptyList())

        /**
         * Peer lifecycle events (join/leave) for toast notifications.
         */
        val peerEventsFlow = kotlinx.coroutines.flow.MutableSharedFlow<PeerEvent>(
            extraBufferCapacity = 32
        )

        /** Counts up when something changes files through this node, so the app's own list can follow. */
        val filesChangedFlow = kotlinx.coroutines.flow.MutableStateFlow(0L)

        /** What people did on this node: the Activity feed and live updates to browsers. */
        val activityLog = NodeActivityLog()

        private fun inviteRecord(invite: SecurityInvite): InviteRecord = InviteRecord(
            code = invite.code,
            role = invite.role,
            createdAt = invite.createdAt,
            expiresAt = invite.expiresAt,
            redemptionLimit = invite.redemptionLimit,
            redemptionCount = invite.redemptionCount
        )

        fun listActiveInvites(context: Context): List<InviteRecord> {
            val prefs = context.nodeAuthStore()
            return NodeSecurity.listInvites(prefs).map(::inviteRecord).sortedByDescending { it.createdAt }
        }

        fun revokeInvite(context: Context, code: String): Boolean = NodeSecurity.revokeInvite(
            context.nodeAuthStore(), code
        )

        fun issueRoleSession(role: VaultRole, displayName: String = "Guest", existingToken: String? = null, context: Context): String {
            val prefs = context.nodeAuthStore()
            return NodeSecurity.issueRoleSessionForContext(prefs, role.roleName, displayName.ifBlank { role.roleName.lowercase() }, existingToken)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DebugEventLogger.log("SERVICE_COMMAND startId=$startId command=${when (intent?.action) { ACTION_START_SERVER -> "start"; ACTION_STOP_SERVER -> "stop"; else -> "other_or_restart" }}")
        when (intent?.action) {
            ACTION_START_SERVER -> {
                if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    DebugEventLogger.log("SERVICE_START_BLOCKED notifications_disabled")
                    UploadNotificationManager.updateNodeStatus(NodeStatus.ERROR)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                // Withdrawn by a parent or guardian: stays off until setup's question is answered again. The log says what it says for a missing account.
                if (!setupAgreement().mayRunCloud) {
                    DebugEventLogger.log("SERVICE_START_BLOCKED owner_not_ready")
                    createNotificationChannel()
                    startNodeForeground(NotificationCompat.Builder(this, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_weather_needs)
                        .setContentTitle("Enablit").setContentText("Can't turn on yet. Finish setting up in the app first.").build())
                    getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putBoolean("node_was_running", false).apply()
                    UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                val authPrefs = nodeAuthStore()
                val ownerGeneration = NodeSecurity.ownerGeneration(authPrefs)
                if (ownerGeneration == null) {
                    DebugEventLogger.log("SERVICE_START_BLOCKED owner_not_ready")
                    Log.w("ServerService", "Cannot start node before local owner setup")
                    stopSelf()
                    return START_NOT_STICKY
                }
                val uri = intent.getStringExtra(EXTRA_URI)?.let(Uri::parse)
                val shareCode = runCatching { NodeIdentity.getOrCreate(this).nodeId }
                    .onFailure { DebugEventLogger.failure("SERVICE_IDENTITY", it) }.getOrNull().orEmpty()
                val relayBaseUrl = intent.getStringExtra(EXTRA_RELAY_BASE_URL).orEmpty()

                // Fix 3: Guard against missing or revoked URI
                if (uri == null) {
                    DebugEventLogger.log("SERVICE_START_BLOCKED no_storage_selected")
                    Log.e("ServerService", "Cannot start node: no valid storage folder selected")
                    createNotificationChannel()
                    val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_weather_nofolder)
                        .setContentTitle("Enablit")
                        .setContentText("Can't turn on yet. Choose a folder in the app first.")
                        .build()
                    startNodeForeground(fallbackNotification)
                    stopSelf()
                    return START_NOT_STICKY
                }
                try {
                    val hasPermission = contentResolver.persistedUriPermissions.any {
                        it.uri == uri && it.isReadPermission && it.isWritePermission
                    }
                    if (!hasPermission) {
                        DebugEventLogger.log("SERVICE_START_BLOCKED storage_grant_revoked")
                         Log.e("ServerService", "URI permission revoked")
                        createNotificationChannel()
                        val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                            .setSmallIcon(R.drawable.ic_stat_weather_nofolder)
                            .setContentTitle("Enablit")
                            .setContentText("Can't turn on. Enablit lost access to your folder. Choose it again in the app.")
                            .build()
                        startNodeForeground(fallbackNotification)
                        stopSelf()
                        return START_NOT_STICKY
                    }
                } catch (e: Exception) {
                    DebugEventLogger.failure("SERVICE_STORAGE_CHECK", e)
                    Log.e("ServerService", "Invalid storage URI (${e.javaClass.simpleName})")
                    createNotificationChannel()
                    val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_weather_needs)
                        .setContentTitle("Enablit")
                        .setContentText("Can't turn on. Choose your folder again in the app.")
                        .build()
                    startNodeForeground(fallbackNotification)
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (shareCode.isBlank()) {
                    Log.e("ServerService", "Cannot start node: secure relay identity unavailable")
                    stopSelf()
                    return START_NOT_STICKY
                }
                try {
                    if (!NodeSecurity.withOwnerGeneration(authPrefs, ownerGeneration) {
                            startForegroundNode(uri, shareCode, relayBaseUrl, ownerGeneration)
                        }) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                } catch (failure: Exception) {
                    DebugEventLogger.failure("FOREGROUND_START", failure)
                    UploadNotificationManager.updateNodeStatus(NodeStatus.ERROR)
                    stopServer()
                }
            }

            ACTION_STOP_SERVER -> stopServer()
            else -> {
                DebugEventLogger.log("SERVICE_COMMAND_IGNORED missing_or_unknown_action")
                stopSelf(startId)
            }
        }
        // A process restart has no trustworthy intent, URI or owner-generation
        // context. BootReceiver is the explicit recovery path after rechecking
        // every current authority and notification prerequisite.
        return START_NOT_STICKY
    }

    private fun startForegroundNode(rootUri: Uri, shareCode: String, relayBaseUrl: String, ownerGeneration: String) {
        if (UploadNotificationManager.nodeStatus.value in setOf(NodeStatus.STARTING, NodeStatus.ACTIVE, NodeStatus.STOPPING)) return
        UploadNotificationManager.updateNodeStatus(NodeStatus.STARTING)
        DebugEventLogger.log("START_FOREGROUND_NODE")
        createNotificationChannel()

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_weather_starting)
            .setContentTitle("Enablit")
            .setContentText("Waking up…")
            .setOngoing(true)
            .build()

        if (!startNodeForeground(notification)) return
        DebugEventLogger.log("FOREGROUND_NOTIFICATION_STARTED")
        startKtorServer(rootUri, ownerGeneration) {
            PhoneWifi.of(this).cloud(DEFAULT_PORT)
            DebugEventLogger.log("START_RELAY_TUNNEL")
            startRelayTunnel(relayBaseUrl, shareCode, rootUri)
        }

        // Control backend: check in when the node starts, then follow the operator's
        // remote-access switch (pause/resume the relay tunnel only; local access is unaffected).
        scope.launch {
            ControlPlane.checkIn(this@ServerService, reason = "node_start", minIntervalMs = ControlPolicy.MIN_START_INTERVAL_MS)
        }
        scope.launch {
            ControlPlane.stateFlow(this@ServerService)
                .map { state -> state?.let { ControlPolicy.remoteAccessAllowed(it, System.currentTimeMillis()) } ?: true }
                .distinctUntilChanged()
                .drop(1)
                .collect { allowed -> applyRemoteAccessSwitch(allowed) }
        }

        followDrive(rootUri)

        // Broadcast activity events to all connected browsers for real-time updates
        scope.launch {
            activityLog.events.collect { event ->
                relayTunnelClient?.getPeerManager()?.direct?.announce(event)
            }
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Your cloud",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    /** Pulling the drive out doesn't turn the cloud off: it goes on by itself when the drive is back. */
    private fun followDrive(rootUri: Uri) {
        scope.launch { PhoneDrive.watch(this@ServerService) }
        scope.launch {
            PhoneDrive.gone.drop(1).collect { gone ->
                updateNodeNotification()
                if (gone) {
                    TransferManager.interrupt(TransferSource.HOST_API)
                    TransferManager.interrupt(TransferSource.HOST_WEBRTC)
                } else {
                    filesChangedFlow.update { it + 1 }
                    // On its own: reading a large drive takes a while, and it may be pulled out again meanwhile.
                    scope.launch {
                        try { SearchIndexManager.shared(this@ServerService, rootUri).refreshIfOlderThan(0, 60_000) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) { DebugEventLogger.failure("DRIVE_BACK_INDEX", failure) }
                    }
                }
            }
        }
    }

    private fun startKtorServer(rootUri: Uri, ownerGeneration: String, onStarted: () -> Unit) {
        if (server != null) return

        DebugEventLogger.log("LOCAL_SERVER_START_REQUESTED port=$DEFAULT_PORT")
        UploadNotificationManager.updateNodeStatus(NodeStatus.STARTING)
        scope.launch {
            try {
            PhoneDrive.look(this@ServerService)
            val host = nodeHost(rootUri)
            val candidateServer = nodeEngine(LOCAL_BIND_HOST, DEFAULT_PORT) { nodeServer(host) }

            val prefs = nodeAuthStore()
            // Reset/credential replacement can occur while the listener is being built.
            // Publish/start only under the same owner generation that authorized startup.
            var published = false
            NodeSecurity.withOwnerGeneration(prefs, ownerGeneration) {
                synchronized(serverLifecycleLock) {
                    if (isActive && server == null) {
                        candidateServer.start(wait = false)
                        DebugEventLogger.log("LOCAL_SERVER_STARTED port=$DEFAULT_PORT")
                        server = candidateServer
                        published = true
                        isServiceRunning = true
                        wakeLockController.start(scope)
                        getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putBoolean("node_was_running", true).apply()
                        UploadNotificationManager.updateNodeStatus(NodeStatus.ACTIVE)
                        updateNodeNotification()
                        onStarted()
                    }
                }
            }
            if (!published) candidateServer.stop(0, 0)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                DebugEventLogger.failure("LOCAL_SERVER_START", error)
                UploadNotificationManager.updateNodeStatus(NodeStatus.ERROR)
                stopServer()
            }
        }.invokeOnCompletion { error ->
            if (error != null && error !is CancellationException) DebugEventLogger.failure("LOCAL_SERVER_START", error)
        }
    }

    /** What the shared node code (`:node-core`) needs from this phone while the node runs on [rootUri]. */
    private fun nodeHost(rootUri: Uri): NodeHost {
        val storage = SafHostStorage(this, rootUri)
        return NodeHost(
            scope = scope,
            authStore = nodeAuthStore(),
            shareStore = keyValueStore("cloud_storage_app"),
            storage = storage,
            offlineStorage = SafOfflineStorage(this, rootUri),
            shareStorage = SafShareStorage(this, rootUri),
            bin = NodeBin.store(this, rootUri),
            search = SearchIndexManager.shared(this, rootUri),
            sync = SyncManager(this),
            uploadJournal = File(filesDir, "upload-journal-v1"),
            nodeId = { NodeIdentity.getOrCreate(this).nodeId },
            relayBaseUrl = { getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).getString("relay_base_url", BuildConfig.RELAY_BASE_URL).orEmpty() },
            running = { isServiceRunning },
            consoleAsset = { path -> assets.open(path) },
            publicAccessChanged = { isPublic -> tellRelayPublicAccess(storage, isPublic) },
            peers = connectedPeersFlow,
            activity = activityLog,
            signInLimiter = signInLimiter,
            mediaTokens = mediaTokens,
            fileMutex = fileOpMutex,
            filesChanged = { filesChangedFlow.update { it + 1 } },
        )
    }

    private fun tellRelayPublicAccess(storage: HostStorage, isPublic: Boolean) {
        try {
            val (used, total) = usedAndTotalBytes(storage)
            relayTunnelClient?.let { client ->
                scope.launch { try { client.sendHeartbeatStats(used, total, isPublic) } catch (e: Exception) { Log.w("NodePublic", "Relay notify failed", e) } }
            }
        } catch (e: Exception) {
            Log.w("NodePublic", "Failed to compute storage for relay notify", e)
        }
    }

    /** Used and total space for the relay, zeros when the drive can't say. */
    private fun usedAndTotalBytes(storage: HostStorage): Pair<Long, Long> {
        val total = storage.totalBytes() ?: 0L
        val free = storage.availableBytes()
        return (if (free != null && total > 0) total - free else 0L) to total
    }

    private fun stopServer() {
        DebugEventLogger.log("SERVICE_STOP")
        val failed = UploadNotificationManager.nodeStatus.value == NodeStatus.ERROR
        if (!failed) UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPING)
        isServiceRunning = false
        PhoneWifi.of(this).cloud(null)
        wakeLockController.stop()
        TransferManager.interrupt(TransferSource.HOST_API)
        TransferManager.interrupt(TransferSource.HOST_WEBRTC)
        getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
            .edit().putBoolean("node_was_running", false).apply()
        // Transport shutdown is not logout/reset. Persisted sessions/invites keep their
        // original expiry across orderly stop/start and process death alike.
        val stoppedServer = synchronized(serverLifecycleLock) {
            // Serialize cancellation/detachment with publication. A cancelled delayed
            // start cannot publish an engine after shutdown has already taken a snapshot.
            scope.coroutineContext.cancelChildren()
            server.also { server = null }
        }
        mediaTokens.clear()
        connectedPeersFlow.value = emptyList()
        relayStatusRevision.incrementAndGet()
        relayTunnelClient?.stop()
        relayTunnelClient = null
        relayTunnelJob?.cancel()
        relayTunnelJob = null
        relayTunnelParams = null
        tunnelStatusFlow.value = TunnelStatus.Offline
        relayPingMsFlow.value = null
        // The engine's graceful stop waits up to 1 s for requests and 2 s in all. It used to run here, on the main
        // thread, freezing the app (no "Stopping" on Home, a slow button). It now runs on its own thread; the node
        // still reports STOPPED only after the engine has stopped, and the activity blocks a new start until then.
        if (stoppedServer == null) {
            finishStop(failed)
        } else {
            Thread({
                runCatching { stoppedServer.stop(1000, 2000) }
                    .onFailure { DebugEventLogger.failure("SERVER_ENGINE_STOP", it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { finishStop(failed) }
            }, "enablit-engine-stop").start()
        }
    }

    private fun finishStop(failed: Boolean) {
        if (!failed) UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleForegroundServiceTimeout(startId: Int, foregroundServiceType: Int?) {
        DebugEventLogger.log("SERVICE_TIMEOUT startId=$startId type=${foregroundServiceType ?: "legacy"}")
        UploadNotificationManager.updateNodeStatus(NodeStatus.ERROR)
        stopServer()
    }

    override fun onTimeout(startId: Int) {
        handleForegroundServiceTimeout(startId, null)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleForegroundServiceTimeout(startId, fgsType)
    }

    private fun applyRemoteAccessSwitch(allowed: Boolean) {
        if (!isServiceRunning) return
        if (allowed) {
            val params = relayTunnelParams ?: return
            if (relayTunnelClient == null) {
                DebugEventLogger.log("RELAY_TUNNEL_RESUMED operator_kill_switch")
                startRelayTunnel(params.first, params.second, params.third)
            }
        } else {
            val client = relayTunnelClient ?: return
            DebugEventLogger.log("RELAY_TUNNEL_PAUSED operator_kill_switch")
            relayStatusRevision.incrementAndGet()
            client.stop()
            relayTunnelClient = null
            relayTunnelJob?.cancel()
            relayTunnelJob = null
            tunnelStatusFlow.value = TunnelStatus.Offline
            relayPingMsFlow.value = null
            updateNodeNotification()
        }
    }

    private fun startRelayTunnel(relayBaseUrl: String, shareCode: String, rootUri: Uri) {
        if (relayBaseUrl.isBlank() || shareCode.isBlank()) {
            DebugEventLogger.log("RELAY_TUNNEL_SKIPPED configuration_missing")
            tunnelStatusFlow.value = TunnelStatus.Offline
            return
        }
        relayTunnelParams = Triple(relayBaseUrl, shareCode, rootUri)
        // Operator kill switch from the control backend. Fails open: only a confirmed pause stops it.
        if (!ControlPlane.remoteAccessAllowed(this)) {
            DebugEventLogger.log("RELAY_TUNNEL_PAUSED operator_kill_switch")
            tunnelStatusFlow.value = TunnelStatus.Offline
            return
        }

        // Don't restart the tunnel if already connected with the same config.
        val current = relayTunnelClient
        if (current != null && current.relayBaseUrl == relayBaseUrl && current.shareCode == shareCode) {
            DebugEventLogger.log("RELAY_TUNNEL_REUSE_EXISTING_CLIENT")
            return
        }

        val revision = relayStatusRevision.incrementAndGet()
        current?.stop()
        relayTunnelJob?.cancel()
        val tunnelJob = SupervisorJob(scope.coroutineContext[kotlinx.coroutines.Job])
        relayTunnelJob = tunnelJob
        val tunnelScope = CoroutineScope(scope.coroutineContext + tunnelJob)
        relayTunnelClient = RelayTunnelClient(
            host = androidTunnelHost(this, rootUri, onPing = { relayPingMsFlow.value = it }),
            relayBaseUrl = relayBaseUrl,
            shareCode = shareCode,
            onStatusChange = { status ->
                if (!isServiceRunning || revision != relayStatusRevision.get()) return@RelayTunnelClient
                DebugEventLogger.log("TUNNEL_STATUS ${status.name}")
                tunnelStatusFlow.value = status
                if (status != TunnelStatus.Connected) relayPingMsFlow.value = null
                updateNodeNotificationSteadily()
            }
        ).also { client ->
            client.start()

            // Periodic heartbeat stats sender to relay (every 15s)
            val storage = SafHostStorage(this, rootUri)
            tunnelScope.launch {
                while (isActive) {
                    try {
                        kotlinx.coroutines.delay(15_000)
                        val (used, totalBytes) = usedAndTotalBytes(storage)
                        val prefs = nodeAuthStore()
                        val isPublicPref = prefs.getBoolean("node_is_public", true)
                        try {
                            client.sendHeartbeatStats(used, totalBytes, isPublicPref)
                        } catch (e: Exception) {
                            Log.w("RelayHeartbeat", "Failed to send heartbeat stats", e)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        Log.w("RelayHeartbeat", "Heartbeat loop error", e)
                    }
                }
            }

            // Observe peer lifecycle — re-attach whenever the relay (re)connects
            tunnelScope.launch {
                tunnelStatusFlow.collectLatest { status ->
                    if (status == TunnelStatus.Connected) {
                        // Brief delay for relay to create PeerManager after connection
                        kotlinx.coroutines.delay(500)
                        val manager = client.getPeerManager()
                        if (manager != null) {
                            kotlinx.coroutines.coroutineScope {
                                // Forward connected peers state to the static flow
                                launch {
                                    manager.connectedPeers.collect { peers ->
                                        connectedPeersFlow.value = peers
                                    }
                                }
                                // Forward peer events to the static shared flow
                                launch {
                                    manager.peerEvents.collect { event ->
                                        peerEventsFlow.tryEmit(event)
                                    }
                                }
                            }
                        }
                    } else {
                        connectedPeersFlow.value = emptyList()
                    }
                }
            }
        }
    }

    /**
     * The node is an always-on, owner-started host, so it runs as a specialUse foreground service
     * (dataSync is stopped after 6 h per 24 h on Android 15+). SPECIAL_USE exists from Android 14;
     * older versions start with the manifest-declared type.
     */
    private fun startNodeForeground(notification: android.app.Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
        true
    } catch (error: RuntimeException) {
        // e.g. ForegroundServiceStartNotAllowedException (background start, API 31+) or a missing
        // FGS permission. Never crash the app: report an honest error state and stop (S10).
        DebugEventLogger.failure("FOREGROUND_START", error)
        UploadNotificationManager.updateNodeStatus(NodeStatus.ERROR)
        stopSelf()
        false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private var notificationDropJob: kotlinx.coroutines.Job? = null

    /**
     * Tunnel changes reach the ongoing notification only once a drop has lasted (SteadyStatus.DROP_MS), so a
     * reconnect blip during a transfer does not flip it to "Reconnecting" and back. Getting better shows at once.
     */
    private fun updateNodeNotificationSteadily() {
        val reachability = hostStatusText(isNodeRunning = true, isNodeStarting = false, tunnelStatusFlow.value.name).reachability
        if (reachability == HostReachability.REACHABLE) {
            notificationDropJob?.cancel()
            notificationDropJob = null
            updateNodeNotification()
        } else if (notificationDropJob?.isActive != true) {
            notificationDropJob = scope.launch {
                kotlinx.coroutines.delay(com.pratham.cloudstorage.ui_v2.components.weather.SteadyStatus.DROP_MS)
                updateNodeNotification()
            }
        }
    }

    private fun updateNodeNotification() {
        if (!isServiceRunning) return
        val open = android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val stop = android.app.PendingIntent.getService(this, 0, Intent(this, ServerService::class.java).setAction(ACTION_STOP_SERVER),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val status = hostStatusText(isNodeRunning = true, isNodeStarting = false, tunnelStatusFlow.value.name)
        val gone = PhoneDrive.isGone
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(if (gone) R.drawable.ic_stat_weather_nofolder else notificationGlyph(status.reachability))
            .setContentTitle("Enablit")
            .setContentText(if (gone) "Your drive isn't plugged in. Plug it back in to go on." else status.notification).setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Turn off", stop)
            .setOngoing(true).setOnlyAlertOnce(true).build()
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1, notification) }
        catch (_: SecurityException) { /* Permission changed after start; UI state remains authoritative. */ }
    }

    override fun onDestroy() {
        DebugEventLogger.log("SERVICE_DESTROY")
        stopServer()
        scope.cancel()
        super.onDestroy()
        uploadNotificationManager?.cancelAll()
    }
}
