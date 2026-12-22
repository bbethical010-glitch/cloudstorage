package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receiveParameters
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

        val folderId = storage.folderId(path)
        if (folderId == null) {
            call.respond(HttpStatusCode.NotFound, "Invalid path")
            return@get
        }

        val allItems = mutableListOf<Map<String, Any?>>()

        try {
            val allowed = call.pathAccess()
            val basePath = path.trimEnd('/')
            for (entry in folderListings.list(folderId, storage::list)) {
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
                    NodeLog.e("FileContent", "File not found: $requestedPath")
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
            val mimeType = targetFile.mimeType
                ?: storage.mimeTypeForExtension(extension)
                ?: "application/octet-stream"

            val fileSize = targetFile.size
            val rangeHeader = call.request.headers[HttpHeaders.Range]
            val isDownload = call.request.queryParameters["download"] == "true"
            val disposition = if (isDownload) "attachment" else "inline"

            if (rangeHeader != null) {
                serveRangeRequest(call, targetFile, mimeType, fileSize, rangeHeader, disposition, contentPath, call.allowedStorage())
            } else {
                // respondBytesWriter sends the type and the length; setting them here too sent them twice, and a
                // browser reading "14, 14" as the length refused the file.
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
                    targetFile.input()?.use { input ->
                        val buffer = ByteArray(bufferSize())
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
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("FileContent", "Error serving file", e)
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

        val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
        val targetDir = resolveSafePath(root, path) ?: return@post call.respond(HttpStatusCode.NotFound)
        call.requireCurrentStorage(CanonicalStoragePath.parse(path).child(name).relative)
        val newDir = targetDir.createFolder(name)
        if (newDir != null) {
            activity.emit("create_folder", name, actor, authorizationPaths = listOf(CanonicalStoragePath.parse(path).child(name).relative))
            call.respond(HttpStatusCode.OK, mapOf("success" to true, "path" to CanonicalStoragePath.parse(path).child(name).relative))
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
                call.respond(HttpStatusCode.OK)
                AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FILE_RENAME, path = newName, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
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
        } catch (_: BinUnavailableException) {
            deleteCall.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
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
                AuditLogger.emit(AuditEvent(actor = actor, action = AuditAction.FILE_DELETE, path = fullPath, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS))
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
            } catch (_: BinUnavailableException) {
                return@post call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
            }
            activity.emit("delete", name, folderDeleteActor, "Folder moved to the Bin", listOf(folderPath.relative))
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

    post("/bulk_action") {
        val bulkActor = call.getActorName()
        try {
            val jsonStr: String = call.receiveText()
            val json = JsonBody.parse(jsonStr)
            val action = json.optString("action")
            val items = json.items("items")
            val destPath = json.optString("destinationPath", "")

            val root = storage.root() ?: return@post call.respond(HttpStatusCode.NotFound)
            val destDir = if (action == "move") resolveSafePath(root, destPath) else null
            if (action == "move" && destDir == null) return@post call.respond(HttpStatusCode.NotFound)
            // Validate every existing source/destination subtree before the first mutation.
            for (item in items) {
                val sourcePath = CanonicalStoragePath.parse(item.optString("path", "")).child(item.optString("name", ""))
                val sourceDoc = resolveFilePath(root, sourcePath.relative) ?: return@post call.respond(HttpStatusCode.NotFound)
                if (!call.requireCompleteTree(sourceDoc, sourcePath.relative)) return@post
                if (action == "move") {
                    val destination = CanonicalStoragePath.parse(destPath).child(item.optString("name", ""))
                    val descendants = withContext(Dispatchers.IO) { AuthorizedStorageTree.visible(sourceDoc, sourcePath, HostNode::children, HostNode::name, HostNode::isDirectory, call.walkAccess()) }
                    val allowedThere = call.walkAccess()
                    if (descendants.any { (_, childPath) -> !allowedThere((destination.segments + childPath.segments.drop(sourcePath.segments.size)).joinToString("/")) }) return@post call.respond(HttpStatusCode.Forbidden)
                }
            }

            call.requireCurrentStorage("")
            val bulkPrincipal = call.storagePrincipal()
            var binFailures = 0
            for (item in items) {
                val path = item.optString("path", "")
                val name = item.optString("name", "")
                val targetDir = resolveSafePath(root, path) ?: continue
                val targetFile = targetDir.child(name) ?: continue

                if (!call.requireCompleteTree(targetFile, CanonicalStoragePath.parse(path).child(name).relative)) return@post
                if (action == "move") call.requireCurrentStorage(CanonicalStoragePath.parse(destPath).child(name).relative)

                if (action == "delete") {
                    // Each item moves to the Bin (kept 30 days); one that can't move stays where it is.
                    try {
                        withContext(Dispatchers.IO) {
                            fileMutex.withLock {
                                bin.moveToBin(CanonicalStoragePath.parse(path).child(name).relative, bulkPrincipal.profileId, bulkPrincipal.session.displayName)
                            }
                        }
                    } catch (_: BinUnavailableException) { binFailures++ } catch (_: BinItemNotFoundException) { binFailures++ }
                } else if (action == "move" && destDir != null) {
                    try {
                        targetFile.moveTo(targetDir, destDir)
                    } catch (e: Exception) { if (e is StorageNotAnsweringException) throw e }
                }
            }
            activity.emit("bulk_$action", "${items.size} items", bulkActor)
            if (binFailures > 0) {
                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE", "notMoved" to binFailures))
            } else call.respond(HttpStatusCode.OK)
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("NodeFiles", "Bulk action failed", e)
            call.respond(HttpStatusCode.InternalServerError)
        }
    }
}

private suspend fun serveRangeRequest(
    call: ApplicationCall,
    file: HostNode,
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

    call.response.header(HttpHeaders.ContentDisposition, ContentDispositionHeader.value(file.name ?: "file", disposition))
    call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$fileSize")
    call.response.header(HttpHeaders.AcceptRanges, "bytes")

    call.respondOutputStream(
        contentType = ContentType.parse(mimeType),
        status = HttpStatusCode.PartialContent,
        contentLength = contentLength
    ) {
        file.input()?.use { input ->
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
