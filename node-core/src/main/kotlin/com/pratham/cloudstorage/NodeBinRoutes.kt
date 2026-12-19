package com.pratham.cloudstorage

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * The Bin for the web console. Mounted under /api after [nodeAuthorization], which has checked the session and the
 * DELETE permission (viewers cannot delete, so they have no Bin). Each handler then limits the caller to what
 * [BinStore.canManage] allows: everything for the owner, otherwise only the caller's own deletions in their scope.
 */
fun Route.nodeBinRoutes(bin: BinStore, onChanged: (action: String, detail: String, actor: String) -> Unit = { _, _, _ -> }) {
    fun ApplicationCall.binId(): String? = parameters["id"]?.takeIf { BinStore.ID.matches(it) }

    get("/bin") {
        val principal = call.storagePrincipal()
        val owner = principal.session.role == "OWNER"
        val items = bin.visibleTo(principal).map { entry ->
            mapOf(
                "id" to entry.id, "name" to entry.name, "originalPath" to entry.originalPath,
                "isDirectory" to entry.isDirectory, "size" to entry.size,
                "deletedAt" to entry.deletedAt, "expiresAt" to bin.expiresAt(entry),
                // Only the owner sees who deleted something; everyone else only sees their own deletions.
                "deletedBy" to if (owner) entry.deletedByName else null,
            )
        }
        call.respond(mapOf("items" to items, "retentionDays" to BinStore.RETENTION_MS / 86_400_000L))
    }

    post("/bin/{id}/restore") {
        val principal = call.storagePrincipal()
        val id = call.binId() ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_BIN_ID"))
        try {
            val restored = bin.restore(id, principal)
            onChanged("restore", restored, principal.session.displayName)
            call.respond(mapOf("restored" to true, "path" to restored))
        } catch (_: BinItemNotFoundException) {
            call.respond(HttpStatusCode.NotFound, mapOf("error" to "NOT_IN_BIN"))
        } catch (_: StorageDeniedException) {
            call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))
        } catch (_: BinUnavailableException) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
        }
    }

    delete("/bin/{id}") {
        val principal = call.storagePrincipal()
        val id = call.binId() ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_BIN_ID"))
        try {
            bin.erase(id, principal)
            onChanged("erase", id, principal.session.displayName)
            call.respond(mapOf("erased" to true))
        } catch (_: BinItemNotFoundException) {
            call.respond(HttpStatusCode.NotFound, mapOf("error" to "NOT_IN_BIN"))
        } catch (_: BinUnavailableException) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
        }
    }

    post("/bin/empty") {
        val principal = call.storagePrincipal()
        val erased = bin.empty(principal)
        onChanged("empty", erased.toString(), principal.session.displayName)
        call.respond(mapOf("erased" to erased))
    }
}
