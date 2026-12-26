package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** Scheduled folder copies. Mounted under /api after [nodeAuthorization]. */
fun Route.nodeSyncRoutes(host: NodeHost) = with(host) {
    get("/sync/folders") {
        if (!call.hasValidAuth()) return@get call.respond(HttpStatusCode.Unauthorized)
        call.respond(mapOf("folders" to sync.listEntries()))
    }

    post("/sync/folders") {
        if (!call.requirePermission(VaultPermission.UPLOAD)) return@post
        val body = call.receiveText().ifBlank { "{}" }
        try {
            val obj = JsonBody.parse(body)
             val path = obj.optString("path", "").trim()
             val destinationPath = obj.optString("destinationPath", "").trim()
             val intervalHours = obj.optInt("intervalHours", 24).coerceAtLeast(1)
            val requestedRoot = obj.optString("rootUri", "").takeIf { it.isNotBlank() }
            if (requestedRoot != null && requestedRoot != storage.rootId) return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "ROOT_NOT_ALLOWED"))
            val rootUriStr = storage.rootId
             if (path.isBlank() || destinationPath.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_source_or_destination"))
             val entry = sync.addEntry(path, destinationPath, intervalHours, rootUriStr)
            call.respond(entry)
        } catch (e: Exception) {
            NodeLog.e("SyncAPI", "add folder error", e)
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
        }
    }

    delete("/sync/folders") {
        if (!call.requirePermission(VaultPermission.DELETE)) return@delete
        val path = call.request.queryParameters["path"]?.trim() ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
        sync.removeEntry(path)
        call.respond(mapOf("success" to true))
    }

    get("/sync/status") {
        if (!call.hasValidAuth()) return@get call.respond(HttpStatusCode.Unauthorized)
        call.respond(mapOf("folders" to sync.listEntries()))
    }

    // Trigger immediate sync for a path (used by Sync Now button)
    post("/sync/trigger") {
        if (!call.requirePermission(VaultPermission.UPLOAD)) return@post
        val body = call.receiveText().ifBlank { "{}" }
        try {
            val obj = JsonBody.parse(body)
            val path = obj.optString("path", "").trim()
            if (path.isBlank()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
             val result = sync.triggerSync(path)
             val status = when (result.status) {
                 SyncStatus.SYNCED -> HttpStatusCode.OK
                 SyncStatus.CONFLICT -> HttpStatusCode.Conflict
                 SyncStatus.NEEDS_REVIEW -> HttpStatusCode.Conflict
                 SyncStatus.ERROR -> if (result.retryable) HttpStatusCode.ServiceUnavailable else HttpStatusCode.BadRequest
                 else -> HttpStatusCode.OK
             }
             call.respond(status, mapOf("status" to result.status.name, "retryable" to result.retryable, "message" to (result.message ?: "")))
        } catch (e: Exception) {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
        }
    }
}

/** Search across everything the caller may see. Mounted under /api after [nodeAuthorization]. */
fun Route.nodeSearchRoutes(host: NodeHost) = with(host) {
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
            limit = limit,
            order = ListOrder.of(call.request.queryParameters["sort"])
        )

        try {
            val (results, total) = search.search(sq, call.allowedStorage())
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
            NodeLog.e("SearchAPI", "Search failed (${e::class.simpleName})")
            call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "search_failed"))
        }
    }
}

