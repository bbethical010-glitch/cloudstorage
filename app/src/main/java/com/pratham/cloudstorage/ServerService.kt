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

    data class MediaToken(val path: String, val expiresAt: Long)
    private val mediaTokens = java.util.concurrent.ConcurrentHashMap<String, MediaToken>()

    private var server: ApplicationEngine? = null
    private var relayTunnelClient: RelayTunnelClient? = null
    private var uploadNotificationManager: UploadNotificationManager? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val extractionDispatcher = newSingleThreadContext("ExtractionWorker")
    private val extractionScope = CoroutineScope(extractionDispatcher + SupervisorJob())
    private val authAttempts = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val archiveChunks = ConcurrentHashMap<String, MutableList<Pair<Int, ByteArray>>>()
    private val archiveChunkTimestamps = ConcurrentHashMap<String, Long>()
    private val initializedUploads = ConcurrentHashMap.newKeySet<String>()

    // Resumable upload sessions map (uploadId -> UploadSession)
    data class UploadSession(
        val uploadId: String,
        val filename: String,
        val totalSize: Long,
        val totalChunks: Int,
        val chunkSize: Long,
        val targetPath: String,
        val partialUri: String,
        val completedChunks: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>(),
        val createdAt: Long = System.currentTimeMillis()
    )

    private val resumableUploads = ConcurrentHashMap<String, UploadSession>()

    // Share token for path-scoped public links
    data class ShareToken(
        val token: String,
        val path: String,
        val permission: String, // "READ_ONLY" | "READ_WRITE"
        val expiresAt: Long,
        val createdAt: Long = System.currentTimeMillis(),
        var accessCount: Int = 0
    )

    private val shareTokens = ConcurrentHashMap<String, ShareToken>()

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
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        uploadNotificationManager = UploadNotificationManager(this)

        // Background cleanup for stale resumable uploads older than 24 hours
        scope.launch(Dispatchers.IO) {
            while (true) {
                try {
                    kotlinx.coroutines.delay(5 * 60 * 1000L) // 5 minutes
                    val now = System.currentTimeMillis()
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

                    // Cleanup expired share tokens older than now
                    try {
                        val removed = shareTokens.entries.removeIf { (_, token) -> token.expiresAt <= now }
                        if (removed) Log.d("SharesCleanup", "Expired share tokens removed")
                    } catch (e: Exception) {
                        Log.w("SharesCleanup", "Cleanup error", e)
                    }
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

        private const val SESSION_TTL_MS = 24L * 60L * 60L * 1000L
        private val inviteRecords = java.util.concurrent.ConcurrentHashMap<String, InviteRecord>()
        private val sessionRecords = java.util.concurrent.ConcurrentHashMap<String, SessionRecord>()
        private val inviteRandom = java.security.SecureRandom()
        private val inviteAlphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray()
        private val gson = com.google.gson.Gson()

        sealed class SessionStatus {
            data class Valid(val record: SessionRecord) : SessionStatus()
            object Expired : SessionStatus()
            object Invalid : SessionStatus()
        }

        fun loadSessionsFromPrefs(context: Context) {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            val json = prefs.getString("role_sessions", null)
            if (!json.isNullOrBlank()) {
                try {
                    val type = object : com.google.gson.reflect.TypeToken<Map<String, SessionRecord>>() {}.type
                    val map: Map<String, SessionRecord> = gson.fromJson(json, type) ?: emptyMap()
                    
                    val now = System.currentTimeMillis()
                    map.forEach { (tokenHash, record) ->
                        if (record.expiresAt > now) {
                            sessionRecords[tokenHash] = record
                        }
                    }
                } catch (e: Exception) {
                    Log.e("ServerService", "Failed to load sessions: ${e.message}")
                }
            }
        }

        private fun saveSessionsToPrefs(context: Context) {
            val prefs = context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE)
            try {
                prefs.edit().putString("role_sessions", gson.toJson(sessionRecords)).apply()
            } catch (e: Exception) {
                Log.e("ServerService", "Failed to save sessions: ${e.message}")
            }
        }

        fun createInvite(role: VaultRole, expiryHours: Int = 24): InviteRecord {
            cleanupInvites()
            var code: String
            do {
                code = buildString {
                    repeat(16) {
                        append(inviteAlphabet[inviteRandom.nextInt(inviteAlphabet.size)])
                    }
                }
            } while (inviteRecords.containsKey(code))

            val now = System.currentTimeMillis()
            val redemptionLimit = when (role) {
                VaultRole.Manager, VaultRole.Owner -> 1
                else -> Int.MAX_VALUE
            }
            val record = InviteRecord(
                code = code,
                role = role.roleName,
                createdAt = now,
                expiresAt = now + expiryHours.coerceAtLeast(1) * 60L * 60L * 1000L,
                redemptionLimit = redemptionLimit
            )
            inviteRecords[code] = record
            return record
        }

        fun listActiveInvites(): List<InviteRecord> {
            cleanupInvites()
            return inviteRecords.values.sortedByDescending { it.createdAt }
        }

        fun revokeInvite(code: String): Boolean = inviteRecords.remove(code) != null

        private fun cleanupInvites() {
            val now = System.currentTimeMillis()
            inviteRecords.entries.removeIf { (_, invite) ->
                invite.expiresAt <= now
            }
        }

        private fun newSessionToken(): String {
            val bytes = ByteArray(32)
            inviteRandom.nextBytes(bytes)
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /**
         * Emit an activity event to both the shared flow and the ring buffer.
         */
        fun emitActivity(action: String, fileName: String, actor: String, details: String = "") {
            val event = ActivityEvent(action = action, fileName = fileName, actor = actor, details = details)
            activityHistory.add(event)
            activityEventsFlow.tryEmit(event)
        }

        fun issueRoleSession(role: VaultRole, displayName: String = "Guest", existingToken: String? = null, context: Context): String {
            val token = existingToken ?: newSessionToken()
            val now = System.currentTimeMillis()
            val tokenHash = NodeSecurity.hashToken(token)
            sessionRecords[tokenHash] = SessionRecord(
                tokenHash = tokenHash,
                role = role.roleName,
                createdAt = now,
                expiresAt = now + SESSION_TTL_MS,
                displayName = displayName.ifBlank { role.roleName.lowercase() }
            )
            saveSessionsToPrefs(context)
            return token
        }

        fun checkRoleSession(token: String?, context: Context): SessionStatus {
            if (token.isNullOrBlank()) return SessionStatus.Invalid
            val tokenHash = NodeSecurity.hashToken(token)
            val record = sessionRecords[tokenHash] ?: return SessionStatus.Invalid
            if (record.expiresAt <= System.currentTimeMillis()) {
                sessionRecords.remove(tokenHash)
                saveSessionsToPrefs(context)
                return SessionStatus.Expired
            }
            return SessionStatus.Valid(record)
        }
    }

    private val activeSanitizationMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        loadSessionsFromPrefs(this)
        when (intent?.action) {
            ACTION_START_SERVER -> {
                val uri = intent.getStringExtra(EXTRA_URI)?.let(Uri::parse)
                val shareCode = intent.getStringExtra(EXTRA_SHARE_CODE).orEmpty()
                val relayBaseUrl = intent.getStringExtra(EXTRA_RELAY_BASE_URL).orEmpty()
                val consolePassword = intent.getStringExtra(EXTRA_CONSOLE_PASSWORD)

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
                        Log.e("ServerService", "URI permission revoked for $uri")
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
                    Log.e("ServerService", "Invalid URI: $uri", e)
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

                startForegroundNode(uri, shareCode, relayBaseUrl, consolePassword)
            }

            ACTION_STOP_SERVER -> stopServer()
        }
        return START_STICKY
    }

    private fun startForegroundNode(rootUri: Uri, shareCode: String, relayBaseUrl: String, consolePassword: String?) {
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
        startKtorServer(rootUri, shareCode, relayBaseUrl, consolePassword)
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
                    )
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

    private fun startKtorServer(rootUri: Uri, shareCode: String, relayBaseUrl: String, consolePassword: String?) {
        if (server != null) return

        UploadNotificationManager.updateNodeStatus(NodeStatus.STARTING)
        scope.launch {
            server = embeddedServer(Netty, host = "127.0.0.1", port = DEFAULT_PORT, configure = {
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
                        android.util.Log.e("Ktor", "Unhandled exception: ${cause::class.simpleName}", cause)
                        call.respond(
                            HttpStatusCode.InternalServerError,
                            mapOf(
                                "success" to false,
                                "error" to (cause::class.simpleName ?: "UnknownError"),
                                "message" to (cause.message ?: "An unexpected error occurred"),
                                "path" to call.request.uri
                            )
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

                    fun io.ktor.server.application.ApplicationCall.extractSessionToken(): String? {
                        val headerToken = request.headers["Authorization"]?.removePrefix("Bearer ")?.trim()
                            ?: request.headers["X-Session-Token"]?.trim()
                        return headerToken?.takeIf { it.isNotBlank() }
                    }

                    fun io.ktor.server.application.ApplicationCall.getSessionStatus(): SessionStatus {
                        val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                        val accountExists = NodeSecurity.hasAccount(prefs)
                        val providedToken = extractSessionToken()

                        val roleStatus = checkRoleSession(providedToken, this@ServerService)
                        if (roleStatus is SessionStatus.Valid) {
                            response.header("X-Vault-Role", roleStatus.record.role)
                            return roleStatus
                        } else if (roleStatus is SessionStatus.Expired) {
                            return roleStatus
                        }

                        if (accountExists && NodeSecurity.isValidSessionToken(prefs, providedToken)) {
                            val record = SessionRecord(
                                tokenHash = NodeSecurity.hashToken(providedToken ?: ""),
                                role = VaultRole.Owner.roleName,
                                createdAt = System.currentTimeMillis(),
                                expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L,
                                displayName = NodeSecurity.getStoredUsername(prefs) ?: "Owner"
                            )
                            response.header("X-Vault-Role", record.role)
                            return SessionStatus.Valid(record)
                        }

                        // Emergency fallback for console password access - TODO: Remove before production deployment
                        // This is a timing-attack-vulnerable comparison that exists solely for emergency access
                        // Use constant-time comparison to prevent timing attacks
                        if (!consolePassword.isNullOrBlank() && MessageDigest.isEqual((providedToken ?: "").toByteArray(), consolePassword.toByteArray())) {
                            val record = SessionRecord(
                                tokenHash = NodeSecurity.hashToken(providedToken ?: ""),
                                role = VaultRole.Owner.roleName,
                                createdAt = System.currentTimeMillis(),
                                expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L,
                                displayName = "Owner"
                            )
                            response.header("X-Vault-Role", record.role)
                            return SessionStatus.Valid(record)
                        }

                        // Fail closed until the mandatory node account exists.
                        return SessionStatus.Invalid
                }

                    fun io.ktor.server.application.ApplicationCall.hasValidAuth(): Boolean {
                        return getSessionStatus() is SessionStatus.Valid
                    }

                    fun io.ktor.server.application.ApplicationCall.getCallerProfileId(): String {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Valid) {
                            val raw = status.record.displayName
                            return Regex("[^a-z0-9]").replace(raw.lowercase(), "_")
                        }
                        return "guest"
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

                        // Check X-Peer-Id header for connected peer role lookup
                        val peerId = request.headers["X-Peer-Id"]?.trim()
                        if (!peerId.isNullOrBlank()) {
                            val peers = connectedPeersFlow.value
                            val peer = peers.find { it.browserId == peerId }
                            if (peer != null) return PeerRole.normalize(peer.role)
                        }

                        // Default: viewer (most restrictive)
                        return VaultRole.Viewer.roleName
                    }

                    suspend fun io.ktor.server.application.ApplicationCall.isPathAllowedForUser(path: String): Boolean {
                        val role = VaultRole.fromName(getCallerRole())
                        if (role == VaultRole.Owner) return true
                        val normalizedPath = path.lowercase()
                        if (normalizedPath.startsWith("/private/") || normalizedPath.startsWith("/workspace/")) {
                            val segments = path.trim('/').split('/')
                            if (segments.size >= 2) {
                                val ownerProfileId = segments[1]
                                return ownerProfileId.lowercase() == getCallerProfileId()
                            }
                            return false // If they just list "/Workspace", maybe allow it but only show their folder? Let's say false if no profileId in path.
                        }
                        return true
                    }



                    suspend fun io.ktor.server.application.ApplicationCall.requirePermission(requiredPermission: VaultPermission): Boolean {
                        val status = getSessionStatus()
                        if (status is SessionStatus.Expired) {
                            val diag = mapOf("endpoint" to request.path(), "sessionId" to extractSessionToken()?.takeLast(4), "activeSessionExists" to true)
                            println("AUTH_FAIL: " + gson.toJson(diag))
                            respond(HttpStatusCode.Gone, mapOf("error" to "SESSION_EXPIRED"))
                            return false
                        }
                        if (status !is SessionStatus.Valid) {
                            val diag = mapOf("endpoint" to request.path(), "sessionId" to extractSessionToken()?.takeLast(4), "activeSessionExists" to false)
                            println("AUTH_FAIL: " + gson.toJson(diag))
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

                    fun io.ktor.server.application.ApplicationCall.getActorName(): String {
                        // Check X-Actor-Name header first (set by web console)
                        val explicitName = request.headers["X-Actor-Name"]?.trim()
                        if (!explicitName.isNullOrBlank()) return explicitName

                        // Check X-Peer-Id header for connected peer display name
                        val peerId = request.headers["X-Peer-Id"]?.trim()
                        if (!peerId.isNullOrBlank()) {
                            val peer = connectedPeersFlow.value.find { it.browserId == peerId }
                            if (peer != null) return peer.displayName
                        }

                        // Default to Admin
                        return "Admin"
                    }

                    val routePermissions = mapOf(
                        Pair(HttpMethod.Get,    "/api/media/token")     to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Get,    "/api/status")          to VaultPermission.BROWSE,
                        Pair(HttpMethod.Get,    "/api/peers")           to VaultPermission.BROWSE,
                        Pair(HttpMethod.Get,    "/api/activity")        to VaultPermission.BROWSE,
                        Pair(HttpMethod.Get,    "/api/storage")         to VaultPermission.BROWSE,
                        Pair(HttpMethod.Get,    "/api/files")           to VaultPermission.BROWSE,
                        Pair(HttpMethod.Get,    "/api/file-content")    to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Get,    "/api/trash")           to VaultPermission.BROWSE,
                        Pair(HttpMethod.Post,   "/api/folder")          to VaultPermission.CREATE_FOLDER,
                        Pair(HttpMethod.Post,   "/api/mkdir")           to VaultPermission.CREATE_FOLDER,
                        Pair(HttpMethod.Post,   "/api/rename")          to VaultPermission.RENAME,
                        Pair(HttpMethod.Post,   "/api/delete")          to VaultPermission.DELETE,
                        Pair(HttpMethod.Delete, "/api/delete")          to VaultPermission.DELETE,
                        Pair(HttpMethod.Post,   "/api/folder_delete")   to VaultPermission.DELETE,
                        Pair(HttpMethod.Get,    "/api/download")        to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Get,    "/api/download-folder") to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Get,    "/api/download_folder") to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Get,    "/api/download_bulk")   to VaultPermission.DOWNLOAD,
                        Pair(HttpMethod.Post,   "/api/folder_manifest") to VaultPermission.UPLOAD,
                        Pair(HttpMethod.Post,   "/api/folder_complete") to VaultPermission.UPLOAD,
                        Pair(HttpMethod.Post,   "/api/upload/archive")  to VaultPermission.UPLOAD,
                        Pair(HttpMethod.Post,   "/api/upload/archive/chunk") to VaultPermission.UPLOAD,
                        Pair(HttpMethod.Post,   "/api/upload_chunk")    to VaultPermission.UPLOAD,
                        Pair(HttpMethod.Post,   "/api/upload_complete") to VaultPermission.UPLOAD
                    )

                    intercept(ApplicationCallPipeline.Call) {
                        val path = call.request.path()
                        if (path.startsWith("/api/auth/verify") || 
                            path.startsWith("/api/auth/redeem-invite") || 
                            path.startsWith("/api/auth/login") ||
                            path.startsWith("/api/auth/signup") ||
                            path.startsWith("/api/auth/status") ||
                            path == "/api/status" || 
                            path == "/api/health") {
                            return@intercept
                        }

                        // mediaToken bypass for /api/file-content
                        if (path == "/api/file-content") {
                            val token = call.request.queryParameters["token"]
                            val requestedPath = call.request.queryParameters["path"] ?: call.request.queryParameters["relativePath"]
                            if (!token.isNullOrBlank() && !requestedPath.isNullOrBlank()) {
                                val mediaToken = mediaTokens[token]
                                if (mediaToken != null && System.currentTimeMillis() < mediaToken.expiresAt && mediaToken.path == requestedPath) {
                                    return@intercept // Valid media token, bypass permission check
                                }
                            }
                        }

                        var requiredPermission: VaultPermission? = routePermissions[Pair(call.request.local.method, path)]

                        if (path == "/api/bulk_action" && call.request.local.method == HttpMethod.Post) {
                            try {
                                val jsonStr = call.receiveText()
                                val json = org.json.JSONObject(jsonStr)
                                val action = json.optString("action")
                                requiredPermission = if (action == "delete") VaultPermission.DELETE else VaultPermission.RENAME
                            } catch (e: Exception) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Invalid JSON"))
                                return@intercept finish()
                            }
                        }

                        if (requiredPermission != null) {
                            if (!call.requirePermission(requiredPermission)) {
                                return@intercept finish()
                            }
                        }
                    }

                    route("/api") {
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
                                val filename = obj.optString("filename", "").trim()
                                val totalSize = obj.optLong("totalSize", -1L)
                                val totalChunks = obj.optInt("totalChunks", -1)
                                val chunkSize = obj.optLong("chunkSize", -1L)
                                val targetPath = obj.optString("targetPath", "").trim()

                                if (filename.isBlank() || totalSize <= 0 || totalChunks <= 0 || chunkSize <= 0 || targetPath.isBlank()) {
                                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_fields"))
                                }

                                val uploadId = java.util.UUID.randomUUID().toString()
                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                                if (root == null) return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))

                                val partialName = ".partial_${'$'}uploadId_${'$'}filename"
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
                                    partialUri = partial.uri.toString()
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
                            val session = resumableUploads.remove(uploadId) ?: return@delete call.respond(HttpStatusCode.NotFound, mapOf("error" to "session_not_found"))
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
                                val rootUriStr = obj.optString("rootUri", "").takeIf { it.isNotBlank() }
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
                                val (results, total) = searchIndexManager.search(sq)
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
                            } catch (e: Exception) {
                                Log.e("SearchAPI", "search error", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "search_failed"))
                            }
                        }

                        // POST /api/shares -> create a new share token (Owner/Manager only)
                        post("/shares") {
                            // Require Owner or Manager
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner && callerRole != VaultRole.Manager) {
                                return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }

                            val body = call.receiveText().ifBlank { "{}" }
                            try {
                                val obj = org.json.JSONObject(body)
                                val path = obj.optString("path", "").trim()
                                if (!call.isPathAllowedForUser(path)) {
                                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Path not allowed"))
                                    return@post
                                }
                                val permission = when (obj.optString("permission", "read_only").lowercase()) {
                                    "read_write" -> "READ_WRITE"
                                    else -> "READ_ONLY"
                                }
                                val expiresInHours = obj.optInt("expiresInHours", 24).coerceAtLeast(1)

                                if (path.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))

                                val bytes = ByteArray(32)
                                java.security.SecureRandom().nextBytes(bytes)
                                val token = bytes.joinToString("") { String.format("%02x", it) }
                                val now = System.currentTimeMillis()
                                val expiresAt = now + expiresInHours * 60L * 60L * 1000L

                                val st = ShareToken(token = token, path = path, permission = permission, expiresAt = expiresAt, createdAt = now)
                                shareTokens[token] = st

                                // Try to derive a friendly public URL from request Origin or Host, fallback to local access URL
                                val originHeader = (call.request.headers["Origin"] ?: call.request.headers["Referer"])?.let { r ->
                                    // If Referer contains full URL, extract origin
                                    try { val u = java.net.URL(r); "${'$'}{u.protocol}://${'$'}{u.host}${if (u.port != -1) ":${'$'}{u.port}" else ""}" } catch (_: Exception) { null }
                                } ?: run {
                                    val host = call.request.headers["Host"] ?: ""
                                    if (host.isNotBlank()) "http://$host" else (buildLocalAccessUrl(DEFAULT_PORT) ?: NodeUrlBuilder.buildRelayBrowserUrl(""))
                                }

                                val shareUrl = "${originHeader}/#/share/${token}"

                                call.respond(mapOf("token" to token, "shareUrl" to shareUrl, "expiresAt" to expiresAt, "permission" to permission))
                                AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.SHARE_CREATED, path = path, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                            } catch (e: Exception) {
                                Log.e("SharesAPI", "create share error", e)
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
                            }
                        }

                        // GET /api/shares -> list active shares (Owner/Manager only)
                        get("/shares") {
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner && callerRole != VaultRole.Manager) {
                                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }
                            val list = shareTokens.values.map { st ->
                                mapOf(
                                    "preview" to st.token.take(8),
                                    "path" to st.path,
                                    "permission" to st.permission,
                                    "createdAt" to st.createdAt,
                                    "expiresAt" to st.expiresAt,
                                    "accessCount" to st.accessCount
                                )
                            }
                            call.respond(mapOf("shares" to list))
                        }

                        // DELETE /api/shares/{token} -> revoke
                        delete("/shares/{token}") {
                            val callerRole = VaultRole.fromName(call.getCallerRole())
                            if (callerRole != VaultRole.Owner && callerRole != VaultRole.Manager) {
                                return@delete call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                            }
                            val token = call.parameters["token"].orEmpty()
                            if (token.isBlank()) return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_token"))
                            val removed = shareTokens.remove(token) != null
                            call.respond(mapOf("revoked" to removed))
                            AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.SHARE_REVOKED, path = token, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                        }

                        // Public share access: list files (no session required)
                        get("/share/{token}/files") {
                            val token = call.parameters["token"].orEmpty()
                            val st = shareTokens[token] ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "token_not_found"))
                            val now = System.currentTimeMillis()
                            if (st.expiresAt <= now) return@get call.respond(HttpStatusCode.Gone, mapOf("error" to "token_expired"))
                            // Increment access count
                            st.accessCount = st.accessCount + 1

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                            val target = resolveSafePath(root, st.path) ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "path_not_found"))

                            val items = target.listFiles().mapNotNull { f ->
                                val name = f.name ?: return@mapNotNull null
                                mapOf(
                                    "name" to name,
                                    "isDirectory" to f.isDirectory,
                                    "size" to f.length(),
                                    "lastModified" to f.lastModified(),
                                    "path" to if (st.path.trimEnd('/') == "/") name else "${st.path.trimEnd('/')}/${name}"
                                )
                            }
                            call.respond(mapOf("path" to st.path, "permission" to st.permission, "items" to items))
                        }

                        // Public share download
                        get("/share/{token}/download") {
                            val token = call.parameters["token"].orEmpty()
                            val st = shareTokens[token] ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "token_not_found"))
                            val now = System.currentTimeMillis()
                            if (st.expiresAt <= now) return@get call.respond(HttpStatusCode.Gone, mapOf("error" to "token_expired"))

                            val reqPath = call.request.queryParameters["path"]?.trim() ?: st.path
                            // Ensure requested path is within scope
                            if (!reqPath.startsWith(st.path.trimEnd('/'))) {
                                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "path_out_of_scope"))
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                            val target = resolveFilePath(root, reqPath) ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "not_found"))
                            if (target.isDirectory) return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "is_directory"))

                            try {
                                val mime = contentResolver.getType(target.uri) ?: "application/octet-stream"
                                val fileName = target.name ?: "file"
                                val input = contentResolver.openInputStream(target.uri)
                                if (input == null) return@get call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "read_failed"))
                                st.accessCount = st.accessCount + 1
                                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"${fileName}\"")
                                call.respondOutputStream(contentType = ContentType.parse(mime), status = HttpStatusCode.OK) {
                                    input.use { it.copyTo(this) }
                                }
                                emitActivity("share_download", target.name ?: fileName, "PublicShare")
                            } catch (e: Exception) {
                                Log.e("SharesAPI", "download error", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "download_failed"))
                            }
                        }

                        // Public share upload (only if token has READ_WRITE)
                        post("/share/{token}/upload") {
                            val token = call.parameters["token"].orEmpty()
                            val st = shareTokens[token] ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "token_not_found"))
                            val now = System.currentTimeMillis()
                            if (st.expiresAt <= now) return@post call.respond(HttpStatusCode.Gone, mapOf("error" to "token_expired"))
                            if (st.permission != "READ_WRITE") return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "permission_denied"))

                            try {
                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                                val targetDir = resolveSafePath(root, st.path) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "path_not_found"))

                                // Expecting single file body (binary). Use receiveChannel to stream.
                                val input = call.receiveChannel().toInputStream()
                                val fileName = call.request.queryParameters["filename"] ?: "upload_${System.currentTimeMillis()}"
                                val created = targetDir.createFile("application/octet-stream", fileName)
                                if (created == null) return@post call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "create_failed"))

                                contentResolver.openFileDescriptor(created.uri, "w")?.use { pfd ->
                                    val out = java.io.FileOutputStream(pfd.fileDescriptor)
                                    input.use { inp -> inp.copyTo(out) }
                                    out.flush()
                                }
                                st.accessCount = st.accessCount + 1
                                emitActivity("share_upload", fileName, "PublicShare")
                                call.respond(mapOf("success" to true))
                            } catch (e: Exception) {
                                Log.e("SharesAPI", "upload error", e)
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "upload_failed"))
                            }
                        }

                        route("/auth") {
                            get("/status") {
                                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                                val hasAccount = NodeSecurity.hasAccount(prefs)
                                call.respondText("{\"hasAccount\": $hasAccount}", ContentType.Application.Json)
                            }

                            post("/signup") {
                                if (!isAuthAttemptAllowed(call)) {
                                    call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Too many authentication attempts"))
                                    return@post
                                }
                                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                                if (NodeSecurity.hasAccount(prefs)) {
                                    return@post call.respond(HttpStatusCode.Forbidden, "{\"error\": \"Account exists\"}")
                                }

                                val jsonStr = call.receiveText()
                                if (jsonStr.isBlank()) return@post call.respond(HttpStatusCode.BadRequest)

                                val obj = org.json.JSONObject(jsonStr)
                                val username = obj.optString("username", "").trim().lowercase()
                                val password = obj.optString("password", "")

                                if (username.isBlank() || password.isBlank()) {
                                    return@post call.respond(HttpStatusCode.BadRequest, "{\"error\": \"Missing username or password\"}")
                                }

                                val token = NodeSecurity.storePassword(prefs, username, password)
                                issueRoleSession(VaultRole.Owner, username, token, this@ServerService)
                                // Fix 2: Emit activity for signup
                                emitActivity("signup", "", username.ifBlank { "Admin" })
                                call.response.header("X-Vault-Role", VaultRole.Owner.roleName)
                                call.respond(mapOf("token" to token, "role" to VaultRole.Owner.roleName))
                            }

                            post("/login") {
                                if (!isAuthAttemptAllowed(call)) {
                                    call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Too many authentication attempts"))
                                    return@post
                                }
                                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)

                                if (!NodeSecurity.hasAccount(prefs) || prefs.getString("username", null) == null) {
                                    return@post call.respond(HttpStatusCode.NotFound, "{\"error\": \"No account\"}")
                                }

                                val jsonStr = call.receiveText()
                                if (jsonStr.isBlank()) return@post call.respond(HttpStatusCode.BadRequest)

                                try {
                                    val obj = org.json.JSONObject(jsonStr)
                                    val username = obj.optString("username", "").trim().lowercase()
                                    val password = obj.optString("password", "")

                                    if (NodeSecurity.verifyPasswordAndUpgradeIfNeeded(prefs, username, password)) {
                                        val token = NodeSecurity.issueSessionToken(prefs)
                                        issueRoleSession(VaultRole.Owner, username, token, this@ServerService)
                                        // Fix 2: Emit activity for login
                                        emitActivity("login", "", username.ifBlank { "Unknown" })
                                        call.response.header("X-Vault-Role", VaultRole.Owner.roleName)
                                        call.respond(mapOf("token" to token, "role" to VaultRole.Owner.roleName))
                                        AuditLogger.emit(AuditEvent(actor = token.take(8), action = AuditAction.LOGIN_SUCCESS, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                                    } else {
                                        call.respond(HttpStatusCode.Unauthorized, "{\"error\": \"Invalid credentials\"}")
                                        AuditLogger.emit(AuditEvent(actor = "system", action = AuditAction.LOGIN_FAILURE, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.FAILURE))
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("ServerService", "Error parsing login payload", e)
                                    call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "internal_error", "details" to e.message))
                                }
                            }

                            post("/verify") {
                                try {
                                    if (!isAuthAttemptAllowed(call)) {
                                        call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Too many attempts"))
                                        return@post
                                    }
                                    val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)

                                    if (!NodeSecurity.hasAccount(prefs) || prefs.getString("username", null) == null) {
                                        return@post call.respond(HttpStatusCode.NotFound, "{\"error\": \"No account\"}")
                                    }

                                    val jsonStr = call.receiveText()
                                    if (jsonStr.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, "{\"error\": \"Empty request body\"}")

                                    val obj = org.json.JSONObject(jsonStr)
                                    val username = obj.optString("username", "").trim().lowercase()
                                    val password = obj.optString("password", "")
                                    val tokenAttempt = obj.optString("token", "")

                                    val isValid = if (tokenAttempt.isNotBlank()) {
                                        NodeSecurity.isValidSessionToken(prefs, tokenAttempt)
                                    } else {
                                        NodeSecurity.verifyPasswordAndUpgradeIfNeeded(prefs, username, password)
                                    }

                                    if (isValid) {
                                        val token = NodeSecurity.issueSessionToken(prefs)
                                        issueRoleSession(VaultRole.Owner, username, token, this@ServerService)
                                        call.response.header("X-Vault-Role", VaultRole.Owner.roleName)
                                        call.respond(mapOf("token" to token, "role" to VaultRole.Owner.roleName, "username" to username))
                                        AuditLogger.emit(AuditEvent(actor = token.take(8), action = AuditAction.LOGIN_SUCCESS, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                                    } else {
                                        call.respond(HttpStatusCode.Unauthorized, "{\"error\": \"Invalid credentials\"}")
                                        AuditLogger.emit(AuditEvent(actor = "system", action = AuditAction.LOGIN_FAILURE, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.FAILURE))
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("AUTH", "Exception in /api/auth/verify: ${e.message}", e)
                                    call.respond(HttpStatusCode.InternalServerError, mapOf(
                                        "error" to "auth_error",
                                        "details" to (e.message ?: "Unknown error in verify handler")
                                    ))
                                }
                            }

                            post("/create-invite") {
                                if (!call.hasValidAuth()) return@post call.respond(HttpStatusCode.Unauthorized)
                                if (VaultRole.fromName(call.getCallerRole()) != VaultRole.Owner) {
                                    return@post call.respond(HttpStatusCode.Forbidden, mapOf(
                                        "error" to "PERMISSION_DENIED",
                                        "requiredPermission" to "OWNER",
                                        "yourRole" to call.getCallerRole()
                                    ))
                                }

                                val jsonStr = call.receiveText()
                                val obj = if (jsonStr.isBlank()) org.json.JSONObject() else org.json.JSONObject(jsonStr)
                                val role = VaultRole.fromName(obj.optString("role", VaultRole.Viewer.roleName))
                                val expiryHours = obj.optInt("expiryHours", 24).coerceAtLeast(1)
                                val invite = createInvite(role, expiryHours)
                                call.respond(mapOf(
                                    "inviteCode" to invite.code,
                                    "code" to invite.code,
                                    "role" to invite.role,
                                    "createdAt" to invite.createdAt,
                                    "expiresAt" to invite.expiresAt,
                                    "redemptionLimit" to invite.redemptionLimit,
                                    "redemptionCount" to invite.redemptionCount
                                ))
                            }

                            get("/invite/{code}") {
                                val code = call.parameters["code"].orEmpty()
                                val invite = inviteRecords[code]
                                    ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "INVITE_NOT_FOUND"))
                                if (invite.expiresAt <= System.currentTimeMillis()) {
                                    return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "INVITE_EXPIRED"))
                                }
                                call.respond(mapOf(
                                    "role" to invite.role,
                                    "expiresAt" to invite.expiresAt,
                                    "redemptionLimit" to invite.redemptionLimit,
                                    "redemptionCount" to invite.redemptionCount
                                ))
                            }

                            post("/redeem-invite") {
                                if (!isAuthAttemptAllowed(call)) {
                                    return@post call.respond(HttpStatusCode.TooManyRequests, mapOf(
                                        "error" to "too_many_attempts",
                                        "retryAfterSeconds" to 60
                                    ))
                                }
                                val jsonStr = call.receiveText()
                                if (jsonStr.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_body"))
                                val obj = org.json.JSONObject(jsonStr)
                                val code = obj.optString("inviteCode", obj.optString("invite", "")).trim()
                                val displayName = obj.optString("displayName", obj.optString("name", "Guest")).trim().ifBlank { "Guest" }
                                val inviteResult: InviteRecord?
                                var token = ""
                                var errorStatus: io.ktor.http.HttpStatusCode? = null
                                var errorMsg = ""
                                
                                synchronized(inviteRecords) {
                                    val currentInvite = inviteRecords[code]
                                    if (currentInvite == null) {
                                        errorStatus = HttpStatusCode.Unauthorized
                                        errorMsg = "INVITE_NOT_FOUND"
                                        inviteResult = null
                                    } else {
                                        val now = System.currentTimeMillis()
                                        if (currentInvite.expiresAt <= now) {
                                            errorStatus = HttpStatusCode.Unauthorized
                                            errorMsg = "INVITE_EXPIRED"
                                            inviteResult = currentInvite
                                        } else if (currentInvite.redemptionCount >= currentInvite.redemptionLimit) {
                                            errorStatus = HttpStatusCode.Unauthorized
                                            errorMsg = "INVITE_ALREADY_USED"
                                            inviteResult = currentInvite
                                        } else {
                                            token = issueRoleSession(VaultRole.fromName(currentInvite.role), displayName, null, this@ServerService)
                                            currentInvite.redemptionCount += 1
                                            if (currentInvite.redemptionCount >= currentInvite.redemptionLimit) {
                                                inviteRecords[code] = currentInvite
                                            }
                                            inviteResult = currentInvite
                                        }
                                    }
                                }
                                
                                if (errorStatus != null) {
                                    if (errorMsg == "INVITE_EXPIRED") {
                                        revokeInvite(code)
                                    }
                                    return@post call.respond(errorStatus!!, mapOf("error" to errorMsg))
                                }
                                val invite = inviteResult!!
                                emitActivity("invite_redeemed", invite.role, displayName)
                                call.response.header("X-Vault-Role", invite.role)
                                call.respond(mapOf(
                                    "token" to token,
                                    "role" to invite.role,
                                    "username" to displayName
                                ))
                            }

                            get("/invites") {
                                if (!call.hasValidAuth()) return@get call.respond(HttpStatusCode.Unauthorized)
                                if (VaultRole.fromName(call.getCallerRole()) != VaultRole.Owner) {
                                    return@get call.respond(HttpStatusCode.Forbidden, mapOf(
                                        "error" to "PERMISSION_DENIED",
                                        "requiredPermission" to "OWNER",
                                        "yourRole" to call.getCallerRole()
                                    ))
                                }
                                call.respond(mapOf("invites" to listActiveInvites().map { invite ->
                                    mapOf(
                                        "code" to invite.code,
                                        "role" to invite.role,
                                        "createdAt" to invite.createdAt,
                                        "expiresAt" to invite.expiresAt,
                                        "redemptionCount" to invite.redemptionCount,
                                        "redemptionLimit" to invite.redemptionLimit,
                                        "singleUse" to invite.isSingleUse
                                    )
                                }))
                            }

                            delete("/invites/{code}") {
                                if (!call.hasValidAuth()) return@delete call.respond(HttpStatusCode.Unauthorized)
                                if (VaultRole.fromName(call.getCallerRole()) != VaultRole.Owner) {
                                    return@delete call.respond(HttpStatusCode.Forbidden, mapOf(
                                        "error" to "PERMISSION_DENIED",
                                        "requiredPermission" to "OWNER",
                                        "yourRole" to call.getCallerRole()
                                    ))
                                }
                                val code = call.parameters["code"].orEmpty()
                                if (revokeInvite(code)) {
                                    call.respond(mapOf("success" to true))
                                } else {
                                    call.respond(HttpStatusCode.NotFound, mapOf("error" to "INVITE_NOT_FOUND"))
                                }
                            }

                            post("/logout") {
                                val prefs = getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE)
                                NodeSecurity.clearSession(prefs)
                                call.respond(HttpStatusCode.OK)
                            }

                            get("/me") {
                                val status = call.getSessionStatus()
                                if (status is SessionStatus.Valid) {
                                    call.respond(mapOf(
                                        "role" to status.record.role,
                                        "displayName" to status.record.displayName,
                                        "profileId" to call.getCallerProfileId(),
                                        "permissions" to VaultRole.fromName(status.record.role).permissions.map { it.name }
                                    ))
                                } else {
                                    call.respond(HttpStatusCode.Unauthorized)
                                }
                            }
                        }

                        get("/media/token") {
                            val path = call.request.queryParameters["path"]
                            if (path.isNullOrBlank()) {
                                return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
                            }
                            
                            val token = java.util.UUID.randomUUID().toString()
                            // Token valid for 1 hour
                            mediaTokens[token] = MediaToken(path, System.currentTimeMillis() + 3600_000)
                            
                            // Cleanup expired tokens
                            val now = System.currentTimeMillis()
                            mediaTokens.entries.removeIf { it.value.expiresAt < now }
                            
                            call.respond(mapOf("token" to token, "path" to path))
                        }

                        get("/status") {
                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri)
                            if (root != null && root.canRead()) {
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

                            emitActivity("role_change", updatedPeer.displayName, call.getActorName(), "Role changed to $newRole")

                            call.respond(mapOf("success" to true, "browserId" to browserId, "role" to newRole, "displayName" to updatedPeer.displayName))
                        }

                        // ── Activity Feed Endpoint ───────────────────────────
                        get("/activity") {
                            val events = activityHistory.getAll().map { event ->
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

                                val subPath = call.request.queryParameters["path"]?.takeIf { it.isNotBlank() }
                                val targetDir = if (subPath != null) {
                                    if (subPath.contains("..")) return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
                                    resolveSafePath(publicDir, subPath)
                                        ?: return@get call.respond(HttpStatusCode.NotFound)
                                } else {
                                    publicDir
                                }

                                val items = targetDir.listFiles().mapNotNull { f ->
                                    val name = f.name ?: return@mapNotNull null
                                    mapOf(
                                        "name" to name,
                                        "type" to if (f.isDirectory) "folder" else "file",
                                        "size" to f.length(),
                                        "lastModified" to f.lastModified()
                                    )
                                }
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
                            
                            android.util.Log.d("API_FILES_DEBUG", "GET /files: path=$path (rawPath=$rawPath), limit=$limit, offset=$offset, q=$q")
                            println("API_FILES_DEBUG: GET /files: path=$path (rawPath=$rawPath), limit=$limit, offset=$offset, q=$q")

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

                                if (requestedPath.contains("..")) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
                                    return@get
                                }

                                android.util.Log.d("FileContent", "Serving file: $requestedPath")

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
                                    serveRangeRequest(call, targetFile, mimeType, fileSize, rangeHeader, disposition)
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
                                            while (input.read(buffer).also { bytesRead = it } != -1) {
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

                            val newDir = targetDir.createDirectory(name)
                            if (newDir != null) {
                                emitActivity("create_folder", name, actor)
                                call.respond(HttpStatusCode.OK, "Created")
                                AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.FOLDER_CREATE, path = name, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
                            } else call.respond(HttpStatusCode.InternalServerError, "Failed")
                        }

                        post("/mkdir") {
                            val actor = call.getActorName()
                            val params = call.receiveParameters()
                            val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
                            val name = params["name"] ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing name")

                            if (!call.isPathAllowedForUser(path)) {
                                call.respond(HttpStatusCode.Forbidden, "Path not allowed")
                                return@post
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val newDir = targetDir.createDirectory(name)
                            if (newDir != null) {
                                emitActivity("create_folder", name, actor)
                                call.respond(HttpStatusCode.OK, "Created")
                                AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.FOLDER_CREATE, path = name, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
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
                            if (callerRole == VaultRole.Editor) {
                                val normalized = path.lowercase()
                                if (!(normalized.startsWith("/workspace/${call.getCallerProfileId()}") || normalized.startsWith("/private/${call.getCallerProfileId()}"))) {
                                    return@post call.respond(HttpStatusCode.Forbidden)
                                }
                            }
                            if (!call.isPathAllowedForUser(path)) {
                                return@post call.respond(HttpStatusCode.Forbidden)
                            }

                            val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
                            val targetFile = targetDir.findFile(oldName) ?: return@post call.respond(HttpStatusCode.NotFound)

                            fileOpMutex.withLock {
                                if (targetFile.renameTo(newName)) {
                                    emitActivity("rename", oldName, actor, "Renamed to $newName")
                                    call.respond(HttpStatusCode.OK)
                                    AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.FILE_RENAME, path = newName, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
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

                            val isDirectory = target.isDirectory
                            val name = target.name ?: fullPath
                            val success = fileOpMutex.withLock {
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
                                emitActivity("delete", fullPath.substringAfterLast("/"), actor)
                                AuditLogger.emit(AuditEvent(actor = call.extractSessionToken()?.take(8) ?: "system", action = AuditAction.FILE_DELETE, path = fullPath, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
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
                                emitActivity("delete", path.substringAfterLast("/"), actor)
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

                                // Recursive delete using DocumentFile API
                                fun deleteRecursively(doc: DocumentFile): Int {
                                    var count = 0
                                    if (doc.isDirectory) {
                                        doc.listFiles().forEach { child ->
                                            count += deleteRecursively(child)
                                        }
                                    }
                                    if (doc.delete()) count++
                                    return count
                                }

                                val deletedCount = deleteRecursively(targetFolder)
                                emitActivity("delete", name, folderDeleteActor, "Folder with $deletedCount items")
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
                                val requiredPermission = if (action == "delete") VaultPermission.DELETE else VaultPermission.RENAME
                                val items = json.optJSONArray("items") ?: org.json.JSONArray()
                                val destPath = json.optString("destinationPath", "")

                                val root = DocumentFile.fromTreeUri(this@ServerService, rootUri) ?: return@post call.respond(HttpStatusCode.NotFound)

                                var trashDir: DocumentFile? = null
                                if (action == "delete") {
                                    trashDir = root.findFile(".Trash") ?: root.createDirectory(".Trash")
                                }
                                val destDir = if (action == "move") resolveSafePath(root, destPath) else null

                                val finalTrashDir = trashDir
                                for (i in 0 until items.length()) {
                                    val item = items.getJSONObject(i)
                                    val path = item.optString("path", "")
                                    val name = item.optString("name", "")
                                    val targetDir = resolveSafePath(root, path) ?: continue
                                    val targetFile = targetDir.findFile(name) ?: continue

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
                                            if (start > 0) input.skip(start)
                                            val buffer = ByteArray(8192)
                                            var bytesRead: Int = 0
                                            var bytesToRead = contentLength
                                            while (bytesToRead > 0 && input.read(buffer, 0, minOf(buffer.size.toLong(), bytesToRead).toInt()).also { bytesRead = it } != -1) {
                                                this.write(buffer, 0, bytesRead)
                                                bytesToRead -= bytesRead
                                            }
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
                                            input.copyTo(this)
                                        }
                                    }
                                    // Fix 2: Emit activity for download
                                    emitActivity("download", fileName, call.getActorName())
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
                                        addFolderToZip(zip, folderDoc, "", contentResolver)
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
                                    val buffer = ByteArray(8192) // Chunk buffer for streaming

                                    fun addFolderToZip(folder: DocumentFile, basePath: String) {
                                        folder.listFiles().forEach { file ->
                                            val entryName = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                                            if (file.isDirectory) {
                                                zipOut.putNextEntry(ZipEntry("$entryName/"))
                                                zipOut.closeEntry()
                                                addFolderToZip(file, entryName ?: "")
                                            } else {
                                                zipOut.putNextEntry(ZipEntry(entryName))
                                                // Stream chunk-by-chunk to avoid OOM
                                                contentResolver.openInputStream(file.uri)?.use { inputStream ->
                                                    var bytesRead: Int
                                                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                                        zipOut.write(buffer, 0, bytesRead)
                                                    }
                                                }
                                                zipOut.closeEntry()
                                            }
                                        }
                                    }
                                    addFolderToZip(targetFolder, "")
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

                                fun addFolderToZip(folder: DocumentFile, basePath: String) {
                                    folder.listFiles().forEach { file ->
                                        val entryName = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                                        if (file.isDirectory) {
                                            zipOut.putNextEntry(ZipEntry("$entryName/"))
                                            zipOut.closeEntry()
                                            addFolderToZip(file, entryName ?: "")
                                        } else {
                                            zipOut.putNextEntry(ZipEntry(entryName))
                                            contentResolver.openInputStream(file.uri)?.use { it.copyTo(zipOut) }
                                            zipOut.closeEntry()
                                        }
                                    }
                                }

                                for (i in 0 until items.length()) {
                                    val item = items.getJSONObject(i)
                                    val path = item.optString("path", "")
                                    val name = item.optString("name", "")
                                    val targetDir = resolveSafePath(root, path) ?: continue
                                    val targetFile = targetDir.findFile(name) ?: continue

                                    if (targetFile.isDirectory) {
                                        zipOut.putNextEntry(ZipEntry("${targetFile.name}/"))
                                        zipOut.closeEntry()
                                        addFolderToZip(targetFile, targetFile.name ?: "folder")
                                    } else {
                                        zipOut.putNextEntry(ZipEntry(targetFile.name))
                                        contentResolver.openInputStream(targetFile.uri)?.use { it.copyTo(zipOut) }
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

                                fun scanFolder(dir: DocumentFile, currentPath: String) {
                                    val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                                        rootUri,
                                        android.provider.DocumentsContract.getDocumentId(dir.uri)
                                    )
                                    val columns = arrayOf(
                                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                                        android.provider.DocumentsContract.Document.COLUMN_SIZE
                                    )
                                    contentResolver.query(childrenUri, columns, null, null, null)?.use { cursor ->
                                        val idIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                        val nameIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                        val mimeIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE)
                                        val sizeIdx = cursor.getColumnIndexOrThrow(android.provider.DocumentsContract.Document.COLUMN_SIZE)

                                        while(cursor.moveToNext()) {
                                            val name = cursor.getString(nameIdx)
                                            val id = cursor.getString(idIdx)
                                            val mime = cursor.getString(mimeIdx)
                                            val size = cursor.getLong(sizeIdx)
                                            val relPath = if (currentPath.isEmpty()) name else "$currentPath/$name"

                                            if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                                                val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, id)
                                                val subDir = DocumentFile.fromTreeUri(this@ServerService, uri)
                                                if (subDir != null) scanFolder(subDir, relPath)
                                            } else {
                                                totalFileCount++
                                                totalBytesWrite += size
                                                paths.add(relPath)
                                            }
                                        }
                                    }
                                }

                                scanFolder(targetDir, "")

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

                            val targetPath = call.request.headers["X-Target-Path"]?.let {
                                java.net.URLDecoder.decode(it, "UTF-8")
                            } ?: call.request.queryParameters["targetPath"] ?: ""
                            
                            Log.d("ArchiveUpload", "Starting archive receive: batchId=$batchId targetPath=$targetPath")
                            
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
                                
                                val targetDir = if (targetPath.isBlank()) rootDoc
                                    else resolveOrCreatePath(rootDoc, targetPath)
                                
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
                                        extractTarToSaf(tempFile, targetDir)
                                        uploadNotificationManager?.onUploadComplete(batchId)
                                        extractionEvents.emit(ExtractionEvent(batchId, true))

                                        // Emit activity event for the upload
                                        val displayName = archiveName.removeSuffix(".tar")
                                        emitActivity("upload", displayName, uploadActor)

                                        // Broadcast file_changed to all connected browsers
                                        relayTunnelClient?.getPeerManager()?.webRTCPeer?.broadcastEvent(
                                            mapOf(
                                                "type" to "push",
                                                "event" to "file_changed",
                                                "path" to targetPath
                                            )
                                        )
                                    } catch (e: Exception) {
                                        Log.e("ArchiveUpload", "Background extraction failed", e)
                                        extractionEvents.emit(ExtractionEvent(batchId, false, e.message))
                                    } finally {
                                        tempFile.delete()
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
                            val targetPath  = call.request.queryParameters["targetPath"] ?: ""
                            val isFinal     = call.request.queryParameters["isFinal"]?.toBooleanStrictOrNull() ?: false
                            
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
                                    val targetDir = if (targetPath.isBlank()) rootDoc
                                        else resolveOrCreatePath(rootDoc, targetPath)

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
                                            extractTarToSaf(tempFile, targetDir)
                                            uploadNotificationManager?.onUploadComplete(batchId)
                                        } catch (e: Exception) {
                                            Log.e("ArchiveUpload", "Background chunk extraction failed", e)
                                        } finally {
                                            tempFile.delete()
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
                                val targetPath = obj?.optString("targetPath", "") ?: ""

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

                                val targetDir = if (targetPath.isBlank()) rootDoc else resolveOrCreatePath(rootDoc, targetPath)
                                if (targetDir == null) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "target_path_invalid"))
                                    return@post
                                }

                                val tempName = ".partial_${'$'}{uploadId}_${'$'}{sanitizeFilename(filename)}"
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
                                    partialUri = partial.uri.toString()
                                )

                                resumableUploads[uploadId] = session

                                call.respond(mapOf("uploadId" to uploadId, "resumeFrom" to 0))
                            }

                            put("/{uploadId}/chunk") {
                                val uploadId = call.parameters["uploadId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                                val chunkIndex = call.request.queryParameters["chunkIndex"]?.toIntOrNull()
                                    ?: return@put call.respond(HttpStatusCode.BadRequest)

                                val session = resumableUploads[uploadId] ?: return@put call.respond(HttpStatusCode.NotFound)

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
                                                while (bb.hasRemaining()) channel.write(bb)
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
                                val session = resumableUploads.remove(uploadId)
                                if (session != null) {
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
                                transferId = "${fileName}_${totalSize}"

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

                                val root = DocumentFile.fromTreeUri(applicationContext, rootUri)
                                    ?: run {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Storage not mounted"))
                                        return@post
                                    }

                                var targetDir: DocumentFile = root
                                val finalFileName: String

                                if (!relativePath.isNullOrBlank()) {
                                    try {
                                        val cleanPath = validateAndNormalizeRelativePath(relativePath)
                                        val originalFileName = cleanPath.substringAfterLast("/")
                                        finalFileName = sanitizeFilename(originalFileName)
                                        val dirPath = cleanPath.substringBeforeLast("/", "")
                                        val fullDirPath = if (path.isNotBlank()) {
                                            if (dirPath.isNotBlank()) "$path/$dirPath" else path
                                        } else {
                                            dirPath
                                        }
                                        val segments = fullDirPath.split("/").filter { it.isNotBlank() }
                                        for (segment in segments) {
                                            val resolved = resolveOrCreateDirectory(targetDir, segment)
                                            if (resolved == null) {
                                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Failed to resolve directory segment", "segment" to segment, "path" to relativePath))
                                                return@post
                                            }
                                            targetDir = resolved
                                        }
                                    } catch (e: SecurityException) {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Invalid path traversal detected"))
                                        return@post
                                    } catch (e: Exception) {
                                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Directory resolution failed: ${e.message}"))
                                        return@post
                                    }
                                } else {
                                    finalFileName = sanitizeFilename(fileName)
                                    val segments = path.split("/").filter { it.isNotBlank() }
                                    for (segment in segments) {
                                        val resolved = resolveOrCreateDirectory(targetDir, segment)
                                        if (resolved == null) {
                                            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Failed to resolve directory segment", "segment" to segment, "path" to path))
                                            return@post
                                        }
                                        targetDir = resolved
                                    }
                                }

                                // Check if this is the first chunk we're seeing for this upload
                                val isFirstChunk = initializedUploads.add(transferId)

                                if (isFirstChunk) {
                                    // Start upload notification for first chunk
                                    uploadNotificationManager?.onUploadStarted(transferId, fileName, totalSize)
                                }

                                val tempFileName = "$finalFileName.tmp"

                                if (chunkIndex == 0) {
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
                                    val actor = call.extractSessionToken()?.take(8) ?: "system"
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

                            val activeSessions = sessionRecords.size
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

            server?.start(wait = false)
            // Server is now listening — emit ACTIVE
            UploadNotificationManager.updateNodeStatus(NodeStatus.ACTIVE)
        }
    }

    private fun stopServer() {
        NodeSecurity.clearSession(getSharedPreferences(NodeSecurity.PREFS_NAME, android.content.Context.MODE_PRIVATE))
        UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
        relayTunnelClient?.stop()
        relayTunnelClient = null
        tunnelStatusFlow.value = TunnelStatus.Offline
        server?.stop(1000, 2000)
        server = null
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
                while (true) {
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
        if (path.isNullOrBlank() || path == "/") return currentDocId
        val segments = path.split("/").filter { it.isNotBlank() }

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
        if (path.isNullOrBlank() || path == "/") return root

        val docId = resolveSafeDocIdFast(root.uri, path) ?: return null
        val targetUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(root.uri, docId)
        return DocumentFile.fromTreeUri(this@ServerService, targetUri)
    }

    private fun ensureSafePathFast(rootUri: Uri, path: String?): DocumentFile? {
        var currentDocId = android.provider.DocumentsContract.getTreeDocumentId(rootUri) ?: return null
        if (path.isNullOrBlank() || path == "/") {
            val targetUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(rootUri, currentDocId)
            return DocumentFile.fromTreeUri(this@ServerService, targetUri)
        }
        val segments = path.split("/").filter { it.isNotBlank() }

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
        if (path.isBlank() || path == "/" || path == ".") return root

        val segments = path
            .replace('\\', '/')
            .trim('/')
            .split("/")
            .filter { it.isNotBlank() }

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
        disposition: String = "inline"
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
                    val delta = input.skip(start - skipped)
                    if (delta <= 0L) break
                    skipped += delta
                }

                var remaining = contentLength
                val buffer = ByteArray(getBufferSize(this@ServerService))
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val bytesRead = input.read(buffer, 0, toRead)
                    if (bytesRead == -1) break
                    write(buffer, 0, bytesRead)
                    remaining -= bytesRead
                }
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

    private fun extractTarToSaf(tarFile: File, targetDir: DocumentFile): ExtractionResult {
        var filesCount = 0
        var dirsCount = 0
        var totalBytes = 0L

        tarFile.inputStream().buffered().use { fis ->
            TarArchiveInputStream(fis).use { tais ->
                var entry = tais.nextEntry
                while (entry != null) {
                    if (tais.canReadEntryData(entry)) {
                        val name = entry.name
                        ArchiveSafety.safeSegments(name)
                        if (entry.isDirectory) {
                            resolveOrCreatePath(targetDir, name)
                            dirsCount++
                        } else {
                            val parentPath = name.substringBeforeLast("/", "")
                            val fileName = name.substringAfterLast("/")
                            require(fileName.isNotBlank()) { "Archive entry has no file name" }
                            
                            val destDir = if (parentPath.isEmpty()) targetDir 
                                         else resolveOrCreatePath(targetDir, parentPath)
                            
                            if (destDir != null) {
                                val mimeType = MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension(fileName.substringAfterLast(".", "")) 
                                    ?: "application/octet-stream"
                                
                                val newFile = destDir.createFile(mimeType, fileName)
                                if (newFile != null) {
                                    contentResolver.openOutputStream(newFile.uri)?.use { out ->
                                        val buffer = ByteArray(getBufferSize(this@ServerService))
                                        var bytesRead: Int
                                        while (tais.read(buffer).also { bytesRead = it } != -1) {
                                            out.write(buffer, 0, bytesRead)
                                            totalBytes += bytesRead
                                            require(totalBytes <= ArchiveSafety.MAX_EXTRACTED_BYTES) {
                                                "Archive extraction exceeded maximum allowed size"
                                            }
                                        }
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

    private fun resolveOrCreatePath(root: DocumentFile, path: String): DocumentFile? {
        var current = root
        val segments = ArchiveSafety.safeSegments(path)
        for (segment in segments) {
            current = current.findFile(segment) ?: current.createDirectory(segment) ?: return null
        }
        return current
    }
}
