package com.pratham.cloudstorage

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Versioned production entry points; legacy adapters migrate onto this engine during S06.
 * The steps that change the drive (complete, cancel) take [fileMutex], and so does status, so that it answers after a
 * completion that is still queued. Starting an upload and receiving its bytes only touch this app's private journal,
 * and must not wait while a large folder moves to the Bin.
 */
fun Route.nodeVerifiedUploadRoutes(prefs: KeyValueStore, store: VerifiedUploadStore, nodeId: () -> String,
    storageId: () -> String, rootAvailable: () -> Boolean, fileMutex: Mutex,
    onUploaded: (path: String, actor: String) -> Unit = { _, _ -> },
    /** Said instead of "not allowed" when the drive went away during a request. */
    unavailableCode: () -> String = { "UPLOAD_STORAGE_UNAVAILABLE" }) {
    fun ApplicationCall.owner(): UploadOwner {
        val principal = storagePrincipal()
        if (!rootAvailable() || !principal.active(prefs)) throw StorageDeniedException()
        val currentStorage = storageId()
        val suppliedStorage = request.headers.getAll("X-Storage-Context").orEmpty()
        require(suppliedStorage.size <= 1)
        if (suppliedStorage.singleOrNull()?.let { it != currentStorage } == true) throw StorageDeniedException()
        return UploadOwner(principal.session.tokenHash, principal.session.generation, currentStorage)
    }
    fun ApplicationCall.allowed(owner: UploadOwner): (String) -> Boolean {
        val principal = storagePrincipal()
        return { path -> rootAvailable() && principal.active(prefs) && storageId() == owner.storageId && principal.allows(path) }
    }
    fun ApplicationCall.id() = parameters["id"].orEmpty().also { require(it.matches(Regex("[a-f0-9]{64}"))) }
    suspend fun ApplicationCall.guard(block: suspend () -> Unit) {
        response.header(HttpHeaders.CacheControl, "no-store")
        try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: UploadMissing) { respond(HttpStatusCode.NotFound, mapOf("error" to "UPLOAD_UNKNOWN")) }
        catch (_: UploadConflict) { respond(HttpStatusCode.Conflict, mapOf("error" to "UPLOAD_CONFLICT")) }
        catch (_: UploadStopped) { respond(HttpStatusCode.Conflict, mapOf("error" to "UPLOAD_STOPPED")) }
        catch (refused: UploadRefused) { respond(HttpStatusCode.fromValue(refused.reason.status), mapOf("error" to refused.reason.code)) }
        catch (_: StorageDeniedException) { if (!rootAvailable()) respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to unavailableCode())) else respond(HttpStatusCode.Forbidden, mapOf("error" to "UPLOAD_AUTHORITY_CHANGED")) }
        catch (_: IllegalArgumentException) { respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_UPLOAD_REQUEST")) }
        catch (_: IllegalStateException) { respond(HttpStatusCode.TooManyRequests, mapOf("error" to "UPLOAD_CAPACITY_REACHED")) }
        catch (_: IOException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "UPLOAD_STORAGE_UNAVAILABLE")) }
    }
    // A browser that lost the answer asks again; the file still arrived only once.
    val announced = java.util.Collections.synchronizedSet(HashSet<String>())
    route("/uploads/v1") {
        get("/context") { call.guard {
            val principal = call.storagePrincipal(); val owner = call.owner()
            call.respond(mapOf("version" to 1, "nodeId" to nodeId(), "profileId" to principal.profileId,
                "sessionHash" to owner.sessionHash, "storageId" to owner.storageId, "expiresAt" to principal.session.expiresAt,
                "permissions" to VaultRole.fromName(principal.session.role).permissions.map { it.name }))
        } }
        post("/init") { call.guard {
            val bytes = call.receiveChannel().readRemaining(16_385).readBytes(); require(bytes.size <= 16_384)
            val json = strictAuthorizationJson(bytes.toString(Charsets.UTF_8)).asJsonObject
            fun text(name: String): String {
                val value = json[name] ?: throw IllegalArgumentException()
                require(value.isJsonPrimitive && value.asJsonPrimitive.isString); return value.asString
            }
            fun number(name: String): Long {
                val value = json[name] ?: throw IllegalArgumentException()
                require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
                return value.asString.toLongOrNull() ?: throw IllegalArgumentException()
            }
            require(number("version") == 1L)
            val parent = CanonicalStoragePath.parse(text("targetPath"))
            val path = parent.child(text("filename")); call.storagePrincipal().requirePath(path.relative)
            val size = number("totalSize"); val chunkSize = number("chunkSize")
            require(chunkSize in 1..5L * 1024 * 1024)
            val spec = UploadSpec(path.relative, size, chunkSize.toInt(), text("sha256"), text("fingerprint")); spec.validate()
            require(number("totalChunks") == spec.chunks.toLong())
            val owner = call.owner(); val allowed = call.allowed(owner)
            val row = withContext(Dispatchers.IO) { store.initialize(owner, spec, allowed) }
            call.respond(row.payload())
        } }
        put("/{id}/chunk") { call.guard {
            val owner = call.owner(); val id = call.id(); val allowed = call.allowed(owner)
            val indices = call.request.queryParameters.getAll("chunkIndex").orEmpty(); require(indices.size == 1)
            val index = indices.single().toIntOrNull() ?: throw IllegalArgumentException()
            val hashes = call.request.headers.getAll("X-Chunk-Sha256").orEmpty(); require(hashes.size == 1)
            val row = call.receiveChannel().toInputStream().use { source ->
                withContext(Dispatchers.IO) { store.receive(owner, id, index, hashes.single(), source, allowed) }
            }
            call.respond(row.payload() + mapOf("chunkIndex" to index))
        } }
        get("/{id}/status") { call.guard {
            val owner = call.owner(); val id = call.id(); val allowed = call.allowed(owner)
            val row = withContext(Dispatchers.IO) { fileMutex.withLock { store.status(owner, id, allowed) } }
            call.respond(row.payload())
        } }
        post("/{id}/complete") { call.guard {
            val owner = call.owner(); val id = call.id(); val allowed = call.allowed(owner)
            val actor = call.storagePrincipal().session.displayName
            val row = withContext(Dispatchers.IO) { fileMutex.withLock { store.complete(owner, id, allowed) } }
            if (row.state == "COMPLETED" && announced.add(id)) onUploaded(row.spec.path, actor)
            call.respond(row.payload())
        } }
        delete("/{id}") { call.guard {
            val owner = call.owner(); val id = call.id(); val allowed = call.allowed(owner)
            val row = withContext(Dispatchers.IO) { fileMutex.withLock { store.cancel(owner, id, allowed) } }
            call.respond(row.payload() + mapOf("success" to (row.state == "CANCELLED" && row.error == null)))
        } }
    }
}
