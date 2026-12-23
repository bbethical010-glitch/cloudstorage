package com.pratham.cloudstorage

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.Route
import io.ktor.util.AttributeKey
import java.io.StringReader
import java.net.URLDecoder

/** Every retained method/route is declared; no implicit privilege on an unmapped API. */
object NodeRoutePolicy {
    data class Rule(val permission: VaultPermission? = null, val roles: Set<String>? = null, val public: Boolean = false)
    private val any = Rule(VaultPermission.BROWSE)
    private val download = Rule(VaultPermission.DOWNLOAD)
    private val upload = Rule(VaultPermission.UPLOAD)
    private val owner = Rule(roles = setOf("OWNER"))
    private val manager = Rule(roles = setOf("OWNER", "MANAGER"))
    private val routes = mapOf(
        "GET" to mapOf(
            "/api/status" to Rule(public = true), "/api/health" to Rule(public = true), "/api/guest/files" to Rule(public = true),
            "/api/files" to any, "/api/search" to any, "/api/storage" to any,
            "/api/favorites" to any, "/api/recent" to any, "/api/bin" to Rule(VaultPermission.DELETE),
            "/api/vault/metadata" to any,
            "/api/profiles" to manager,
            "/api/offline/context" to any, "/api/offline/inspect" to any,
            "/api/uploads/v1/context" to upload,
            "/api/file-content" to download, "/api/media/token" to download,
            "/api/download" to download, "/api/download-folder" to download, "/api/download_folder" to download, "/api/download_bulk" to download,
            "/api/trash" to owner, "/api/shares" to manager, "/api/peers" to manager, "/api/activity" to manager,
            "/api/sync/folders" to owner, "/api/sync/status" to owner,
            "/audit" to owner, "/audit/export" to owner, "/analytics/summary" to owner,
            "/api/audit" to owner, "/api/audit/export" to owner, "/api/analytics/summary" to owner
        ),
        "POST" to mapOf(
            "/api/folder" to Rule(VaultPermission.CREATE_FOLDER), "/api/mkdir" to Rule(VaultPermission.CREATE_FOLDER),
            "/api/rename" to Rule(VaultPermission.RENAME), "/api/delete" to Rule(VaultPermission.DELETE),
            "/api/folder_delete" to Rule(VaultPermission.DELETE), "/api/bulk_action" to Rule(VaultPermission.RENAME),
            "/api/folder_manifest" to upload, "/api/folder_complete" to upload,
            "/api/upload/archive" to upload, "/api/upload/archive/chunk" to upload,
            "/api/upload_chunk" to upload, "/api/upload_complete" to upload, "/api/uploads/init" to upload,
            "/api/shares" to manager, "/api/sync/folders" to owner, "/api/sync/trigger" to owner,
            "/api/node/public" to owner, "/api/peers/role" to owner, "/api/profiles" to owner,
            "/api/favorites" to any, "/api/bin/empty" to Rule(VaultPermission.DELETE)
        ),
        "DELETE" to mapOf("/api/delete" to Rule(VaultPermission.DELETE), "/api/sync/folders" to owner, "/api/favorites" to any),
        "PUT" to mapOf("/api/vault/metadata" to owner)
    )
    fun rule(method: String, path: String): Rule? {
        val m = if (method == "HEAD") "GET" else method
        if (path in setOf("/api/auth/status", "/api/auth/me", "/api/auth/invites") && m == "GET") return Rule(public = true)
        if (path in setOf("/api/auth/signup", "/api/auth/login", "/api/auth/verify", "/api/auth/logout", "/api/auth/create-invite", "/api/auth/redeem-invite") && m == "POST") return Rule(public = true)
        if (Regex("^/api/auth/invite/[^/]+$").matches(path) && m == "GET") return Rule(public = true)
        if (Regex("^/api/auth/invites/[^/]+$").matches(path) && m == "DELETE") return Rule(public = true)
        if (Regex("^/api/profiles/[^/]+$").matches(path) && m in setOf("PATCH", "DELETE")) return owner
        if (Regex("^/api/share/[^/]+/(files|download|download-archive)$").matches(path) && m == "GET") return Rule(public = true)
        if (Regex("^/api/share/[^/]+/(upload|unlock)$").matches(path) && m == "POST") return Rule(public = true)
        if (Regex("^/api/shares/[^/]+$").matches(path) && m == "DELETE") return manager
        if (Regex("^/api/offline/actions/[A-Za-z0-9_-]{1,128}$").matches(path) && m in setOf("GET", "POST", "DELETE")) return any // POST enforces its operation-specific permission in the handler.
        if (Regex("^/api/offline/actions/[A-Za-z0-9_-]{1,128}/file$").matches(path) && m == "PUT") return upload
        // The Bin: ids, not paths; each handler limits the caller to the items they may manage (BinStore.canManage).
        if (Regex("^/api/bin/[a-f0-9]{32}/restore$").matches(path) && m == "POST") return Rule(VaultPermission.DELETE)
        if (Regex("^/api/bin/[a-f0-9]{32}$").matches(path) && m == "DELETE") return Rule(VaultPermission.DELETE)
        if (path == "/api/uploads/v1/init" && m == "POST") return upload
        if (Regex("^/api/uploads/v1/[a-f0-9]{64}/status$").matches(path) && m == "GET") return upload
        if (Regex("^/api/uploads/v1/[a-f0-9]{64}/chunk$").matches(path) && m == "PUT") return upload
        if (Regex("^/api/uploads/v1/[a-f0-9]{64}/complete$").matches(path) && m == "POST") return upload
        if (Regex("^/api/uploads/v1/[a-f0-9]{64}$").matches(path) && m == "DELETE") return upload
        if (Regex("^/api/uploads/[^/]+/status$").matches(path) && m == "GET") return upload
        if (Regex("^/api/uploads/[^/]+/chunk$").matches(path) && m == "PUT") return upload
        if (Regex("^/api/uploads/[^/]+$").matches(path) && m == "DELETE") return upload
        return routes[m]?.get(path)
    }
    fun permits(rule: Rule, session: SecuritySession?): Boolean {
        if (rule.public) return true
        if (session == null || session.role !in setOf("OWNER", "MANAGER", "EDITOR", "VIEWER")) return false
        if (rule.roles != null && session.role !in rule.roles) return false
        return rule.permission == null || VaultRole.fromName(session.role).has(rule.permission)
    }
}

