package com.pratham.cloudstorage

import android.content.SharedPreferences
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.*
import io.ktor.utils.io.core.readBytes
import java.io.IOException
import java.io.StringReader
import kotlinx.coroutines.CancellationException

/** Shared HTTP/P2P-forwarded auth handlers, also executed directly by JVM route tests. */
fun Route.nodeAuthRoutes(
    prefs: SharedPreferences,
    attemptAllowed: (ApplicationCall) -> Boolean,
    now: () -> Long = System::currentTimeMillis,
    activity: (action: String, role: String, actor: String) -> Unit = { _, _, _ -> }
) {
    route("/auth") {
        intercept(ApplicationCallPipeline.Call) {
            call.response.header("Cache-Control", "no-store")
            call.response.header("Pragma", "no-cache")
        }
        get("/status") {
            call.authAction {
                call.respond(mapOf("hasAccount" to NodeSecurity.hasAccount(prefs), "ownerSetupRequired" to !NodeSecurity.canServe(prefs)))
            }
        }
        post("/signup") {
            call.authAction {
                if (!call.allowAuthAttempt(attemptAllowed)) return@authAction
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to "LOCAL_OWNER_SETUP_REQUIRED", "message" to "Establish the owner locally in the Android app before serving"))
            }
        }
        suspend fun ApplicationCall.loginOrVerify(verify: Boolean) = authAction {
            if (!allowAuthAttempt(attemptAllowed)) return@authAction
            if (!NodeSecurity.canServe(prefs)) {
                respond(HttpStatusCode.Locked, mapOf("error" to "LOCAL_OWNER_SETUP_REQUIRED"))
                return@authAction
            }
            val body = authBody()
            val attemptedToken = body["token"].orEmpty()
            if (verify && attemptedToken.isNotBlank()) {
                when (val status = NodeSecurity.sessionStatus(prefs, attemptedToken, now())) {
                    is NodeSecurity.SessionStatus.Valid -> respondSession(attemptedToken, status.record)
                    NodeSecurity.SessionStatus.Expired -> respond(HttpStatusCode.Gone, mapOf("error" to "SESSION_EXPIRED"))
                    else -> respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                }
                return@authAction
            }
            // The lock spans credential verification AND issuance; reset/replacement
            // cannot turn a formerly valid password into a new owner's session.
            val token = NodeSecurity.login(prefs, body["username"].orEmpty(), body["password"].orEmpty(), now())
            val session = token?.let { NodeSecurity.sessionStatus(prefs, it, now()) } as? NodeSecurity.SessionStatus.Valid
            if (token == null || session == null) {
                respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
            } else {
                respondSession(token, session.record)
                activity("login", session.record.role, session.record.displayName)
            }
        }
        post("/login") { call.loginOrVerify(false) }
        post("/verify") { call.loginOrVerify(true) }
        get("/me") {
            call.authAction {
                val session = call.authSession(prefs, now()) ?: return@authAction
                call.response.header("X-Vault-Role", session.role)
                call.respond(mapOf(
                    "role" to session.role, "displayName" to session.displayName, "username" to session.displayName,
                    "profileId" to StorageAccessPolicy.profileId(session),
                    "permissions" to VaultRole.fromName(session.role).permissions.map { it.name }
                ))
            }
        }
        post("/logout") {
            call.authAction {
                // Idempotent logout; no account-wide revocation and no alternate store.
                NodeSecurity.logout(prefs, call.nodeSessionToken())
                call.respond(HttpStatusCode.OK, mapOf("success" to true))
            }
        }
        post("/create-invite") {
            call.authAction {
                val session = call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val body = call.authBody(allowEmpty = true)
                val role = body["role"] ?: "VIEWER"
                if (role !in VaultRole.all.map { it.roleName } - "OWNER") throw AuthInputException() // S15: invites cannot grant OWNER
                val hours = body["expiryHours"]?.toIntOrNull() ?: if (body.containsKey("expiryHours")) throw AuthInputException() else 24
                val invite = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    NodeSecurity.createInvite(prefs, role, hours, now())
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(invitePayload(invite) + ("inviteCode" to invite.code))
                activity("invite_created", role, session.displayName)
            }
        }
        get("/invite/{code}") {
            call.authAction {
                val invite = NodeSecurity.findInvite(prefs, call.parameters["code"].orEmpty())
                when {
                    invite == null -> call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "INVITE_NOT_FOUND"))
                    invite.expiresAt <= now() -> call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "INVITE_EXPIRED"))
                    invite.redemptionCount >= invite.redemptionLimit -> call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "INVITE_ALREADY_USED"))
                    else -> call.respond(invitePayload(invite) - "code")
                }
            }
        }
        post("/redeem-invite") {
            call.authAction {
                if (!call.allowAuthAttempt(attemptAllowed)) return@authAction
                val body = call.authBody()
                val code = (body["inviteCode"] ?: body["invite"]).orEmpty().trim()
                val name = (body["displayName"] ?: body["name"] ?: "Guest").trim().take(64).ifBlank { "Guest" }
                val username = body["username"].orEmpty()
                val password = body["password"].orEmpty()
                val result = NodeSecurity.redeemInvite(prefs, code, name, username, password, now())
                if (result == null) {
                    val invite = NodeSecurity.findInvite(prefs, code)
                    val error = when {
                        invite == null -> "INVITE_NOT_FOUND"
                        invite.expiresAt <= now() -> "INVITE_EXPIRED"
                        invite.redemptionCount >= invite.redemptionLimit -> "INVITE_ALREADY_USED"
                        else -> "AUTH_FAILED"
                    }
                    return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to error))
                }
                val session = NodeSecurity.sessionStatus(prefs, result.first, now()) as? NodeSecurity.SessionStatus.Valid
                    ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respondSession(result.first, session.record)
                activity("invite_redeemed", session.record.role, session.record.displayName)
            }
        }
        get("/invites") {
            call.authAction {
                call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val invites = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    NodeSecurity.listInvites(prefs, now()).sortedByDescending { it.createdAt }.map(::invitePayload)
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(mapOf("invites" to invites))
            }
        }
        delete("/invites/{code}") {
            call.authAction {
                call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val revoked = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    NodeSecurity.revokeInvite(prefs, call.parameters["code"].orEmpty())
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(if (revoked) HttpStatusCode.OK else HttpStatusCode.NotFound, mapOf("success" to revoked))
            }
        }
    }

    route("/profiles") {
        intercept(ApplicationCallPipeline.Call) {
            call.response.header("Cache-Control", "no-store")
            call.response.header("Pragma", "no-cache")
        }
        get {
            call.authAction {
                val session = call.authSession(prefs, now()) ?: return@authAction
                if (session.role !in setOf("OWNER", "MANAGER")) {
                    call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
                    return@authAction
                }
                val profiles = NodeSecurity.withSession(prefs, call.nodeSessionToken(), now = now()) {
                    if (it.role !in setOf("OWNER", "MANAGER")) throw AuthInputException(HttpStatusCode.Forbidden)
                    NodeSecurity.listProfiles(prefs).map(::profilePayload)
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(mapOf("profiles" to profiles))
            }
        }
        post {
            call.authAction {
                call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val body = call.authBody()
                require(body.keys == setOf("displayName", "role", "password"))
                val profile = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    NodeSecurity.createProfile(prefs, body["displayName"].orEmpty(), body["role"].orEmpty(), body["password"].orEmpty(), now())
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(HttpStatusCode.Created, profilePayload(profile))
            }
        }
        patch("/{profileId}") {
            call.authAction {
                call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val body = call.authBody()
                require(body.keys.all { it in setOf("displayName", "role", "password", "revision") } && body.size >= 2)
                val revision = body["revision"]?.toLongOrNull()?.takeIf { it > 0 } ?: throw AuthInputException()
                val result = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    listOf(NodeSecurity.updateProfile(prefs, call.parameters["profileId"].orEmpty(), body["displayName"], body["role"], now(), body["password"], revision))
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                val profile = result.single() ?: return@authAction call.respond(HttpStatusCode.NotFound, mapOf("error" to "PROFILE_NOT_FOUND"))
                call.respond(profilePayload(profile))
            }
        }
        delete("/{profileId}") {
            call.authAction {
                call.authSession(prefs, now(), ownerOnly = true) ?: return@authAction
                val revisions = call.request.queryParameters.getAll("revision")
                val revision = revisions?.singleOrNull()?.toLongOrNull()?.takeIf { it > 0 } ?: throw AuthInputException()
                val deleted = NodeSecurity.withSession(prefs, call.nodeSessionToken(), "OWNER", now()) {
                    NodeSecurity.deleteProfile(prefs, call.parameters["profileId"].orEmpty(), revision)
                } ?: return@authAction call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
                call.respond(if (deleted) HttpStatusCode.OK else HttpStatusCode.NotFound, mapOf("success" to deleted))
            }
        }
    }
}

