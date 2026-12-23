package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.DebugEventLogger
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.desktop.host.ComputerNode
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CloudFile(val name: String, val path: String, val isFolder: Boolean, val size: Long, val changedAt: Long)
data class Listing(val files: List<CloudFile>, val total: Int)
data class BinnedFile(val id: String, val name: String, val from: String, val isFolder: Boolean, val expiresAt: Long)
data class SharedFile(val token: String, val path: String, val isFolder: Boolean, val expiresAt: Long, val link: String)

/** What the cloud answered when it didn't do it. [reason] is its own fixed word for it. */
class CloudSaidNo(val status: Int, val reason: String) : IOException("$status $reason")

/**
 * The app's own window as a client of the cloud running next to it. Files, the Bin and shared links go through the same
 * server as every browser's, so its rules, its Bin, its one-change-at-a-time and its records hold here too. The owner's
 * session for this lives in memory only and ends with the app.
 */
class LocalCloud(private val data: ComputerData, private val node: ComputerNode) {
    @Volatile private var token: String? = null

    suspend fun files(folder: String, limit: Int): Listing {
        val answer = call("GET", "/files?path=${esc("/$folder")}&limit=$limit")
        return Listing(answer.getAsJsonArray("items").map { it.asJsonObject }.map {
            CloudFile(it.str("name"), it.str("path").trim('/'), it["isDirectory"].asBoolean, it.long("size"), it.long("lastModified"))
        }, answer["total"].asInt)
    }

    /** Finds files by name and kind on the whole drive; folders have no entry of their own there. */
    suspend fun search(words: String, endings: List<String>, limit: Int): Listing {
        val answer = call("GET", "/search?limit=$limit" + (if (words.isBlank()) "" else "&q=${esc(words.trim())}") + (if (endings.isEmpty()) "" else "&ext=${esc(endings.joinToString(","))}"))
        return Listing(answer.getAsJsonArray("items").map { it.asJsonObject }.map {
            CloudFile(it.str("name"), it.str("path").trim('/'), false, it.long("size"), it.long("modifiedAt"))
        }, answer["total"].asInt)
    }

    suspend fun makeFolder(folder: String, name: String) { call("POST", "/folder", form("path" to "/$folder", "name" to name)) }
    suspend fun rename(file: CloudFile, name: String) { call("POST", "/rename", form("path" to "/" + parentOf(file.path), "oldName" to file.name, "newName" to name)) }
    suspend fun moveToBin(file: CloudFile) = finished(call("DELETE", "/delete?path=${esc("/" + file.path)}"))

    suspend fun bin(): List<BinnedFile> = call("GET", "/bin").getAsJsonArray("items").map { it.asJsonObject }.map {
        BinnedFile(it.str("id"), it.str("name"), parentOf(it.str("originalPath").trim('/')), it["isDirectory"].asBoolean, it.long("expiresAt"))
    }
    suspend fun putBack(id: String) = finished(call("POST", "/bin/$id/restore"))
    suspend fun emptyBin() = finished(call("POST", "/bin/empty"))

    suspend fun shared(): List<SharedFile> = call("GET", "/shares").getAsJsonArray("shares").map { shared(it.asJsonObject) }
    suspend fun share(path: String, hours: Int): SharedFile =
        shared(call("POST", "/shares", JsonObject().apply { addProperty("path", path); addProperty("permission", "READ_ONLY"); addProperty("expiresInHours", hours) }.toString().toByteArray() to "application/json"))
    suspend fun stopSharing(token: String) { call("DELETE", "/shares/$token") }
    private fun shared(it: JsonObject) = SharedFile(it.str("token"), it.str("path"), it["isDirectory"].asBoolean, it.long("expiresAt"), it.str("shareUrl"))

    /** Ends the window's own session. */
    fun signOut() { token?.let { NodeSecurity.logout(data.accounts, it) }; token = null }

    /** Large folders take longer than one answer: then the Bin says how it went. */
    private suspend fun finished(answer: JsonObject) {
        val work = answer["working"]?.takeIf { it.isJsonPrimitive }?.asString ?: return
        while (true) {
            delay(700)
            val now = call("GET", "/bin").getAsJsonArray("working").map { it.asJsonObject }.firstOrNull { it.str("id") == work } ?: return
            when (now.str("state")) { "RUNNING" -> Unit; "FAILED" -> throw CloudSaidNo(500, now.str("error").ifEmpty { "BIN_WORK_FAILED" }); else -> return }
        }
    }

    private suspend fun call(method: String, path: String, body: Pair<ByteArray, String>? = null): JsonObject = withContext(Dispatchers.IO) {
        val port = node.state.value.localPort ?: throw CloudSaidNo(503, "CLOUD_OFF")
        val known = token
        try { send(port, method, path, body, known ?: fresh()) }
        catch (ended: CloudSaidNo) { if (known == null || ended.status !in setOf(401, 410)) throw ended else send(port, method, path, body, fresh()) }
    }

    /** A new password or a day has ended the session before. */
    private fun fresh(): String = NodeSecurity.issueSessionToken(data.accounts).also { token = it }

    private fun send(port: Int, method: String, path: String, body: Pair<ByteArray, String>?, token: String): JsonObject {
        val connection = (URL("http://127.0.0.1:$port/api$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 5_000; readTimeout = 60_000; useCaches = false
            setRequestProperty("X-Session-Token", token)
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", body.second); setFixedLengthStreamingMode(body.first.size) }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.first) }
            val status = connection.responseCode
            val text = (if (status < 400) connection.inputStream else connection.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            val answer = runCatching { JsonParser.parseString(text).asJsonObject }.onFailure { if (text.isNotBlank()) DebugEventLogger.failure("LOCAL_ANSWER $status", it) }.getOrNull()
            if (status >= 400) throw CloudSaidNo(status, answer?.get("error")?.takeIf { it.isJsonPrimitive }?.asString ?: "HTTP_$status")
            return answer ?: JsonObject()
        } finally { connection.disconnect() }
    }

    private fun form(vararg fields: Pair<String, String>) = fields.joinToString("&") { "${it.first}=${esc(it.second)}" }.toByteArray() to "application/x-www-form-urlencoded"

    companion object {
        fun parentOf(path: String) = path.substringBeforeLast('/', "")
        private fun esc(text: String): String = URLEncoder.encode(text, "UTF-8")
        private fun JsonObject.str(name: String) = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        private fun JsonObject.long(name: String) = get(name)?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
    }
}