/** The node itself: whether it's on, its space, who is connected, what happened, and preview links for media. */
fun Route.nodeStatusRoutes(host: NodeHost) = with(host) {
    // Toggle node public access (called via relay proxy from web console)
    post("/node/public") {
        if (!call.requirePermission(VaultPermission.DELETE)) return@post
        val body = call.receiveText().ifBlank { "{}" }
        try {
            val obj = JsonBody.parse(body)
            val isPublic = obj.optBoolean("isPublic", true)
            val prefs = authStore
            prefs.edit().putBoolean("node_is_public", isPublic).apply()

            publicAccessChanged(isPublic) // Immediately notify relay of the change

            call.respond(mapOf("success" to true, "isPublic" to isPublic))
        } catch (e: Exception) {
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_json"))
        }
    }

    get("/media/token") {
        val path = call.request.queryParameters["path"]
        if (path.isNullOrBlank()) {
            return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_path"))
        }

        val prefs = authStore
        val now = System.currentTimeMillis()
        val mediaToken = NodeSecurity.withSession(prefs, call.nodeSessionToken(), now = now) { session ->
            SessionMediaToken(path, minOf(session.expiresAt, now + 3600_000), session.tokenHash)
        } ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
        if (!call.isPathAllowedForUser(path)) return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
        val token = java.util.UUID.randomUUID().toString()
        mediaTokens[token] = mediaToken
        mediaTokens.entries.removeIf { it.value.expiresAt <= now || !NodeSecurity.isSessionHashValid(prefs, it.value.sessionHash, now) }

        call.respond(mapOf("token" to token, "path" to path))
    }

    get("/status") {
        val root = storage.root()
        if (storage.available() && root != null && root.canRead()) {
            call.respondText("{\"status\":\"online\"}", ContentType.Application.Json)
        } else {
            call.respond(HttpStatusCode.ServiceUnavailable, "{\"status\":\"offline\"}")
        }
    }

    // ── Connected Peers Endpoint ─────────────────────────
    get("/peers") {
        val peers = peers.value.map { peer ->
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

        val obj = JsonBody.parse(jsonStr)
        val browserId = obj.optString("browserId", "").trim()
        val newRole = PeerRole.normalize(obj.optString("role", "").trim())

        if (browserId.isBlank() || newRole.isBlank()) {
            return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "missing_fields", "message" to "Provide browserId and role"))
        }
        if (!PeerRole.isValid(newRole)) {
            return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_role", "validRoles" to PeerRole.ALL.toList()))
        }

        // Find the peer in the connected peers flow and update
        val currentPeers = peers.value
        val peerIndex = currentPeers.indexOfFirst { it.browserId == browserId }
        if (peerIndex == -1) {
            return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "peer_not_found"))
        }

        val updatedPeer = currentPeers[peerIndex].copy(role = newRole)
        val updatedList = currentPeers.toMutableList()
        updatedList[peerIndex] = updatedPeer
        peers.value = updatedList

        activity.emit("role_change", updatedPeer.displayName, call.getActorName(), "Role changed to $newRole", emptyList())

        call.respond(mapOf("success" to true, "browserId" to browserId, "role" to newRole, "displayName" to updatedPeer.displayName))
    }

    // ── Activity Feed Endpoint ───────────────────────────
    get("/activity") {
        val events = activity.history.getAll().filter { ScopedEventPolicy.permits(call.storagePrincipal().session, it.authorizationPaths, setOf("OWNER", "MANAGER")) }.map { event ->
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

    get("/storage") {
        fun answer(capacity: HostCapacity, used: Long, name: String, ready: Boolean) = mapOf(
            "total" to capacity.totalBytes,
            "free" to capacity.freeBytes,
            "used" to used,
            "totalBytes" to capacity.totalBytes,
            "freeBytes" to capacity.freeBytes,
            "usedBytes" to used,
            "healthPercent" to if (capacity.totalBytes > 0) ((used.toDouble() / capacity.totalBytes.toDouble()) * 100).toInt() else 0,
            "totalFormatted" to formatBytes(capacity.totalBytes),
            "freeFormatted" to formatBytes(capacity.freeBytes),
            "usedFormatted" to formatBytes(used),
            "mountPoint" to name,
            "isReady" to ready,
            // An older phone app would answer a request for a small picture with the whole file, so say when it is safe to ask.
            "thumbnails" to storage.makesThumbnails
        ) + DeviceName.of(authStore)?.let { mapOf("deviceName" to it) }.orEmpty()
        try {
            val root = storage.root()
            val capacity = storage.capacity()
            val used = if (capacity.totalBytes > 0) capacity.totalBytes - capacity.freeBytes else 0L
            call.respond(HttpStatusCode.OK, answer(capacity, used, root?.name ?: "Unknown", root != null && root.exists()))
        } catch (e: Exception) {
            NodeLog.e("NodeStatus", "Storage details unavailable", e)
            call.respond(HttpStatusCode.OK, answer(HostCapacity(0, 0), 0, "Unknown", false))
        }
    }
}

/** The owner's records: the audit log and totals. Mounted both at the root and under /api after [nodeAuthorization]. */
fun Route.nodeRecordRoutes(host: NodeHost) = with(host) {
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
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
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
            val capacity = storage.capacity()
            storageFree = capacity.freeBytes
            storageUsed = capacity.totalBytes - storageFree
        } catch (e: Exception) {
            NodeLog.e("Analytics", "Storage calculation error", e)
        }

        val activeSessions = NodeSecurity.sessionCount(authStore)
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

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824L -> String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }
}
