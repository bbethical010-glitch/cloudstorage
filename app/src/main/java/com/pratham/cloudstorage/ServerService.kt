package com.pratham.cloudstorage

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpMethod
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.call
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.response.header
import io.ktor.server.application.install
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.delete
import io.ktor.server.routing.options
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.routing.Route
import io.ktor.server.request.path
import io.ktor.server.request.receiveParameters
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.respondBytes
import io.ktor.utils.io.core.readBytes
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.InputStream
import java.io.File
import io.ktor.utils.io.*
import io.ktor.utils.io.jvm.javaio.*
import io.ktor.utils.io.core.readAvailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.newSingleThreadContext
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.serialization.gson.*
import java.security.MessageDigest
import android.webkit.MimeTypeMap
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.ArrayDeque
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import io.ktor.server.application.ApplicationCall
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest

/**
 * Typed result from the folder manifest handler.
 * Prevents unchecked casts and ensures exhaustive when() handling.
 */
private sealed class ManifestResult {
    data class Success(
        val created: Int,
        val failed: Int,
        val skipped: Int,
        val results: List<Map<String, String>>
    ) : ManifestResult()

    data class Error(
        val message: String,
        val code: String
    ) : ManifestResult()
}

private object ArchiveSafety {
    const val MAX_EXTRACTED_FILES = 10_000
    const val MAX_EXTRACTED_BYTES = 5L * 1024L * 1024L * 1024L // 5 GiB
    private const val MAX_PATH_LENGTH = 512
    private const val MAX_DEPTH = 32
    private val invalidChars = Regex("[\\u0000-\\u001F]")

    fun safeSegments(path: String): List<String> {
        val normalized = path.replace('\\', '/')
        require(normalized.length <= MAX_PATH_LENGTH) { "Archive path is too long" }
        require(!normalized.startsWith("/")) { "Absolute archive paths are not allowed" }
        require(!normalized.contains(Regex("(^|/)\\.\\.(/|$)"))) { "Archive path traversal is not allowed" }
        val segments = normalized.split('/').filter { it.isNotBlank() && it != "." }
        require(segments.size <= MAX_DEPTH) { "Archive path is too deep" }
        segments.forEach { segment ->
            require(segment != "..") { "Archive path traversal is not allowed" }
            require(!invalidChars.containsMatchIn(segment)) { "Archive path contains invalid control characters" }
        }
        return segments
    }
}

/**
 * Event emitted when a background extraction task completes.
 */
data class ExtractionEvent(
    val batchId: String,
    val success: Boolean,
    val error: String? = null
)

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

data class SessionRecord(
    val tokenHash: String,
    val role: String,
    val createdAt: Long,
    val expiresAt: Long,
    val displayName: String
)

class ServerService : Service() {
    private val fileLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val manifestMutex = Mutex()
    private val fileOpMutex = Mutex()

    private val mediaTokens = java.util.concurrent.ConcurrentHashMap<String, SessionMediaToken>()

    private val serverLifecycleLock = Any()
    @Volatile private var server: ApplicationEngine? = null
    private var relayTunnelClient: RelayTunnelClient? = null
    private var uploadNotificationManager: UploadNotificationManager? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val extractionDispatcher = newSingleThreadContext("ExtractionWorker")
    private val extractionScope = CoroutineScope(extractionDispatcher + SupervisorJob())
    private val authAttempts = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val archiveChunks = ConcurrentHashMap<String, MutableList<Pair<Int, ByteArray>>>()
    private val archiveChunkTimestamps = ConcurrentHashMap<String, Long>()
    private val initializedUploads = ConcurrentHashMap.newKeySet<String>()
    private val archiveBindings = ConcurrentHashMap<String, StorageWorkBinding>()

    // Resumable upload sessions map (uploadId -> UploadSession)
    data class UploadSession(
        val uploadId: String,
        val filename: String,
        val totalSize: Long,
        val totalChunks: Int,
        val chunkSize: Long,
        val targetPath: String,
        val partialUri: String,
        val binding: StorageWorkBinding,
        val completedChunks: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>(),
        val createdAt: Long = System.currentTimeMillis()
    )

    private val resumableUploads = ConcurrentHashMap<String, UploadSession>()

    private fun isAuthAttemptAllowed(call: io.ktor.server.application.ApplicationCall): Boolean {
        val forwarded = call.request.headers["X-Forwarded-For"]
        val ip = if (!forwarded.isNullOrBlank()) {
            forwarded.split(",").first().trim()
        } else {
            call.request.local.remoteHost
        }
        val clientIp = ip.ifBlank { "unknown" }
        val now = System.currentTimeMillis()
        
        authAttempts.entries.removeIf { entry ->
            val attempts = entry.value
            synchronized(attempts) {
                while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
                    attempts.removeFirst()
                }
                attempts.isEmpty()
            }
        }

