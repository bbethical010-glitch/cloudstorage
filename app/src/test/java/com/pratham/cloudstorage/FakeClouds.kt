package com.pratham.cloudstorage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveParameters
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Other people's devices behind one online service. What a real one answers is tested in `:desktop`'s OtherCloudTest. */
class FakeClouds : AutoCloseable {
    class Device(val id: String) {
        val files = ConcurrentHashMap<String, ByteArray>()
        val folders: MutableSet<String> = ConcurrentHashMap.newKeySet()
        @Volatile var online = true
        /** The sign-in that is good now. */
        @Volatile var token = "token-1"
        @Volatile var permissions = listOf("DOWNLOAD", "UPLOAD", "CREATE_FOLDER", "RENAME", "DELETE")
        /** What its owner calls it. */
        @Volatile var called: String? = null
        /** Ends a download early. */
        @Volatile var cut = false
        val asked = CopyOnWriteArrayList<String>()
        /** Whether it makes small pictures; null while its drive isn't ready. */
        @Volatile var pictures: Boolean? = false
    }

    private val devices = ConcurrentHashMap<String, Device>()
    fun device(letter: String) = devices.getOrPut(letter.repeat(64)) { Device(letter.repeat(64)) }

    private val port = ServerSocket(0).use { it.localPort }
    val address = "http://127.0.0.1:$port"
    private val server = embeddedServer(Netty, port = port, host = "127.0.0.1") { routing { route("{...}") { handle { call.answer() } } } }.start(wait = false)
    override fun close() = server.stop(0, 500)

    private suspend fun ApplicationCall.json(text: String, status: Int = 200) = respondText(text, ContentType.Application.Json, HttpStatusCode.fromValue(status))
    private fun inside(parent: String, path: String) = path.substringBeforeLast('/', "") == parent

    private suspend fun ApplicationCall.answer() {
        val path = request.path()
        val query = request.queryParameters
        Regex("/api/node/([0-9A-F]{64})/status").matchEntire(path)?.let { return json("""{"online":${devices[it.groupValues[1]]?.online == true}}""") }
        if (path == "/api/health") return json("""{"status":"ok"}""")
        val device = devices[request.header("X-Node-Id")]
        if (device == null || !device.online) return json("""{"error":"NODE_OFFLINE"}""", 503)
        device.asked += "${request.httpMethod.value} $path"
        if (path == "/api/auth/verify") {
            val given = JsonParser.parseString(receiveText()).asJsonObject
            if (given["password"].asString != "right password") return json("""{"error":"AUTH_FAILED"}""", 401)
            return json("""{"token":"${device.token}","username":"${given["username"].asString}","expiresAt":9999999999999,"permissions":[${device.permissions.joinToString(",") { "\"$it\"" }}]}""")
        }
        if (request.header("Authorization") != "Bearer ${device.token}") return json("""{"error":"AUTH_REQUIRED"}""", 401)
        when (path) {
            "/api/storage" -> json("""{"isReady":${device.pictures != null},"mountPoint":"Drive ${device.id.first()}","totalBytes":100,"freeBytes":50,"thumbnails":${device.pictures == true}${device.called?.let { ""","deviceName":"$it"""" }.orEmpty()}}""")
            "/api/files" -> {
                val parent = query["path"].orEmpty().trim('/')
                val found = (device.folders.map { it to null } + device.files.map { it.key to it.value }).filter { inside(parent, it.first) && query["q"].let { q -> q == null || it.first.substringAfterLast('/').contains(q, ignoreCase = true) } }
                val items = JsonArray().apply {
                    found.forEach { (at, bytes) -> add(JsonObject().apply { addProperty("id", at); addProperty("name", at.substringAfterLast('/')); addProperty("path", "/$at"); addProperty("isDirectory", bytes == null); addProperty("size", bytes?.size ?: 0); addProperty("lastModified", 5) }) }
                }
                json("""{"items":$items,"total":${found.size},"offset":0,"hasMore":false}""")
            }
            "/api/mkdir" -> receiveParameters().let { form -> device.folders += listOf(form["path"]!!.trim('/'), form["name"]!!).filter { it.isNotEmpty() }.joinToString("/"); json("""{"success":true}""") }
            "/api/delete" -> { val at = query["path"]!!.trim('/'); device.files.remove(at); device.folders.remove(at); json("""{"success":true}""") }
            "/api/bulk_action" -> {
                val given = JsonParser.parseString(receiveText()).asJsonObject
                val item = given["items"].asJsonArray[0].asJsonObject
                val from = listOf(item["path"].asString, item["name"].asString).filter { it.isNotEmpty() }.joinToString("/")
                val to = listOf(given["destinationPath"].asString, item["name"].asString).filter { it.isNotEmpty() }.joinToString("/")
                device.files.remove(from)?.let { device.files[to] = it }
                json("""{"moved":1,"notMoved":0,"stayed":[]}""")
            }
            "/api/file-content", "/api/download" -> {
                val at = if (path.endsWith("download")) listOf(query["path"].orEmpty(), query["file"]!!).filter { it.isNotEmpty() }.joinToString("/") else query["path"]!!.trim('/')
                val bytes = device.files[at] ?: return json("""{"error":"NOT_FOUND"}""", 404)
                if (query["thumb"] != null) return respondText("small $at")
                // Without its length, as the online service passes files on.
                respondOutputStream { write(if (device.cut) bytes.copyOf(bytes.size / 2) else bytes) }
            }
            "/api/auth/logout" -> json("""{"success":true}""")
            else -> json("""{"error":"NOT_IN_THIS_TEST"}""", 400)
        }
    }
}
