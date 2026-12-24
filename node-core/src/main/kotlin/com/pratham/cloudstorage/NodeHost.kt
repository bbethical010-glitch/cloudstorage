package com.pratham.cloudstorage

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.response.header
import io.ktor.server.response.respond
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Everything one running node needs from the device it runs on, and the checks its routes share. */

/**
 * Tells the browser the caller's role, once per reply. A session check runs for every item a request touches (each
 * file of a listing is authorised), and each check used to add the header again: listing a camera roll sent it 3 322
 * times, about 66 KB of headers on one reply, over the limits proxies and browsers allow (device run 2026-12-22).
 */
fun ApplicationCall.setVaultRoleHeader(role: String) {
    // The history asks who it was after a file is sent; a header can no longer be set then, and trying to would end the request.
    if (response.isCommitted) return
    if (response.headers["X-Vault-Role"] == null) response.header("X-Vault-Role", role)
}

class NodeHost(
    /** Background work that ends when the node stops. */
    val scope: CoroutineScope,
    /** Accounts, sessions, favorites and node settings. */
    val authStore: KeyValueStore,
    /** Where share links are kept. */
    val shareStore: KeyValueStore,
    val storage: HostStorage,
    val offlineStorage: OfflineStorage,
    val shareStorage: ShareStorage,
    val bin: BinStore,
    val search: HostSearch,
    val sync: HostSync,
    /** Private folder for resumable uploads. */
    val uploadJournal: File,
    val nodeId: () -> String,
    val relayBaseUrl: () -> String,
    val running: () -> Boolean,
    /** Opens a file of the built-in web console; throws when there is none by that name. */
    val consoleAsset: (path: String) -> InputStream,
    /** Pages of this device itself that may call from another address than the server's own. Its own always may. */
    val localPages: List<String> = listOf("127.0.0.1:8080", "localhost:8080", "127.0.0.1"),
    /** The owner changed whether the cloud is listed as public; tell the relay. */
    val publicAccessChanged: (Boolean) -> Unit,
    val peers: MutableStateFlow<List<PeerInfo>>,
    val activity: NodeActivityLog,
    val signInLimiter: SignInLimiter,
    val mediaTokens: ConcurrentHashMap<String, SessionMediaToken>,
    /** One change to the files at a time. */
    val fileMutex: Mutex,
    /** Files may have changed through this node (an upload finished, a rename, a delete); called after each such request. */
    val filesChanged: () -> Unit = {},
    /** Somebody's upload has arrived completely. */
    val onUploaded: (path: String, actor: String) -> Unit = { _, _ -> },
    /** How long a request waits for a move into or out of the Bin before it is answered "still working". */
    binAnswerWithinMs: Long = 5_000,
) {
    fun bufferSize(): Int = bufferSize(authStore)

    /** Moves into and out of the Bin that may outlive the request that asked for them. */
    val binWork: BinWork = BinWork(scope, onFinished = { folderListings.changeStarted(); folderListings.changeFinished(); filesChanged() },
        answerWithinMs = binAnswerWithinMs)

    /** Folder listings kept for a few seconds, so a large folder's pages come from one read (see the class). */
    val folderListings = FolderListingCache()

    /**
     * The caller's access, checked once, for deciding item by item in a listing. [isPathAllowedForUser] re-reads and
     * re-parses the whole sign-in state under a lock on every call: once per item, it cost seconds on a large folder.
     * Same rule, same answer per path.
     */
    suspend fun ApplicationCall.pathAccess(): (String) -> Boolean {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Valid) {
            val record = status.record
            return { path -> StorageAccessPolicy.canAccess(record.role, record.profileId, path) }
        }
        val capability = request.queryParameters["token"]?.let { mediaTokens[it] }
        return { path -> capability?.isValid(authStore, path) == true }
    }

    fun ApplicationCall.getSessionStatus(): NodeSecurity.SessionStatus {
        val status = NodeSecurity.sessionStatus(authStore, nodeSessionToken())
        // Serving is disabled until a local owner has explicitly been established.
        if (status is NodeSecurity.SessionStatus.Valid) setVaultRoleHeader(status.record.role)
        return status
    }

    fun ApplicationCall.hasValidAuth(): Boolean {
        return getSessionStatus() is NodeSecurity.SessionStatus.Valid
    }

    fun ApplicationCall.getCallerProfileId(): String {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Valid) return status.record.profileId
        return ""
    }

    fun ApplicationCall.getCallerDisplayName(): String {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Valid) return status.record.displayName
        return "Guest"
    }

    // ── Role Enforcement ──────────────────────────────────────
    fun ApplicationCall.getCallerRole(): String {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Valid) return status.record.role

        // Peer IDs and display names are client input, not privilege authority.
        return "UNAUTHENTICATED"
    }

    suspend fun ApplicationCall.isPathAllowedForUser(path: String): Boolean {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Valid) {
            return StorageAccessPolicy.canAccess(status.record.role, status.record.profileId, path)
        }
        // A preview capability was issued only after scope authorization and
        // still revalidates its issuing session on every request.
        val capability = request.queryParameters["token"]?.let { mediaTokens[it] }
        return capability?.isValid(authStore, path) == true
    }

    suspend fun ApplicationCall.requirePermission(requiredPermission: VaultPermission): Boolean {
        val status = getSessionStatus()
        if (status is NodeSecurity.SessionStatus.Expired) {
            NodeLog.i("NodeHost", "Authorization denied: expired session")
            respond(HttpStatusCode.Gone, mapOf("error" to "SESSION_EXPIRED"))
            return false
        }
        if (status !is NodeSecurity.SessionStatus.Valid) {
            NodeLog.i("NodeHost", "Authorization denied: invalid session")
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

    fun ApplicationCall.allowedStorage(): (String) -> Boolean {
        val principal = storagePrincipal()
        val prefs = authStore
        return { path -> storage.available() && principal.active(prefs) && principal.allows(path) }
    }

    fun ApplicationCall.requireCurrentStorage(path: String) {
        if (!allowedStorage()(path)) throw StorageDeniedException()
    }

    /**
     * [allowedStorage] for walking many items: the caller's reach is decided for every path, and whether the session and
     * the drive are still good is asked again every [LIVE_CHECK_EVERY] items and by the caller's own check at the end.
     * Asking for each item re-read the whole sign-in state thousands of times in a large folder.
     */
    fun ApplicationCall.walkAccess(): (String) -> Boolean {
        val principal = storagePrincipal()
        val live = allowedStorage()
        var walked = 0
        return { path -> if (walked++ % LIVE_CHECK_EVERY == 0) live(path) else principal.allows(path) }
    }

    /** A check that throws [StorageDeniedException] unless the caller may reach everything inside a folder. Usable after the reply. */
    fun ApplicationCall.completeTreeCheck(): (HostNode, String) -> Unit {
        val walk = walkAccess()
        val live = allowedStorage()
        return { doc, path ->
            try {
                AuthorizedStorageTree.requireComplete(doc, CanonicalStoragePath.parse(path), HostNode::children, HostNode::name, HostNode::isDirectory, walk)
            } catch (unread: StorageNotAnsweringException) { throw unread } // Not known to be complete, but not forbidden either.
              catch (_: Exception) { throw StorageDeniedException() }
            if (!live(path)) throw StorageDeniedException()
        }
    }

    suspend fun ApplicationCall.requireCompleteTree(doc: HostNode, path: String): Boolean {
        return try {
            withContext(Dispatchers.IO) { completeTreeCheck()(doc, path) }
            true
        } catch (unread: StorageNotAnsweringException) {
            throw unread
        } catch (_: Exception) {
            respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
            false
        }
    }

    /**
     * [top] is what is directly in [doc], when it was read before the reply started: a folder that cannot be read is then
     * an error, not a broken zip. The rest is read as part of the reply, which may not wait for a large tree.
     */
    fun ApplicationCall.writeScopedZip(zip: ZipOutputStream, doc: HostNode, path: String, entryRoot: String = "", top: List<HostNode>? = null) {
        val base = CanonicalStoragePath.parse(path)
        val allowed = allowedStorage()
        val children = { node: HostNode -> if (node === doc && top != null) top else node.children() }
        val entries = AuthorizedStorageTree.visible(doc, base, children, HostNode::name, HostNode::isDirectory, allowed)
        for ((file, full) in entries) {
            if (!allowed(full.relative)) throw StorageDeniedException()
            val suffix = full.segments.drop(base.segments.size).joinToString("/")
            val entry = listOf(entryRoot, suffix).filter { it.isNotEmpty() }.joinToString("/")
            if (entry.isEmpty()) continue
            zip.putNextEntry(ZipEntry(if (file.isDirectory) "$entry/" else entry))
            if (!file.isDirectory) file.input()?.use { AuthorizedStorageIo.copy(it, zip, full.relative, allowed) }
                ?: throw IOException("File unreadable")
            zip.closeEntry()
        }
    }

    fun ApplicationCall.getActorName(): String {
        return (getSessionStatus() as? NodeSecurity.SessionStatus.Valid)?.record?.displayName ?: "Unauthenticated"
    }

    companion object {
        /** Items walked between two checks that the session and the drive are still good. */
        private const val LIVE_CHECK_EVERY = 200

        fun bufferSize(authStore: KeyValueStore): Int = when (authStore.getString("memory_mode", "Balanced")) {
            "Optimized" -> 131072  // 128KB - fast local networks
            "Restricted" -> 16384  // 16KB - minimal RAM footprint
            else -> 65536          // 64KB - balanced default
        }
    }
}

/** What people did on this node recently, for the Activity feed and live updates. */
class NodeActivityLog {
    val history = ActivityRingBuffer(50)
    val events = MutableSharedFlow<ActivityEvent>(extraBufferCapacity = 64)

    fun emit(action: String, fileName: String, actor: String, details: String = "", authorizationPaths: List<String>? = null) {
        val event = ActivityEvent(action, fileName, actor, details = details, authorizationPaths = authorizationPaths)
        history.add(event)
        events.tryEmit(event)
    }
}

/**
 * At most ten sign-in attempts a minute from one address, and thirty from all of them together: whoever guesses from many
 * addresses is slowed down too. The address comes from the relay, which writes it itself; the server is only reachable
 * through it and over loopback.
 */
class SignInLimiter(private val now: () -> Long = System::currentTimeMillis) {
    /** When each address tried in the last minute, oldest first. */
    private val attempts = LinkedHashMap<String, ArrayDeque<Long>>()

    fun allows(call: ApplicationCall): Boolean {
        val forwarded = call.request.headers["X-Forwarded-For"]?.split(",")?.first()?.trim()
        return allows(forwarded?.takeIf { it.isNotEmpty() } ?: call.request.local.remoteAddress)
    }

    @Synchronized fun allows(address: String): Boolean {
        val time = now()
        attempts.values.removeAll { times ->
            while (times.isNotEmpty() && time - times.first() > WINDOW_MS) times.removeFirst()
            times.isEmpty()
        }
        // Refused attempts are not counted, so there are never more than thirty entries.
        if ((attempts[address]?.size ?: 0) >= PER_ADDRESS || attempts.values.sumOf { it.size } >= TOGETHER) return false
        attempts.getOrPut(address) { ArrayDeque() }.addLast(time)
        return true
    }

    companion object {
        const val PER_ADDRESS = 10
        const val TOGETHER = 30
        private const val WINDOW_MS = 60_000L
    }
}
