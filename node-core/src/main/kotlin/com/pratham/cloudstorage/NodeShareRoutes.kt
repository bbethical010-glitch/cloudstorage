package com.pratham.cloudstorage

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only storage I/O is abstracted; all public authorization/password/HTTP behavior is production code. */
interface ShareStorage {
    data class Entry(val name: String, val path: String, val isDirectory: Boolean, val size: Long, val lastModified: Long, val identity: String? = null)
    interface PendingUpload {
        val identity: String? get() = null
        val output: OutputStream
        fun input(): InputStream? = null
        fun commit(): Boolean
        fun commit(allowed: () -> Boolean): Boolean {
            if (!allowed()) throw StorageDeniedException()
            return commit()
        }
        fun abort()
    }
    fun entry(path: CanonicalStoragePath): Entry?
    fun children(path: CanonicalStoragePath): List<Entry>
    fun input(path: CanonicalStoragePath): InputStream?
    fun stage(parent: CanonicalStoragePath, name: String): PendingUpload?
}

fun Route.nodeShareRoutes(
    prefs: KeyValueStore,
    shares: PublicShareAccess,
    storage: ShareStorage,
    /** Called after a share link is really created (G3: audit event for the "share something" mission). */
    onShareCreated: (path: String, actor: String) -> Unit = { _, _ -> },
    /** Called after someone stopped a share link that still worked. */
    onShareStopped: (actor: String) -> Unit = {},
    /** Called after someone added or got a file through a share link. They have no name: a link needs no account. */
    onShareUsed: (action: AuditAction, path: String) -> Unit = { _, _ -> },
    shareUrl: (ApplicationCall, String) -> String
) {
    fun ApplicationCall.principal(): PublicShareAccess.Principal? =
        (NodeSecurity.sessionStatus(prefs, nodeSessionToken()) as? NodeSecurity.SessionStatus.Valid)?.record?.let(PublicShareAccess.Principal::fromSession)
    fun ApplicationCall.actor(): String = (NodeSecurity.sessionStatus(prefs, nodeSessionToken()) as? NodeSecurity.SessionStatus.Valid)?.record?.displayName ?: "Someone"
    suspend fun ApplicationCall.body(): com.google.gson.JsonObject {
        val text = receiveText()
        require(text.length <= 16_384)
        val json = strictAuthorizationJson(text)
        require(json.isJsonObject)
        val obj = json.asJsonObject
        for (field in listOf("path", "permission", "password")) obj[field]?.let { require(it.isJsonPrimitive && it.asJsonPrimitive.isString) }
        obj["passwordProtected"]?.let { require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) }
        obj["expiresInHours"]?.let {
            require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber)
            val value = it.asBigDecimal
            require(value.stripTrailingZeros().scale() <= 0 && value >= java.math.BigDecimal.ONE && value <= java.math.BigDecimal(720))
        }
        return obj
    }
    suspend fun ApplicationCall.denied(result: PublicShareAccess.Result.Denied) {
        result.retryAfterSeconds?.let { response.header("Retry-After", it.toString()) }
        respond(HttpStatusCode.fromValue(result.error.httpStatus), mapOf("error" to result.error.name))
    }
    suspend fun ApplicationCall.action(block: suspend () -> Unit) {
        response.header("Cache-Control", "no-store")
        response.header("Referrer-Policy", "no-referrer")
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: PublicShareStateUnavailableException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "SHARE_STATE_UNAVAILABLE")) }
        catch (_: StorageDeniedException) { respond(HttpStatusCode.Forbidden, mapOf("error" to "SHARE_PATH_OUT_OF_SCOPE")) }
        catch (_: IllegalArgumentException) { respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_SHARE_REQUEST")) }
        catch (_: java.io.IOException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "SHARE_STORAGE_UNAVAILABLE")) }
        catch (_: SecurityException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "SHARE_STORAGE_UNAVAILABLE")) }
    }
    fun ApplicationCall.grant(): String? {
        val headers = request.headers.getAll("X-Share-Access").orEmpty()
        val query = request.queryParameters.getAll("shareAccess").orEmpty()
        require(headers.size <= 1 && query.size <= 1)
        if (headers.isNotEmpty() && query.isNotEmpty()) require(headers.single() == query.single())
        return headers.singleOrNull() ?: query.singleOrNull()
    }
    fun payload(share: PublicShareAccess.Share): Map<String, Any> = mapOf(
        "token" to share.token, "path" to share.path.relative, "isDirectory" to share.isDirectory,
        "permission" to share.permission.name, "passwordProtected" to share.passwordProtected,
        "createdAt" to share.createdAt, "expiresAt" to share.expiresAt
    )
    suspend fun ApplicationCall.access(operation: PublicShareAccess.Operation, requested: String? = request.queryParameters["path"]): PublicShareAccess.Access? {
        require(request.queryParameters.getAll("path").orEmpty().size <= 1)
        return when (val result = shares.authorize(parameters["token"].orEmpty(), operation, requested, grant())) {
            is PublicShareAccess.Result.Allowed -> result.value
            is PublicShareAccess.Result.Denied -> { denied(result); null }
        }
    }
    suspend fun writeArchive(zip: ZipOutputStream, shareToken: String, accessToken: String?, entry: ShareStorage.Entry,
                             archivePath: String, counters: LongArray) {
        if (archivePath.length > 512 || archivePath.contains(Regex("[\\u0000-\\u001f\\u007f]")) || archivePath.contains('\\')) {
            throw IllegalArgumentException("Invalid archive entry")
        }
        if (shares.authorize(shareToken, PublicShareAccess.Operation.DOWNLOAD, entry.path, accessToken = accessToken) !is PublicShareAccess.Result.Allowed) {
            throw StorageDeniedException()
        }
        if (entry.isDirectory) {
            zip.putNextEntry(ZipEntry("$archivePath/"))
            zip.closeEntry()
            storage.children(CanonicalStoragePath.parse(entry.path)).forEach { child ->
                val childName = child.name
                require(childName.isNotBlank() && childName !in setOf(".", "..") && !childName.contains('/') && !childName.contains('\\'))
                writeArchive(zip, shareToken, accessToken, child, "$archivePath/$childName", counters)
            }
            return
        }
        counters[0]++
        require(counters[0] <= 10_000) { "Share archive contains too many files" }
        val input = storage.input(CanonicalStoragePath.parse(entry.path)) ?: throw java.io.IOException("Share file unavailable")
        zip.putNextEntry(ZipEntry(archivePath))
        input.use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (shares.authorize(shareToken, PublicShareAccess.Operation.DOWNLOAD, entry.path, accessToken = accessToken) !is PublicShareAccess.Result.Allowed) {
                    throw StorageDeniedException()
                }
                val read = source.read(buffer)
                if (read < 0) break
                counters[1] = counters[1] + read
                require(counters[1] <= 5L * 1024L * 1024L * 1024L) { "Share archive is too large" }
                zip.write(buffer, 0, read)
            }
        }
        zip.closeEntry()
    }
    post("/shares") {
        call.action {
            if (call.principal() == null) return@action call.respond(HttpStatusCode.Unauthorized)
            val body = call.body()
            val path = CanonicalStoragePath.parse(body["path"]?.asString ?: throw IllegalArgumentException())
            val entry = storage.entry(path) ?: return@action call.respond(HttpStatusCode.NotFound, mapOf("error" to "SHARE_PATH_NOT_FOUND"))
            val permission = when (body["permission"]?.asString?.uppercase(java.util.Locale.ROOT) ?: "READ_ONLY") {
                "READ_ONLY" -> PublicShareAccess.Permission.READ_ONLY
                "READ_WRITE" -> PublicShareAccess.Permission.READ_WRITE
                else -> throw IllegalArgumentException()
            }
            val protected = body["passwordProtected"]?.asBoolean ?: body.has("password")
            val result = shares.managementTransaction {
                NodeSecurity.withSession(prefs, call.nodeSessionToken()) { session ->
                    shares.create(PublicShareAccess.Principal.fromSession(session), path, entry.isDirectory, permission, body["expiresInHours"]?.asInt ?: 24, protected, body["password"]?.asString)
                }
            } ?: return@action call.respond(HttpStatusCode.Unauthorized)
            when (result) {
                is PublicShareAccess.Result.Allowed -> {
                    call.respond(payload(result.value) + ("shareUrl" to shareUrl(call, result.value.token)))
                    onShareCreated(path.relative, call.actor())
                }
                is PublicShareAccess.Result.Denied -> call.denied(result)
            }
        }
    }
    get("/shares") {
        call.action {
            val result = shares.managementTransaction {
                NodeSecurity.withSession(prefs, call.nodeSessionToken()) { shares.list(PublicShareAccess.Principal.fromSession(it)) }
            } ?: return@action call.respond(HttpStatusCode.Unauthorized)
            when (result) {
                is PublicShareAccess.Result.Allowed -> call.respond(mapOf("shares" to result.value.map { payload(it) + ("shareUrl" to shareUrl(call, it.token)) }))
                is PublicShareAccess.Result.Denied -> call.denied(result)
            }
        }
    }
    delete("/shares/{token}") {
        call.action {
            val result = shares.managementTransaction {
                NodeSecurity.withSession(prefs, call.nodeSessionToken()) { shares.revoke(PublicShareAccess.Principal.fromSession(it), call.parameters["token"].orEmpty()) }
            } ?: return@action call.respond(HttpStatusCode.Unauthorized)
            when (result) {
                is PublicShareAccess.Result.Allowed -> { call.respond(mapOf("revoked" to result.value)); if (result.value) onShareStopped(call.actor()) }
                is PublicShareAccess.Result.Denied -> call.denied(result)
            }
        }
    }
    post("/share/{token}/unlock") {
        call.action {
            val password = call.body()["password"]?.asString.orEmpty()
            when (val result = shares.unlock(call.parameters["token"].orEmpty(), password)) {
                is PublicShareAccess.Result.Allowed -> call.respond(mapOf("accessToken" to result.value.accessToken, "expiresAt" to result.value.expiresAt))
                is PublicShareAccess.Result.Denied -> call.denied(result)
            }
        }
    }
    get("/share/{token}/files") {
        call.action {
            val access = call.access(PublicShareAccess.Operation.LIST) ?: return@action
            val target = storage.entry(access.path) ?: return@action call.respond(HttpStatusCode.NotFound)
            val entries = if (target.isDirectory) storage.children(access.path) else listOf(target)
            val visible = entries.filter { shares.canReadChild(access.share.token, it.path, call.grant()) }
            call.access(PublicShareAccess.Operation.LIST, access.path.relative) ?: return@action
            call.respond(mapOf("path" to access.path.relative, "permission" to access.share.permission.name, "isDirectory" to target.isDirectory,
                "items" to visible.map { mapOf("name" to it.name, "path" to it.path, "isDirectory" to it.isDirectory, "size" to it.size, "lastModified" to it.lastModified) }))
        }
    }
    get("/share/{token}/download") {
        call.action {
            val access = call.access(PublicShareAccess.Operation.DOWNLOAD) ?: return@action
            val target = storage.entry(access.path) ?: return@action call.respond(HttpStatusCode.NotFound)
            if (target.isDirectory) return@action call.respond(HttpStatusCode.BadRequest, mapOf("error" to "SHARE_DOWNLOAD_REQUIRES_FILE"))
            val input = storage.input(access.path) ?: return@action call.respond(HttpStatusCode.ServiceUnavailable)
            call.response.header(HttpHeaders.ContentDisposition, ContentDispositionHeader.value(target.name))
            // With the size declared, every browser notices a file that stops short. Some providers report 0 for "unknown".
            call.respondTrackedDownload(ContentType.Application.OctetStream, contentLength = target.size.takeIf { it > 0 }) {
                input.use { source ->
                    AuthorizedStorageIo.copy(source, this, access.path.relative, { path ->
                        shares.authorize(access.share.token, PublicShareAccess.Operation.DOWNLOAD, path, call.grant()) is PublicShareAccess.Result.Allowed
                    })
                }
            }
            onShareUsed(AuditAction.FILE_DOWNLOAD, access.path.relative)
        }
    }
    get("/share/{token}/download-archive") {
        call.action {
            val requested = call.request.queryParameters["path"]
            val access = call.access(PublicShareAccess.Operation.DOWNLOAD, requested) ?: return@action
            val target = storage.entry(access.path) ?: return@action call.respond(HttpStatusCode.NotFound)
            if (!target.isDirectory || !access.share.isDirectory) {
                return@action call.respond(HttpStatusCode.BadRequest, mapOf("error" to "SHARE_ARCHIVE_REQUIRES_FOLDER"))
            }
            val safeName = target.name.replace(Regex("[\\r\\n\"\\\\/]"), "_").ifBlank { "shared-folder" }
            // Read before the reply starts: a folder that cannot be read is an error, not a broken zip.
            val top = withContext(Dispatchers.IO) { storage.children(access.path) }
            call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"$safeName.zip\"")
            call.respondTrackedDownload(ContentType.Application.Zip) {
                // Finished only when everything is in it: closing it after a failure would give a short zip a valid ending.
                val zip = ZipOutputStream(this)
                val counters = longArrayOf(0L, 0L)
                top.forEach { child ->
                    require(child.name.isNotBlank() && child.name !in setOf(".", "..") && !child.name.contains('/') && !child.name.contains('\\'))
                    writeArchive(zip, access.share.token, call.grant(), child, child.name, counters)
                }
                zip.finish()
            }
            onShareUsed(AuditAction.FILE_DOWNLOAD, access.path.relative)
        }
    }
    post("/share/{token}/upload") {
        call.action {
            val listing = call.access(PublicShareAccess.Operation.LIST) ?: return@action
            require(call.request.queryParameters.getAll("filename").orEmpty().size == 1)
            val name = call.request.queryParameters["filename"]!!
            val destination = listing.path.child(name)
            val access = call.access(PublicShareAccess.Operation.UPLOAD, destination.relative) ?: return@action
            if (storage.entry(listing.path)?.isDirectory != true) return@action call.respond(HttpStatusCode.BadRequest)
            if (storage.entry(destination) != null) return@action call.respond(HttpStatusCode.Conflict, mapOf("error" to "SHARE_FILE_EXISTS"))
            val max = 25L * 1024L * 1024L
            val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (declared != null && (declared < 0 || declared > max)) return@action call.respond(HttpStatusCode.PayloadTooLarge)
            val staged = storage.stage(listing.path, name) ?: return@action call.respond(HttpStatusCode.ServiceUnavailable)
            var committed = false
            var count = 0L
            var publishing = false
            val transferId = "share:${java.util.UUID.randomUUID()}"
            TransferManager.startTransfer(transferId, name, declared ?: -1, false, TransferSource.HOST_API)
            try {
                // Off the server's own threads: they may not wait for the next bytes, and there any file larger than the first few KB fails.
                val tooLarge = withContext(Dispatchers.IO) {
                    call.receiveChannel().toInputStream().use { input -> staged.output.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (shares.authorize(access.share.token, PublicShareAccess.Operation.UPLOAD, destination.relative, call.grant()) !is PublicShareAccess.Result.Allowed) throw StorageDeniedException()
                            val read = input.read(buffer)
                            if (shares.authorize(access.share.token, PublicShareAccess.Operation.UPLOAD, destination.relative, call.grant()) !is PublicShareAccess.Result.Allowed) throw StorageDeniedException()
                            if (read < 0) break
                            count += read
                            if (count > max) return@withContext true
                            output.write(buffer, 0, read)
                            TransferManager.updateProgress(transferId, count)
                        }
                        output.flush()
                    } }
                    false
                }
                if (tooLarge) return@action call.respond(HttpStatusCode.PayloadTooLarge)
                if (declared != null && declared != count) throw java.io.IOException("Incomplete upload")
                if (shares.authorize(access.share.token, PublicShareAccess.Operation.UPLOAD, destination.relative, call.grant()) !is PublicShareAccess.Result.Allowed) throw StorageDeniedException()
                TransferManager.phase(transferId, TransferStatus.VERIFYING)
                publishing = true
                committed = staged.commit { shares.authorize(access.share.token, PublicShareAccess.Operation.UPLOAD, destination.relative, call.grant()) is PublicShareAccess.Result.Allowed }
                if (!committed) throw java.io.IOException("Unable to commit upload")
                call.respond(mapOf("success" to true, "bytesWritten" to count))
                onShareUsed(AuditAction.FILE_UPLOAD, destination.relative)
            } finally {
                TransferManager.finish(transferId, if (committed) TransferStatus.COMPLETED else if (publishing) TransferStatus.NEEDS_REVIEW else TransferStatus.FAILED)
                if (!committed) staged.abort()
            }
        }
    }
}

/** Forwarded Host/Referer are not URL authority. Allow only configured or explicit loopback origins. */
fun trustedShareOrigin(requestOrigin: String?, configuredRelay: String): String {
    fun origin(raw: String): String {
        val uri = URI(raw)
        require(uri.userInfo == null && uri.host != null && uri.fragment == null && uri.query == null)
        require(uri.scheme == "https" || (uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost", "::1")))
        return "${uri.scheme}://${uri.rawAuthority}"
    }
    val configured = origin(configuredRelay)
    val selected = requestOrigin?.let { runCatching { origin(it) }.getOrNull() }
    if (selected != null) {
        val host = URI(selected).host
        if (selected == configured || host in setOf("127.0.0.1", "localhost", "::1")) return selected
    }
    return configured
}