/** Immutable authoritative principal attached by the central gate. */
data class StoragePrincipal(val session: SecuritySession) {
    val profileId: String = StorageAccessPolicy.profileId(session)
    fun allows(path: String): Boolean = StorageAccessPolicy.canAccess(session.role, profileId, path)
    fun active(prefs: KeyValueStore): Boolean = NodeSecurity.isSessionHashValid(prefs, session.tokenHash)
    fun requirePath(path: String): CanonicalStoragePath {
        val canonical = CanonicalStoragePath.parse(path)
        if (!allows(canonical.relative)) throw StorageDeniedException()
        return canonical
    }
}
class StorageDeniedException : SecurityException("Storage scope denied")
val StoragePrincipalKey = AttributeKey<StoragePrincipal>("validated-storage-principal")
fun ApplicationCall.storagePrincipal(): StoragePrincipal = attributes[StoragePrincipalKey]

/** Request paths include all final/source/destination names, not only a convenient parent. */
object NodeRequestPaths {
    private fun field(values: Map<String, List<String>>, key: String): String? {
        val all = values[key].orEmpty()
        require(all.size <= 1) { "Ambiguous path parameter" }
        return all.singleOrNull()
    }
    fun paths(endpoint: String, query: Map<String, List<String>>, form: Map<String, List<String>> = emptyMap(), json: JsonElement? = null, targetHeader: String? = null): List<String> {
        val paths = mutableListOf<String>()
        fun q(k: String) = field(query, k)
        fun f(k: String) = field(form, k)
        fun add(raw: String?) { if (raw != null) paths += CanonicalStoragePath.parse(raw).relative }
        fun child(parent: String?, name: String?) {
            if (name != null) paths += CanonicalStoragePath.parse(parent.orEmpty()).child(name).relative
            else add(parent)
        }
        val path = q("path") ?: f("path")
        if (q("path") != null && f("path") != null) require(CanonicalStoragePath.parse(q("path")!!) == CanonicalStoragePath.parse(f("path")!!))
        when (endpoint) {
            "/api/download" -> child(path, q("file"))
            "/api/download_folder" -> child(path, q("folder"))
            "/api/folder", "/api/mkdir", "/api/folder_delete" -> child(path.orEmpty(), f("name"))
            "/api/rename" -> { child(path, f("oldName") ?: f("id")); child(path, f("newName")) }
            "/api/delete" -> child(path.orEmpty(), q("name") ?: f("name"))
            // Starring and unstarring name one item; listing names none (each stored item is re-checked when listed).
            "/api/favorites" -> add(path)
            "/api/file-content" -> {
                val relative = q("relativePath")
                if (path != null && relative != null) require(CanonicalStoragePath.parse(path) == CanonicalStoragePath.parse(relative))
                add(path ?: relative ?: "")
            }
            "/api/folder_complete" -> child(path.orEmpty(), q("folder")?.takeIf { it.isNotEmpty() })
            "/api/upload_chunk" -> {
                val relative = q("relativePath")?.takeIf { it.isNotEmpty() }
                if (relative != null) add(listOf(path.orEmpty(), relative).filter { it.isNotEmpty() }.joinToString("/"))
                else child(path.orEmpty(), q("filename") ?: q("fileName"))
                // Validate client name too; sanitization cannot turn traversal into an allowed file.
                (q("filename") ?: q("fileName"))?.let { CanonicalStoragePath.parse("").child(it) }
            }
            "/api/upload/archive", "/api/upload/archive/chunk" -> {
                val target = q("targetPath")
                val header = targetHeader?.let { URLDecoder.decode(it, "UTF-8") }
                if (target != null && header != null) require(CanonicalStoragePath.parse(target) == CanonicalStoragePath.parse(header))
                add(header ?: target ?: "")
                (q("batchId") ?: field(query, "uploadId"))?.let { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
            }
            "/api/download_bulk" -> {
                val body = q("items") ?: "[]"
                require(body.length <= 2_000_000)
                items(strictAuthorizationJson(body), paths)
            }
            "/api/folder_manifest" -> {
                add(path.orEmpty())
                require(json?.isJsonArray == true)
                json!!.asJsonArray.forEach { item ->
                    val relative = item.asJsonObject["relativePath"]?.asString.orEmpty()
                    if (relative.isNotEmpty()) add(listOf(path.orEmpty(), relative).filter { it.isNotEmpty() }.joinToString("/"))
                }
            }
            "/api/bulk_action" -> {
                val obj = json!!.asJsonObject
                val action = obj["action"]?.asString
                require(action in setOf("move", "delete"))
                items(obj["items"], paths)
                if (action == "move") {
                    val destination = obj["destinationPath"]?.asString ?: throw IllegalArgumentException()
                    add(destination)
                    obj["items"].asJsonArray.forEach { item -> child(destination, item.asJsonObject["name"]?.asString) }
                }
            }
            "/api/uploads/init" -> {
                val obj = json!!.asJsonObject
                add(obj["targetPath"]?.asString.orEmpty())
                child(obj["targetPath"]?.asString, obj["filename"]?.asString)
            }
            "/api/sync/folders", "/api/sync/trigger", "/api/shares" -> {
                val objectBody = json?.takeIf { it.isJsonObject }?.asJsonObject
                add(objectBody?.get("path")?.asString ?: path)
                if (endpoint == "/api/sync/folders" && objectBody?.has("destinationPath") == true) {
                    add(objectBody.get("destinationPath").asString)
                }
            }
            else -> if (endpoint in setOf("/api/files", "/api/media/token", "/api/download-folder")) add(path.orEmpty())
        }
        return paths.distinct()
    }
    private fun items(json: JsonElement?, paths: MutableList<String>) {
        require(json?.isJsonArray == true && json.asJsonArray.size() <= 10_000)
        json!!.asJsonArray.forEach { element ->
            val item = element.asJsonObject
            val path = item["path"]?.asString.orEmpty()
            val name = item["name"]?.asString
            paths += if (name != null) CanonicalStoragePath.parse(path).child(name).relative else CanonicalStoragePath.parse(path).relative
        }
    }
}

/** Mounted once before every retained route, shared by HTTP and forwarded transport requests. */
fun Route.nodeAuthorization(prefs: KeyValueStore, rootAvailable: () -> Boolean = { true },
    unavailableCode: () -> String = { "STORAGE_ROOT_CHANGED" }, preview: (ApplicationCall) -> StoragePrincipal? = { null }) {
    intercept(ApplicationCallPipeline.Call) {
        val path = call.request.path()
        if (path != "/api" && !path.startsWith("/api/") && path !in setOf("/audit", "/audit/export", "/analytics/summary")) return@intercept
        if (call.request.httpMethod == HttpMethod.Options) return@intercept // CORS preflight performs no storage action.
        val rule = NodeRoutePolicy.rule(call.request.httpMethod.value, path)
        if (rule == null) { call.respond(HttpStatusCode.NotFound, mapOf("error" to "UNKNOWN_API_ROUTE")); finish(); return@intercept }
        if (rule.public) return@intercept
        if (!rootAvailable()) { call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to unavailableCode())); finish(); return@intercept }
        val status = NodeSecurity.sessionStatus(prefs, call.nodeSessionToken())
        val session = (status as? NodeSecurity.SessionStatus.Valid)?.record
        val principal = session?.let(::StoragePrincipal) ?: if (path == "/api/file-content") preview(call) else null
        if (principal == null) {
            call.respond(if (status is NodeSecurity.SessionStatus.Expired) HttpStatusCode.Gone else HttpStatusCode.Unauthorized, mapOf("error" to "AUTH_FAILED")); finish(); return@intercept
        }
        if (!NodeRoutePolicy.permits(rule, principal.session)) { call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PERMISSION_DENIED")); finish(); return@intercept }
        try {
            val formRoutes = setOf("/api/folder", "/api/mkdir", "/api/rename", "/api/folder_delete")
            val jsonRoutes = setOf("/api/uploads/init", "/api/bulk_action", "/api/folder_manifest", "/api/sync/folders", "/api/sync/trigger", "/api/shares")
            val query = call.request.queryParameters.entries().associate { it.key to it.value }
            val form = if (path in formRoutes || (path == "/api/delete" && query["path"]?.singleOrNull().isNullOrBlank() && call.request.httpMethod == HttpMethod.Post)) {
                call.receiveParameters().entries().associate { it.key to it.value }
            } else emptyMap()
            val json = if (path in jsonRoutes && call.request.httpMethod == HttpMethod.Post) {
                val body = call.receiveText()
                require(body.length <= 2_000_000)
                strictAuthorizationJson(body)
            } else null
            if (path == "/api/bulk_action" && json?.asJsonObject?.get("action")?.asString == "delete" && !VaultRole.fromName(principal.session.role).has(VaultPermission.DELETE)) throw StorageDeniedException()
            for (header in listOf("X-Target-Path", "X-Batch-Id", "X-Upload-Id")) require(call.request.headers.getAll(header).orEmpty().size <= 1)
            val paths = NodeRequestPaths.paths(path, query, form, json, call.request.headers["X-Target-Path"])
            paths.forEach { principal.requirePath(it) }
            call.attributes.put(StoragePrincipalKey, principal)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
          catch (_: StorageDeniedException) { call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED")); finish() }
          catch (_: Exception) { call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_AUTHORIZATION_INPUT")); finish() }
    }
}

fun strictAuthorizationJson(text: String): JsonElement {
    JsonReader(StringReader(text)).use { reader ->
        reader.isLenient = false
        var tokens = 0
        fun validate(depth: Int = 0) {
            require(depth <= 64 && ++tokens <= 100_000) { "JSON structure limit exceeded" }
            when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> { reader.beginObject(); val keys = mutableSetOf<String>(); while (reader.hasNext()) { require(keys.add(reader.nextName())); validate(depth + 1) }; reader.endObject() }
                JsonToken.BEGIN_ARRAY -> { reader.beginArray(); while (reader.hasNext()) validate(depth + 1); reader.endArray() }
                JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
                JsonToken.BOOLEAN -> reader.nextBoolean()
                JsonToken.NULL -> reader.nextNull()
                else -> throw IllegalArgumentException("Malformed JSON")
            }
        }
        validate(); require(reader.peek() == JsonToken.END_DOCUMENT)
    }
    return JsonParser.parseString(text)
}
