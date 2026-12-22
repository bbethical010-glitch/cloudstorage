package com.pratham.cloudstorage

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * The Bin for the web console. Mounted under /api after [nodeAuthorization], which has checked the session and the
 * DELETE permission (viewers cannot delete, so they have no Bin). Each handler then limits the caller to what
 * [BinStore.canManage] allows: everything for the owner, otherwise only the caller's own deletions in their scope.
 * Work on a large folder can outlast a relayed request: it is then answered 202 with the id of the unfinished [work],
 * which GET /bin lists until some minutes after it ends.
 */
fun Route.nodeBinRoutes(bin: BinStore, work: BinWork, onChanged: (action: String, detail: String, actor: String) -> Unit = { _, _, _ -> }) {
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
        val working = work.visibleTo(principal).map { job ->
            mapOf("id" to job.id, "action" to job.action, "name" to job.name, "path" to job.path, "binId" to job.binId,
                "state" to job.state.name, "result" to job.result, "error" to job.error)
        }
        call.respond(mapOf("items" to items, "working" to working, "retentionDays" to BinStore.RETENTION_MS / 86_400_000L))
    }

    post("/bin/{id}/restore") {
        val principal = call.storagePrincipal()
        val id = call.binId() ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_BIN_ID"))
        try {
            val entry = bin.visibleTo(principal).firstOrNull { it.id == id } ?: throw BinItemNotFoundException()
            val (job, restored) = work.run("restore", entry.name, entry.originalPath, principal, id, result = { it: String -> it }) {
                bin.restore(id, principal).also { onChanged("restore", it, principal.session.displayName) }
            }
            if (restored != null) call.respond(mapOf("restored" to true, "path" to restored))
            else call.respond(HttpStatusCode.Accepted, mapOf("working" to job.id))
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
            val entry = bin.visibleTo(principal).firstOrNull { it.id == id } ?: throw BinItemNotFoundException()
            val (job, erased) = work.run("erase", entry.name, entry.originalPath, principal, id) {
                bin.erase(id, principal); onChanged("erase", id, principal.session.displayName); true
            }
            if (erased != null) call.respond(mapOf("erased" to true))
            else call.respond(HttpStatusCode.Accepted, mapOf("working" to job.id))
        } catch (_: BinItemNotFoundException) {
            call.respond(HttpStatusCode.NotFound, mapOf("error" to "NOT_IN_BIN"))
        } catch (_: BinUnavailableException) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
        }
    }

    post("/bin/empty") {
        val principal = call.storagePrincipal()
        try {
            val (job, erased) = work.run("empty", "", "", principal, result = { it: Int -> it.toString() }) {
                bin.empty(principal).also { onChanged("empty", it.toString(), principal.session.displayName) }
            }
            if (erased != null) call.respond(mapOf("erased" to erased))
            else call.respond(HttpStatusCode.Accepted, mapOf("working" to job.id))
        } catch (_: BinUnavailableException) {
            call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "BIN_UNAVAILABLE"))
        }
    }
}
