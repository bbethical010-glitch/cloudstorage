package com.pratham.cloudstorage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receiveParameters
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Sizes a file's picture may be asked for in, longest side. */
private val THUMBNAIL_PIXELS = 64..640

private fun entryMap(entry: HostEntry, path: String): Map<String, Any?> = mapOf(
    "id" to entry.id,
    "name" to entry.name,
    "path" to path,
    "isDirectory" to entry.isDirectory,
    "mimeType" to entry.mimeType,
    "size" to entry.size,
    "lastModified" to entry.lastModified
)

/** Browsing and opening files, mounted under /api after [nodeAuthorization]. */
fun Route.nodeBrowseRoutes(host: NodeHost) = with(host) {
    // ── Guest Access Route ───────────────────────────────
    route("/guest") {
        get("/files") {
            val guestPrefs = authStore
            if (!guestPrefs.getBoolean("guest_access_enabled", false)) {
                return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "guest_access_disabled"))
            }

            val root = storage.root()
                ?: return@get call.respond(HttpStatusCode.ServiceUnavailable)
            val publicDir = root.child("Public")
                ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "public_folder_not_found", "message" to "Create a 'Public' folder to enable guest access"))

            if (!storage.available()) return@get call.respond(HttpStatusCode.ServiceUnavailable)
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

            val guestBase = CanonicalStoragePath.parse(subPath)
            val items = targetDir.children().mapNotNull { f ->
                val name = f.name ?: return@mapNotNull null
                if (!StorageAccessPolicy.canAccess("VIEWER", "", guestBase.child(name).relative)) return@mapNotNull null
                mapOf(
                    "name" to name,
                    "type" to if (f.isDirectory) "folder" else "file",
                    "size" to f.size,
                    "lastModified" to f.lastModified
                )
            }
            if (!storage.available()) return@get call.respond(HttpStatusCode.ServiceUnavailable)
            call.respond(mapOf("path" to subPath, "items" to items))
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

        val folderId = folderListings.folderId(path, storage::folderId)
        if (folderId == null) {
            call.respond(HttpStatusCode.NotFound, "Invalid path")
            return@get
        }

        val allItems = mutableListOf<Map<String, Any?>>()

        try {
            val allowed = call.pathAccess()
            val basePath = path.trimEnd('/')
            // Sorted before a page is cut from it: the newest file may be the last by name.
            val order = ListOrder.of(call.request.queryParameters["sort"])
            val listed = folderListings.list(folderId) { storage.list(it).sortedWith(LISTING_ORDER) }
            for (entry in if (order == ListOrder.NAME) listed else listed.sortedWith(order.listed)) {
                if (entry.name.startsWith(".Trash")) continue
                if (q != null && !entry.name.contains(q, ignoreCase = true)) continue
                val itemPath = "$basePath/${entry.name}"
                if (!allowed(itemPath)) continue
                allItems.add(entryMap(entry, itemPath))
            }

            val paginatedItems = allItems.drop(offset).take(limit)
            val hasMore = offset + limit < allItems.size

            val responseMap = mutableMapOf<String, Any>(
                "items" to paginatedItems,
                "total" to allItems.size,
                "offset" to offset,
                "hasMore" to hasMore
            )

            val availableBytes = storage.availableBytes()
            val totalBytes = storage.totalBytes()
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
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("ServerService", "Error reading files", e)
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

            // Cancelled in the browser: the phone would take the silence for a broken link. Part of this route on purpose: whoever may
            // download the file may say so, only about their own download, and older apps answer something short. For a folder's zip too.
            if (call.request.queryParameters["cancelled"] == "true") {
                val known = TransferManager.cancelledThere(FilePart.of(call.storagePrincipal().session.tokenHash, contentPath))
                return@get call.respond(mapOf("cancelled" to known))
            }

            val rootDoc = storage.root()
                ?: run {
                    call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        mapOf("error" to "storage_unavailable")
                    )
                    return@get
                }

            val targetFile = resolveFilePath(rootDoc, requestedPath)
                ?: run {
                    NodeLog.w("FileContent", "File not found")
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

            // A small picture of the file for a card or row, made here: a page of 100 photos must not send 100 photos.
            // Part of this route on purpose, so whoever may open the file, and nobody else, may see its picture.
            call.request.queryParameters["thumb"]?.let { asked ->
                val pixels = asked.toIntOrNull()?.takeIf { it in THUMBNAIL_PIXELS }
                    ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_THUMBNAIL_SIZE"))
                val picture = withContext(Dispatchers.IO) { targetFile.thumbnail(pixels) }
                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "NO_THUMBNAIL"))
                call.requireCurrentStorage(contentPath)
                return@get call.respondBytes(picture, ContentType.Image.JPEG)
            }

            val extension = targetFile.name?.substringAfterLast('.', "") ?: ""
            val mimeType = targetFile.mimeType
                ?: storage.mimeTypeForExtension(extension)
                ?: "application/octet-stream"

            val fileSize = targetFile.size
            val rangeHeader = call.request.headers[HttpHeaders.Range]
            val isDownload = call.request.queryParameters["download"] == "true"
            val disposition = if (isDownload) "attachment" else "inline"
            val version = targetFile.version()
            version?.let { call.response.header(FILE_VERSION_HEADER, it) }

            val session = call.storagePrincipal().session
            val reader = session.displayName
            // "bytes=N-": the way a download goes on after its route changed. A player asks like this too, but no download of the same file is under way then.
            val looking = call.request.queryParameters[LOOKING] == "true"
            val from = if (rangeHeader == null) 0L else Regex("bytes=(\\d+)-").matchEntire(rangeHeader)?.groupValues?.get(1)?.toLongOrNull()
            val part = if (looking || version == null || from == null || from >= fileSize) null else FilePart(FilePart.of(session.tokenHash, contentPath) + version, from, fileSize)
            if (part != null && TransferManager.wasStopped(part)) return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to TransferTracker.STOPPED))
            val goesOn = part != null && TransferManager.continues(part)
            val direct = call.request.headers[LocalForwardingPolicy.DIRECT_REQUEST]
            if (part != null && direct != null) TransferManager.announce(direct, part)
            if (rangeHeader != null) {
                serveRangeRequest(call, targetFile, mimeType, fileSize, rangeHeader, disposition, contentPath, call.allowedStorage(), part.takeIf { goesOn && direct == null }) {
                    AuditLogger.played(contentPath, reader, fileSize)
                }
                // The first request of a download that changed its route ended early, so it isn't in the history yet. A player never uses the direct link.
                if (goesOn || (direct != null && (part != null || looking))) AuditLogger.played(contentPath, reader, fileSize)
            } else {
                // respondStreamOrFail sends the type and the length; setting them here too sent them twice, and a
                // browser reading "14, 14" as the length refused the file.
                call.response.header(HttpHeaders.AcceptRanges, "bytes")
                call.response.header(
                    HttpHeaders.ContentDisposition,
                    "$disposition; filename=\"${targetFile.name ?: "file"}\""
                )

                val name = targetFile.name ?: "file"
                call.respondStreamOrFail(ContentType.parse(mimeType), HttpStatusCode.OK, fileSize) {
                    fun send(output: java.io.OutputStream) {
                        (targetFile.input() ?: throw java.io.IOException("The file can't be opened")).use { input ->
                            val buffer = ByteArray(bufferSize())
                            while (true) {
                                call.requireCurrentStorage(contentPath)
                                val read = input.read(buffer)
                                call.requireCurrentStorage(contentPath)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    // The direct link keeps its own entry in Activity. An empty file has nothing to follow.
                    if (direct != null || looking || fileSize <= 0) send(this)
                    else sendPart(part ?: FilePart(FilePart.of(session.tokenHash, contentPath) + java.util.UUID.randomUUID(), 0, fileSize), name, HttpStatusCode.OK, this) { send(it) }
                }
                if (looking) AuditLogger.played(contentPath, reader, fileSize) else AuditLogger.done(AuditAction.FILE_DOWNLOAD, contentPath, reader, fileSize)
            }
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("FileContent", "Error serving file", e)
            if (call.response.isCommitted) return@get // It broke off halfway or was stopped: nothing can be said any more.
            call.respond(
                HttpStatusCode.InternalServerError,
                mapOf("error" to "${e::class.simpleName}: ${e.message}")
            )
        }
    }

    // Items that older app versions deleted into ".Trash"; the Bin has its own routes.
    get("/trash") {
        val trashId = storage.folderId(".Trash")
        if (trashId == null) {
            call.respondText("[]", ContentType.Application.Json)
            return@get
        }
        try {
            call.respond(storage.list(trashId).map { entryMap(it, it.name) })
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("NodeFiles", "Error reading trash", e)
            call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "read_failed", "details" to e.message))
        }
    }
}

