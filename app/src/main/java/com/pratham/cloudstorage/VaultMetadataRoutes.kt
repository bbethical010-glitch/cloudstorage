package com.pratham.cloudstorage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.utils.io.core.readBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.util.UUID

/** Authenticated host-side vault metadata persistence and migration gate. */
fun Route.vaultMetadataRoutes(
    context: Context,
    rootUri: Uri,
    prefs: SharedPreferences,
    rootAvailable: () -> Boolean,
    now: () -> Long = System::currentTimeMillis,
) {
    fun ApplicationCall.session(ownerOnly: Boolean = false): SecuritySession? {
        return when (val status = NodeSecurity.sessionStatus(prefs, nodeSessionToken(), now())) {
            is NodeSecurity.SessionStatus.Valid -> {
                if (!ownerOnly || status.record.role == "OWNER") status.record else null
            }
            else -> null
        }
    }

    fun root(): DocumentFile? = DocumentFile.fromTreeUri(context, rootUri)?.takeIf { it.exists() && it.isDirectory }
    fun metadataFile(root: DocumentFile): DocumentFile? = root.findFile(VaultMetadataContract.METADATA_FILE)
    fun java.io.InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            total += count
            require(total <= maxBytes)
            output.write(buffer, 0, count)
        }
    }
    fun hasLegacyData(root: DocumentFile): Boolean {
        val vault = root.findFile("SecureVault") ?: return false
        return vault.isDirectory && vault.listFiles().any { it.name != VaultMetadataContract.METADATA_FILE }
    }

    suspend fun ApplicationCall.authorized(ownerOnly: Boolean = false, block: suspend (ApplicationCall, SecuritySession, DocumentFile) -> Unit) {
        response.headers.append(HttpHeaders.CacheControl, "no-store")
        if (!rootAvailable()) {
            respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "STORAGE_UNAVAILABLE")); return
        }
        val current = session(ownerOnly)
        if (current == null) {
            val status = NodeSecurity.sessionStatus(prefs, nodeSessionToken(), now())
            respond(if (status == NodeSecurity.SessionStatus.Expired) HttpStatusCode.Gone else HttpStatusCode.Unauthorized,
                mapOf("error" to if (status == NodeSecurity.SessionStatus.Expired) "SESSION_EXPIRED" else "AUTH_FAILED"))
            return
        }
        val currentRoot = root()
        if (currentRoot == null) {
            respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "STORAGE_UNAVAILABLE")); return
        }
        try {
            block(this, current, currentRoot)
        } catch (failure: Throwable) {
            when (failure) {
                is IllegalArgumentException -> respond(HttpStatusCode.BadRequest, mapOf("error" to "VAULT_METADATA_INVALID"))
                is IOException -> respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "VAULT_METADATA_STORAGE_UNAVAILABLE"))
                else -> respond(HttpStatusCode.InternalServerError, mapOf("error" to "VAULT_METADATA_UNAVAILABLE"))
            }
        }
    }

    route("/vault") {
        get("/metadata") {
            call.authorized { request, _, root ->
                val file = metadataFile(root)
                if (file == null) {
                    val state = if (hasLegacyData(root)) VaultMetadataContract.State.LEGACY_DATA_PRESENT else VaultMetadataContract.State.UNCONFIGURED
                    request.respond(mapOf("status" to state.name))
                    return@authorized
                }
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(file.uri)?.use { input -> input.readBounded(VaultMetadataContract.MAX_METADATA_BYTES).toString(Charsets.UTF_8) }
                        ?: throw IOException("Cannot read vault metadata")
                }
                val validated = runCatching { VaultMetadataContract.validate(raw) }.getOrElse {
                    request.respond(HttpStatusCode.ServiceUnavailable, mapOf("status" to VaultMetadataContract.State.CORRUPT.name, "error" to "VAULT_METADATA_CORRUPT"))
                    return@authorized
                }
                request.respondText("{\"status\":\"CONFIGURED\",\"metadata\":${validated.canonical}}", ContentType.Application.Json)
            }
        }

        put("/metadata") {
            call.authorized(ownerOnly = true) { request, _, root ->
                if (metadataFile(root) != null) {
                    request.respond(HttpStatusCode.Conflict, mapOf("error" to "VAULT_ALREADY_CONFIGURED")); return@authorized
                }
                if (hasLegacyData(root)) {
                    request.respond(HttpStatusCode.Conflict, mapOf("error" to "VAULT_MIGRATION_REQUIRED")); return@authorized
                }
                val bytes = request.receiveChannel().readRemaining((VaultMetadataContract.MAX_METADATA_BYTES + 1).toLong()).readBytes()
                require(bytes.size <= VaultMetadataContract.MAX_METADATA_BYTES)
                val validated = VaultMetadataContract.validate(bytes.toString(Charsets.UTF_8))
                val pendingName = "${VaultMetadataContract.METADATA_FILE}.pending.${UUID.randomUUID()}"
                val pending = withContext(Dispatchers.IO) {
                    root.createFile("application/json", pendingName) ?: throw IOException("Cannot create vault metadata staging file")
                }
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(pending.uri, "w")?.use { output -> output.write(validated.canonical.toByteArray(Charsets.UTF_8)); output.flush() }
                            ?: throw IOException("Cannot write vault metadata staging file")
                    }
                    if (metadataFile(root) != null || !pending.renameTo(VaultMetadataContract.METADATA_FILE)) {
                        throw IOException("Vault metadata publication was not confirmed")
                    }
                    request.respond(mapOf("status" to VaultMetadataContract.State.CONFIGURED.name, "metadata" to validated.json))
                } catch (failure: Exception) {
                    runCatching { pending.delete() }
                    throw failure
                }
            }
        }
    }
}