/** Accept only unambiguous session headers; node IDs, passwords and peer IDs are not tokens. */
fun ApplicationCall.nodeSessionToken(): String? {
    val authorization = request.headers.getAll("Authorization").orEmpty()
    val sessionHeaders = request.headers.getAll("X-Session-Token").orEmpty()
    if (authorization.size > 1 || sessionHeaders.size > 1) return null
    val bearer = authorization.singleOrNull()?.let {
        val parts = it.trim().split(Regex("\\s+"))
        if (parts.size != 2 || !parts[0].equals("Bearer", ignoreCase = true)) return null
        parts[1]
    }
    val alternate = sessionHeaders.singleOrNull()?.trim()
    if (alternate != null && alternate.isBlank()) return null
    if (bearer != null && alternate != null && bearer != alternate) return null
    return (bearer ?: alternate)?.takeIf { it.isNotBlank() && it.length <= 4096 }
}

private suspend fun ApplicationCall.authSession(prefs: SharedPreferences, now: Long, ownerOnly: Boolean = false): SecuritySession? {
    when (val status = NodeSecurity.sessionStatus(prefs, nodeSessionToken(), now)) {
        is NodeSecurity.SessionStatus.Valid -> {
            if (!ownerOnly || status.record.role == "OWNER") return status.record
            respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED"))
        }
        NodeSecurity.SessionStatus.Expired -> respond(HttpStatusCode.Gone, mapOf("error" to "SESSION_EXPIRED"))
        else -> respond(HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED"))
    }
    return null
}

private suspend fun ApplicationCall.respondSession(token: String, session: SecuritySession) {
    response.header("X-Vault-Role", session.role)
    respond(mapOf("token" to token, "role" to session.role, "username" to session.displayName,
        "profileId" to session.profileId,
        "expiresAt" to session.expiresAt, "permissions" to VaultRole.fromName(session.role).permissions.map { it.name }))
}

private fun invitePayload(invite: SecurityInvite): Map<String, Any> = mapOf(
    "code" to invite.code, "role" to invite.role, "createdAt" to invite.createdAt, "expiresAt" to invite.expiresAt,
    "redemptionLimit" to invite.redemptionLimit, "redemptionCount" to invite.redemptionCount, "singleUse" to invite.isSingleUse
)

private fun profilePayload(profile: SecurityProfile): Map<String, Any> = mapOf(
    "profileId" to profile.profileId,
    "displayName" to profile.displayName,
    "role" to profile.role,
    "createdAt" to profile.createdAt,
    "updatedAt" to profile.updatedAt,
    "isOwner" to profile.isOwner, "revision" to profile.revision, "canLogin" to profile.canLogin
)

private class AuthInputException(val status: HttpStatusCode = HttpStatusCode.BadRequest) : Exception()
private suspend fun ApplicationCall.authBody(allowEmpty: Boolean = false): Map<String, String> {
    val bytes = receiveChannel().readRemaining(16_385L).readBytes()
    if (bytes.size > 16_384) throw AuthInputException(HttpStatusCode.PayloadTooLarge)
    val text = bytes.toString(Charsets.UTF_8)
    if (allowEmpty && text.isBlank()) return emptyMap()
    try {
        val fields = mutableMapOf<String, String>()
        JsonReader(StringReader(text)).use { reader ->
            reader.isLenient = false
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                if (fields.containsKey(name)) throw AuthInputException()
                if (reader.peek() != JsonToken.STRING && !(name in setOf("expiryHours", "revision") && reader.peek() == JsonToken.NUMBER)) throw AuthInputException()
                fields[name] = reader.nextString()
            }
            reader.endObject()
            if (reader.peek() != JsonToken.END_DOCUMENT) throw AuthInputException()
        }
        return fields
    } catch (_: IOException) { throw AuthInputException() }
      catch (_: IllegalStateException) { throw AuthInputException() }
}

private suspend fun ApplicationCall.allowAuthAttempt(allowed: (ApplicationCall) -> Boolean): Boolean {
    if (allowed(this)) return true
    response.header("Retry-After", "60")
    respond(HttpStatusCode.TooManyRequests, mapOf("error" to "TOO_MANY_ATTEMPTS"))
    return false
}

private suspend fun ApplicationCall.authAction(block: suspend () -> Unit) {
    try { block() }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (input: AuthInputException) { respond(input.status, mapOf("error" to "INVALID_AUTH_REQUEST")) }
    catch (_: ProfileConflictException) { respond(HttpStatusCode.Conflict, mapOf("error" to "PROFILE_CHANGED")) }
    catch (_: IllegalArgumentException) { respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_AUTH_REQUEST")) }
    catch (_: IOException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "AUTH_STORAGE_UNAVAILABLE")) }
    catch (_: IllegalStateException) { respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "AUTH_UNAVAILABLE")) }
}