/** Creating, renaming, moving and deleting. Every delete goes to the Bin. Mounted under /api after [nodeAuthorization]. */
fun Route.nodeFileChangeRoutes(host: NodeHost) = with(host) {
    post("/folder") {
        val actor = call.getActorName()
        val params = call.receiveParameters()
        val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
        val name = params["name"] ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing name")

        val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
        val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)

        call.requireCurrentStorage(CanonicalStoragePath.parse(path).child(name).relative)
        val newDir = targetDir.createFolder(name)
        if (newDir != null) {
            activity.emit("create_folder", name, actor, authorizationPaths = listOf(CanonicalStoragePath.parse(path).child(name).relative))
            call.respond(HttpStatusCode.OK, mapOf("success" to true, "path" to CanonicalStoragePath.parse(path).child(name).relative))
            AuditLogger.done(AuditAction.FOLDER_CREATE, CanonicalStoragePath.parse(path).child(name).relative, actor)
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

        val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
        val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
        call.requireCurrentStorage(CanonicalStoragePath.parse(path).child(name).relative)
        val newDir = targetDir.createFolder(name)
        if (newDir != null) {
            activity.emit("create_folder", name, actor, authorizationPaths = listOf(CanonicalStoragePath.parse(path).child(name).relative))
            call.respond(HttpStatusCode.OK, mapOf("success" to true, "path" to CanonicalStoragePath.parse(path).child(name).relative))
            AuditLogger.done(AuditAction.FOLDER_CREATE, CanonicalStoragePath.parse(path).child(name).relative, actor)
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

        val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
        val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
        val targetFile = targetDir.child(oldName) ?: return@post call.respond(HttpStatusCode.NotFound)
        if (!call.requireCompleteTree(targetFile, CanonicalStoragePath.parse(path).child(oldName).relative)) return@post
        // Rename must not move a permitted subtree under another principal's scope.
        val destination = CanonicalStoragePath.parse(path).child(newName)
        val source = CanonicalStoragePath.parse(path).child(oldName)
        val descendants = withContext(Dispatchers.IO) { AuthorizedStorageTree.visible(targetFile, source, HostNode::children, HostNode::name, HostNode::isDirectory, call.walkAccess()) }
        val allowedThere = call.walkAccess()
        if (descendants.any { (_, childPath) -> !allowedThere(CanonicalStoragePath.parse((destination.segments + childPath.segments.drop(source.segments.size)).joinToString("/")).relative) }) {
            return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
        }

        fileMutex.withLock {
            call.requireCurrentStorage(source.relative)
            call.requireCurrentStorage(destination.relative)
            if (targetFile.renameTo(newName)) {
                activity.emit("rename", oldName, actor, "Renamed to $newName", listOf(CanonicalStoragePath.parse(path).child(oldName).relative, CanonicalStoragePath.parse(path).child(newName).relative))
                keepFavorites(authStore, source.relative, destination.relative)
                call.respond(HttpStatusCode.OK)
                AuditLogger.done(AuditAction.FILE_RENAME, destination.relative, actor)
            } else call.respond(HttpStatusCode.InternalServerError)
        }
    }

    /** Answers the request itself. [onDeleted] runs once the item is in the Bin, which may be after the reply. */
    suspend fun deletePath(deleteCall: ApplicationCall, fullPath: String, onDeleted: () -> Unit) {
        if (fullPath.isBlank()) {
            deleteCall.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
            return
        }
        if (fullPath.contains("..")) {
            deleteCall.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
            return
        }

        val root = storage.root()
            ?: run {
                deleteCall.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                return
            }

        val target = withContext(Dispatchers.IO) { resolveFilePath(root, fullPath) }
            ?: run {
                deleteCall.respond(HttpStatusCode.NotFound, mapOf("error" to "not_found", "path" to fullPath))
                return
            }

        val isDirectory = target.isDirectory
        val name = target.name ?: fullPath
        // Deleting moves the item to the Bin (kept 30 days), never erases it straight away.
        val principal = deleteCall.storagePrincipal()
        val live = deleteCall.allowedStorage()
        val requireCompleteTree = deleteCall.completeTreeCheck()
        val (job, moved) = try {
            binWork.run("delete", name, fullPath, principal) {
                requireCompleteTree(target, fullPath)
                fileMutex.withLock {
                    if (!live(fullPath)) throw StorageDeniedException()
                    bin.moveToBin(fullPath, principal.profileId, principal.session.displayName)
                }.also { onDeleted() }
            }
        } catch (_: StorageDeniedException) {
            deleteCall.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
            return
        } catch (failure: BinUnavailableException) {
            deleteCall.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to failure.code))
            return
        } catch (_: BinItemNotFoundException) {
            deleteCall.respond(HttpStatusCode.NotFound, mapOf("error" to "not_found", "path" to fullPath))
            return
        }

        if (moved != null) {
            deleteCall.respond(
                HttpStatusCode.OK,
                mapOf(
                    "success" to true,
                    "deleted" to name,
                    "wasDirectory" to isDirectory,
                    "inBin" to true
                )
            )
        } else {
            // A large folder is still on its way; GET /api/bin says how it ends.
            deleteCall.respond(HttpStatusCode.Accepted, mapOf("success" to true, "working" to job.id, "deleted" to name, "wasDirectory" to isDirectory))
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
            deletePath(call, fullPath) {
                activity.emit("delete", fullPath.substringAfterLast("/"), actor, authorizationPaths = listOf(fullPath))
                AuditLogger.done(AuditAction.FILE_DELETE, fullPath, actor)
            }
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("Delete", "Delete error", e)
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
            deletePath(call, path) {
                activity.emit("delete", path.substringAfterLast("/"), actor, authorizationPaths = listOf(path))
                AuditLogger.done(AuditAction.FILE_DELETE, path, actor)
            }
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("Delete", "Delete error", e)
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

            val root = storage.root()
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Root not found"))
            val targetDir = resolveSafePath(root, path)
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Parent directory not found"))
            val targetFolder = targetDir.child(name)
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Folder not found"))

            if (!targetFolder.isDirectory) {
                return@post call.respond(
                    HttpStatusCode.BadRequest,
                    mapOf("error" to "Target is not a directory. Use /api/delete for files.")
                )
            }

            if (!call.requireCompleteTree(targetFolder, CanonicalStoragePath.parse(path).child(name).relative)) return@post
            // The whole folder moves to the Bin in one step (kept 30 days).
            val folderPath = CanonicalStoragePath.parse(path).child(name)
            val folderPrincipal = call.storagePrincipal()
            try {
                withContext(Dispatchers.IO) {
                    fileMutex.withLock {
                        call.requireCurrentStorage(folderPath.relative)
                        bin.moveToBin(folderPath.relative, folderPrincipal.profileId, folderPrincipal.session.displayName)
                    }
                }
            } catch (failure: BinUnavailableException) {
                return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to failure.code))
            }
            activity.emit("delete", name, folderDeleteActor, "Folder moved to the Bin", listOf(folderPath.relative))
            AuditLogger.done(AuditAction.FOLDER_DELETE, folderPath.relative, folderDeleteActor)
            call.respond(
                HttpStatusCode.OK,
                mapOf("deleted" to 1, "folder" to name, "inBin" to true)
            )
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("NodeFiles", "Folder delete failed", e)
            call.respond(
                HttpStatusCode.InternalServerError,
                mapOf("error" to (e.message ?: "Folder delete failed"))
            )
        }
    }

    /**
     * Moves each item it can into [destination] and says why the others stayed. Work on the storage: call it from
     * [NodeHost.binWork]. Every item is checked before the first one moves; one problem there stops the whole request.
     * The three checks are the caller's, taken from the request beforehand: this may go on after the reply.
     */
    suspend fun moveItems(
        items: List<JsonBody>, destination: CanonicalStoragePath,
        requireCompleteTree: (HostNode, String) -> Unit, mayReach: (String) -> Boolean, live: (String) -> Boolean, onMoved: (from: String, to: String) -> Unit,
    ): MoveOutcome {
        val root = storage.root() ?: throw BinItemNotFoundException()
        val folder = resolveFilePath(root, destination.relative)?.takeIf { it.isDirectory } ?: throw BinItemNotFoundException()
        val sources = items.map { CanonicalStoragePath.parse(it.optString("path", "")).child(it.optString("name", "")) }.distinct()
        for (source in sources) {
            val item = resolveFilePath(root, source.relative) ?: throw BinItemNotFoundException()
            requireCompleteTree(item, source.relative)
            val inside = AuthorizedStorageTree.visible(item, source, HostNode::children, HostNode::name, HostNode::isDirectory, mayReach)
            if (inside.any { (_, path) -> !mayReach((destination.segments + path.segments.drop(source.segments.size - 1)).joinToString("/")) }) throw StorageDeniedException()
        }
        var moved = 0
        val stayed = mutableListOf<MoveOutcome.Stayed>()
        for (source in sources) {
            val parentPath = CanonicalStoragePath.parse(source.segments.dropLast(1).joinToString("/"))
            val name = source.segments.last()
            fun stays(reason: String) { stayed += MoveOutcome.Stayed(parentPath.relative, name, reason) }
            if (destination.isWithin(source)) { stays("INTO_ITSELF"); continue }
            if (destination == parentPath) { stays("ALREADY_THERE"); continue }
            fileMutex.withLock {
                val target = destination.child(name).relative
                if (!live(source.relative) || !live(target)) throw StorageDeniedException()
                val parent = resolveFilePath(root, parentPath.relative)
                val item = parent?.child(name)
                when {
                    parent == null || item == null -> stays("NOT_FOUND")
                    // The drive would refuse it, or keep both under a changed name: neither is what was asked for.
                    folder.child(name) != null -> stays("NAME_TAKEN")
                    else -> {
                        val done = try { item.moveTo(parent, folder) } catch (e: Exception) {
                            if (e is StorageNotAnsweringException || e is kotlinx.coroutines.CancellationException) throw e
                            NodeLog.w("NodeFiles", "Move refused (${e::class.simpleName})")
                            false
                        }
                        if (done) { moved++; onMoved(source.relative, target) } else stays("MOVE_FAILED")
                    }
                }
            }
        }
        return MoveOutcome(moved, stayed)
    }

    post("/bulk_action") {
        val bulkActor = call.getActorName()
        try {
            val jsonStr: String = call.receiveText()
            val json = JsonBody.parse(jsonStr)
            val action = json.optString("action")
            val items = json.items("items")

            if (action == "move") {
                val destination = CanonicalStoragePath.parse(json.optString("destinationPath", ""))
                val label = if (items.size == 1) items[0].optString("name") else "${items.size} items"
                val requireCompleteTree = call.completeTreeCheck()
                val mayReach = call.walkAccess()
                val live = call.allowedStorage()
                try {
                    val (job, outcome) = binWork.run("move", label, destination.relative, call.storagePrincipal(), result = { it: MoveOutcome -> it.json() }) {
                        moveItems(items, destination, requireCompleteTree, mayReach, live) { from, to -> keepFavorites(authStore, from, to); AuditLogger.done(AuditAction.FILE_MOVE, to, bulkActor) }.also { done ->
                            if (done.moved > 0) activity.emit("bulk_move", "${done.moved} items", bulkActor)
                        }
                    }
                    if (outcome != null) call.respondText(outcome.json(), ContentType.Application.Json)
                    // Still going (a large selection, or a folder of thousands): GET /api/bin says how it ends.
                    else call.respond(HttpStatusCode.Accepted, mapOf("working" to job.id))
                } catch (_: BinItemNotFoundException) {
                    call.respond(HttpStatusCode.NotFound)
                } catch (_: StorageDeniedException) {
                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
                } catch (_: BinUnavailableException) {
                    call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "TOO_BUSY"))
                }
                return@post
            }

            val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
            // Validate every existing source subtree before the first mutation.
            for (item in items) {
                val sourcePath = CanonicalStoragePath.parse(item.optString("path", "")).child(item.optString("name", ""))
                val sourceDoc = resolveFilePath(root, sourcePath.relative) ?: return@post call.respond(HttpStatusCode.NotFound)
                if (!call.requireCompleteTree(sourceDoc, sourcePath.relative)) return@post
            }

            call.requireCurrentStorage("")
            val bulkPrincipal = call.storagePrincipal()
            var binFailures = 0
            var binCode = "BIN_UNAVAILABLE"
            for (item in items) {
                val path = item.optString("path", "")
                val name = item.optString("name", "")
                val targetDir = resolveSafePath(root, path) ?: continue
                val targetFile = targetDir.child(name) ?: continue

                if (!call.requireCompleteTree(targetFile, CanonicalStoragePath.parse(path).child(name).relative)) return@post

                // Each item moves to the Bin (kept 30 days); one that can't move stays where it is.
                try {
                    withContext(Dispatchers.IO) {
                        fileMutex.withLock {
                            bin.moveToBin(CanonicalStoragePath.parse(path).child(name).relative, bulkPrincipal.profileId, bulkPrincipal.session.displayName)
                        }
                    }
                    AuditLogger.done(AuditAction.FILE_DELETE, CanonicalStoragePath.parse(path).child(name).relative, bulkActor)
                } catch (failure: BinUnavailableException) { binFailures++; binCode = failure.code } catch (_: BinItemNotFoundException) { binFailures++ }
            }
            activity.emit("bulk_$action", "${items.size} items", bulkActor)
            if (binFailures > 0) {
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to binCode, "notMoved" to binFailures))
            } else call.respond(HttpStatusCode.OK)
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("NodeFiles", "Bulk action failed", e)
            call.respond(HttpStatusCode.InternalServerError)
        }
    }
}