        val attempts = authAttempts.getOrPut(clientIp) { ArrayDeque() }
        synchronized(attempts) {
            while (attempts.isNotEmpty() && now - attempts.first() > 60_000) {
                attempts.removeFirst()
            }
            if (attempts.size >= 10) {
                return false
            }
            attempts.addLast(now)
            return true
        }
    }

    private fun cleanExpiredArchiveChunks() {
        val now = System.currentTimeMillis()
        archiveChunkTimestamps.forEach { (batchId, timestamp) ->
            if (now - timestamp > 1800_000L) { // 30 mins TTL
                archiveChunks.remove(batchId)
                archiveChunkTimestamps.remove(batchId)
                archiveBindings.remove(batchId)
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        uploadNotificationManager = UploadNotificationManager(this)

        // Background cleanup for stale resumable uploads older than 24 hours
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    kotlinx.coroutines.delay(5 * 60 * 1000L) // 5 minutes
                    val now = System.currentTimeMillis()
                    cleanExpiredArchiveChunks()
                    val stale = resumableUploads.values.filter { session ->
                        (now - session.createdAt) > (24L * 60L * 60L * 1000L) && session.completedChunks.size < session.totalChunks
                    }
                    stale.forEach { session ->
                        resumableUploads.remove(session.uploadId)
                        try {
                            val uri = android.net.Uri.parse(session.partialUri)
                            DocumentFile.fromSingleUri(this@ServerService, uri)?.delete()
                        } catch (e: Exception) {
                            Log.w("ResumableCleanup", "Failed to delete partial file for ${session.uploadId}", e)
                        }
                    }

                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.w("ResumableCleanup", "Cleanup loop error", e)
                }
            }
        }
    }

    companion object {
        const val ACTION_START_SERVER = "ACTION_START_SERVER"
        const val ACTION_STOP_SERVER = "ACTION_STOP_SERVER"
        const val EXTRA_URI = "EXTRA_URI"
        const val EXTRA_SHARE_CODE = "EXTRA_SHARE_CODE"
        const val EXTRA_RELAY_BASE_URL = "EXTRA_RELAY_BASE_URL"
        const val EXTRA_CONSOLE_PASSWORD = "EXTRA_CONSOLE_PASSWORD"
        private const val CHANNEL_ID = "ServerChannelId"
        private const val UPLOAD_STORAGE_SAFETY_BUFFER_BYTES = 100L * 1024L * 1024L


        var isServiceRunning = false
        val tunnelStatusFlow = kotlinx.coroutines.flow.MutableStateFlow(TunnelStatus.Offline)
        val relayPingMsFlow = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)

        fun getBufferSize(context: android.content.Context): Int {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
            return when (prefs.getString("memory_mode", "Balanced")) {
                "Optimized" -> 131072  // 128KB - fast local networks
                "Restricted" -> 16384  // 16KB - minimal RAM footprint
                else -> 65536          // 64KB - balanced default
            }
        }

        /**
         * Shared flow for extraction results, consumed by the WebRTC signaling layer.
         */
        val extractionEvents = kotlinx.coroutines.flow.MutableSharedFlow<ExtractionEvent>(
            extraBufferCapacity = 64
        )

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

        /**
         * Activity events (uploads, deletes, renames, etc.) for live feed.
         */
        val activityEventsFlow = kotlinx.coroutines.flow.MutableSharedFlow<ActivityEvent>(
            extraBufferCapacity = 64
        )

        /**
         * Ring buffer storing the last 50 activity events for the /api/activity endpoint.
         */
        val activityHistory = ActivityRingBuffer(50)

        private val gson = com.google.gson.Gson()

        sealed class SessionStatus {
            data class Valid(val record: SessionRecord) : SessionStatus()
            object Expired : SessionStatus()
            object Invalid : SessionStatus()
        }

        private fun inviteRecord(invite: SecurityInvite): InviteRecord = InviteRecord(
            code = invite.code,
            role = invite.role,
            createdAt = invite.createdAt,
            expiresAt = invite.expiresAt,
            redemptionLimit = invite.redemptionLimit,
            redemptionCount = invite.redemptionCount
        )

        fun createInvite(role: VaultRole, context: Context, expiryHours: Int = 24): InviteRecord {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            return inviteRecord(NodeSecurity.createInvite(prefs, role.roleName, expiryHours))
        }

        fun listActiveInvites(context: Context): List<InviteRecord> {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            return NodeSecurity.listInvites(prefs).map(::inviteRecord).sortedByDescending { it.createdAt }
        }

        fun revokeInvite(context: Context, code: String): Boolean = NodeSecurity.revokeInvite(
            context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE), code
        )

        /**
         * Emit an activity event to both the shared flow and the ring buffer.
         */
        fun emitActivity(action: String, fileName: String, actor: String, details: String = "", authorizationPaths: List<String>? = null) {
            val event = ActivityEvent(action = action, fileName = fileName, actor = actor, details = details, authorizationPaths = authorizationPaths)
            activityHistory.add(event)
            activityEventsFlow.tryEmit(event)
        }

        fun issueRoleSession(role: VaultRole, displayName: String = "Guest", existingToken: String? = null, context: Context): String {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            return NodeSecurity.issueRoleSessionForContext(prefs, role.roleName, displayName.ifBlank { role.roleName.lowercase() }, existingToken)
        }

        fun checkRoleSession(token: String?, context: Context): SessionStatus {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            return when (val status = NodeSecurity.sessionStatus(prefs, token)) {
                is NodeSecurity.SessionStatus.Valid -> SessionStatus.Valid(
                    SessionRecord(status.record.tokenHash, status.record.role, status.record.createdAt, status.record.expiresAt, status.record.displayName)
                )
                NodeSecurity.SessionStatus.Expired -> SessionStatus.Expired
                NodeSecurity.SessionStatus.Invalid -> SessionStatus.Invalid
            }
        }

    }

    private val activeSanitizationMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SERVER -> {
                val authPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
                val ownerGeneration = NodeSecurity.ownerGeneration(authPrefs)
                if (ownerGeneration == null) {
                    Log.w("ServerService", "Cannot start node before local owner setup")
                    stopSelf()
                    return START_NOT_STICKY
                }
                val uri = intent.getStringExtra(EXTRA_URI)?.let(Uri::parse)
                val shareCode = runCatching { NodeIdentity.getOrCreate(this).nodeId }.getOrNull().orEmpty()
                val relayBaseUrl = intent.getStringExtra(EXTRA_RELAY_BASE_URL).orEmpty()

                // Fix 3: Guard against missing or revoked URI
                if (uri == null) {
                    Log.e("ServerService", "Cannot start node: no valid storage folder selected")
                    createNotificationChannel()
                    val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_upload)
                        .setContentTitle("Easy Storage Cloud")
                        .setContentText("Cannot start: no storage folder selected")
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(1, fallbackNotification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(1, fallbackNotification)
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                try {
                    val hasPermission = contentResolver.persistedUriPermissions.any {
                        it.uri == uri && it.isReadPermission && it.isWritePermission
                    }
                    if (!hasPermission) {
                         Log.e("ServerService", "URI permission revoked")
                        createNotificationChannel()
                        val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.stat_sys_upload)
                            .setContentTitle("Easy Storage Cloud")
                            .setContentText("Cannot start: storage permission revoked")
                            .build()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            startForeground(1, fallbackNotification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                        } else {
                            startForeground(1, fallbackNotification)
                        }
                        stopSelf()
                        return START_NOT_STICKY
                    }
                } catch (e: Exception) {
                    Log.e("ServerService", "Invalid storage URI (${e.javaClass.simpleName})")
                    createNotificationChannel()
                    val fallbackNotification = NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_upload)
                        .setContentTitle("Easy Storage Cloud")
                        .setContentText("Cannot start: invalid storage configuration")
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(1, fallbackNotification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(1, fallbackNotification)
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (shareCode.isBlank()) {
                    Log.e("ServerService", "Cannot start node: secure relay identity unavailable")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!NodeSecurity.withOwnerGeneration(authPrefs, ownerGeneration) {
                        startForegroundNode(uri, shareCode, relayBaseUrl, ownerGeneration)
                    }) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }

            ACTION_STOP_SERVER -> stopServer()
        }
        return START_STICKY
    }

    private fun startForegroundNode(rootUri: Uri, shareCode: String, relayBaseUrl: String, ownerGeneration: String) {
        DebugEventLogger.log("START_FOREGROUND_NODE")
        createNotificationChannel()

        // Acquire WakeLock to keep CPU alive while node is serving
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EasyStorageCloud::NodeWakeLock").apply {
            // 24 hours max - auto-releases if service crashes without cleanup
            acquire(24 * 60 * 60 * 1000L)
        }

        val publicUrl = NodeUrlBuilder.buildRelayBrowserUrl(shareCode)
        val localUrl = buildLocalAccessUrl(DEFAULT_PORT)
        val notificationText = publicUrl ?: localUrl ?: "Node online"

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("External storage node online")
            .setContentText(notificationText)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(1, notification)
        }
        startKtorServer(rootUri, ownerGeneration)
        DebugEventLogger.log("START_RELAY_TUNNEL")
        startRelayTunnel(relayBaseUrl, shareCode, rootUri)

        // Broadcast activity events to all connected browsers for real-time updates
        scope.launch {
            activityEventsFlow.collect { event ->
                relayTunnelClient?.getPeerManager()?.webRTCPeer?.broadcastEvent(
                    mapOf(
                        "type" to "push",
                        "event" to "activity",
                        "action" to event.action,
                        "fileName" to event.fileName,
                        "actor" to event.actor,
                        "timestamp" to event.timestamp,
                        "details" to event.details
                    ), roles = setOf("OWNER", "MANAGER"), paths = event.authorizationPaths
                )
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Node Status",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun startKtorServer(rootUri: Uri, ownerGeneration: String) {
        if (server != null) return

        UploadNotificationManager.updateNodeStatus(NodeStatus.STARTING)
        scope.launch {
            val candidateServer = embeddedServer(Netty, host = "127.0.0.1", port = DEFAULT_PORT, configure = {
                // Request read timeout — time to read the full request body
                // Set to -1 to disable timeout for large archive uploads
                requestReadTimeoutSeconds = -1
                
                // Response write timeout
                responseWriteTimeoutSeconds = 600 // 10 minutes
            }) {
                install(CORS) {
                    allowHost("easy-storage-relay.onrender.com", schemes = listOf("https"))
                    allowHost("appassets.androidplatform.net", schemes = listOf("https"))
                    allowHost("127.0.0.1:8080", schemes = listOf("http"))
                    allowHost("localhost:8080", schemes = listOf("http"))
                    allowHost("127.0.0.1", schemes = listOf("http"))
                    allowHeader(HttpHeaders.ContentType)
                    allowHeader("X-Session-Token")
                    allowHeader("X-Share-Access")
                    allowHeader("Authorization")
                    allowHeader("X-Requested-With")
                    allowHeader("X-Node-Id")
                    allowHeader("pwd")
                    allowHeader("Cache-Control")
                    allowHeader("X-Archive-Name")
                    allowHeader("X-Upload-Id")
                    allowHeader("X-Upload-Restart")
                    allowHeader("X-Target-Path")
                    allowHeader("X-Batch-Id")
                    allowHeader("X-Peer-Id")
                    allowHeader("X-Actor-Name")
                    allowMethod(HttpMethod.Get)
                    allowMethod(HttpMethod.Post)
                    allowMethod(HttpMethod.Delete)
                    allowMethod(HttpMethod.Options)
                    allowMethod(HttpMethod.Put)
                    allowMethod(HttpMethod.Patch)
                }
                
                install(DoubleReceive)
 
                install(StatusPages) {
                    exception<Throwable> { call, cause ->
                        if (cause is CancellationException) throw cause
                        android.util.Log.e("Ktor", "Unhandled request failure (${cause::class.simpleName})")
                        call.respond(
                            HttpStatusCode.InternalServerError,
                            mapOf("success" to false, "error" to "REQUEST_FAILED")
                        )
                    }
                }

                install(ContentNegotiation) {
                    gson {
                        setPrettyPrinting()
                        setLenient()
                    }
                }

                routing {
                    options("/{...}") {
                        call.respond(HttpStatusCode.OK)
                    }

                    fun io.ktor.server.application.ApplicationCall.extractSessionToken(): String? = nodeSessionToken()

                    fun io.ktor.server.application.ApplicationCall.getSessionStatus(): SessionStatus {
                        val providedToken = extractSessionToken()

                        val roleStatus = checkRoleSession(providedToken, this@ServerService)
                        if (roleStatus is SessionStatus.Valid) {
                            response.header("X-Vault-Role", roleStatus.record.role)
                            return roleStatus
                        } else if (roleStatus is SessionStatus.Expired) {
                            return roleStatus
                        }
                        // Serving is disabled until a local owner has explicitly been established.
                        return SessionStatus.Invalid
                }

                    fun io.ktor.server.application.ApplicationCall.hasValidAuth(): Boolean {
                        return getSessionStatus() is SessionStatus.Valid
                    }

                    fun io.ktor.server.application.ApplicationCall.getCallerProfileId(): String {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Valid) return StorageAccessPolicy.profileId(status.record.tokenHash)
                        return ""
                    }

                    fun io.ktor.server.application.ApplicationCall.getCallerDisplayName(): String {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Valid) return status.record.displayName
                        return "Guest"
                    }

                    // ── Role Enforcement ──────────────────────────────────────
                    fun io.ktor.server.application.ApplicationCall.getCallerRole(): String {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Valid) return status.record.role

                        // Peer IDs and display names are client input, not privilege authority.
                        return "UNAUTHENTICATED"
                    }

                    suspend fun io.ktor.server.application.ApplicationCall.isPathAllowedForUser(path: String): Boolean {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Valid) {
                            return StorageAccessPolicy.canAccess(status.record.role, StorageAccessPolicy.profileId(status.record.tokenHash), path)
                        }
                        // A preview capability was issued only after scope authorization and
                        // still revalidates its issuing session on every request.
                        val capability = request.queryParameters["token"]?.let { mediaTokens[it] }
                        return capability?.isValid(getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE), path) == true
                    }



                    suspend fun io.ktor.server.application.ApplicationCall.requirePermission(requiredPermission: VaultPermission): Boolean {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Expired) {
                            Log.i("ServerService", "Authorization denied: expired session")
                            respond(HttpStatusCode.Gone, mapOf("error" to "SESSION_EXPIRED"))
                            return false
                        }
                        if (status !is SessionStatus.Valid) {
                            Log.i("ServerService", "Authorization denied: invalid session")
                            respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                            return false
                        }
                        val session = status.record
                        val role = VaultRole.fromName(session.role)
                        if (!role.has(requiredPermission)) {
                            respond(HttpStatusCode.Forbidden, mapOf(
                                "error" to "PERMISSION_DENIED",
                                "requiredPermission" to requiredPermission.name,
                                "yourRole" to role.roleName
                            ))
                            return false
                        }
                        return true
                    }

                    suspend fun io.ktor.server.application.ApplicationCall.requireRole(minimumRole: String): Boolean {
                        val required = when (VaultRole.fromName(minimumRole)) {
                            VaultRole.Viewer -> VaultPermission.BROWSE
                            VaultRole.Editor -> VaultPermission.UPLOAD
                            VaultRole.Manager -> VaultPermission.DELETE
                            VaultRole.Owner -> VaultPermission.DELETE
                        }
                        return requirePermission(required)
                    }

                    fun selectedRootAvailable(): Boolean =
                        getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).getString("selected_uri", null) == rootUri.toString() &&
                            contentResolver.persistedUriPermissions.any { it.uri == rootUri && it.isReadPermission && it.isWritePermission }

                    fun io.ktor.server.application.ApplicationCall.allowedStorage(): (String) -> Boolean {
                        val principal = storagePrincipal()
                        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
                        return { path -> selectedRootAvailable() && principal.active(prefs) && principal.allows(path) }
                    }

                    fun io.ktor.server.application.ApplicationCall.requireCurrentStorage(path: String) {
                        if (!allowedStorage()(path)) throw StorageDeniedException()
                    }

                    suspend fun io.ktor.server.application.ApplicationCall.requireCompleteTree(doc: DocumentFile, path: String): Boolean {
                        return try {
                            AuthorizedStorageTree.requireComplete(doc, CanonicalStoragePath.parse(path), { it.listFiles().toList() }, { it.name }, { it.isDirectory }, allowedStorage())
                            true
                        } catch (_: Exception) {
                            respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                            false
                        }
                    }

                    fun io.ktor.server.application.ApplicationCall.writeScopedZip(zip: ZipOutputStream, doc: DocumentFile, path: String, entryRoot: String = "") {
                        val base = CanonicalStoragePath.parse(path)
                        val allowed = allowedStorage()
                        val entries = AuthorizedStorageTree.visible(doc, base, { it.listFiles().toList() }, { it.name }, { it.isDirectory }, allowed)
                        for ((file, full) in entries) {
                            if (!allowed(full.relative)) throw StorageDeniedException()
                            val suffix = full.segments.drop(base.segments.size).joinToString("/")
                            val entry = listOf(entryRoot, suffix).filter { it.isNotEmpty() }.joinToString("/")
                            if (entry.isEmpty()) continue
                            zip.putNextEntry(ZipEntry(if (file.isDirectory) "$entry/" else entry))
                            if (!file.isDirectory) contentResolver.openInputStream(file.uri)?.use { AuthorizedStorageIo.copy(it, zip, full.relative, allowed) }
                                ?: throw java.io.IOException("File unreadable")
                            zip.closeEntry()
                        }
                    }

                    suspend fun io.ktor.server.application.ApplicationCall.requireUploadBinding(session: UploadSession): Boolean {
                        val target = CanonicalStoragePath.parse(session.targetPath).child(session.filename)
                        if (!session.binding.permits(storagePrincipal(), rootUri.toString(), target) || !storagePrincipal().active(getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE))) {
                            respond(HttpStatusCode.Forbidden, mapOf("error" to "UPLOAD_NOT_OWNED"))
                            return false
                        }
                        return true
                    }

                    fun io.ktor.server.application.ApplicationCall.bindArchive(id: String, path: String): StorageWorkBinding {
                        require(id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) { "Invalid batch ID" }
                        val principal = storagePrincipal()
                        val target = principal.requirePath(path)
                        require(target.segments.size <= 32 && target.relative.length <= 512)
                        val proposed = StorageWorkBinding(principal.session.tokenHash, principal.session.generation, rootUri.toString(), target)
                        cleanExpiredArchiveChunks()
                        return synchronized(archiveBindings) {
                            require(archiveBindings.size < 256 || archiveBindings.containsKey(id)) { "Archive binding capacity reached" }
                            val actual = archiveBindings.putIfAbsent(id, proposed) ?: proposed
                            if (!actual.permits(principal, rootUri.toString(), target)) throw StorageDeniedException()
                            archiveChunkTimestamps[id] = System.currentTimeMillis()
                            actual
                        }
                    }

                    fun io.ktor.server.application.ApplicationCall.getActorName(): String {
                        return (getSessionStatus() as? SessionStatus.Valid)?.record?.displayName ?: "Unauthenticated"
                    }

                    val authorizationPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
                    nodeAuthorization(authorizationPrefs, rootAvailable = ::selectedRootAvailable) { request ->
                        val path = request.request.queryParameters["path"] ?: request.request.queryParameters["relativePath"]
                        val capability = request.request.queryParameters["token"]?.let { mediaTokens[it] }
                        if (path != null && capability?.isValid(authorizationPrefs, path) == true) {
                            NodeSecurity.sessionByHash(authorizationPrefs, capability.sessionHash)?.let(::StoragePrincipal)
                        } else null
                    }

                    get("/health") { call.respondText("ok") }
                    route("/api") {
                        get("/health") { call.respondText("ok") }
                        // Initialize search index manager once using the rootUri
                        val searchIndexManager = SearchIndexManager(this@ServerService, rootUri)
                        // Build initial index asynchronously
                        scope.launch { try { searchIndexManager.buildIndex(); searchIndexManager.startPeriodicRebuild(scope) } catch (e: Exception) { Log.w("SearchIndex", "init failed", e) } }

                        // ===== Resumable Uploads (additive) =====
                        // POST /api/uploads/init -> initialize resumable upload session
                        post("/uploads/init") {
                            if (!call.requirePermission(VaultPermission.UPLOAD)) return@post
                            val body = call.receiveText().ifBlank { "{}" }
                            try {
                                val obj = org.json.JSONObject(body)
                                val filename = obj.optString("filename", "")
                                val totalSize = obj.optLong("totalSize", -1L)
                                val totalChunks = obj.optInt("totalChunks", -1)
                                val chunkSize = obj.optLong("chunkSize", -1L)
                                val targetPath = CanonicalStoragePath.parse(obj.optString("targetPath", "")).relative

                                if (filename.isBlank() || totalSize <= 0 || totalChunks <= 0 || chunkSize <= 0 || targetPath.isBlank()) {
                                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_fields"))
                                }

                                val finalPath = CanonicalStoragePath.parse(targetPath).child(filename).relative
                                call.requireCurrentStorage(finalPath)

                                val uploadId = java.util.UUID.randomUUID().toString()
                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                if (root == null) return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))

                                val partialName = ".partial_${uploadId}_$filename"
                                val partial = try {
                                    // Ensure unique by deleting any existing with same name
                                    root.findFile(partialName)?.delete()
                                    root.createFile("application/octet-stream", partialName)
                                } catch (e: Exception) {
                                    null
                                }

                                if (partial == null) return@post call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "failed_to_create_partial"))

                                val session = UploadSession(
                                    uploadId = uploadId,
                                    filename = filename,
                                    totalSize = totalSize,
                                    totalChunks = totalChunks,
                                    chunkSize = chunkSize,
                                    targetPath = targetPath,
                                    partialUri = partial.uri.toString(),
                                    binding = StorageWorkBinding(call.storagePrincipal().session.tokenHash, call.storagePrincipal().session.generation, rootUri.toString(), CanonicalStoragePath.parse(targetPath).child(filename))
                                )
                                resumableUploads[uploadId] = session

                                call.respond(mapOf("uploadId" to uploadId, "resumeFrom" to 0))

                            } catch (e: Exception) {
                                Log.e("ResumableUploads", "init error", e)
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
                            }
                        }

                        // PUT /api/uploads/{uploadId}/chunk?chunkIndex=N -> write one chunk at offset
                        put("/uploads/{uploadId}/chunk") {
                            if (!call.requirePermission(VaultPermission.UPLOAD)) return@put
                            val uploadId = call.parameters["uploadId"].orEmpty()
                            val session = resumableUploads[uploadId] ?: return@put call.respond(HttpStatusCode.NotFound, mapOf("error" to "session_not_found"))
                            if (!call.requireUploadBinding(session)) return@put
                            val chunkIndexStr = call.request.queryParameters["chunkIndex"]
                            val chunkIndex = chunkIndexStr?.toIntOrNull() ?: return@put call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_chunk_index"))

                            // Idempotent: if already completed, return OK without writing
                            if (session.completedChunks.contains(chunkIndex)) {
                                return@put call.respond(mapOf("chunkIndex" to chunkIndex, "completedCount" to session.completedChunks.size))
                            }

                            try {
                                val uri = android.net.Uri.parse(session.partialUri)
                                contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                                    val outChannel = java.io.FileOutputStream(pfd.fileDescriptor).channel
                                    val offset = chunkIndex.toLong() * session.chunkSize
                                    outChannel.position(offset)

                                    val input = call.receiveChannel().toInputStream()
                                    val buffer = ByteArray(64 * 1024)
                                    var read = input.read(buffer)
                                    while (read > 0) {
                                        call.requireCurrentStorage(CanonicalStoragePath.parse(session.targetPath).child(session.filename).relative)
                                        outChannel.write(java.nio.ByteBuffer.wrap(buffer, 0, read))
                                        read = input.read(buffer)
                                    }
                                    outChannel.force(true)
                                }

                                session.completedChunks.add(chunkIndex)
                                call.respond(mapOf("chunkIndex" to chunkIndex, "completedCount" to session.completedChunks.size))
                            } catch (e: Exception) {
                                Log.e("ResumableUploads", "write chunk failed", e)
                                return@put call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "write_failed", "message" to (e.message ?: "")))
                            }
                        }

                        // GET /api/uploads/{uploadId}/status -> report completed chunks
                        get("/uploads/{uploadId}/status") {
                            val uploadId = call.parameters["uploadId"].orEmpty()
                            val session = resumableUploads[uploadId] ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "session_not_found"))
                            if (!call.requireUploadBinding(session)) return@get
                            val completed = session.completedChunks.toList().sorted()
                            val completedCount = completed.size
                            val percentage = if (session.totalChunks > 0) (completedCount * 100) / session.totalChunks else 0
                            call.respond(mapOf(
                                "uploadId" to session.uploadId,
                                "filename" to session.filename,
                                "totalChunks" to session.totalChunks,
                                "completedChunks" to completed,
                                "completedCount" to completedCount,
                                "percentage" to percentage
                            ))
                        }

                        // DELETE /api/uploads/{uploadId} -> cancel and remove session
                        delete("/uploads/{uploadId}") {
                            if (!call.requirePermission(VaultPermission.UPLOAD)) return@delete
                            val uploadId = call.parameters["uploadId"].orEmpty()
                            val session = resumableUploads[uploadId] ?: return@delete call.respond(HttpStatusCode.NotFound, mapOf("error" to "session_not_found"))
                            if (!call.requireUploadBinding(session)) return@delete
                            resumableUploads.remove(uploadId, session)
                            try {
                                val uri = android.net.Uri.parse(session.partialUri)
                                DocumentFile.fromSingleUri(this@ServerService, uri)?.delete()
                            } catch (e: Exception) {
                                Log.w("ResumableUploads", "Failed to delete partial for $uploadId", e)
                            }
                            call.respond(mapOf("success" to true))
                        }

                        // ===== Sync Management Endpoints (additive) =====
                        get("/sync/folders") {
                            if (!call.hasValidAuth()) return@get call.respond(HttpStatusCode.Unauthorized)
                            val mgr = SyncManager(this@ServerService)
                            call.respond(mapOf("folders" to mgr.listEntries()))
                        }

                        post("/sync/folders") {
                            if (!call.requirePermission(VaultPermission.UPLOAD)) return@post
                            val body = call.receiveText().ifBlank { "{}" }
                            try {
                                val obj = org.json.JSONObject(body)
                                val path = obj.optString("path", "").trim()
                                val intervalHours = obj.optInt("intervalHours", 24).coerceAtLeast(1)
                                val requestedRoot = obj.optString("rootUri", "").takeIf { it.isNotBlank() }
                                if (requestedRoot != null && requestedRoot != rootUri.toString()) return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ROOT_NOT_ALLOWED"))
                                val rootUriStr = rootUri.toString()
                                if (path.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                                val mgr = SyncManager(this@ServerService)
                                val entry = mgr.addEntry(path, intervalHours, rootUriStr)
                                call.respond(entry)
                            } catch (e: Exception) {
                                Log.e("SyncAPI", "add folder error", e)
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
                            }
                        }

                        delete("/sync/folders") {
                            if (!call.requirePermission(VaultPermission.DELETE)) return@delete
                            val path = call.request.queryParameters["path"]?.trim() ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                            val mgr = SyncManager(this@ServerService)
                            mgr.removeEntry(path)
                            call.respond(mapOf("success" to true))
                        }

                        get("/sync/status") {
                            if (!call.hasValidAuth()) return@get call.respond(HttpStatusCode.Unauthorized)
                            val mgr = SyncManager(this@ServerService)
                            call.respond(mapOf("folders" to mgr.listEntries()))
                        }

                        // Trigger immediate sync for a path (used by Sync Now button)
                        post("/sync/trigger") {
                            if (!call.requirePermission(VaultPermission.UPLOAD)) return@post
                            val body = call.receiveText().ifBlank { "{}" }
                            try {
                                val obj = org.json.JSONObject(body)
                                val path = obj.optString("path", "").trim()
                                if (path.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                                val mgr = SyncManager(this@ServerService)
                                scope.launch { try { mgr.triggerSync(path) } catch (e: Exception) { Log.e("SyncAPI", "trigger error", e) } }
                                call.respond(mapOf("accepted" to true))
                            } catch (e: Exception) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
                            }
                        }
                        // ===== Shareable Links (path-scoped) =====

                        // ===== Search API (additive) =====

                        // Toggle node public access (called via relay proxy from web console)
                        post("/node/public") {
                            if (!call.requirePermission(VaultPermission.DELETE)) return@post
                            val body = call.receiveText().ifBlank { "{}" }
                            try {
                                val obj = org.json.JSONObject(body)
                                val isPublic = obj.optBoolean("isPublic", true)
                                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
                                prefs.edit().putBoolean("node_is_public", isPublic).apply()

                                // Immediately notify relay of the change
                                try {
                                    val used = getAvailableBytesForSafRoot(rootUri)?.let { total ->
                                        val totalBytes = getTotalBytesForSafRoot(rootUri) ?: 0L
                                        if (totalBytes > 0) totalBytes - total else 0L
                                    } ?: 0L
                                    val totalBytes = getTotalBytesForSafRoot(rootUri) ?: 0L
                                    relayTunnelClient?.let { client ->
                                        scope.launch { try { client.sendHeartbeatStats(used, totalBytes, isPublic) } catch (e: Exception) { Log.w("NodePublic", "Relay notify failed", e) } }
                                    }
                                } catch (e: Exception) {
                                    Log.w("NodePublic", "Failed to compute storage for relay notify", e)
                                }

                                call.respond(mapOf("success" to true, "isPublic" to isPublic))
                            } catch (e: Exception) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
                            }
                        }

                        get("/search") {
                            if (!call.requirePermission(VaultPermission.BROWSE)) return@get
                            val q = call.request.queryParameters["q"]?.trim()
                            val extParam = call.request.queryParameters["ext"]?.trim()
                            val exts = extParam?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
                            val minSize = call.request.queryParameters["minSize"]?.toLongOrNull()
                            val maxSize = call.request.queryParameters["maxSize"]?.toLongOrNull()
                            val modifiedAfter = call.request.queryParameters["modifiedAfter"]?.toLongOrNull()
                            val modifiedBefore = call.request.queryParameters["modifiedBefore"]?.toLongOrNull()
                            val offset = call.request.queryParameters["offset"]?.toIntOrNull() ?: 0
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50

                            val sq = SearchQuery(
                                nameContains = q,
                                extensions = exts,
                                minSize = minSize,
                                maxSize = maxSize,
                                modifiedAfter = modifiedAfter,
                                modifiedBefore = modifiedBefore,
                                offset = offset,
                                limit = limit
                            )

                            try {
                                val (results, total) = searchIndexManager.search(sq, call.allowedStorage())
                                val hasMore = offset + results.size < total
                                val items = results.map { e ->
                                    mapOf(
                                        "name" to e.name,
                                        "path" to e.path,
                                        "mimeType" to e.mimeType,
                                        "size" to e.size,
                                        "modifiedAt" to e.modifiedAt,
                                        "extension" to e.extension
                                    )
                                }
                                call.respond(mapOf("items" to items, "total" to total, "hasMore" to hasMore))
                            } catch (_: SearchIndexUnavailableException) {
                                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "SEARCH_INDEX_UNAVAILABLE"))
                            } catch (e: Exception) {
                                Log.e("SearchAPI", "Search failed (${e::class.simpleName})")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "search_failed"))
                            }
                        }

                        val shareAuthority = PublicShareAccess(ownerGeneration = { if (selectedRootAvailable()) NodeSecurity.ownerGeneration(authorizationPrefs) else null })
                        nodeShareRoutes(authorizationPrefs, shareAuthority, SafShareStorage(this@ServerService, rootUri)) { request, token ->
                            val configured = getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).getString("relay_base_url", BuildConfig.RELAY_BASE_URL).orEmpty()
                            val origin = trustedShareOrigin(request.request.headers["Origin"], configured)
                            "$origin/#/share/$token?nodeId=${NodeIdentity.getOrCreate(this@ServerService).nodeId}"
                        }

                        nodeAuthRoutes(
                            getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE),
                            attemptAllowed = ::isAuthAttemptAllowed,
                            activity = { action, role, actor -> emitActivity(action, role, actor, authorizationPaths = emptyList()) }
                        )

                        get("/media/token") {
                            val path = call.request.queryParameters["path"]
                            if (path.isNullOrBlank()) {
                                return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                            }
                            
                            val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
                            val now = System.currentTimeMillis()
                            val mediaToken = NodeSecurity.withSession(prefs, call.extractSessionToken(), now = now) { session ->
                                SessionMediaToken(path, minOf(session.expiresAt, now + 3600_000), session.tokenHash)
                            } ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                            if (!call.isPathAllowedForUser(path)) return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                            val token = java.util.UUID.randomUUID().toString()
                            mediaTokens[token] = mediaToken
                            mediaTokens.entries.removeIf { it.value.expiresAt <= now || !NodeSecurity.isSessionHashValid(prefs, it.value.sessionHash, now) }
                            
                            call.respond(mapOf("token" to token, "path" to path))
                        }

                        get("/status") {
                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                            if (selectedRootAvailable() && root != null && root.canRead()) {
                                call.respondText("{\"status\":\"online\"}", ContentType.Application.Json)
                            } else {
                                call.respond(HttpStatusCode.ServiceUnavailable, "{\"status\":\"offline\"}")
                            }
                        }

                        // ── Connected Peers Endpoint ─────────────────────────
                        get("/peers") {
                            val peers = connectedPeersFlow.value.map { peer ->
                                mapOf(
                                    "browserId" to peer.browserId,
                                    "connectedAt" to peer.connectedAt,
                                    "displayName" to peer.displayName,
                                    "role" to peer.role
                                )
                            }
                            call.respond(mapOf("peers" to peers, "count" to peers.size))
                        }

                        // ── Change Peer Role (Admin only) ────────────────────
                        post("/peers/role") {
                            if (!call.hasValidAuth()) return@post call.respond(HttpStatusCode.Unauthorized)
                            if (VaultRole.fromName(call.getCallerRole()) != VaultRole.Owner) {
                                return@post call.respond(HttpStatusCode.Forbidden, mapOf(
                                    "error" to "PERMISSION_DENIED",
                                    "requiredPermission" to "OWNER",
                                    "yourRole" to call.getCallerRole()
                                ))
                            }

                            val jsonStr = call.receiveText()
                            if (jsonStr.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "empty_body"))

                            val obj = org.json.JSONObject(jsonStr)
                            val browserId = obj.optString("browserId", "").trim()
                            val newRole = PeerRole.normalize(obj.optString("role", "").trim())

                            if (browserId.isBlank() || newRole.isBlank()) {
                                return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_fields", "message" to "Provide browserId and role"))
                            }
                            if (!PeerRole.isValid(newRole)) {
                                return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_role", "validRoles" to PeerRole.ALL.toList()))
                            }

                            // Find the peer in the connected peers flow and update
                            val currentPeers = connectedPeersFlow.value
                            val peerIndex = currentPeers.indexOfFirst { it.browserId == browserId }
                            if (peerIndex == -1) {
                                return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "peer_not_found"))
                            }

                            val updatedPeer = currentPeers[peerIndex].copy(role = newRole)
                            val updatedList = currentPeers.toMutableList()
                            updatedList[peerIndex] = updatedPeer
                            connectedPeersFlow.value = updatedList

                            emitActivity("role_change", updatedPeer.displayName, call.getActorName(), "Role changed to $newRole", emptyList())

                            call.respond(mapOf("success" to true, "browserId" to browserId, "role" to newRole, "displayName" to updatedPeer.displayName))
                        }

                        // ── Activity Feed Endpoint ───────────────────────────
                        get("/activity") {
                            val events = activityHistory.getAll().filter { ScopedEventPolicy.permits(call.storagePrincipal().session, it.authorizationPaths, setOf("OWNER", "MANAGER")) }.map { event ->
                                mapOf(
                                    "action" to event.action,
                                    "fileName" to event.fileName,
                                    "actor" to event.actor,
                                    "timestamp" to event.timestamp,
                                    "details" to event.details
                                )
                            }
                            call.respond(mapOf("events" to events, "count" to events.size))
                        }

                        // ── Guest Access Route ───────────────────────────────
                        route("/guest") {
                            get("/files") {
                                val guestPrefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                                if (!guestPrefs.getBoolean("guest_access_enabled", false)) {
                                    return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "guest_access_disabled"))
                                }

                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
                                val publicDir = root.findFile("Public")
                                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "public_folder_not_found", "message" to "Create a 'Public' folder to enable guest access"))

                                if (!selectedRootAvailable()) return@get call.respond(HttpStatusCode.ServiceUnavailable)
                                if (call.request.queryParameters.getAll("path").orEmpty().size > 1) return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "AMBIGUOUS_PATH"))
                                val subPath = runCatching { CanonicalStoragePath.parse(call.request.queryParameters["path"].orEmpty()).relative }.getOrNull()
                                    ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_PATH"))
                                if (!StorageAccessPolicy.canAccess("VIEWER", "", subPath)) return@get call.respond(HttpStatusCode.Forbidden)
                                val targetDir = if (subPath.isNotEmpty()) {
                                    resolveSafePath(publicDir, subPath)
                                        ?: return@get call.respond(HttpStatusCode.NotFound)
                                } else {
                                    publicDir
                                }

                                val guestBase = CanonicalStoragePath.parse(subPath.orEmpty())
                                val items = targetDir.listFiles().mapNotNull { f ->
                                    val name = f.name ?: return@mapNotNull null
                                    if (!StorageAccessPolicy.canAccess("VIEWER", "", guestBase.child(name).relative)) return@mapNotNull null
                                    mapOf(
                                        "name" to name,
                                        "type" to if (f.isDirectory) "folder" else "file",
                                        "size" to f.length(),
                                        "lastModified" to f.lastModified()
                                    )
                                }
                                if (!selectedRootAvailable()) return@get call.respond(HttpStatusCode.ServiceUnavailable)
                                call.respond(mapOf("path" to (subPath ?: "/"), "items" to items))
                            }
                        }

                        get("/storage") {
                            try {
                                val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                var availableBytes = 0L
                                var capacityBytes = 0L

                                val docId = android.provider.DocumentsContract.getTreeDocumentId(rootUri)
                                val uuidStr = docId?.substringBefore(":") ?: "primary"

                                try {
                                    val statsManager = getSystemService(Context.STORAGE_STATS_SERVICE) as android.app.usage.StorageStatsManager
                                    val uuid = if (uuidStr.equals("primary", ignoreCase = true)) {
                                        android.os.storage.StorageManager.UUID_DEFAULT
                                    } else {
                                        java.util.UUID.fromString(uuidStr)
                                    }

                                    capacityBytes = statsManager.getTotalBytes(uuid)
                                    availableBytes = statsManager.getFreeBytes(uuid)
                                    android.util.Log.d("STORAGE_DEBUG", "StorageStatsManager success for UUID: $uuidStr ($capacityBytes total)")
                                } catch (e: Exception) {
                                    android.util.Log.e("STORAGE_DEBUG", "StorageStatsManager failed: ${e.message}, falling back to StorageVolume API")
                                    try {
                                        val storageManager = getSystemService(Context.STORAGE_SERVICE) as android.os.storage.StorageManager

                                        var targetDir: java.io.File? = null
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                            for (volume in storageManager.storageVolumes) {
                                                val volUuid = volume.uuid
                                                if (volUuid != null && volUuid.equals(uuidStr, ignoreCase = true)) {
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                        targetDir = volume.directory
                                                        break
                                                    }
                                                } else if (volUuid == null && uuidStr.equals("primary", ignoreCase = true)) {
                                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                        targetDir = volume.directory
                                                        break
                                                    }
                                                }
                                            }
                                        }

                                        if (targetDir != null) {
                                            val stat = android.os.StatFs(targetDir.absolutePath)
                                            availableBytes = stat.availableBlocksLong * stat.blockSizeLong
                                            capacityBytes = stat.blockCountLong * stat.blockSizeLong
                                            android.util.Log.d("STORAGE_DEBUG", "StorageVolume StatFs fallback success for path: ${targetDir.absolutePath}")
                                        } else {
                                             android.util.Log.e("STORAGE_DEBUG", "No matching StorageVolume found for UUID: $uuidStr")
                                        }
                                    } catch (fallbackEx: Exception) {
                                        android.util.Log.e("STORAGE_DEBUG", "Total failure resolving capacity: ${fallbackEx.message}")
                                    }
                                }

                                val usedBytes = if (capacityBytes > 0) capacityBytes - availableBytes else 0L
                                val healthPercent = if (capacityBytes > 0) {
                                    ((usedBytes.toDouble() / capacityBytes.toDouble()) * 100).toInt()
                                } else {
                                    0
                                }
                                call.respond(
                                    HttpStatusCode.OK,
                                    mapOf(
                                        "total" to capacityBytes,
                                        "free" to availableBytes,
                                        "used" to usedBytes,
                                        "totalBytes" to capacityBytes,
                                        "freeBytes" to availableBytes,
                                        "usedBytes" to usedBytes,
                                        "healthPercent" to healthPercent,
                                        "totalFormatted" to formatBytes(capacityBytes),
                                        "freeFormatted" to formatBytes(availableBytes),
                                        "usedFormatted" to formatBytes(usedBytes),
                                        "mountPoint" to (rootDoc?.name ?: "Unknown"),
                                        "isReady" to (rootDoc != null && rootDoc.exists())
                                    )
                                )
                            } catch (e: Exception) {
                                android.util.Log.e("STORAGE_DEBUG", "Absolute api/storage endpoint failure", e)
                                call.respond(
                                    HttpStatusCode.OK,
                                    mapOf(
                                        "total" to 0L,
                                        "free" to 0L,
                                        "used" to 0L,
                                        "totalBytes" to 0L,
                                        "freeBytes" to 0L,
                                        "usedBytes" to 0L,
                                        "healthPercent" to 0,
                                        "totalFormatted" to "0 B",
                                        "freeFormatted" to "0 B",
                                        "usedFormatted" to "0 B",
                                        "mountPoint" to "Unknown",
                                        "isReady" to false
                                    )
                                )
                            }
                        }



                        get("/files") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            val offset = call.request.queryParameters["offset"]?.toIntOrNull() ?: 0
                            val rawPath = call.request.queryParameters["path"]
                            val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"
                            val q = call.request.queryParameters["q"]?.takeIf { it.isNotBlank() }
                            


                            if (!call.isPathAllowedForUser(path)) {
                                call.respond(HttpStatusCode.Forbidden, "Path not allowed")
                                return@get
                            }

                            val targetDocId = resolveSafeDocIdFast(rootUri, path)
                            if (targetDocId == null) {
                                call.respond(HttpStatusCode.NotFound, "Invalid path")
                                return@get
                            }

                            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, targetDocId)

                            val allItems = mutableListOf<Map<String, Any>>()
                            var currentIndex = 0

                            try {
                                contentResolver.query(
                                    childrenUri,
                                    arrayOf(
                                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                                        android.provider.DocumentsContract.Document.COLUMN_SIZE,
                                        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED
                                    ),
                                    null, null, null
                                )?.use { cursor ->
                                    val idIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                    val nameIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                    val mimeIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
                                    val sizeIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_SIZE)
                                    val modIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                                    while (cursor.moveToNext()) {
                                        val name = if (nameIdx != -1) cursor.getString(nameIdx) else continue
                                        if (name?.startsWith(".Trash") == true) continue
                                        if (q != null && !name.contains(q, ignoreCase = true)) continue

                                        val id = if (idIdx != -1) cursor.getString(idIdx) else ""
                                        val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, id)
                                        val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else ""
                                        val isDirectory = mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                                        val size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else 0L
                                        val mod = if (modIdx != -1) cursor.getLong(modIdx) else 0L

                                        val basePath = path.trimEnd('/')
                                        val itemPath = "$basePath/$name"
                                        if (!call.isPathAllowedForUser(itemPath)) continue
                                        allItems.add(
                                            mapOf(
                                                "id" to uri.toString(),
                                                "name" to name,
                                                "path" to itemPath,
                                                "isDirectory" to isDirectory,
                                                "mimeType" to mime,
                                                "size" to size,
                                                "lastModified" to mod
                                            )
                                        )
                                    }
                                }
                                
                                val paginatedItems = allItems.drop(offset).take(limit)
                                val hasMore = offset + limit < allItems.size
                                
                                val responseMap = mutableMapOf<String, Any>(
                                    "items" to paginatedItems,
                                    "total" to allItems.size,
                                    "offset" to offset,
                                    "hasMore" to hasMore
                                )

                                val availableBytes = getAvailableBytesForSafRoot(rootUri)
                                val totalBytes = getTotalBytesForSafRoot(rootUri)
                                if (availableBytes != null && totalBytes != null && totalBytes > 0) {
                                    val ratio = availableBytes.toDouble() / totalBytes.toDouble()
                                    if (ratio < 0.1) {
                                        responseMap["warning"] = "storage_low"
                                        responseMap["percentage"] = (ratio * 100).toInt()
                                        responseMap["remainingBytes"] = availableBytes
                                    }
                                }

                                call.respond(responseMap)
                            } catch (e: Exception) {
                                android.util.Log.e("ServerService", "Error reading files", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "read_failed", "details" to e.message))
                            }
                        }

                        get("/file-content") {
                            var requestedPath = call.request.queryParameters["path"] ?: call.request.queryParameters["relativePath"]
                            
                            try {
                                if (requestedPath == null) {
                                        call.respond(
                                            HttpStatusCode.BadRequest,
                                            mapOf("error" to "missing_path_parameter")
                                        )
                                        return@get
                                    }

                                if (!call.isPathAllowedForUser(requestedPath)) {
                                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                                    return@get
                                }

                                val contentPath = CanonicalStoragePath.parse(requestedPath).relative

                                val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: run {
                                        call.respond(
                                            HttpStatusCode.ServiceUnavailable,
                                            mapOf("error" to "storage_unavailable")
                                        )
                                        return@get
                                    }

                                val targetFile = resolveFilePath(rootDoc, requestedPath)
                                    ?: run {
                                        android.util.Log.e("FileContent", "File not found: $requestedPath")
                                        call.respond(
                                            HttpStatusCode.NotFound,
                                            mapOf("error" to "file_not_found", "path" to requestedPath)
                                        )
                                        return@get
                                    }

                                if (!targetFile.isFile) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "path_is_directory"))
                                    return@get
                                }

                                val extension = targetFile.name?.substringAfterLast('.', "") ?: ""
                                val mimeType = targetFile.type
                                    ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                                    ?: "application/octet-stream"

                                val fileSize = targetFile.length()
                                val rangeHeader = call.request.headers[HttpHeaders.Range]
                                val isDownload = call.request.queryParameters["download"] == "true"
                                val disposition = if (isDownload) "attachment" else "inline"

                                if (rangeHeader != null) {
                                    serveRangeRequest(call, targetFile, mimeType, fileSize, rangeHeader, disposition, contentPath, call.allowedStorage())
                                } else {
                                    call.response.header(HttpHeaders.ContentType, mimeType)
                                    call.response.header(HttpHeaders.ContentLength, fileSize.toString())
                                    call.response.header(HttpHeaders.AcceptRanges, "bytes")
                                    call.response.header(
                                        HttpHeaders.ContentDisposition,
                                        "$disposition; filename=\"${targetFile.name ?: "file"}\""
                                    )

                                    call.respondBytesWriter(
                                        contentType = ContentType.parse(mimeType),
                                        status = HttpStatusCode.OK,
                                        contentLength = fileSize
                                    ) {
                                        contentResolver.openInputStream(targetFile.uri)?.use { input ->
                                            val buffer = ByteArray(getBufferSize(this@ServerService))
                                            var bytesRead: Int
                                            while (true) {
                                                call.requireCurrentStorage(contentPath)
                                                bytesRead = input.read(buffer)
                                                call.requireCurrentStorage(contentPath)
                                                if (bytesRead == -1) break
                                                writeFully(buffer, 0, bytesRead)
                                            }
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("FileContent", "Error serving file", e)
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "${e::class.simpleName}: ${e.message}")
                                )
                            }
                        }

                        get("/trash") {
                            val trashDocId = resolveSafeDocIdFast(rootUri, ".Trash")
                            if (trashDocId == null) {
                                call.respondText("[]", ContentType.Application.Json)
                                return@get
                            }

                            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, trashDocId)
                            val fileList = mutableListOf<Map<String, Any>>()

                            try {
                                contentResolver.query(
                                    childrenUri,
                                    arrayOf(
                                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                                        android.provider.DocumentsContract.Document.COLUMN_SIZE,
                                        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED
                                    ),
                                    null, null, null
                                )?.use { cursor ->
                                    val idIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                    val nameIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                    val mimeIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
                                    val sizeIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_SIZE)
                                    val modIdx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                                    while (cursor.moveToNext()) {
                                        val name = if (nameIdx != -1) cursor.getString(nameIdx) else continue
                                        val id = if (idIdx != -1) cursor.getString(idIdx) else ""
                                        val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, id)
                                        val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else ""
                                        val isDirectory = mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                                        val size = if (sizeIdx != -1) cursor.getLong(sizeIdx) else 0L
                                        val mod = if (modIdx != -1) cursor.getLong(modIdx) else 0L

                                        fileList.add(
                                            mapOf(
                                                "id" to uri.toString(),
                                                "name" to name,
                                                "path" to name, // Assuming path is just name in trash or handled elsewhere
                                                "isDirectory" to isDirectory,
                                                "mimeType" to mime,
                                                "size" to size,
                                                "lastModified" to mod
                                            )
                                        )
                                    }
                                }
                                call.respond(fileList)
                            } catch (e: Exception) {
                                android.util.Log.e("ServerService", "Error reading trash", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "read_failed", "details" to e.message))
                            }
                        }

                        post("/folder") {
                            val actor = call.getActorName()
                            val params = call.receiveParameters()
                            val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
                            val name = params["name"] ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing name")

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)

                            call.requireCurrentStorage(CanonicalStoragePath.parse(path).child(name).relative)
                            val newDir = targetDir.createDirectory(name)
                            if (newDir != null) {
                                emitActivity("create_folder", name, actor, authorizationPaths = listOf(CanonicalStoragePath.parse(path).child(name).relative))
                                call.respond(HttpStatusCode.OK, "Created")
                                AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FOLDER_CREATE, path = name, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                            } else call.respond(HttpStatusCode.InternalServerError, "Failed")
                        }

                        post("/mkdir") {
                            val actor = call.getActorName()
                            val params = call.receiveParameters()
                            val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
                            val name = params["name"] ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing name")

                            if (!call.isPathAllowedForUser(CanonicalStoragePath.parse(path).child(name).relative)) {
                                call.respond(HttpStatusCode.Forbidden, "Path not allowed")
                                return@post
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
                            call.requireCurrentStorage(CanonicalStoragePath.parse(path).child(name).relative)
                            val newDir = targetDir.createDirectory(name)
                            if (newDir != null) {
                                emitActivity("create_folder", name, actor, authorizationPaths = listOf(CanonicalStoragePath.parse(path).child(name).relative))
                                call.respond(HttpStatusCode.OK, "Created")
                                AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FOLDER_CREATE, path = name, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                            } else call.respond(HttpStatusCode.InternalServerError, "Failed")
                        }

                        post("/rename") {
                            val actor = call.getActorName()
                            val params = call.receiveParameters()
                            val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
                            val oldName = params["oldName"] ?: params["id"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val newName = params["newName"] ?: return@post call.respond(HttpStatusCode.BadRequest)

                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole == VaultRole.Viewer) return@post call.respond(HttpStatusCode.Forbidden)
                            // The central gate enforces RENAME and both canonical child scopes.
                            if (!call.isPathAllowedForUser(CanonicalStoragePath.parse(path).child(oldName).relative) || !call.isPathAllowedForUser(CanonicalStoragePath.parse(path).child(newName).relative)) {
                                return@post call.respond(HttpStatusCode.Forbidden)
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetFile = targetDir.findFile(oldName) ?: return@post call.respond(HttpStatusCode.NotFound)
                            if (!call.requireCompleteTree(targetFile, CanonicalStoragePath.parse(path).child(oldName).relative)) return@post
                            // Rename must not move a permitted subtree under another principal's scope.
                            val destination = CanonicalStoragePath.parse(path).child(newName)
                            val source = CanonicalStoragePath.parse(path).child(oldName)
                            val descendants = AuthorizedStorageTree.visible(targetFile, source, { it.listFiles().toList() }, { it.name }, { it.isDirectory }, call.allowedStorage())
                            if (descendants.any { (_, childPath) -> !call.allowedStorage()(CanonicalStoragePath.parse((destination.segments + childPath.segments.drop(source.segments.size)).joinToString("/")).relative) }) {
                                return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                            }

                            fileOpMutex.withLock {
                                call.requireCurrentStorage(source.relative)
                                call.requireCurrentStorage(destination.relative)
                                if (targetFile.renameTo(newName)) {
                                    emitActivity("rename", oldName, actor, "Renamed to $newName", listOf(CanonicalStoragePath.parse(path).child(oldName).relative, CanonicalStoragePath.parse(path).child(newName).relative))
                                    call.respond(HttpStatusCode.OK)
                                    AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FILE_RENAME, path = newName, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                                } else call.respond(HttpStatusCode.InternalServerError)
                            }
                        }

                        suspend fun deletePath(deleteCall: io.ktor.server.application.ApplicationCall, fullPath: String) {
                            if (fullPath.isBlank()) {
                                deleteCall.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                                return
                            }
                            if (fullPath.contains("..")) {
                                deleteCall.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
                                return
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                ?: run {
                                    deleteCall.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                                    return
                                }

                            val target = resolveFilePath(root, fullPath)
                                ?: run {
                                    deleteCall.respond(HttpStatusCode.NotFound, mapOf("error" to "not_found", "path" to fullPath))
                                    return
                                }

                            if (!deleteCall.requireCompleteTree(target, fullPath)) return
                            val isDirectory = target.isDirectory
                            val name = target.name ?: fullPath
                            val success = fileOpMutex.withLock {
                                deleteCall.requireCurrentStorage(fullPath)
                                target.delete()
                            }

                            if (success) {
                                deleteCall.respond(
                                    HttpStatusCode.OK,
                                    mapOf(
                                        "success" to true,
                                        "deleted" to name,
                                        "wasDirectory" to isDirectory
                                    )
                                )
                            } else {
                                deleteCall.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf(
                                        "error" to "delete_failed",
                                        "message" to "SAF delete returned false for: $fullPath"
                                    )
                                )
                            }
                        }

                        post("/delete") {
                            val actor = call.getActorName()
                            try {
                                val queryPath = call.request.queryParameters["path"]
                                val params = if (queryPath.isNullOrBlank()) call.receiveParameters() else null
                                val parentPath = params?.get("path")
                                val name = params?.get("name")
                                val fullPath = when {
                                    !queryPath.isNullOrBlank() && !call.request.queryParameters["name"].isNullOrBlank() ->
                                        listOf(queryPath, call.request.queryParameters["name"]).joinToString("/").replace(Regex("/+"), "/")
                                    !queryPath.isNullOrBlank() -> queryPath
                                    !parentPath.isNullOrBlank() && !name.isNullOrBlank() -> "$parentPath/$name"
                                    !name.isNullOrBlank() -> name
                                    else -> ""
                                }
                                if (fullPath.isBlank()) {
                                    call.respond(HttpStatusCode.BadRequest, "Missing path")
                                    return@post
                                }
                                val callerRole = VaultRole.fromName(call.getCallerRole())
                                if (callerRole == VaultRole.Viewer) {
                                    call.respond(HttpStatusCode.Forbidden)
                                    return@post
                                }
                                if (callerRole == VaultRole.Editor) {
                                    val normalized = fullPath.lowercase()
                                    if (!(normalized.startsWith("/workspace/${call.getCallerProfileId()}") || normalized.startsWith("/private/${call.getCallerProfileId()}"))) {
                                        call.respond(HttpStatusCode.Forbidden)
                                        return@post
                                    }
                                }
                                if (!call.isPathAllowedForUser(fullPath)) {
                                    call.respond(HttpStatusCode.Forbidden, "Path not allowed")
                                    return@post
                                }
                                deletePath(call, fullPath)
                                emitActivity("delete", fullPath.substringAfterLast("/"), actor, authorizationPaths = listOf(fullPath))
                                AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FILE_DELETE, path = fullPath, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                            } catch (e: Exception) {
                                android.util.Log.e("Delete", "Delete error", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "${e::class.simpleName}: ${e.message}"))
                            }
                        }

                        delete("/delete") {
                            val actor = call.getActorName()
                            try {
                                val rawPath = call.request.queryParameters["path"]
                                val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"
                                if (path == "/") {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                                    return@delete
                                }
                                val callerRole = VaultRole.fromName(call.getCallerRole())
                                if (callerRole == VaultRole.Viewer) {
                                    call.respond(HttpStatusCode.Forbidden)
                                    return@delete
                                }
                                if (callerRole == VaultRole.Editor) {
                                    val normalized = path.lowercase()
                                    if (!(normalized.startsWith("/workspace/${call.getCallerProfileId()}") || normalized.startsWith("/private/${call.getCallerProfileId()}"))) {
                                        call.respond(HttpStatusCode.Forbidden)
                                        return@delete
                                    }
                                }
                                if (!call.isPathAllowedForUser(path)) {
                                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Path not allowed"))
                                    return@delete
                                }
                                deletePath(call, path)
                                emitActivity("delete", path.substringAfterLast("/"), actor, authorizationPaths = listOf(path))
                            } catch (e: Exception) {
                                android.util.Log.e("Delete", "Delete error", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "${e::class.simpleName}: ${e.message}"))
                            }
                        }

                        // ── Recursive Folder Delete ─────────────────────────────────
                        post("/folder_delete") {
                            val folderDeleteActor = call.getActorName()
                            try {
                                val params = call.receiveParameters()
                                val path = params["path"] ?: ""
                                val name = params["name"] ?: return@post call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to "Missing folder name")
                                )

                                // Path traversal sanitization
                                if (name.contains("..") || name.contains("/") || name.contains("\\")) {
                                    return@post call.respond(
                                        HttpStatusCode.BadRequest,
                                        mapOf("error" to "Invalid folder name")
                                    )
                                }

                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Root not found"))
                                val targetDir = resolveSafePath(root, path)
                                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Parent directory not found"))
                                val targetFolder = targetDir.findFile(name)
                                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Folder not found"))

                                if (!targetFolder.isDirectory) {
                                    return@post call.respond(
                                        HttpStatusCode.BadRequest,
                                        mapOf("error" to "Target is not a directory. Use /api/delete for files.")
                                    )
                                }

                                if (!call.requireCompleteTree(targetFolder, CanonicalStoragePath.parse(path).child(name).relative)) return@post
                                // Recursive delete using DocumentFile API
                                fun deleteRecursively(doc: DocumentFile, currentPath: CanonicalStoragePath): Int {
                                    call.requireCurrentStorage(currentPath.relative)
                                    var count = 0
                                    if (doc.isDirectory) {
                                        doc.listFiles().forEach { child ->
                                            count += deleteRecursively(child, currentPath.child(child.name ?: throw StorageDeniedException()))
                                        }
                                    }
                                    call.requireCurrentStorage(currentPath.relative)
                                    if (doc.delete()) count++
                                    return count
                                }

                                val deletedCount = deleteRecursively(targetFolder, CanonicalStoragePath.parse(path).child(name))
                                emitActivity("delete", name, folderDeleteActor, "Folder with $deletedCount items", listOf(CanonicalStoragePath.parse(path).child(name).relative))
                                call.respond(
                                    HttpStatusCode.OK,
                                    mapOf("deleted" to deletedCount, "folder" to name)
                                )
                            } catch (e: Exception) {
                                android.util.Log.e("ServerService", "Folder delete failed", e)
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to (e.message ?: "Folder delete failed"))
                                )
                            }
                        }

                        post("/bulk_action") {
                            val bulkActor = call.getActorName()
                            try {
                                val jsonStr: String = call.receiveText()
                                val json = org.json.JSONObject(jsonStr)
                                val action = json.optString("action")
                                val items = json.optJSONArray("items") ?: org.json.JSONArray()
                                val destPath = json.optString("destinationPath", "")

                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                                val destDir = if (action == "move") resolveSafePath(root, destPath) else null
                                if (action == "move" && destDir == null) return@post call.respond(HttpStatusCode.NotFound)
                                // Validate every existing source/destination subtree before the first mutation.
                                for (i in 0 until items.length()) {
                                    val item = items.getJSONObject(i)
                                    val sourcePath = CanonicalStoragePath.parse(item.optString("path", "")).child(item.optString("name", ""))
                                    val sourceDoc = resolveFilePath(root, sourcePath.relative) ?: return@post call.respond(HttpStatusCode.NotFound)
                                    if (!call.requireCompleteTree(sourceDoc, sourcePath.relative)) return@post
                                    if (action == "move") {
                                        val destination = CanonicalStoragePath.parse(destPath).child(item.optString("name", ""))
                                        val descendants = AuthorizedStorageTree.visible(sourceDoc, sourcePath, { it.listFiles().toList() }, { it.name }, { it.isDirectory }, call.allowedStorage())
                                        if (descendants.any { (_, childPath) -> !call.allowedStorage()((destination.segments + childPath.segments.drop(sourcePath.segments.size)).joinToString("/")) }) return@post call.respond(HttpStatusCode.Forbidden)
                                    }
                                }

                                call.requireCurrentStorage("")
                                val finalTrashDir = if (action == "delete") root.findFile(".Trash") ?: root.createDirectory(".Trash") else null
                                for (i in 0 until items.length()) {
                                    val item = items.getJSONObject(i)
                                    val path = item.optString("path", "")
                                    val name = item.optString("name", "")
                                    val targetDir = resolveSafePath(root, path) ?: continue
                                    val targetFile = targetDir.findFile(name) ?: continue

                                    if (!call.requireCompleteTree(targetFile, CanonicalStoragePath.parse(path).child(name).relative)) return@post
                                    if (action == "move") call.requireCurrentStorage(CanonicalStoragePath.parse(destPath).child(name).relative)

                                    if (action == "delete" && finalTrashDir != null) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                            try {
                                                android.provider.DocumentsContract.moveDocument(contentResolver, targetFile.uri, targetDir.uri, finalTrashDir.uri)
                                            } catch (e: Exception) {
                                                targetFile.renameTo(".trash_$name")
                                            }
                                        } else {
                                            targetFile.renameTo(".trash_$name")
                                        }
                                    } else if (action == "move" && destDir != null) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                            try {
                                                android.provider.DocumentsContract.moveDocument(contentResolver, targetFile.uri, targetDir.uri, destDir.uri)
                                            } catch (e: Exception) {}
                                        }
                                    }
                                }
                                emitActivity("bulk_$action", "${items.length()} items", bulkActor)
                                call.respond(HttpStatusCode.OK)
                            } catch (e: Exception) {
                                e.printStackTrace()
                                call.respond(HttpStatusCode.InternalServerError)
                            }
                        }

                        get("/download") {
                            val path = call.request.queryParameters["path"]
                            val fileName = call.request.queryParameters["file"] ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing file")
                            val targetPath = runCatching { CanonicalStoragePath.parse(path.orEmpty()).child(fileName).relative }.getOrNull()
                                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_PATH"))
                            if (!call.isPathAllowedForUser(targetPath)) return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                            val targetDir = resolveSafePath(root, path)
                            val targetFile = targetDir?.findFile(fileName)

                            if (targetFile != null && targetFile.canRead() && !targetFile.isDirectory) {
                                val mimeType = contentResolver.getType(targetFile.uri) ?: "application/octet-stream"
                                val fileLength = targetFile.length()

                                val rangeHeader = call.request.headers[io.ktor.http.HttpHeaders.Range]
                                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                                    val rangeTrimmed = rangeHeader.removePrefix("bytes=")
                                    val parts = rangeTrimmed.split("-")
                                    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                                    val endStr = parts.getOrNull(1)
                                    val end = if (!endStr.isNullOrEmpty()) endStr.toLong() else (fileLength - 1)
                                    val contentLength = end - start + 1

                                    call.response.header(io.ktor.http.HttpHeaders.ContentRange, "bytes $start-$end/$fileLength")
                                    call.response.header(io.ktor.http.HttpHeaders.AcceptRanges, "bytes")
                                    call.response.header(io.ktor.http.HttpHeaders.ContentLength, contentLength.toString())

                                    call.respondOutputStream(
                                        contentType = ContentType.parse(mimeType),
                                        status = HttpStatusCode.PartialContent
                                    ) {
                                        contentResolver.openInputStream(targetFile.uri)?.use { input ->
                                            call.requireCurrentStorage(targetPath)
                                            if (start > 0) input.skip(start)
                                            AuthorizedStorageIo.copy(input, this, targetPath, call.allowedStorage(), contentLength)
                                        }
                                    }
                                } else {
                                    call.response.header(io.ktor.http.HttpHeaders.AcceptRanges, "bytes")
                                    call.response.header(io.ktor.http.HttpHeaders.ContentLength, fileLength.toString())
                                    call.respondOutputStream(
                                        contentType = ContentType.parse(mimeType),
                                        status = HttpStatusCode.OK
                                    ) {
                                        contentResolver.openInputStream(targetFile.uri)?.use { input ->
                                            AuthorizedStorageIo.copy(input, this, targetPath, call.allowedStorage())
                                        }
                                    }
                                    // Fix 2: Emit activity for download
                                    emitActivity("download", fileName, call.getActorName(), authorizationPaths = listOf(targetPath))
                                }
                            } else {
                                call.respond(HttpStatusCode.NotFound, "File not found or unreadable")
                            }
                        }

                        get("/download-folder") {
                            try {
                                val rawPath = call.request.queryParameters["path"]
                                val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"

                                if (path.contains("..")) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
                                    return@get
                                }

                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: run {
                                        call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                                        return@get
                                    }

                                val folderDoc = resolveFilePath(root, path)
                                    ?: run {
                                        call.respond(HttpStatusCode.NotFound, mapOf("error" to "folder_not_found", "path" to path))
                                        return@get
                                    }

                                if (!folderDoc.isDirectory) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "path_is_not_directory"))
                                    return@get
                                }

                                val folderName = (folderDoc.name ?: "download").replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"${folderName}.zip\"")
                                call.response.header(HttpHeaders.ContentType, "application/zip")

                                call.respondOutputStream(
                                    contentType = ContentType.parse("application/zip"),
                                    status = HttpStatusCode.OK
                                ) {
                                    ZipOutputStream(this).use { zip ->
                                        call.writeScopedZip(zip, folderDoc, path)
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("DownloadFolder", "Error creating ZIP", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "${e::class.simpleName}: ${e.message}"))
                            }
                        }

                        get("/download_folder") {
                            val rawPath = call.request.queryParameters["path"]
                            val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"
                            val folderName = call.request.queryParameters["folder"] ?: return@get call.respond(HttpStatusCode.BadRequest)

                            // Path traversal sanitization
                            if (folderName.contains("..") || folderName.contains("/") || folderName.contains("\\")) {
                                return@get call.respond(HttpStatusCode.BadRequest, "Invalid folder name")
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                            val targetDir = resolveSafePath(root, path)
                            val targetFolder = targetDir?.findFile(folderName)

                            if (targetFolder != null && targetFolder.isDirectory) {
                                // Set Content-Disposition for proper filename in browser downloads
                                val safeFileName = folderName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                call.response.header("Content-Disposition", "attachment; filename=\"${safeFileName}.zip\"")

                                call.respondOutputStream(contentType = ContentType.parse("application/zip"), status = HttpStatusCode.OK) {
                                    val zipOut = ZipOutputStream(this)
                                    call.writeScopedZip(zipOut, targetFolder, CanonicalStoragePath.parse(path).child(folderName).relative)
                                    zipOut.finish()
                                }
                            } else {
                                call.respond(HttpStatusCode.NotFound, mapOf("error" to "Folder not found"))
                            }
                        }

                        get("/download_bulk") {
                            val itemsJsonStr = call.request.queryParameters["items"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                            val items = org.json.JSONArray(itemsJsonStr)

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@get call.respond(HttpStatusCode.NotFound)

                            call.respondOutputStream(contentType = ContentType.parse("application/zip"), status = HttpStatusCode.OK) {
                                val zipOut = ZipOutputStream(this)

                                for (i in 0 until items.length()) {
                                    val item = items.getJSONObject(i)
                                    val path = item.optString("path", "")
                                    val name = item.optString("name", "")
                                    val targetDir = resolveSafePath(root, path) ?: continue
                                    val targetFile = targetDir.findFile(name) ?: continue

                                    val fullPath = CanonicalStoragePath.parse(path).child(name).relative
                                    call.requireCurrentStorage(fullPath)

                                    if (targetFile.isDirectory) {
                                        zipOut.putNextEntry(ZipEntry("${targetFile.name}/"))
                                        zipOut.closeEntry()
                                        call.writeScopedZip(zipOut, targetFile, CanonicalStoragePath.parse(path).child(name).relative, targetFile.name ?: "folder")
                                    } else {
                                        zipOut.putNextEntry(ZipEntry(targetFile.name))
                                        contentResolver.openInputStream(targetFile.uri)?.use { AuthorizedStorageIo.copy(it, zipOut, fullPath, call.allowedStorage()) }
                                        zipOut.closeEntry()
                                    }
                                }
                                zipOut.finish()
                            }
                        }

                        post("/folder_manifest") {
                            // ═══════════════════════════════════════════════════════════
                            // NUCLEAR OUTER CATCH — Nothing escapes this route. Ever.
                            // If even the error-response logic throws (e.g. response
                            // already committed), we log and eat it.
                            // ═══════════════════════════════════════════════════════════
                            try {

                                // ── Parse request inputs safely ──────────────────────
                                val basePath: String
                                val jsonStr: String
                                try {
                                    basePath = call.request.queryParameters["path"] ?: ""
                                    jsonStr = call.receiveText()
                                } catch (e: Exception) {
                                    android.util.Log.e("FolderManifest", "Failed to read request body", e)
                                    call.respondJson(false, "Failed to read request body: ${e.message}", "BAD_REQUEST")
                                    return@post
                                }

                                // ── Validate JSON format ─────────────────────────────
                                if (jsonStr.isBlank() || (!jsonStr.trimStart().startsWith("[") && !jsonStr.trimStart().startsWith("{"))) {
                                    call.respondJson(false, "Empty or malformed manifest body", "BAD_MANIFEST")
                                    return@post
                                }

                                val jsonArray: org.json.JSONArray
                                try {
                                    jsonArray = org.json.JSONArray(jsonStr)
                                } catch (e: Exception) {
                                    android.util.Log.e("FolderManifest", "JSON parse failed", e)
                                    call.respondJson(false, "Malformed JSON: ${e.message}", "JSON_PARSE_ERROR")
                                    return@post
                                }

                                // Authorize actual sanitized destinations before the first SAF write.
                                val manifestAllowed = call.allowedStorage()
                                for (i in 0 until jsonArray.length()) {
                                    val raw = jsonArray.getJSONObject(i).optString("relativePath", "")
                                    if (raw.isBlank()) continue
                                    val actual = sanitizeManifestPath(raw).split('/').joinToString("/") { sanitizeFilename(it) }
                                    val full = CanonicalStoragePath.parse((listOf(basePath, actual).filter { it.isNotEmpty() }).joinToString("/"))
                                    if (!manifestAllowed(full.relative)) return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                                }

                                if (jsonArray.length() == 0) {
                                    call.respondJson(true, data = mapOf(
                                        "directoriesCreated" to 0,
                                        "directoriesFailed" to 0,
                                        "results" to emptyList<Any>()
                                    ))
                                    return@post
                                }

                                // ── Resolve base directory safely ────────────────────
                                val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                    val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    if (root == null) {
                                        return@withContext ManifestResult.Error("Storage unavailable", "STORAGE_OFFLINE")
                                    }

                                    val baseDir = try {
                                        if (basePath.isBlank() || basePath == "/") root
                                        else resolveSafePath(root, basePath)
                                    } catch (e: Exception) {
                                        android.util.Log.e("FolderManifest", "Base path resolution failed: '$basePath'", e)
                                        null
                                    }

                                    if (baseDir == null) {
                                        return@withContext ManifestResult.Error("Upload target directory not found", "TARGET_NOT_FOUND")
                                    }
                                    if (!baseDir.isDirectory) {
                                        return@withContext ManifestResult.Error("Upload target is not a directory", "NOT_A_DIRECTORY")
                                    }

                                    // ── Process entries under Mutex ──────────────────
                                    manifestMutex.withLock {
                                        var created = 0
                                        var failed = 0
                                        var skipped = 0
                                        val dirCache = mutableMapOf<String, DocumentFile>()
                                        val entryResults = mutableListOf<Map<String, String>>()

                                        for (i in 0 until jsonArray.length()) {
                                            // ── Extract path from JSON safely ───────
                                            val originalPath: String
                                            try {
                                                val item = jsonArray.getJSONObject(i)
                                                originalPath = item.optString("relativePath", "")
                                            } catch (e: Exception) {
                                                android.util.Log.e("FolderManifest", "Entry [$i]: failed to parse JSON object", e)
                                                failed++
                                                entryResults.add(mapOf(
                                                    "originalPath" to "<malformed JSON at index $i>",
                                                    "sanitizedPath" to "",
                                                    "status" to "FAILED",
                                                    "error" to "Malformed JSON entry: ${e.message}"
                                                ))
                                                continue
                                            }

                                            // Skip blank entries
                                            if (originalPath.isBlank()) {
                                                skipped++
                                                continue
                                            }

                                            // ── Sanitize the path aggressively ──────
                                            val sanitizedPath: String
                                            try {
                                                sanitizedPath = sanitizeManifestPath(originalPath)
                                            } catch (e: Exception) {
                                                android.util.Log.e("FolderManifest", "Entry [$i]: sanitization failed for '$originalPath'", e)
                                                failed++
                                                entryResults.add(mapOf(
                                                    "originalPath" to originalPath,
                                                    "sanitizedPath" to "",
                                                    "status" to "FAILED",
                                                    "error" to "Path sanitization failed: ${e.message}"
                                                ))
                                                continue
                                            }

                                            // Root-level files have no parent dir to create
                                            if (!sanitizedPath.contains("/")) {
                                                skipped++
                                                continue
                                            }

                                            val parentDirPath = sanitizedPath.substringBeforeLast("/")
                                            if (parentDirPath.isBlank() || parentDirPath == "/") {
                                                skipped++
                                                continue
                                            }

                                            val dirSegments = parentDirPath.split("/").filter { it.isNotBlank() }
                                            if (dirSegments.isEmpty()) {
                                                skipped++
                                                continue
                                            }

                                            // ── Create directory tree segment by segment ──
                                            try {
                                                var currentDir: DocumentFile = baseDir
                                                var currentKey = ""

                                                for (segment in dirSegments) {
                                                    val safeSegment = sanitizeFilename(segment)
                                                    if (safeSegment.isBlank() || safeSegment == "unnamed_file") continue

                                                    currentKey = if (currentKey.isEmpty()) safeSegment
                                                                 else "$currentKey/${safeSegment}"

                                                    if (!manifestAllowed(CanonicalStoragePath.parse(listOf(basePath, currentKey).filter { it.isNotEmpty() }.joinToString("/")).relative)) throw StorageDeniedException()
                                                    val cached = dirCache[currentKey]
                                                    if (cached != null) {
                                                        currentDir = cached
                                                    } else {
                                                        val nextDir = resolveOrCreateDirectory(currentDir, safeSegment)
                                                        currentDir = nextDir
                                                        dirCache[currentKey] = nextDir
                                                    }
                                                }
                                                created++
                                                // Only include detailed results for failures to keep response small
                                            } catch (e: Exception) {
                                                android.util.Log.e("FolderManifest",
                                                    "Entry [$i]: directory creation failed | original='$originalPath' | sanitized='$sanitizedPath'", e)
                                                failed++
                                                entryResults.add(mapOf(
                                                    "originalPath" to originalPath,
                                                    "sanitizedPath" to sanitizedPath,
                                                    "status" to "FAILED",
                                                    "error" to (e.message ?: "Unknown directory creation error")
                                                ))
                                            }
                                        }

                                        ManifestResult.Success(
                                            created = created,
                                            failed = failed,
                                            skipped = skipped,
                                            results = entryResults.take(20) // Cap detailed results
                                        )
                                    }
                                }

                                // ── Send response based on result ────────────────────
                                when (result) {
                                    is ManifestResult.Error -> {
                                        call.respondJson(false, result.message, result.code)
                                    }
                                    is ManifestResult.Success -> {
                                        if (result.failed > 0) {
                                            android.util.Log.w("FolderManifest",
                                                "Batch: ${result.created} created, ${result.failed} failed, ${result.skipped} skipped")
                                        }
                                        call.respondJson(true, data = mapOf(
                                            "directoriesCreated" to result.created,
                                            "directoriesFailed" to result.failed,
                                            "directoriesSkipped" to result.skipped,
                                            "results" to result.results
                                        ))
                                    }
                                }
                            } catch (e: Exception) {
                                // ═════════════════════════════════════════════════════
                                // LAST RESORT — This should NEVER fire, but if it does
                                // we absolutely refuse to let it become a 502.
                                // ═════════════════════════════════════════════════════
                                android.util.Log.e("FolderManifest", "CRITICAL: Unhandled exception in manifest route", e)
                                try {
                                    call.respondJson(false, "Internal server error: ${e.message}", "INTERNAL_ERROR")
                                } catch (responseError: Exception) {
                                    // Even responding failed (response already committed, etc.)
                                    android.util.Log.e("FolderManifest", "CRITICAL: Failed to send error response", responseError)
                                }
                            }
                        }

                        post("/folder_complete") {
                            try {
                                val basePath = call.request.queryParameters["path"] ?: ""
                                val folderName = call.request.queryParameters["folder"] ?: ""
                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)

                                val fullPath = if (basePath.isBlank()) folderName else if (folderName.isBlank()) basePath else "$basePath/$folderName"
                                val targetDir = resolveSafePath(root, fullPath) ?: return@post call.respond(HttpStatusCode.NotFound)

                                var totalFileCount = 0
                                var totalBytesWrite = 0L
                                val paths = mutableListOf<String>()

                                if (!call.requireCompleteTree(targetDir, fullPath)) return@post
                                val base = CanonicalStoragePath.parse(fullPath)
                                val scoped = AuthorizedStorageTree.visible(targetDir, base, { it.listFiles().toList() }, { it.name }, { it.isDirectory }, call.allowedStorage())
                                for ((file, canonical) in scoped) {
                                    call.requireCurrentStorage(canonical.relative)
                                    if (!file.isDirectory) {
                                        totalFileCount++
                                        totalBytesWrite += file.length()
                                        paths += canonical.segments.drop(base.segments.size).joinToString("/")
                                    }
                                }
                                call.requireCurrentStorage(fullPath)

                                call.respondJson(true, data = mapOf(
                                    "totalFileCount" to totalFileCount,
                                    "totalBytes" to totalBytesWrite,
                                    "paths" to paths
                                ))
                            } catch (e: Exception) {
                                android.util.Log.e("ServerService", "Folder complete scan failed", e)
                                call.respondJson(false, e.message ?: "Unknown error", "SCAN_FAILED")
                            }
                        }

                        post("/upload/archive") {
                            
                            val batchId = call.request.headers["X-Batch-Id"]
                                ?: call.request.queryParameters["batchId"]
                                ?: java.util.UUID.randomUUID().toString()
                            
                            val archiveName = call.request.headers["X-Archive-Name"]?.let {
                                java.net.URLDecoder.decode(it, "UTF-8")
                            } ?: "archive"
                            val uploadActor = call.getActorName()

                            val targetPath = CanonicalStoragePath.parse(call.request.headers["X-Target-Path"]?.let {
                                java.net.URLDecoder.decode(it, "UTF-8")
                            } ?: call.request.queryParameters["targetPath"] ?: "").relative
                            
                            val archiveBinding = try { call.bindArchive(batchId, targetPath) } catch (_: Exception) {
                                return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ARCHIVE_NOT_OWNED"))
                            }
                            val archiveAllowed = call.allowedStorage()
                            
                            // Write archive to a temp file as it streams in — never buffer in RAM
                            val tempFile = java.io.File(cacheDir, "archive_${batchId}.tar")
                            
                            try {
                                var bytesReceived = 0L
                                val startTime = System.currentTimeMillis()
                                
                                val contentLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L
                                uploadNotificationManager?.onUploadStarted(batchId, archiveName, contentLength)

                                withContext(Dispatchers.IO) {
                                    tempFile.outputStream().buffered(65536).use { output ->
                                        val channel = call.receiveChannel()
                                        val buffer = ByteArray(getBufferSize(this@ServerService))
                                        
                                        while (!channel.isClosedForRead) {
                                            val bytesRead = channel.readAvailable(buffer)
                                            if (bytesRead <= 0) break
                                            output.write(buffer, 0, bytesRead)
                                            bytesReceived += bytesRead
                                            
                                            uploadNotificationManager?.onProgressUpdate(batchId, bytesReceived)
                                            
                                            // Log progress every 10MB
                                            if (bytesReceived % (10 * 1024 * 1024) < 65536) {
                                                val elapsed = System.currentTimeMillis() - startTime
                                                val speedMBps = (bytesReceived / 1024.0 / 1024.0) / (elapsed / 1000.0)
                                                Log.d("ArchiveUpload", 
                                                    "Received ${bytesReceived / 1024 / 1024}MB" +
                                                    " (%.1f MB/s)".format(speedMBps))
                                            }
                                        }
                                        output.flush()
                                    }
                                }
                                
                                Log.d("ArchiveUpload", 
                                    "Archive fully received: $bytesReceived bytes, starting extraction")
                                
                                // Extract the TAR archive to the target directory
                                val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: run {
                                        tempFile.delete()
                                        call.respond(HttpStatusCode.ServiceUnavailable,
                                            mapOf("error" to "storage_unavailable"))
                                        return@post
                                    }
                                
                                // All member paths must pass before a destination is created.
                                try { AuthorizedTarArchive.validate(tempFile, archiveBinding.target, archiveAllowed) } catch (_: Exception) {
                                    tempFile.delete()
                                    return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ARCHIVE_SCOPE_DENIED"))
                                }
                                val targetDir = if (targetPath.isBlank()) rootDoc
                                    else resolveOrCreatePath(rootDoc, targetPath) { call.requireCurrentStorage(archiveBinding.target.relative) }
                                
                                if (targetDir == null) {
                                    tempFile.delete()
                                    call.respond(HttpStatusCode.BadRequest,
                                        mapOf("error" to "target_path_invalid", "path" to targetPath))
                                    return@post
                                }
                                
                                // Signal extraction phase for UI tracking
                                uploadNotificationManager?.onExtractionStarted(batchId)
                                
                                // Release socket immediately
                                call.respond(HttpStatusCode.OK, mapOf(
                                    "success" to true,
                                    "batchId" to batchId,
                                    "status" to "extracting"
                                ))
                                
                                // Background extraction
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        extractTarToSaf(tempFile, targetDir, archiveBinding.target, archiveAllowed)
                                        uploadNotificationManager?.onUploadComplete(batchId)
                                        extractionEvents.emit(ExtractionEvent(batchId, true))

                                        // Emit activity event for the upload
                                        val displayName = archiveName.removeSuffix(".tar")
                                        emitActivity("upload", displayName, uploadActor, authorizationPaths = listOf(archiveBinding.target.relative))

                                        // Broadcast file_changed to all connected browsers
                                        relayTunnelClient?.getPeerManager()?.webRTCPeer?.broadcastEvent(
                                            mapOf(
                                                "type" to "push",
                                                "event" to "file_changed",
                                                "path" to archiveBinding.target.relative
                                            ), roles = setOf("OWNER", "MANAGER", "EDITOR", "VIEWER"), paths = listOf(archiveBinding.target.relative)
                                        )
                                    } catch (e: Exception) {
                                        Log.e("ArchiveUpload", "Background extraction failed", e)
                                        extractionEvents.emit(ExtractionEvent(batchId, false, e.message))
                                    } finally {
                                        tempFile.delete()
                                        archiveBindings.remove(batchId, archiveBinding)
                                        archiveChunkTimestamps.remove(batchId)
                                    }
                                }
                                
                            } catch (e: Exception) {
                                if (tempFile.exists()) tempFile.delete()
                                Log.e("ArchiveUpload", "Archive upload failed: batchId=$batchId", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf(
                                    "error" to (e::class.simpleName ?: "UnknownError"),
                                    "message" to (e.message ?: "Archive processing failed"),
                                    "batchId" to batchId
                                ))
                            }
                        }

                        post("/upload/archive/chunk") {
                            val batchId     = call.request.queryParameters["batchId"] ?: return@post
                            val chunkIndex  = call.request.queryParameters["chunkIndex"]?.toIntOrNull() ?: 0
                            val totalChunks = call.request.queryParameters["totalChunks"]?.toIntOrNull() ?: 1
                            val targetPath  = CanonicalStoragePath.parse(call.request.queryParameters["targetPath"].orEmpty()).relative
                            val isFinal     = call.request.queryParameters["isFinal"]?.toBooleanStrictOrNull() ?: false
                            val archiveBinding = try { call.bindArchive(batchId, targetPath) } catch (_: Exception) {
                                return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ARCHIVE_NOT_OWNED"))
                            }
                            val archiveAllowed = call.allowedStorage()
                            
                            val chunkBytes = call.receive<ByteArray>()
                            
                            cleanExpiredArchiveChunks()
                            archiveChunkTimestamps[batchId] = System.currentTimeMillis()

                            // Store this chunk
                            archiveChunks.getOrPut(batchId) { mutableListOf() }
                                .add(Pair(chunkIndex, chunkBytes))
                            
                            if (isFinal || archiveChunks[batchId]?.size == totalChunks) {
                                archiveChunkTimestamps.remove(batchId)
                                // All chunks received — reassemble and extract
                                val chunks = archiveChunks.remove(batchId)
                                    ?.sortedBy { it.first }
                                    ?.map { it.second }
                                    ?: run {
                                        call.respond(HttpStatusCode.BadRequest,
                                            mapOf("error" to "chunks_not_found"))
                                        return@post
                                    }
                                
                                // Write reassembled archive to temp file
                                val tempFile = java.io.File(cacheDir, "relay_archive_${batchId}.tar")
                                try {
                                    tempFile.outputStream().use { out ->
                                        chunks.forEach { out.write(it) }
                                    }

                                    // Extract using existing TAR extraction logic
                                    val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                        ?: run {
                                            tempFile.delete()
                                            call.respond(HttpStatusCode.ServiceUnavailable,
                                                mapOf("error" to "storage_unavailable"))
                                            return@post
                                        }
                                    try { AuthorizedTarArchive.validate(tempFile, archiveBinding.target, archiveAllowed) } catch (_: Exception) {
                                        tempFile.delete()
                                        return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ARCHIVE_SCOPE_DENIED"))
                                    }
                                    val targetDir = if (targetPath.isBlank()) rootDoc
                                        else resolveOrCreatePath(rootDoc, targetPath) { call.requireCurrentStorage(archiveBinding.target.relative) }

                                    if (targetDir == null) {
                                        tempFile.delete()
                                        call.respond(HttpStatusCode.BadRequest,
                                            mapOf("error" to "target_path_invalid", "path" to targetPath))
                                        return@post
                                    }
                                    
                                    // Signal extraction phase
                                    uploadNotificationManager?.onExtractionStarted(batchId)

                                    // Respond immediately to release the socket
                                    call.respond(HttpStatusCode.OK, mapOf(
                                        "success" to true,
                                        "batchId" to batchId,
                                        "status" to "extracting"
                                    ))

                                    // Background extraction
                                    scope.launch(Dispatchers.IO) {
                                        try {
                                            extractTarToSaf(tempFile, targetDir, archiveBinding.target, archiveAllowed)
                                            uploadNotificationManager?.onUploadComplete(batchId)
                                        } catch (e: Exception) {
                                            Log.e("ArchiveUpload", "Background chunk extraction failed", e)
                                        } finally {
                                            tempFile.delete()
                                            archiveBindings.remove(batchId, archiveBinding)
                                            archiveChunkTimestamps.remove(batchId)
                                        }
                                    }
                                } catch (e: Exception) {
                                    if (tempFile.exists()) tempFile.delete()
                                    call.respond(HttpStatusCode.InternalServerError, mapOf("error" to (e.message ?: "Extraction failed")))
                                }
                            } else {
                                // Chunk received, waiting for more
                                call.respondJson(
                                    true,
                                    data = mapOf(
                                        "received" to chunkIndex,
                                        "waiting" to (totalChunks - (archiveChunks[batchId]?.size ?: 0))
                                    )
                                )
                            }
                        }

                        // Resumable uploads API (additive - does not replace existing chunk upload path)
                        route("/uploads") {
                            post("/init") {
                                val body = call.receiveText()
                                val obj = try { org.json.JSONObject(body) } catch (e: Exception) { null }
                                val filename = obj?.optString("filename", "") ?: ""
                                val totalSize = obj?.optLong("totalSize", 0L) ?: 0L
                                val totalChunks = obj?.optInt("totalChunks", 1) ?: 1
                                val chunkSize = obj?.optLong("chunkSize", 5 * 1024 * 1024L) ?: (5 * 1024 * 1024L)
                                val targetPath = CanonicalStoragePath.parse(obj?.optString("targetPath", "") ?: "").relative

                                if (filename.isBlank() || totalSize <= 0L) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_fields"))
                                    return@post
                                }

                                if (!call.isPathAllowedForUser(targetPath)) {
                                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Path not allowed"))
                                    return@post
                                }

                                val uploadId = java.util.UUID.randomUUID().toString()

                                val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                    ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))

                                val finalPath = CanonicalStoragePath.parse(targetPath).child(filename).relative
                                call.requireCurrentStorage(finalPath)
                                val targetDir = if (targetPath.isBlank()) rootDoc else resolveOrCreatePath(rootDoc, targetPath) { call.requireCurrentStorage(finalPath) }
                                if (targetDir == null) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "target_path_invalid"))
                                    return@post
                                }

                                val tempName = ".partial_${uploadId}_${sanitizeFilename(filename)}"
                                val partial = findFileReliable(targetDir, tempName) ?: targetDir.createFile("application/octet-stream", tempName)

                                if (partial == null) {
                                    call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "partial_file_creation_failed"))
                                    return@post
                                }

                                val session = UploadSession(
                                    uploadId = uploadId,
                                    filename = filename,
                                    totalSize = totalSize,
                                    totalChunks = totalChunks,
                                    chunkSize = chunkSize,
                                    targetPath = targetPath,
                                    partialUri = partial.uri.toString(),
                                    binding = StorageWorkBinding(call.storagePrincipal().session.tokenHash, call.storagePrincipal().session.generation, rootUri.toString(), CanonicalStoragePath.parse(targetPath).child(filename))
                                )

                                resumableUploads[uploadId] = session

                                call.respond(mapOf("uploadId" to uploadId, "resumeFrom" to 0))
                            }

                            put("/{uploadId}/chunk") {
                                val uploadId = call.parameters["uploadId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                                val chunkIndex = call.request.queryParameters["chunkIndex"]?.toIntOrNull()
                                    ?: return@put call.respond(HttpStatusCode.BadRequest)

                                val session = resumableUploads[uploadId] ?: return@put call.respond(HttpStatusCode.NotFound)
                                if (!call.requireUploadBinding(session)) return@put

                                if (!call.isPathAllowedForUser(session.targetPath)) {
                                    call.respond(HttpStatusCode.Forbidden)
                                    return@put
                                }

                                if (session.completedChunks.contains(chunkIndex)) {
                                    call.respond(HttpStatusCode.OK, mapOf("chunkIndex" to chunkIndex, "completedCount" to session.completedChunks.size))
                                    return@put
                                }

                                val chunkBytes = try { call.receive<ByteArray>() } catch (e: Exception) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_body"))
                                    return@put
                                }

                                try {
                                    withContext(Dispatchers.IO) {
                                        val uri = android.net.Uri.parse(session.partialUri)
                                        val pfd = contentResolver.openFileDescriptor(uri, "rw")
                                            ?: throw java.io.IOException("Failed to open partial file")
                                        pfd.use { parcel ->
                                            val channel = java.io.FileOutputStream(parcel.fileDescriptor).channel
                                            try {
                                                channel.position(chunkIndex.toLong() * session.chunkSize)
                                                val bb = java.nio.ByteBuffer.wrap(chunkBytes)
                                                while (bb.hasRemaining()) {
                                                    call.requireCurrentStorage(CanonicalStoragePath.parse(session.targetPath).child(session.filename).relative)
                                                    channel.write(bb)
                                                }
                                                channel.force(true)
                                            } finally {
                                                try { channel.close() } catch (_: Exception) {}
                                            }
                                        }
                                    }

                                    session.completedChunks.add(chunkIndex)
                                    call.respond(HttpStatusCode.OK, mapOf("chunkIndex" to chunkIndex, "completedCount" to session.completedChunks.size))
                                } catch (e: Exception) {
                                    android.util.Log.e("ResumableUpload", "Failed to write chunk", e)
                                    call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "write_failed", "message" to e.message))
                                }
                            }

                            get("/{uploadId}/status") {
                                val uploadId = call.parameters["uploadId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                                val session = resumableUploads[uploadId] ?: return@get call.respond(HttpStatusCode.NotFound)
                                if (!call.requireUploadBinding(session)) return@get
                                val completed = session.completedChunks.toList().sorted()
                                val completedCount = completed.size
                                val percentage = if (session.totalChunks > 0) (completedCount * 100) / session.totalChunks else 100
                                call.respond(mapOf(
                                    "uploadId" to uploadId,
                                    "filename" to session.filename,
                                    "totalChunks" to session.totalChunks,
                                    "completedChunks" to completed,
                                    "completedCount" to completedCount,
                                    "percentage" to percentage
                                ))
                            }

                            delete("/{uploadId}") {
                                val uploadId = call.parameters["uploadId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                                val session = resumableUploads[uploadId]
                                if (session != null) {
                                    if (!call.requireUploadBinding(session)) return@delete
                                    resumableUploads.remove(uploadId, session)
                                    try {
                                        val uri = android.net.Uri.parse(session.partialUri)
                                        DocumentFile.fromSingleUri(this@ServerService, uri)?.delete()
                                    } catch (e: Exception) {
                                        Log.w("ResumableCleanup", "Failed to delete partial file for ${'$'}{uploadId}", e)
                                    }
                                }
                                call.respond(mapOf("success" to true))
                            }
                        }

                        post("/upload_chunk") {
                            var relativePath: String? = null
                            var chunkIndex: Int = 0
                            var transferId = ""
                            try {
                                val path = call.request.queryParameters["path"]?.takeIf { it.isNotBlank() } ?: ""
                                val fileName = call.request.queryParameters["filename"]?.takeIf { it.isNotBlank() }
                                    ?: call.request.queryParameters["fileName"]?.takeIf { it.isNotBlank() }
                                    ?: run {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing or malformed filename"))
                                        return@post
                                    }
                                relativePath = call.request.queryParameters["relativePath"]?.takeIf { it.isNotBlank() }
                                chunkIndex = call.request.queryParameters["chunkIndex"]?.toIntOrNull() ?: 0
                                val totalChunks = call.request.queryParameters["totalChunks"]?.toIntOrNull() ?: 1
                                val totalSize = call.request.queryParameters["totalSize"]?.toLongOrNull() ?: 0L
                                val chunkSize = call.request.queryParameters["chunkSize"]?.toLongOrNull() ?: (5 * 1024 * 1024L) // Fallback to 5MB
                                
                                if (totalSize > 50L * 1024 * 1024 * 1024) { // 50GB limit
                                    call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "total_size_exceeds_limit"))
                                    return@post
                                }
                                if (chunkSize > 50L * 1024 * 1024) { // 50MB limit per chunk
                                    call.respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "chunk_size_exceeds_limit"))
                                    return@post
                                } // Fallback to 5MB
                                transferId = "${call.storagePrincipal().session.tokenHash}_${path}_${relativePath.orEmpty()}_${fileName}_${totalSize}"

                                if (chunkIndex == 0) {
                                    val requiredBytes = totalSize + UPLOAD_STORAGE_SAFETY_BUFFER_BYTES
                                    getAvailableBytesForSafRoot(rootUri)?.let { availableBytes ->
                                        if (availableBytes < requiredBytes) {
                                            call.respond(
                                                HttpStatusCode(507, "Insufficient Storage"),
                                                mapOf(
                                                    "error" to "insufficient_storage",
                                                    "available" to availableBytes,
                                                    "availableBytes" to availableBytes,
                                                    "required" to requiredBytes,
                                                    "requiredBytes" to requiredBytes,
                                                    "message" to "Not enough storage space on the device. ${formatBytes(availableBytes)} available, ${formatBytes(requiredBytes)} required."
                                                )
                                            )
                                            return@post
                                        }
                                    }
                                }

                                val projectedRelative = relativePath?.takeIf { it.isNotBlank() }?.let { validateAndNormalizeRelativePath(it) }
                                val projectedName = sanitizeFilename(projectedRelative?.substringAfterLast('/') ?: fileName)
                                val projectedDir = listOf(path, projectedRelative?.substringBeforeLast('/', "").orEmpty()).filter { it.isNotEmpty() }.joinToString("/")
                                val projected = CanonicalStoragePath.parse(projectedDir).segments.map { sanitizeFilename(it) }
                                val effectiveTarget = CanonicalStoragePath.parse((projected + projectedName).joinToString("/"))
                                if (!call.allowedStorage()(effectiveTarget.relative)) return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))

                                val root = DocumentFile.fromTreeUri(applicationContext, rootUri)
                                    ?: run {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Storage not mounted"))
                                        return@post
                                    }

                                var targetDir: DocumentFile = root
                                val finalFileName = effectiveTarget.segments.last()
                                // Use the exact effective path that passed authorization; no second
                                // raw/backslash/whitespace traversal that can select a different target.
                                for (segment in effectiveTarget.segments.dropLast(1)) {
                                    call.requireCurrentStorage(effectiveTarget.relative)
                                    targetDir = resolveOrCreateDirectory(targetDir, segment)
                                }

                                // Check if this is the first chunk we're seeing for this upload
                                val isFirstChunk = initializedUploads.add(transferId)

                                if (isFirstChunk) {
                                    // Start upload notification for first chunk
                                    uploadNotificationManager?.onUploadStarted(transferId, fileName, totalSize)
                                }

                                val fullDestination = effectiveTarget
                                call.storagePrincipal().requirePath(fullDestination.relative)
                                val workHash = NodeSecurity.hashToken(fullDestination.relative).replace(Regex("[^A-Za-z0-9]"), "_")
                                val actorHash = call.storagePrincipal().session.tokenHash.replace(Regex("[^A-Za-z0-9]"), "_")
                                val tempFileName = ".partial_${actorHash}_${workHash}.tmp"

                                if (chunkIndex == 0) {
                                    call.requireCurrentStorage(fullDestination.relative)
                                    // Create temp file if it doesn't exist (for first chunk)
                                    val existingTempDoc = findFileReliable(targetDir, tempFileName)
                                    if (existingTempDoc == null) {
                                        val mimeType = android.webkit.MimeTypeMap.getSingleton()
                                            .getMimeTypeFromExtension(finalFileName.substringAfterLast('.', ""))
                                            ?: "application/octet-stream"

                                        val createdDoc = targetDir.createFile(mimeType, tempFileName)
                                            ?: android.provider.DocumentsContract.createDocument(
                                                contentResolver,
                                                targetDir.uri,
                                                mimeType,
                                                tempFileName
                                            )?.let { createdUri ->
                                                DocumentFile.fromSingleUri(applicationContext, createdUri)
                                            }

                                        if (createdDoc == null) {
                                            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Failed to create temporary DocumentFile for chunk 0", "path" to tempFileName))
                                            return@post
                                        }
                                    } else if (existingTempDoc.isDirectory) {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Path conflict: '$tempFileName' is a directory"))
                                        return@post
                                    }
                                }

                                if (!targetDir.canWrite()) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Storage not writable"))
                                    return@post
                                }

                                val existingFinalDoc = findFileReliable(targetDir, finalFileName)
                                if (existingFinalDoc != null && existingFinalDoc.isDirectory) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Path conflict: '$finalFileName' is a directory"))
                                    return@post
                                }
                                val existingTempDoc = findFileReliable(targetDir, tempFileName)
                                if (existingTempDoc != null && existingTempDoc.isDirectory) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Path conflict: '$tempFileName' is a directory"))
                                    return@post
                                }

                                val tempDoc = existingTempDoc ?: run {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Temporary file not found or was deleted during upload", "path" to tempFileName))
                                    return@post
                                }
                                val fileUri = tempDoc.uri

                                // 3. Read the chunk bytes into memory (chunkSize is ~5MB)
                                val byteArray = call.receive<ByteArray>()

                                // Idempotent thread-safe write using locking and FileChannel seeking
                                val lockKey = fileUri.toString()
                                var writeException: Throwable? = null
                                try {
                                    synchronized(fileLocks.getOrPut(lockKey) { Any() }) {
                                        call.requireCurrentStorage(fullDestination.relative)
                                        contentResolver.openFileDescriptor(fileUri, "rw")?.use { pfd ->
                                            java.io.FileOutputStream(pfd.fileDescriptor).channel.use { channel ->
                                                // Truncate ONLY when writing the first upload chunk
                                                if (chunkIndex == 0) {
                                                    channel.truncate(0)
                                                }
                                                channel.position(chunkIndex.toLong() * chunkSize)
                                                channel.write(java.nio.ByteBuffer.wrap(byteArray))
                                                channel.force(true)
                                            }
                                        } ?: throw Exception("Failed to open file descriptor for writing")

                                        if (chunkIndex == totalChunks - 1) {
                                            call.requireCurrentStorage(fullDestination.relative)
                                            val finalDocBeforeRename = findFileReliable(targetDir, finalFileName)
                                            if (finalDocBeforeRename != null && finalDocBeforeRename.uri != fileUri) {
                                                if (finalDocBeforeRename.isDirectory) {
                                                    throw IllegalStateException("Path conflict: '$finalFileName' is a directory")
                                                }
                                                if (!finalDocBeforeRename.delete()) {
                                                    throw IllegalStateException("Failed to replace existing file '$finalFileName'")
                                                }
                                            }

                                            android.provider.DocumentsContract.renameDocument(
                                                contentResolver,
                                                fileUri,
                                                finalFileName
                                            ) ?: throw IllegalStateException("Failed to rename temporary upload '$tempFileName' to '$finalFileName'")
                                        }
                                    }
                                } catch (writeError: Throwable) {
                                    writeException = writeError
                                    throw writeError
                                } finally {
                                    if (writeException != null && chunkIndex == 0) {
                                        try {
                                            findFileReliable(targetDir, tempFileName)?.takeIf { !it.isDirectory }?.delete()
                                        } catch (cleanupError: Exception) {
                                            android.util.Log.w("UploadChunk", "Failed to cleanup partial temp file '$tempFileName'", cleanupError)
                                        }
                                    }
                                }

                                if (chunkIndex == totalChunks - 1) {
                                    uploadNotificationManager?.onUploadComplete(transferId)
                                } else {
                                    val currentBytes = (chunkIndex.toLong() + 1) * chunkSize
                                    uploadNotificationManager?.onProgressUpdate(transferId, minOf(currentBytes, totalSize))
                                }

                                call.respondJson(true)
                                if (chunkIndex == totalChunks - 1) {
                                    val actor = call.getActorName()
                                    AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FILE_UPLOAD, path = finalFileName, sizeBytes = totalSize, durationMs = null, status = AuditStatus.SUCCESS))
                                    emitActivity("upload_complete", finalFileName, actor)
                                }
                            } catch (e: Exception) {
                                if (transferId.isNotBlank()) {
                                    uploadNotificationManager?.onUploadFailed(transferId, e.message ?: "Chunk $chunkIndex failed")
                                }
                                android.util.Log.e("UploadChunk", "Error in upload_chunk for $relativePath", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf(
                                    "error" to (e::class.simpleName ?: "UnknownException"),
                                    "message" to (e.message ?: "Upload chunk handler crashed")
                                ))
                            }
                        }

                        post("/upload_complete") {
                            val uploadActor = call.getActorName()
                            emitActivity("upload", "file", uploadActor)
                            call.respondJson(true)
                        }


                    }


                    fun Route.nodeDiagnostics() {
                        get("/audit") {
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner) {
                                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }
                            val from = call.request.queryParameters["from"]?.toLongOrNull()
                            val to = call.request.queryParameters["to"]?.toLongOrNull()
                            val action = call.request.queryParameters["action"]
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull()
                            val events = AuditLogger.query(from, to, action, limit)
                            call.respond(events)
                        }

                        get("/audit/export") {
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner) {
                                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }
                            val csv = AuditLogger.exportCsv()
                            val date = java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date())
                            call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=audit-log-$date.csv")
                            call.respondText(csv, ContentType.Text.CSV)
                        }

                        get("/analytics/summary") {
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner) {
                                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }
                            val now = System.currentTimeMillis()
                            val last24h = now - 24 * 60 * 60 * 1000L
                            val allEvents = AuditLogger.query(null, null, null, null)
                            val recentEvents = allEvents.filter { it.timestamp >= last24h }
                            
                            val uploadEvents = allEvents.filter { it.action == AuditAction.FILE_UPLOAD && it.status == AuditStatus.SUCCESS }
                            val downloadEvents = allEvents.filter { it.action == AuditAction.FILE_DOWNLOAD && it.status == AuditStatus.SUCCESS }
                            
                            val totalUploadsCount = uploadEvents.size
                            val totalUploadsBytes = uploadEvents.sumOf { it.sizeBytes ?: 0L }
                            val totalDownloadsCount = downloadEvents.size
                            val totalDownloadsBytes = downloadEvents.sumOf { it.sizeBytes ?: 0L }
                            
                            val mostUploadedExt = uploadEvents.mapNotNull { event ->
                                val p = event.path
                                if (p.contains(".")) p.substringAfterLast(".", "") else ""
                            }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "N/A"
                            
                            var storageUsed = 0L
                            var storageFree = 0L
                            try {
                                val rootDoc = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                val docId = android.provider.DocumentsContract.getTreeDocumentId(rootUri)
                                val uuidStr = docId?.substringBefore(":") ?: "primary"

                                val statsManager = getSystemService(Context.STORAGE_STATS_SERVICE) as android.app.usage.StorageStatsManager
                                val uuid = if (uuidStr.equals("primary", ignoreCase = true)) {
                                    android.os.storage.StorageManager.UUID_DEFAULT
                                } else {
                                    java.util.UUID.fromString(uuidStr)
                                }

                                val capacityBytes = statsManager.getTotalBytes(uuid)
                                storageFree = statsManager.getFreeBytes(uuid)
                                storageUsed = capacityBytes - storageFree
                            } catch (e: Exception) {
                                android.util.Log.e("Analytics", "Storage calculation error", e)
                            }

                            val activeSessions = NodeSecurity.sessionCount(getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE))
                            val eventsLast24h = recentEvents.size
                            
                            val hourlyUploads = LongArray(24)
                            val hourlyDownloads = LongArray(24)
                            recentEvents.forEach { event ->
                                val hourIndex = ((now - event.timestamp) / (60 * 60 * 1000L)).toInt().coerceIn(0, 23)
                                if (event.action == AuditAction.FILE_UPLOAD) hourlyUploads[23 - hourIndex]++
                                if (event.action == AuditAction.FILE_DOWNLOAD) hourlyDownloads[23 - hourIndex]++
                            }

                            call.respond(mapOf(
                                "totalUploadsCount" to totalUploadsCount,
                                "totalUploadsBytes" to totalUploadsBytes,
                                "totalDownloadsCount" to totalDownloadsCount,
                                "totalDownloadsBytes" to totalDownloadsBytes,
                                "mostUploadedExt" to mostUploadedExt,
                                "storageUsed" to storageUsed,
                                "storageFree" to storageFree,
                                "activeSessions" to activeSessions,
                                "eventsLast24h" to eventsLast24h,
                                "hourlyUploads" to hourlyUploads.toList(),
                                "hourlyDownloads" to hourlyDownloads.toList()
                            ))
                        }

                    }
                    nodeDiagnostics() // Retain direct local diagnostic paths.
                    route("/api") { nodeDiagnostics() } // Browser and restricted forwarding use API paths.

                    get("/{...}") {
                        val requestPath = call.request.path().removePrefix("/")

                        // 1. Enforce trailing slash for the base relay route to fix relative asset resolution
                        val nodeBaseRegex = Regex("^node/[a-zA-Z0-9]+$")
                        if (nodeBaseRegex.matches(requestPath)) {
                            call.respondRedirect(call.request.path() + "/")
                            return@get
                        }

                        // 2. Map the request path to the actual static asset path
                        val assetPath = when {
                            requestPath.isEmpty() -> "web/index.html"
                            requestPath.matches(Regex("^node/[a-zA-Z0-9]+/?$")) -> "web/index.html"
                            requestPath.startsWith("node/") -> {
                                // Extract the path after the share code: /node/12345/assets/main.css -> assets/main.css
                                val afterShareCode = requestPath.substringAfter("node/").substringAfter("/")
                                if (afterShareCode.isEmpty()) "web/index.html" else "web/$afterShareCode"
                            }
                            else -> "web/$requestPath"
                        }

                        fun getContentType(path: String): ContentType {
                            return when {
                                path.endsWith(".html") -> ContentType.Text.Html
                                path.endsWith(".css") -> ContentType.Text.CSS
                                path.endsWith(".js") -> ContentType.Text.JavaScript
                                path.endsWith(".svg") -> ContentType.Image.SVG
                                path.endsWith(".png") -> ContentType.Image.PNG
                                else -> ContentType.Application.OctetStream
                            }
                        }

                        try {
                            val inputStream = this@ServerService.assets.open(assetPath)
                            call.respondBytes(inputStream.readBytes(), getContentType(assetPath))
                        } catch (e: Exception) {
                            // Fallback to SPA index.html for unknown routes
                            try {
                                val indexStream = this@ServerService.assets.open("web/index.html")
                                call.respondBytes(indexStream.readBytes(), ContentType.Text.Html)
                            } catch (e2: Exception) {
                                call.respond(HttpStatusCode.NotFound)
                            }
                        }
                    }
                }
            }

            val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            // Reset/credential replacement can occur while the listener is being built.
            // Publish/start only under the same owner generation that authorized startup.
            var published = false
            NodeSecurity.withOwnerGeneration(prefs, ownerGeneration) {
                synchronized(serverLifecycleLock) {
                    if (isActive && server == null) {
                        candidateServer.start(wait = false)
                        server = candidateServer
                        published = true
                        UploadNotificationManager.updateNodeStatus(NodeStatus.ACTIVE)
                    }
                }
            }
            if (!published) candidateServer.stop(0, 0)
        }
    }

    private fun stopServer() {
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
        UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
        relayTunnelClient?.stop()
        relayTunnelClient = null
        tunnelStatusFlow.value = TunnelStatus.Offline
        stoppedServer?.stop(1000, 2000)
        // Release WakeLock if held
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            android.util.Log.e("ServerService", "WakeLock release failed", e)
        }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startRelayTunnel(relayBaseUrl: String, shareCode: String, rootUri: Uri) {
        if (relayBaseUrl.isBlank() || shareCode.isBlank()) {
            tunnelStatusFlow.value = TunnelStatus.Offline
            return
        }

        // Don't restart the tunnel if already connected with the same config.
        val current = relayTunnelClient
        if (current != null && current.relayBaseUrl == relayBaseUrl && current.shareCode == shareCode) {
            return
        }

        current?.stop()
        relayTunnelClient = RelayTunnelClient(
            context = this,
            relayBaseUrl = relayBaseUrl,
            shareCode = shareCode,
            rootUri = rootUri,
            onStatusChange = { status ->
                tunnelStatusFlow.value = status
            }
        ).also { client ->
            client.start()

            // Periodic heartbeat stats sender to relay (every 15s)
            scope.launch {
                while (isActive) {
                    try {
                        kotlinx.coroutines.delay(15_000)
                        val used = getAvailableBytesForSafRoot(rootUri)?.let { total ->
                            // getAvailable returns free; convert to used if we can get total
                            val totalBytes = getTotalBytesForSafRoot(rootUri) ?: 0L
                            if (totalBytes > 0) totalBytes - total else 0L
                        } ?: 0L
                        val totalBytes = getTotalBytesForSafRoot(rootUri) ?: 0L
                        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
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
            scope.launch {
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopServer()
        scope.cancel()
        extractionScope.cancel()
        extractionDispatcher.close()
        super.onDestroy()
        uploadNotificationManager?.cancelAll()
    }



    private fun openOutputStreamWithRetry(
        contentResolver: android.content.ContentResolver,
        uri: android.net.Uri,
        mode: String,
        retries: Int = 3
    ): java.io.OutputStream {
        repeat(retries) { attempt ->
            val stream = contentResolver.openOutputStream(uri, mode)
            if (stream != null) return stream
            android.util.Log.w("UploadChunk", "openOutputStream returned null, attempt ${attempt + 1}")
            Thread.sleep(100L * (attempt + 1))
        }
        throw java.io.IOException("openOutputStream returned null after $retries attempts for uri=$uri")
    }

    private fun findFileReliable(parent: DocumentFile, name: String): DocumentFile? {
        parent.findFile(name)?.let { return it }
        return parent.listFiles().firstOrNull {
            it.name?.equals(name, ignoreCase = false) == true
        }
    }

    /**
     * Thread-safe directory resolution/creation for SAF.
     *
     * Race condition fix: Under concurrent uploads, multiple threads may try to
     * create the same directory simultaneously. `createDirectory()` returns null
     * for the losing thread because the directory already exists. This is NOT a
     * failure — it's expected. We use synchronized + post-creation re-query to
     * handle this gracefully.
     */
    private fun resolveOrCreateDirectory(parent: DocumentFile, segment: String): DocumentFile {
        val safeSegment = sanitizeFilename(segment)

        // Fast path — directory already exists (no lock needed)
        findFileReliable(parent, safeSegment)?.let { existing ->
            if (existing.isDirectory) return existing
            if (!existing.isDirectory) {
                throw IllegalStateException("Path conflict: '$safeSegment' exists as a file, not a directory")
            }
        }

        // Slow path — need to create. Synchronize on the canonicalized path
        // to prevent two threads from racing on the same directory segment.
        val lockKey = "${parent.uri}/$safeSegment"
        synchronized(lockKey.intern()) {
            // Double-check after acquiring lock — another thread may have created it
            findFileReliable(parent, safeSegment)?.let { existing ->
                if (existing.isDirectory) return existing
                if (!existing.isDirectory) {
                    throw IllegalStateException("Path conflict: '$safeSegment' exists as a file, not a directory")
                }
            }

            // Attempt creation — ignore null return value, it does NOT mean failure
            val created = parent.createDirectory(safeSegment)
            if (created != null) {
                android.util.Log.d("DirCreate", "Created directory segment: $safeSegment")
                return created
            }

            // createDirectory returned null — likely a race condition where another
            // thread created it between our check and our create call.
            // Re-query SAF as the ultimate source of truth.
            android.util.Log.w("DirCreate", "createDirectory returned null for '$safeSegment', re-querying SAF")
            findFileReliable(parent, safeSegment)?.let { recheck ->
                if (recheck.isDirectory) return recheck
            }

            // Final fallback: brief delay + one more attempt (SAF caching lag)
            Thread.sleep(100)
            findFileReliable(parent, safeSegment)?.let { finalCheck ->
                if (finalCheck.isDirectory) return finalCheck
            }

            // Only throw if the directory truly does not exist after all attempts
            throw IllegalStateException(
                "Failed to create or locate directory '$safeSegment' under ${parent.uri} after synchronized retry"
            )
        }
    }

    /**
     * Sanitize filename for Android SAF compatibility.
     * Preserves spaces (fixed Phase 1) while removing only truly illegal characters.
     *
     * Illegal on Android: * " < > ? | : / \\
     * Preserved: spaces, parentheses, brackets (now allowed)
     */
    private fun sanitizeFilename(name: String): String {
        return name
            .replace(Regex("[*\"<>?|:/\\\\]"), "")  // Remove only Android-illegal characters
            .replace(Regex("\\s+"), " ")            // Normalize whitespace to single spaces
            .trim()
            .trimEnd('.')
            .ifEmpty { "unnamed_file" }
    }

    /**
     * Sanitize a full relative path (with / separators) against Android-illegal
     * filesystem characters BEFORE path validation or segmentation.
     *
     * Characters legal on macOS/Windows but illegal on Android storage:
     *   * " < > ? | : / \\
     *
     * Forward slashes are preserved as directory separators.
     * Spaces are preserved (Phase 1 fix).
     */
    private fun sanitizeRelativePath(path: String): String {
        return path
            .replace('\\', '/')           // Normalize Windows backslashes first
            .split('/')                    // Split into segments
            .joinToString("/") { segment ->
                segment
                    .replace(Regex("[*\"<>?|:/\\\\]"), "")  // Strip Android-illegal chars only
                    .replace(Regex("\\s+"), " ")            // Normalize whitespace
                    .trim()                                 // Trim outer whitespace only
            }
    }

    /**
     * Comprehensive manifest path sanitizer. This is the FIRST line of defense —
     * runs before any File I/O or SAF operations.
     *
     * 1. Normalizes separators (backslash → forward slash)
     * 2. Strips Android-illegal characters per segment: * " < > ? | : \\
     * 3. Trims whitespace and trailing dots per segment
     * 4. Collapses repeated slashes (a///b → a/b)
     * 5. Removes leading slashes (absolute → relative)
     * 6. Blocks path traversal (.. segments)
     * 7. Rejects empty results
     */
    private fun sanitizeManifestPath(rawPath: String): String {
        val normalized = rawPath
            .replace('\\', '/')                              // Windows → Unix separators
            .replace(Regex("/+"), "/")                       // Collapse repeated slashes
            .trimStart('/')                                   // Remove leading slash
            .trim()                                           // Trim outer whitespace

        if (normalized.isBlank()) {
            throw IllegalArgumentException("Path is blank after normalization")
        }

        val segments = normalized.split("/").map { segment ->
            // Block traversal
            if (segment == ".." || segment == ".") {
                throw SecurityException("Path traversal detected: '$segment' in '$rawPath'")
            }

            segment
                .replace(Regex("[*\"<>?|:\\\\]"), "_")       // Strip illegal chars
                .trim()                                       // Trim whitespace
                .trimEnd('.')                                  // Remove trailing dots
                .ifEmpty { "_" }                              // Never leave a blank segment
        }.filter { it.isNotBlank() && it != "_" }             // Drop degenerate segments

        if (segments.isEmpty()) {
            throw IllegalArgumentException("Path is empty after sanitization: '$rawPath'")
        }

        return segments.joinToString("/")
    }

    private fun validateAndNormalizeRelativePath(relativePath: String): String {
        val normalized = relativePath
            .replace('\\', '/')
            .trim()
            .trimStart('/')

        if (normalized.isBlank()) {
            throw SecurityException("Invalid path traversal detected")
        }

        val baseDir = File(applicationContext.getExternalFilesDir(null) ?: applicationContext.filesDir, "EasyStorage")
        val canonicalBaseDir = baseDir.canonicalFile
        val targetFile = File(canonicalBaseDir, normalized)
        val canonicalTargetFile = targetFile.canonicalFile

        val safeBasePath = canonicalBaseDir.path
        val allowedPrefix = if (safeBasePath.endsWith(File.separator)) safeBasePath else "$safeBasePath${File.separator}"
        val targetPath = canonicalTargetFile.path

        // canonicalPath resolves traversal segments like "../../etc/passwd" while preserving
        // legitimate filenames such as "script..py", so only true directory escapes are blocked.
        if (targetPath != safeBasePath && !targetPath.startsWith(allowedPrefix)) {
            throw SecurityException("Invalid path traversal detected")
        }

        return canonicalTargetFile
            .relativeTo(canonicalBaseDir)
            .invariantSeparatorsPath
    }

    private fun resolveSafeDocIdFast(rootUri: Uri, path: String?): String? {
        var currentDocId = android.provider.DocumentsContract.getTreeDocumentId(rootUri) ?: return null
        val segments = runCatching { CanonicalStoragePath.parse(path.orEmpty()).segments }.getOrNull() ?: return null
        if (segments.isEmpty()) return currentDocId

        for (segment in segments) {
            if (segment == ".." || segment == ".") return null
            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, currentDocId)
            val foundId = contentResolver.query(
                childrenUri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                var id: String? = null
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == segment) {
                        id = cursor.getString(idIdx)
                        break
                    }
                }
                id
            }
            if (foundId == null) return null
            currentDocId = foundId
        }
        return currentDocId
    }

    private fun resolveSafePath(root: DocumentFile?, path: String?): DocumentFile? {
        if (root == null) return null
        // Walk from the supplied subtree, not its tree-grant ID. In particular a guest
        // path relative to Public must never restart at the selected storage root.
        return resolveFilePath(root, path.orEmpty())
    }

    private fun ensureSafePathFast(rootUri: Uri, path: String?): DocumentFile? {
        var currentDocId = android.provider.DocumentsContract.getTreeDocumentId(rootUri) ?: return null
        val segments = runCatching { CanonicalStoragePath.parse(path.orEmpty()).segments }.getOrNull() ?: return null
        if (segments.isEmpty()) {
            val targetUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, currentDocId)
            return DocumentFile.fromTreeUri(this@ServerService, targetUri)
        }

        for (segment in segments) {
            if (segment == ".." || segment == ".") return null
            val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, currentDocId)
            var foundId = contentResolver.query(
                childrenUri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                var id: String? = null
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == segment) {
                        id = cursor.getString(idIdx)
                        break
                    }
                }
                id
            }
            if (foundId == null) {
                // Must create it
                val parentUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, currentDocId)
                val newDirUri = android.provider.DocumentsContract.createDocument(contentResolver, parentUri, android.provider.DocumentsContract.Document.MIME_TYPE_DIR, segment)
                if (newDirUri == null) return null
                foundId = android.provider.DocumentsContract.getDocumentId(newDirUri)
            }
            if (foundId == null) return null
            currentDocId = foundId
        }
        val targetUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, currentDocId)
        return DocumentFile.fromTreeUri(this@ServerService, targetUri)
    }

    private fun resolveFilePath(root: DocumentFile, path: String): DocumentFile? {
        val segments = runCatching { CanonicalStoragePath.parse(path).segments }.getOrNull() ?: return null
        if (segments.isEmpty()) return root

        var current: DocumentFile = root
        for (segment in segments) {
            if (segment == "." || segment == "..") return null
            current = current.listFiles().firstOrNull { it.name == segment } ?: return null
        }

        return current
    }

    private suspend fun serveRangeRequest(
        call: io.ktor.server.application.ApplicationCall,
        file: DocumentFile,
        mimeType: String,
        fileSize: Long,
        rangeHeader: String,
        disposition: String,
        path: String,
        allowed: (String) -> Boolean
    ) {
        val range = rangeHeader.removePrefix("bytes=").split("-", limit = 2)
        val start = range.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val requestedEnd = range.getOrNull(1)?.toLongOrNull()
        val end = (requestedEnd ?: (fileSize - 1)).coerceAtMost(fileSize - 1)

        if (!rangeHeader.startsWith("bytes=") || fileSize <= 0L || start > end) {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_range"))
            return
        }

        val contentLength = end - start + 1

        call.response.header(HttpHeaders.ContentType, mimeType)
        call.response.header(HttpHeaders.ContentLength, contentLength.toString())
        call.response.header(HttpHeaders.ContentDisposition, "$disposition; filename=\"${file.name ?: "file"}\"")
        call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$fileSize")
        call.response.header(HttpHeaders.AcceptRanges, "bytes")

        call.respondOutputStream(
            contentType = ContentType.parse(mimeType),
            status = HttpStatusCode.PartialContent
        ) {
            contentResolver.openInputStream(file.uri)?.use { input ->
                var skipped = 0L
                while (skipped < start) {
                    if (!allowed(path)) throw StorageDeniedException()
                    val delta = input.skip(start - skipped)
                    if (delta <= 0L) break
                    skipped += delta
                }

                AuthorizedStorageIo.copy(input, this, path, allowed, contentLength)
            }
        }
    }

    private fun addFolderToZip(
        zip: ZipOutputStream,
        folder: DocumentFile,
        prefix: String,
        contentResolver: android.content.ContentResolver
    ) {
        folder.listFiles().forEach { child ->
            val childName = child.name ?: "unknown"
            val entryName = if (prefix.isBlank()) childName else "$prefix/$childName"

            if (child.isDirectory) {
                zip.putNextEntry(ZipEntry("$entryName/"))
                zip.closeEntry()
                addFolderToZip(zip, child, entryName, contentResolver)
            } else {
                zip.putNextEntry(ZipEntry(entryName))
                contentResolver.openInputStream(child.uri)?.use { input ->
                    val buffer = ByteArray(getBufferSize(this@ServerService))
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        zip.write(buffer, 0, bytesRead)
                    }
                }
                zip.closeEntry()
            }
        }
    }



    private fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1_073_741_824L -> String.format("%.1f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format("%.1f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }

    private fun getAvailableBytesForSafRoot(storageRootUri: Uri): Long? {
        val statPath = resolveStatFsPathForSafRoot(storageRootUri) ?: return null
        return try {
            StatFs(statPath).availableBytes
        } catch (e: Exception) {
            android.util.Log.w("UploadChunk", "Unable to read available bytes with StatFs for path=$statPath", e)
            null
        }
    }

    private fun getTotalBytesForSafRoot(storageRootUri: Uri): Long? {
        val statPath = resolveStatFsPathForSafRoot(storageRootUri) ?: return null
        return try {
            StatFs(statPath).totalBytes
        } catch (e: Exception) {
            android.util.Log.w("UploadChunk", "Unable to read total bytes with StatFs for path=$statPath", e)
            null
        }
    }

    private fun resolveStatFsPathForSafRoot(storageRootUri: Uri): String? {
        val treeDocumentId = try {
            android.provider.DocumentsContract.getTreeDocumentId(storageRootUri)
        } catch (e: Exception) {
            null
        }

        if (!treeDocumentId.isNullOrBlank()) {
            val volumeId = treeDocumentId.substringBefore(":", "primary")
            val relativePath = treeDocumentId.substringAfter(":", "")
                .trim('/')

            resolveStorageVolumeRoot(volumeId)?.let { root ->
                return if (relativePath.isBlank()) root.absolutePath else File(root, relativePath).absolutePath
            }
        }

        return storageRootUri.path?.takeIf { it.isNotBlank() }
    }

    private fun resolveStorageVolumeRoot(volumeId: String): File? {
        if (volumeId.equals("primary", ignoreCase = true)) {
            return android.os.Environment.getExternalStorageDirectory()
        }

        return try {
            val storageManager = getSystemService(Context.STORAGE_SERVICE) as android.os.storage.StorageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                storageManager.storageVolumes.firstNotNullOfOrNull { volume ->
                    if (volume.uuid.equals(volumeId, ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        volume.directory
                    } else {
                        null
                    }
                }
            } else {
                null
            }
        } catch (e: Exception) {
            android.util.Log.w("UploadChunk", "Unable to resolve storage volume root for $volumeId", e)
            null
        }
    }

    private suspend fun io.ktor.server.application.ApplicationCall.respondJson(
        success: Boolean,
        error: String? = null,
        code: String? = null,
        data: Any? = null
    ) {
        val map = mutableMapOf<String, Any?>("success" to success)
        if (error != null) map["error"] = error
        if (code != null) map["code"] = code
        if (data != null) map["data"] = data
        this.respond(map)
    }

    data class ExtractionResult(
        val filesExtracted: Int,
        val directoriesCreated: Int,
        val totalBytesWritten: Long
    )

    private fun extractTarToSaf(tarFile: File, targetDir: DocumentFile, basePath: CanonicalStoragePath, allowed: (String) -> Boolean): ExtractionResult {
        var filesCount = 0
        var dirsCount = 0
        var totalBytes = 0L

        tarFile.inputStream().buffered().use { fis ->
            TarArchiveInputStream(fis).use { tais ->
                var entry = tais.nextEntry
                while (entry != null) {
                    if (tais.canReadEntryData(entry)) {
                        val name = entry.name
                        val segments = ArchiveSafety.safeSegments(name)
                        val fullPath = (basePath.segments + segments).joinToString("/")
                        if (!allowed(fullPath)) throw StorageDeniedException()
                        require(entry.isDirectory || entry.isFile) { "Unsupported archive entry" }
                        if (entry.isDirectory) {
                            resolveOrCreatePath(targetDir, name) { if (!allowed(fullPath)) throw StorageDeniedException() }
                            dirsCount++
                        } else {
                            val parentPath = name.substringBeforeLast("/", "")
                            val fileName = name.substringAfterLast("/")
                            require(fileName.isNotBlank()) { "Archive entry has no file name" }
                            
                            val destDir = if (parentPath.isEmpty()) targetDir 
                                         else resolveOrCreatePath(targetDir, parentPath) { if (!allowed(fullPath)) throw StorageDeniedException() }
                            
                            if (destDir != null) {
                                val mimeType = MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension(fileName.substringAfterLast(".", "")) 
                                    ?: "application/octet-stream"
                                
                                if (!allowed(fullPath)) throw StorageDeniedException()
                                val newFile = destDir.createFile(mimeType, fileName)
                                if (newFile != null) {
                                    contentResolver.openOutputStream(newFile.uri)?.use { out ->
                                        totalBytes += AuthorizedStorageIo.copy(tais, out, fullPath, allowed)
                                        require(totalBytes <= ArchiveSafety.MAX_EXTRACTED_BYTES) { "Archive extraction exceeded maximum allowed size" }
                                        out.flush()
                                    }
                                    filesCount++
                                    require(filesCount <= ArchiveSafety.MAX_EXTRACTED_FILES) {
                                        "Archive extraction exceeded maximum file count"
                                    }
                                }
                            }
                        }
                    }
                    entry = tais.nextEntry
                }
            }
        }
        return ExtractionResult(filesCount, dirsCount, totalBytes)
    }

    private fun resolveOrCreatePath(root: DocumentFile, path: String, beforeIo: () -> Unit): DocumentFile? {
        var current = root
        val segments = CanonicalStoragePath.parse(path).segments
        for (segment in segments) {
            beforeIo()
            current = current.findFile(segment) ?: current.createDirectory(segment) ?: return null
        }
        return current
    }
}
