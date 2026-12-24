package com.pratham.cloudstorage

import com.google.gson.JsonObject
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The same real handlers are reached by relay/HTTP/P2P and durable JVM route tests. */
fun Route.nodeOfflineRoutes(prefs: KeyValueStore, storage: OfflineStorage, nodeId: () -> String,
    rootAvailable: () -> Boolean, fileMutex: Mutex, storageId: String = UUID.randomUUID().toString(), receipts: OfflineReceipts = OfflineReceipts(),
    /** Called once for each change that was really made. */
    onDone: (operation: String, path: String, actor: String) -> Unit = { _, _, _ -> }) {
    fun ApplicationCall.allowed(ticket: OfflineReceipts.Ticket? = null): (String) -> Boolean {
        val principal = storagePrincipal()
        return { path ->
            if (ticket?.cancelled?.get() == true) throw OfflineCancelled()
            rootAvailable() && principal.active(prefs) && principal.allows(path)
        }
    }
    fun ApplicationCall.context() {
        val values = request.headers.getAll("X-Storage-Context").orEmpty()
        require(values.size == 1)
        if (values.single() != storageId) throw OfflineConflict()
    }
    fun ApplicationCall.id(): String = parameters["id"].orEmpty().also { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
    fun ApplicationCall.fingerprint(): String = request.headers.getAll("X-Offline-Fingerprint").orEmpty().let {
        require(it.size == 1 && it.single().matches(Regex("[a-f0-9]{64}"))); it.single()
    }
    fun ApplicationCall.path(): CanonicalStoragePath {
        require(request.queryParameters.getAll("path").orEmpty().size == 1)
        return storagePrincipal().requirePath(request.queryParameters["path"]!!)
    }
    suspend fun ApplicationCall.guarded(block: suspend () -> Unit) {
        response.header("Cache-Control", "no-store")
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OfflineConflict) { respond(HttpStatusCode.Conflict, mapOf("error" to "OFFLINE_CONFLICT")) }
        catch (_: OfflineReviewLimit) { respond(HttpStatusCode.PayloadTooLarge, mapOf("error" to "SOURCE_REVIEW_LIMIT")) }
        catch (_: StorageDeniedException) { respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED")) }
        catch (_: IllegalArgumentException) { respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_OFFLINE_REQUEST")) }
        catch (_: IllegalStateException) { respond(HttpStatusCode.TooManyRequests, mapOf("error" to "OFFLINE_CAPACITY_REACHED")) }
        catch (_: IOException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "OFFLINE_STORAGE_UNAVAILABLE")) }
    }
    fun JsonObject.string(name: String, optional: Boolean = false): String {
        val value = get(name) ?: if (optional) return "" else throw IllegalArgumentException()
        require(value.isJsonPrimitive && value.asJsonPrimitive.isString)
        return value.asString
    }
    fun requireCurrent(allowed: (String) -> Boolean, path: CanonicalStoragePath) { if (!allowed(path.relative)) throw StorageDeniedException() }
    suspend fun ApplicationCall.execute(ticket: OfflineReceipts.Ticket, fresh: Boolean, block: () -> Unit) {
        if (fresh) {
            try {
                withContext(Dispatchers.IO) { fileMutex.withLock {
                    if (ticket.cancelled.get()) throw OfflineCancelled()
                    block()
                    ticket.state = "COMPLETED"
                } }
                onDone(ticket.operation, ticket.path, storagePrincipal().session.displayName)
            } catch (_: OfflineCancelled) { ticket.state = "CANCELLED"; ticket.error = "OFFLINE_CANCELLED" }
              catch (_: OfflineConflict) { ticket.state = "CONFLICT"; ticket.error = "OFFLINE_CONFLICT" }
              catch (_: StorageDeniedException) { ticket.state = "NEEDS_REVIEW"; ticket.error = "AUTHORITY_CHANGED" }
              catch (cancelled: CancellationException) { ticket.state = "NEEDS_REVIEW"; ticket.error = "RESULT_UNCONFIRMED"; throw cancelled }
              catch (_: Exception) { ticket.state = "NEEDS_REVIEW"; ticket.error = "RESULT_UNCONFIRMED" }
        }
        val status = when (ticket.state) {
            "COMPLETED" -> HttpStatusCode.OK
            "REPLAYING" -> HttpStatusCode.Accepted
            "CONFLICT" -> HttpStatusCode.Conflict
            "CANCELLED" -> HttpStatusCode.Conflict
            else -> HttpStatusCode.ServiceUnavailable
        }
        respond(status, ticket.payload())
    }
    get("/offline/context") {
        call.guarded {
            val principal = call.storagePrincipal()
            if (!rootAvailable() || !principal.active(prefs)) throw StorageDeniedException()
            call.respond(mapOf("version" to 1, "nodeId" to nodeId(), "profileId" to principal.profileId,
                "sessionHash" to principal.session.tokenHash, "storageId" to storageId, "expiresAt" to principal.session.expiresAt,
                "permissions" to VaultRole.fromName(principal.session.role).permissions.map { it.name }))
        }
    }
    get("/offline/inspect") {
        call.guarded {
            call.context(); val path = call.path(); val allowed = call.allowed()
            val reviewed = withContext(Dispatchers.IO) { fileMutex.withLock {
                val revision = OfflineRevision.hash(storage, path, allowed)
                val entry = storage.entry(path) ?: throw OfflineConflict()
                requireCurrent(allowed, path)
                mapOf("revision" to revision, "entry" to mapOf("path" to path.relative, "name" to entry.name, "isDirectory" to entry.isDirectory, "size" to entry.size, "lastModified" to entry.lastModified))
            } }
            requireCurrent(allowed, path)
            call.respond(reviewed)
        }
    }
    get("/offline/actions/{id}") {
        call.guarded {
            call.context()
            val ticket = receipts.get(call.storagePrincipal().session.tokenHash, call.id())
            if (ticket == null) call.respond(HttpStatusCode.NotFound, mapOf("error" to "OFFLINE_RECEIPT_UNKNOWN")) else call.respond(ticket.payload())
        }
    }
    delete("/offline/actions/{id}") {
        call.guarded {
            call.context()
            call.respond(receipts.cancel(call.storagePrincipal().session.tokenHash, call.id()).payload())
        }
    }
    post("/offline/actions/{id}") {
        call.guarded {
            call.context()
            val bytes = call.receiveChannel().readRemaining(16_385).readBytes()
            require(bytes.size <= 16_384)
            val fingerprint = call.fingerprint()
            require(offlineHash(bytes) == fingerprint)
            val parsed = strictAuthorizationJson(bytes.toString(Charsets.UTF_8)); require(parsed.isJsonObject)
            val body = parsed.asJsonObject
            val operation = body.string("type")
            val permission = when (operation) { "mkdir" -> VaultPermission.CREATE_FOLDER; "rename" -> VaultPermission.RENAME; "delete" -> VaultPermission.DELETE; else -> throw IllegalArgumentException() }
            val principal = call.storagePrincipal()
            if (!VaultRole.fromName(principal.session.role).has(permission)) throw StorageDeniedException()
            val base = principal.requirePath(body.string("path"))
            val source = when (operation) { "mkdir" -> base.child(body.string("name")); "rename" -> base.child(body.string("oldName")); else -> base }
            val destination = if (operation == "rename") base.child(body.string("newName")) else source
            require(source.segments.isNotEmpty())
            principal.requirePath(source.relative); principal.requirePath(destination.relative)
            val revision = body.string("sourceRevision", optional = operation == "mkdir")
            if (operation != "mkdir") require(revision.matches(Regex("[a-f0-9]{64}")))
            val (ticket, fresh) = receipts.begin(principal.session.tokenHash, call.id(), fingerprint, operation, source.relative)
            val allowed = call.allowed(ticket)
            call.execute(ticket, fresh) {
                requireCurrent(allowed, source); requireCurrent(allowed, destination)
                if (operation != "mkdir" && OfflineRevision.hash(storage, source, allowed) != revision) throw OfflineConflict()
                if (operation != "delete" && storage.entry(destination) != null) throw OfflineConflict()
                if (operation == "rename") {
                    fun checkDescendants(current: CanonicalStoragePath) {
                        requireCurrent(allowed, current)
                        val mapped = CanonicalStoragePath.parse((destination.segments + current.segments.drop(source.segments.size)).joinToString("/"))
                        requireCurrent(allowed, mapped)
                        if (storage.entry(current)?.isDirectory == true) storage.children(current).forEach { checkDescendants(current.child(it.name)) }
                    }
                    checkDescendants(source)
                }
                requireCurrent(allowed, source); requireCurrent(allowed, destination)
                val beforeMutation = {
                    requireCurrent(allowed, source); requireCurrent(allowed, destination)
                    if (operation != "mkdir" && OfflineRevision.hash(storage, source, allowed) != revision) throw OfflineConflict()
                }
                val success = when (operation) {
                    "mkdir" -> storage.mkdir(destination, beforeMutation)
                    "rename" -> storage.rename(source, destination, beforeMutation)
                    else -> storage.delete(source, beforeMutation, call.storagePrincipal())
                }
                if (!success) throw IOException("Mutation result unconfirmed")
            }
        }
    }
    put("/offline/actions/{id}/file") {
        call.guarded {
            call.context()
            val principal = call.storagePrincipal()
            val path = call.path(); require(path.segments.isNotEmpty())
            val values = call.request.queryParameters
            require(values.getAll("sha256").orEmpty().size == 1 && values.getAll("size").orEmpty().size == 1)
            val expectedHash = values["sha256"].orEmpty(); require(expectedHash.matches(Regex("[a-f0-9]{64}")))
            val size = values["size"]?.toLongOrNull() ?: throw IllegalArgumentException()
            require(size in 0..25L * 1024 * 1024)
            val fingerprint = call.fingerprint()
            require(offlineHash("${path.relative}\n$expectedHash\n$size".toByteArray()) == fingerprint)
            val (ticket, fresh) = receipts.begin(principal.session.tokenHash, call.id(), fingerprint, "upload", path.relative)
            val allowed = call.allowed(ticket)
            // Read the request channel only for a fresh ticket; duplicate requests never mutate.
            val source = if (fresh) call.receiveChannel().toInputStream() else null
            val transferId = "offline:${UUID.randomUUID()}"
            if (fresh) TransferManager.startTransfer(transferId, path.segments.last(), size, false, TransferSource.HOST_API,
                cancel = { receipts.cancel(principal.session.tokenHash, ticket.id) })
            try { call.execute(ticket, fresh) {
                requireCurrent(allowed, path)
                if (storage.entry(path) != null) throw OfflineConflict()
                requireCurrent(allowed, path)
                val parent = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/"))
                var current = CanonicalStoragePath.parse("")
                for (segment in parent.segments) {
                    // Traversal of a reserved container is not a listing grant: authorize
                    // the already-scoped final destination, including its exact profile segment.
                    current = current.child(segment); requireCurrent(allowed, path)
                    val entry = storage.entry(current)
                    requireCurrent(allowed, path)
                    if (entry == null) { if (!storage.mkdir(current) { requireCurrent(allowed, path) }) throw IOException("Directory unavailable") }
                    else if (!entry.isDirectory) throw OfflineConflict()
                }
                requireCurrent(allowed, path)
                val staged = storage.stage(parent, path.segments.last()) ?: throw IOException("Staging unavailable")
                var committed = false
                try {
                    var count = 0L
                    val digest = MessageDigest.getInstance("SHA-256")
                    source!!.use { input -> staged.output.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            requireCurrent(allowed, path)
                            val read = input.read(buffer)
                            requireCurrent(allowed, path)
                            if (read < 0) break
                            count += read
                            if (count > size) throw IOException("Size mismatch")
                            digest.update(buffer, 0, read); output.write(buffer, 0, read)
                            TransferManager.updateProgress(transferId, count)
                        }
                        output.flush()
                    } }
                    if (count != size || digest.digest().joinToString("") { "%02x".format(it) } != expectedHash) throw IOException("Source mismatch")
                    // Verify provider-staged bytes before publication, not merely bytes received.
                    TransferManager.phase(transferId, TransferStatus.VERIFYING)
                    requireCurrent(allowed, path)
                    val stored = staged.input() ?: throw IOException("Staged bytes cannot be verified")
                    val verified = MessageDigest.getInstance("SHA-256")
                    var storedBytes = 0L
                    stored.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            requireCurrent(allowed, path); val read = input.read(buffer); requireCurrent(allowed, path)
                            if (read < 0) break
                            storedBytes += read; if (storedBytes > size) throw IOException("Staged size mismatch")
                            verified.update(buffer, 0, read)
                        }
                    }
                    if (storedBytes != size || verified.digest().joinToString("") { "%02x".format(it) } != expectedHash) throw IOException("Staged hash mismatch")
                    requireCurrent(allowed, path)
                    if (storage.entry(path) != null) throw OfflineConflict()
                    requireCurrent(allowed, path)
                    committed = staged.commit { allowed(path.relative) }
                    if (!committed) throw IOException("Commit unconfirmed")
                    ticket.bytesWritten = count; ticket.sha256 = expectedHash
                } finally { if (!committed) staged.abort() }
            } } finally {
                source?.close()
                if (fresh) TransferManager.finish(transferId, when (ticket.state) {
                    "COMPLETED" -> TransferStatus.COMPLETED
                    "CANCELLED" -> TransferStatus.CANCELLED
                    "CONFLICT" -> TransferStatus.FAILED
                    else -> TransferStatus.NEEDS_REVIEW
                })
            }
        }
    }
}