/** How a move ended: the console says "3 of 4 moved" and why, instead of a bare yes or no. */
internal class MoveOutcome(val moved: Int, val stayed: List<Stayed>) {
    /** [reason] is NAME_TAKEN, ALREADY_THERE, INTO_ITSELF, NOT_FOUND or MOVE_FAILED. */
    class Stayed(val path: String, val name: String, val reason: String)

    /** The number that stayed is always exact; at most [NAMED] of them are named. */
    fun json(): String = JsonObject().apply {
        addProperty("moved", moved)
        addProperty("notMoved", stayed.size)
        add("stayed", JsonArray().apply {
            stayed.take(NAMED).forEach { item ->
                add(JsonObject().apply { addProperty("path", item.path); addProperty("name", item.name); addProperty("reason", item.reason) })
            }
        })
    }.toString()

    private companion object { const val NAMED = 100 }
}

/**
 * Says which version of a file an answer is from. A download that changes routes halfway asks for the rest of the file,
 * and joins the two parts only if both came from the same version.
 */
internal const val FILE_VERSION_HEADER = "X-File-Version"

/** Set to "true" on a request for a file that somebody only looks at: it is in the history as opened, and not among the transfers. */
internal const val LOOKING = "looking"

/** Null when the storage doesn't know when the file changed: then nothing says that two answers belong together. */
private fun HostNode.version(): String? = lastModified.takeIf { it > 0 }?.let { "$size-$it" }

