package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A file or folder that anyone with [url] can open until [expiresAt]. */
data class FileLink(val token: String, val path: String, val directory: Boolean, val expiresAt: Long, val url: String) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/')
}

/** What the screens show about links. [all] is null while it isn't known, which is also so while the cloud is off. */
data class FileLinksState(val all: List<FileLink>? = null, val unread: Boolean = false, /** On their way out. */ val stopping: Set<String> = emptySet())

/** How making a link went. */
sealed interface LinkMade {
    data class Yes(val link: FileLink) : LinkMade
    data class No(val why: String, val problem: AppProblem) : LinkMade
}

interface FileLinksActions {
    fun look()
    suspend fun make(file: NativeFileEntry, hours: Int): LinkMade
    fun stop(link: FileLink)

    companion object {
        val NONE = object : FileLinksActions {
            override fun look() = Unit
            override suspend fun make(file: NativeFileEntry, hours: Int): LinkMade = LinkMade.No("Turn your cloud on first.", AppProblem("Couldn't make the link", "LINK_MAKE"))
            override fun stop(link: FileLink) = Unit
        }
    }
}

/**
 * Links to single files, made on this phone (docs/production/PHONE_LAYOUT.md). It asks this phone's own cloud, as a browser
 * does, so the same rules decide what may be shared and there is one list of links. The owner's session for this lives in
 * memory only. A link works while the cloud is on, and so does this.
 */
class FileLinks(
    private val scope: CoroutineScope,
    private val accounts: KeyValueStore,
    private val tell: (done: Boolean, title: String, detail: String?, code: String?) -> Unit,
    private val port: () -> Int? = { if (ServerService.isServiceRunning) DEFAULT_PORT else null },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : FileLinksActions {
    private class Refused(val status: Int, val code: String) : IOException("$status $code")
    private val _state = MutableStateFlow(FileLinksState())
    val state = _state.asStateFlow()
    @Volatile private var session: String? = null

    override fun look() { scope.launch { read() } }
    private suspend fun read() {
        if (port() == null) return _state.update { FileLinksState(stopping = it.stopping) }
        try {
            val now = withContext(io) { ask("GET", "").getAsJsonArray("shares").map { link(it.asJsonObject) } }.sortedBy { it.expiresAt }
            _state.update { it.copy(all = now, unread = false) }
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) { DebugEventLogger.failure("LINKS_READ", error); _state.update { it.copy(all = null, unread = port() != null) } }
    }

    override suspend fun make(file: NativeFileEntry, hours: Int): LinkMade = try {
        val made = withContext(io) {
            link(ask("POST", "", JsonObject().apply { addProperty("path", file.path.relative); addProperty("permission", "READ_ONLY"); addProperty("expiresInHours", hours) }))
        }
        read()
        LinkMade.Yes(made)
    } catch (error: CancellationException) { throw error }
    catch (error: Exception) {
        DebugEventLogger.failure("LINK_MAKE", error)
        val code = (error as? Refused)?.code ?: error::class.simpleName.orEmpty()
        LinkMade.No(when (code) {
            "CLOUD_OFF" -> "Turn your cloud on first."
            "SHARE_PATH_OUT_OF_SCOPE" -> "Files in this folder can't be shared with a link."
            "SHARE_PATH_NOT_FOUND" -> "This file isn't there any more."
            "SHARE_CAPACITY_REACHED" -> "You have a lot of links already. Stop one first."
            else -> "Check that your drive is plugged in, then try again."
        }, AppProblem("Couldn't make the link", "LINK_MAKE $code"))
    }

    override fun stop(link: FileLink) {
        if (link.token in _state.value.stopping) return
        _state.update { it.copy(stopping = it.stopping + link.token) }
        scope.launch {
            try {
                // One that is gone already has stopped too.
                withContext(io) { try { ask("DELETE", "/${link.token}"); Unit } catch (gone: Refused) { if (gone.code != "SHARE_GONE") throw gone; Unit } }
                tell(true, "Link stopped", "“${link.name}” can't be opened with it any more.", null)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                DebugEventLogger.failure("LINK_STOP", error)
                tell(false, "The link still works", if (port() == null) "Turn your cloud on, then stop it again." else "Try again in a moment.", "LINK_STOP ${(error as? Refused)?.code ?: error::class.simpleName}")
            }
            read()
            _state.update { it.copy(stopping = it.stopping - link.token) }
        }
    }

    private fun link(it: JsonObject) = FileLink(it["token"].asString, it["path"].asString, it["isDirectory"].asBoolean, it["expiresAt"].asLong, it["shareUrl"].asString)

    private fun ask(method: String, path: String, body: JsonObject? = null): JsonObject {
        val port = port() ?: throw Refused(503, "CLOUD_OFF")
        val known = session
        return try { send(port, method, path, body, known ?: fresh()) }
        // A new password, or a day, has ended the session before.
        catch (ended: Refused) { if (known == null || ended.status != 401 && ended.code != "SESSION_EXPIRED") throw ended; send(port, method, path, body, fresh()) }
    }
    private fun fresh() = NodeSecurity.issueSessionToken(accounts).also { session = it }

    private fun send(port: Int, method: String, path: String, body: JsonObject?, token: String): JsonObject {
        val connection = (URL("http://$LOCAL_BIND_HOST:$port/api/shares$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 5_000; readTimeout = 30_000; useCaches = false; setRequestProperty("X-Session-Token", token)
        }
        try {
            if (body != null) {
                val bytes = body.toString().toByteArray()
                connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json"); connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val text = (if (status < 400) connection.inputStream else connection.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            val answer = try { JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject } catch (error: com.google.gson.JsonParseException) { null }
            if (status >= 400) throw Refused(status, answer?.get("error")?.takeIf { it.isJsonPrimitive }?.asString ?: "HTTP_$status")
            return answer ?: JsonObject()
        } finally { connection.disconnect() }
    }
}
