package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.gson.gson
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The whole node server, the same on every host. The engine must only listen on [LOCAL_BIND_HOST]. */
fun Application.nodeServer(host: NodeHost) {
    install(CORS) {
        allowHost("easy-storage-relay.onrender.com", schemes = listOf("https"))
        allowHost("appassets.androidplatform.net", schemes = listOf("https"))
        host.localPages.forEach { allowHost(it, schemes = listOf("http")) }
        allowHeader(HttpHeaders.ContentType)
        allowHeader("X-Session-Token")
        allowHeader("X-Share-Access")
        allowHeader("X-Storage-Context")
        allowHeader("X-Offline-Fingerprint")
        allowHeader("X-Chunk-Sha256")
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

    // Every local call (LAN, relay-forwarded, WebRTC-forwarded) counts as node work, so the host stays awake while
    // it runs (the phone's NodeWakeLockController).
    intercept(ApplicationCallPipeline.Setup) {
        NodeActivity.begin().use {
            // Anything but a read may change files: kept folder listings are dropped before and after it.
            val change = call.request.httpMethod.value !in setOf("GET", "HEAD", "OPTIONS")
            if (!change) { proceed(); return@use }
            host.folderListings.changeStarted()
            try { proceed() } finally {
                host.folderListings.changeFinished()
                if (mayChangeFiles(call.request.path())) host.filesChanged()
            }
        }
    }

    install(StatusPages) {
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            if (cause is StorageNotAnsweringException) {
                NodeLog.w("Storage", "The storage did not answer about a folder")
                return@exception call.respond(HttpStatusCode.ServiceUnavailable, mapOf("success" to false, "error" to StorageNotAnsweringException.CODE))
            }
            NodeLog.e("Ktor", "Unhandled request failure (${cause::class.simpleName})")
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

        nodeAuthorization(host.authStore, rootAvailable = host.storage::available, unavailableCode = { host.storage.unavailableCode }) { request ->
            val path = request.request.queryParameters["path"] ?: request.request.queryParameters["relativePath"]
            val capability = request.request.queryParameters["token"]?.let { host.mediaTokens[it] }
            if (path != null && capability?.isValid(host.authStore, path) == true) {
                NodeSecurity.sessionByHash(host.authStore, capability.sessionHash)?.let(::StoragePrincipal)
            } else null
        }

        get("/health") { call.respondText("ok") }
        route("/api") {
            get("/health") { call.respondText("ok") }
            closedUploadRoutes()
            vaultMetadataRoutes(host.storage, host.authStore, rootAvailable = host.storage::available)
            nodeSyncRoutes(host)
            nodeSearchRoutes(host)
            nodeSharedRoutes(host)
            nodeStatusRoutes(host)
            nodeBrowseRoutes(host)
            nodeFileChangeRoutes(host)
            nodeDownloadRoutes(host)
        }
        nodeRecordRoutes(host) // Retain direct local diagnostic paths.
        route("/api") { nodeRecordRoutes(host) } // Browser and restricted forwarding use API paths.
        nodeConsole(host)
    }

    startUpkeep(host)
}

private const val UPKEEP_MS = 6 * 60 * 60 * 1000L

/** Keeps the file index fresh, and erases Bin items older than 30 days now and every six hours. */
private fun startUpkeep(host: NodeHost) {
    host.scope.launch(Dispatchers.IO) {
        while (isActive) {
            // A drive that isn't here can't say what is still on it.
            if (host.storage.available()) runCatching { host.bin.purgeExpired() }.onFailure { NodeLog.w("Bin", "Clean-up failed (${it::class.simpleName})") }
            delay(UPKEEP_MS)
        }
    }
    host.scope.launch {
        try { host.search.buildIndex(); host.search.startPeriodicRebuild(host.scope) }
        catch (e: Exception) { NodeLog.w("SearchIndex", "init failed", e) }
    }
}

/** Whether a finished request that was not a read may have changed the drive's files. Unknown routes count as yes. */
internal fun mayChangeFiles(path: String): Boolean {
    val api = path.removePrefix("/api")
    if (listOf("/auth", "/profiles", "/favorites", "/peers", "/shares", "/node").any { api == it || api.startsWith("$it/") }) return false
    // An upload's parts wait in the journal; the file appears when the upload completes.
    return !(api.startsWith("/uploads/v1/") && (api.endsWith("/init") || api.endsWith("/chunk"))) && !api.endsWith("/unlock")
}

/** Upload routes from before verified uploads. They answer "use the new contract", so an old client says so plainly. */
private fun Route.closedUploadRoutes() {
    for (path in listOf("/upload_chunk", "/upload_complete", "/folder_manifest", "/folder_complete", "/upload/archive", "/upload/archive/chunk")) {
        post(path) { call.respond(HttpStatusCode.Gone, mapOf("error" to "UPLOAD_CONTRACT_V1_REQUIRED", "version" to 1)) }
    }
}

/** Connects the uploads, offline changes, share links, Bin, favorites and sign-in routes to this host. */
private fun Route.nodeSharedRoutes(host: NodeHost) = with(host) {
    fun owner() = NodeSecurity.ownerGeneration(authStore)
    val shareAuthority = PublicShareAccess(
        ownerGeneration = { if (storage.available()) owner() else null },
        persistence = PublicShareAccess.SharedPreferencesPersistence(shareStore),
        authorityId = {
            if (!storage.available()) null else runCatching {
                "${nodeId()}\n" +
                    "${owner()}\n${storage.rootId}"
            }.getOrNull()
        }
    )
    lateinit var verifiedUploads: VerifiedUploadStore
    val uploadProgress = NativeUploadProgress(current = { running() && scope.isActive && storage.available() }, cancel = { row ->
        scope.launch(Dispatchers.IO) {
            try {
                fileMutex.withLock {
                    verifiedUploads.cancel(row.owner, row.id) { path ->
                        storage.available() && owner() == row.owner.generation &&
                            StorageAccessPolicy.canAccess("OWNER", "", path)
                    }
                }
            } catch (cancelled: CancellationException) {
                TransferManager.finish("upload:${row.id}", TransferStatus.INTERRUPTED)
                throw cancelled
            } catch (_: Exception) { TransferManager.finish("upload:${row.id}", TransferStatus.NEEDS_REVIEW) }
        }
    })
    verifiedUploads = VerifiedUploadStore(uploadJournal,
        offlineStorage, observer = uploadProgress::observe,
        timing = { line -> NodeLog.i("VerifiedUploadStore", line) },
        onForgotten = { id -> if (TransferManager.snapshot.value.active.any { it.id == "upload:$id" }) TransferManager.finish("upload:$id", TransferStatus.INTERRUPTED) })
    scope.launch(Dispatchers.IO) {
        while (isActive) {
            runCatching { verifiedUploads.forgetAbandoned() }
                .onSuccess { if (it > 0) NodeLog.i("VerifiedUploadStore", "Removed $it uploads that were left halfway") }
                .onFailure { NodeLog.w("VerifiedUploadStore", "Clean-up failed (${it::class.simpleName})") }
            delay(UPKEEP_MS)
        }
    }
    nodeVerifiedUploadRoutes(authStore,
        verifiedUploads,
        nodeId = nodeId,
        storageId = { offlineHash("${nodeId()}\n${owner()}\n${storage.rootId}".toByteArray()) },
        rootAvailable = storage::available, unavailableCode = { storage.unavailableCode }, fileMutex = fileMutex, onUploaded = { path, actor ->
            AuditLogger.done(AuditAction.FILE_UPLOAD, path, actor)
            onUploaded(path, actor)
        })
    nodeOfflineRoutes(authStore, offlineStorage,
        nodeId = nodeId,
        rootAvailable = storage::available, fileMutex = fileMutex, onDone = { operation, path, actor ->
            when (operation) {
                "mkdir" -> AuditAction.FOLDER_CREATE
                "rename" -> AuditAction.FILE_RENAME
                "delete" -> AuditAction.FILE_DELETE
                "upload" -> AuditAction.FILE_UPLOAD
                else -> null
            }?.let { AuditLogger.done(it, path, actor) }
        })
    nodeShareRoutes(authStore, shareAuthority, shareStorage, available = storage::available,
        // A link to the whole drive has an empty path, and an empty path means an invitation there.
        onShareCreated = { path, actor -> AuditLogger.done(AuditAction.SHARE_CREATED, path.ifEmpty { "/" }, actor) },
        onShareStopped = { actor -> AuditLogger.done(AuditAction.SHARE_REVOKED, "", actor) },
        onShareUsed = { action, path -> AuditLogger.done(action, path.ifEmpty { "/" }, AuditLogger.LINK_VISITOR) }
    ) { request, token ->
        val origin = trustedShareOrigin(request.request.headers["Origin"], relayBaseUrl())
        "$origin/#/share/$token?nodeId=${nodeId()}&v=${NodeUrlBuilder.CONTRACT_VERSION}"
    }

    nodeBinRoutes(bin, binWork) { action, detail, actor ->
        activity.emit("bin_$action", if (action == "restore") detail.substringAfterLast('/') else detail, actor,
            authorizationPaths = if (action == "restore") listOf(detail) else emptyList())
        if (action == "restore") AuditLogger.done(AuditAction.FILE_RESTORE, detail, actor)
        if (action == "empty" && detail != "0") AuditLogger.done(AuditAction.BIN_EMPTY, "", actor)
    }

    // Favorites (per person, kept on the host) and Recent (newest files from the search index).
    nodeLibraryRoutes(
        FavoritesStore(authStore),
        stat = { path ->
            withContext(Dispatchers.IO) {
                resolveSafePath(storage.root(), path)?.takeIf { it.exists() }?.let { doc ->
                    LibraryItem(path, doc.name ?: path.substringAfterLast('/'), doc.isDirectory,
                        if (doc.isDirectory) 0L else doc.size, doc.lastModified)
                }
            }
        },
        recent = { limit, allowed ->
            // A file sent a moment ago should show up: refresh an index older than 30 s, waiting
            // at most 8 s; past that, answer from the previous index.
            search.refreshIfOlderThan(maxAgeMs = 30_000, timeoutMs = 8_000)
            try {
                search.recent(limit, allowed).map { LibraryItem(it.path, it.name, false, it.size, it.modifiedAt) }
            } catch (_: SearchIndexUnavailableException) { null }
        },
    )

    nodeAuthRoutes(
        authStore,
        attemptAllowed = signInLimiter::allows,
        activity = { action, role, actor ->
            activity.emit(action, role, actor, authorizationPaths = emptyList())
            // G3: real signals for the setup's last step and the tour (owner-approved, emit only).
            when (action) {
                "login", "invite_redeemed" -> AuditLogger.done(AuditAction.LOGIN_SUCCESS, "", actor)
                "invite_created" -> AuditLogger.done(AuditAction.SHARE_CREATED, "", actor)
            }
        }
    )
}

/** The web console built into the app. */
private fun Route.nodeConsole(host: NodeHost) {
    get("/{...}") {
        val requestPath = call.request.path().removePrefix("/")

        // 1. Enforce trailing slash for the base relay route to fix relative asset resolution
        val nodeBaseRegex = Regex("^node/[a-zA-Z0-9]+$")
        if (nodeBaseRegex.matches(requestPath)) {
            call.respondRedirect(call.request.path() + "/")
            return@get
        }

        // 2. Map the request path to a web-console asset (refuses anything outside assets/web/).
        val assetPath = StaticAssetPolicy.assetPath(requestPath) ?: run {
            call.respond(HttpStatusCode.NotFound)
            return@get
        }

        fun getContentType(path: String): ContentType {
            return when {
                path.endsWith(".html") -> ContentType.Text.Html
                path.endsWith(".css") -> ContentType.Text.CSS
                path.endsWith(".js") -> ContentType.Text.JavaScript
                path.endsWith(".svg") -> ContentType.Image.SVG
                path.endsWith(".png") -> ContentType.Image.PNG
                path.endsWith(".woff2") -> ContentType("font", "woff2")
                else -> ContentType.Application.OctetStream
            }
        }

        try {
            val bytes = host.consoleAsset(assetPath).readBytes()
            // The page names the current script, so a browser must ask for it every time.
            if (assetPath.endsWith(".html")) call.response.header(HttpHeaders.CacheControl, "no-cache")
            call.respondBytes(bytes, getContentType(assetPath))
        } catch (e: Exception) {
            // Fallback to SPA index.html for unknown routes
            try {
                val indexStream = host.consoleAsset("web/index.html")
                call.response.header(HttpHeaders.CacheControl, "no-cache")
                call.respondBytes(indexStream.readBytes(), ContentType.Text.Html)
            } catch (e2: Exception) {
                call.respond(HttpStatusCode.NotFound)
            }
        }
    }
}