private suspend fun serveRangeRequest(
    call: ApplicationCall,
    file: HostNode,
    mimeType: String,
    fileSize: Long,
    rangeHeader: String,
    disposition: String,
    path: String,
    allowed: (String) -> Boolean,
    /** Set when this is the rest of a download that began over the direct link. */
    rest: FilePart?,
    /** Called when the file is asked for from its beginning, before anything is sent: a player seldom takes all of it. */
    onBeginning: () -> Unit
) {
    val range = rangeHeader.removePrefix("bytes=").split("-", limit = 2)
    val start = range.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val requestedEnd = range.getOrNull(1)?.toLongOrNull()
    val end = (requestedEnd ?: (fileSize - 1)).coerceAtMost(fileSize - 1)

    if (!rangeHeader.startsWith("bytes=") || fileSize <= 0L || start > end) {
        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_range"))
        return
    }

    if (start == 0L) onBeginning()
    val contentLength = end - start + 1

    call.response.header(HttpHeaders.ContentDisposition, ContentDispositionHeader.value(file.name ?: "file", disposition))
    call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$fileSize")
    call.response.header(HttpHeaders.AcceptRanges, "bytes")

    call.respondOutputStream(
        contentType = ContentType.parse(mimeType),
        status = HttpStatusCode.PartialContent,
        contentLength = contentLength
    ) {
        suspend fun send(output: java.io.OutputStream) {
            file.input()?.use { input ->
                var skipped = 0L
                while (skipped < start) {
                    if (!allowed(path)) throw StorageDeniedException()
                    val delta = input.skip(start - skipped)
                    if (delta <= 0L) break
                    skipped += delta
                }

                AuthorizedStorageIo.copy(input, output, path, allowed, contentLength)
            }
        }
        if (rest == null) send(this) else sendPart(rest, file.name ?: "file", HttpStatusCode.PartialContent, this) { send(it) }
    }
}

/**
 * Counts what the relay sends of a file, so that Activity shows it, the computer stays awake and quitting asks first.
 * The rest of a download that began over the direct link stays one entry with its beginning.
 */
private suspend fun sendPart(rest: FilePart, name: String, status: HttpStatusCode, to: java.io.OutputStream, send: suspend (java.io.OutputStream) -> Unit) {
    val id = "sent:${java.util.UUID.randomUUID()}"
    val job = currentCoroutineContext()[Job]
    TransferManager.startPart(id, rest, name, TransferSource.HOST_API) { job?.cancel(CancellationException("Local cancellation requested")) }
    var count = 0L
    try {
        send(object : java.io.FilterOutputStream(to) {
            override fun write(bytes: ByteArray, offset: Int, length: Int) { job?.ensureActive(); out.write(bytes, offset, length); count += length; TransferManager.updateProgress(id, count) }
            override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
        })
        to.flush()
        if (count == rest.total - rest.from) TransferManager.completeTransferVerified(id, status.value, count, null)
        else TransferManager.finish(id, TransferStatus.INTERRUPTED)
    } catch (failure: Throwable) {
        TransferManager.finish(id, TransferStatus.INTERRUPTED)
        throw failure
    }
}
