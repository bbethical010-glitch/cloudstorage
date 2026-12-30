package com.pratham.cloudstorage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Why another device's cloud didn't do what was asked. [code] is a fixed word for the log and for reports; whatever else
 * the other side wrote, which can name files, is never kept.
 */
class OtherCloudProblem(val kind: Kind, val code: String, cause: Throwable? = null) : IOException("$kind $code", cause) {
    enum class Kind {
        /** This device can't reach the internet. */
        NO_INTERNET,
        /** The online service between the two devices doesn't answer. */
        SERVICE_DOWN,
        /** The other device isn't online: off, asleep, or its cloud is turned off. */
        OFF,
        SIGN_IN_AGAIN, WRONG_SIGN_IN, TOO_MANY_TRIES, NOT_SET_UP, BLOCKED,
        NOT_ALLOWED, GONE, NAME_TAKEN, NAME_NOT_ALLOWED, INTO_ITSELF, TOO_BIG, DRIVE_FULL, DRIVE_UNPLUGGED, DRIVE_SILENT, BUSY,
        /** Asked for, but nobody said how it went. Never asked again by itself. */
        NOT_CONFIRMED,
        /** A file that arrived shorter or different than it left. */
        INCOMPLETE,
        /** This device couldn't keep what arrived: it is full, say. */
        NOT_SAVED_HERE,
        /** Too large for the online service, and there is no direct link; OLD_APP when the other device can't have one. */
        NEEDS_DIRECT,
        /** Someone pressed Stop on the other device. */
        STOPPED_THERE,
        REFUSED
    }
}

/** What signing in gave. The password is not in it and is kept nowhere. */
data class OtherCloudSignIn(val token: String, val username: String, val expiresAt: Long, val permissions: Set<String>)
data class OtherCloudItem(val name: String, val path: String, val directory: Boolean, val size: Long, val modified: Long, val mimeType: String?)
data class OtherCloudDrive(val name: String, val totalBytes: Long, val freeBytes: Long, val makesPictures: Boolean,
                           /** What its owner calls the device; null when they never said, or its app is older. */ val deviceName: String? = null)

/** A file to send. It is read twice: once for its size and fingerprint, once to send it. */
interface FileToSend {
    val name: String
    /** When it is known without reading it all. */
    val size: Long? get() = null
    fun open(): InputStream
}

/**
 * Another Enablit device, a phone or a computer, reached as the web console reaches it: through the online service, with
 * a sign-in of its own; or straight over the Wi-Fi while both are on the same one. The other device decides what this sign-in may do; nothing here widens it.
 *
 * Only the sign-in goes to [relay], the service it was made with, and never anywhere that service might point to.
 * Asking to read is repeated while the service wakes up. A change is asked for once: when no answer comes, the folder is
 * looked at to see what happened.
 */
class OtherCloud(
    relay: String,
    private val nodeId: String,
    private val token: String? = null,
    private val client: OkHttpClient = sharedClient,
    /** How long the sleeping online service gets to wake up. */
    private val patienceMs: Long = 40_000,
    private val pollMs: Long = 1_500,
    /** The way for files that doesn't lead through the online service, where this app has one. */
    private val linked: DirectWay? = null,
    /** The device itself while it is on the same Wi-Fi: then it is asked there first, and the online service isn't needed. */
    private val near: () -> Neighbour? = { null },
) {
    private val base: HttpUrl
    private val nearWay = NearWay(near)
    /** How files go now. The same Wi-Fi is a direct way too, and the shortest. */
    private val direct: DirectWay? get() = if (nearWay.ready) nearWay else linked
    /** Changes are never sent twice, not even by the network library. */
    private val once = client.newBuilder().retryOnConnectionFailure(false).build()

    init {
        require(isAllowedRelayBaseUrl(relay)) { "Address not allowed" }
        require(isValidNodeId(nodeId)) { "Invalid cloud" }
        base = normalizeRelayBaseUrl(relay).toHttpUrl()
    }

    // ── Asking ───────────────────────────────────────────

    /** Over the Wi-Fi when the device is there. What never left goes to the online service instead. */
    private fun call(with: OkHttpClient, request: Request): Call = near()?.let { NearCall(it, request) { with.newCall(request) } } ?: with.newCall(request)

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl = base.newBuilder().addPathSegments(path.trimStart('/'))
        .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()

    private fun request(url: HttpUrl): Request.Builder = Request.Builder().url(url).header("X-Node-Id", nodeId.uppercase())
        .apply { token?.let { header("Authorization", "Bearer $it") } }

    /** What a player needs to read [path] by itself. The sign-in goes in a header, so it is in no address. */
    fun mediaAddress(path: String): String = url("api/file-content", "path" to path).toString()
    fun mediaHeaders(): Map<String, String> = mapOf("X-Node-Id" to nodeId.uppercase(), "Authorization" to "Bearer ${token.orEmpty()}",
        "android-allow-cross-domain-redirect" to "0")

    /** An answer that was read whole. */
    private class Answer(val status: Int, val body: String) {
        val ok get() = status in 200..299
        val json: JsonObject? by lazy { runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() }
        /** The reason given, when it is one of the fixed words and not a sentence. */
        val code: String? get() = json?.get("error")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.matches(Regex("[A-Za-z][A-Za-z_]{1,63}")) }
    }

    private fun read(response: Response): Answer {
        val source = response.body!!.source()
        if (source.request(MAX_ANSWER + 1L)) throw OtherCloudProblem(OtherCloudProblem.Kind.REFUSED, "ANSWER_TOO_LONG")
        return Answer(response.code, source.readUtf8())
    }

    private fun failure(answer: Answer, change: Boolean): OtherCloudProblem {
        val code = answer.code?.uppercase()
        val kind = when {
            code == "DRIVE_UNPLUGGED" -> OtherCloudProblem.Kind.DRIVE_UNPLUGGED
            code == "FILE_TOO_BIG_FOR_DRIVE" -> OtherCloudProblem.Kind.TOO_BIG
            code == "DRIVE_FULL" -> OtherCloudProblem.Kind.DRIVE_FULL
            code == "NAME_NOT_ALLOWED_ON_DRIVE" -> OtherCloudProblem.Kind.NAME_NOT_ALLOWED
            code == "NAME_DIFFERS_ONLY_IN_CASE" || code == "UPLOAD_CONFLICT" -> OtherCloudProblem.Kind.NAME_TAKEN
            code in SILENT -> OtherCloudProblem.Kind.DRIVE_SILENT
            code == "BIN_FULL" -> OtherCloudProblem.Kind.REFUSED
            code == TransferTracker.STOPPED || code == "UPLOAD_STOPPED" -> OtherCloudProblem.Kind.STOPPED_THERE
            code == "NODE_BLOCKED" -> OtherCloudProblem.Kind.BLOCKED
            // Known, but it did not answer in time: a change may have been made all the same.
            code == "NODE_UNREACHABLE" || code == "NODE_DISCONNECTED" || answer.status == 504 -> if (change) OtherCloudProblem.Kind.NOT_CONFIRMED else OtherCloudProblem.Kind.OFF
            code == "NODE_NOT_FOUND" || code == "NODE_OFFLINE" -> OtherCloudProblem.Kind.OFF
            code == "RELAY_CAPACITY" || code == "UPLOAD_CAPACITY_REACHED" || code == "TOO_BUSY" || answer.status == 429 -> OtherCloudProblem.Kind.BUSY
            answer.status == 401 || answer.status == 410 -> OtherCloudProblem.Kind.SIGN_IN_AGAIN
            answer.status == 403 -> OtherCloudProblem.Kind.NOT_ALLOWED
            answer.status == 404 -> OtherCloudProblem.Kind.GONE
            answer.status == 507 -> OtherCloudProblem.Kind.DRIVE_FULL
            answer.status == 502 || answer.status == 503 -> if (change) OtherCloudProblem.Kind.NOT_CONFIRMED else OtherCloudProblem.Kind.SERVICE_DOWN
            else -> OtherCloudProblem.Kind.REFUSED
        }
        return OtherCloudProblem(kind, "${code ?: "NONE"}_${answer.status}")
    }

    private fun failure(error: IOException, change: Boolean): OtherCloudProblem = when {
        error is OtherCloudProblem -> error
        error is UnknownHostException || error is ConnectException || error is NoRouteToHostException ->
            OtherCloudProblem(OtherCloudProblem.Kind.NO_INTERNET, error.javaClass.simpleName, error)
        change -> OtherCloudProblem(OtherCloudProblem.Kind.NOT_CONFIRMED, error.javaClass.simpleName, error)
        else -> OtherCloudProblem(OtherCloudProblem.Kind.SERVICE_DOWN, error.javaClass.simpleName, error)
    }

    /** Asks to read something, again while the service is waking up: that is a page of its host, not an answer of ours. */
    private fun ask(url: HttpUrl, patienceMs: Long = this.patienceMs, with: OkHttpClient = client): Answer {
        val until = System.nanoTime() + patienceMs * 1_000_000
        while (true) {
            val answer = try { call(with, request(url).build()).execute().use(::read) } catch (error: IOException) { throw failure(error, change = false) }
            val waking = answer.status in listOf(502, 503) && answer.json == null
            if (!waking || System.nanoTime() >= until) return answer
            Thread.sleep(2_000)
        }
    }

    private fun get(url: HttpUrl, patienceMs: Long = this.patienceMs, with: OkHttpClient = client): JsonObject = ask(url, patienceMs, with).let { if (it.ok) it.json ?: throw unreadable() else throw failure(it, change = false) }

    private fun change(request: Request.Builder): Answer {
        val answer = try { call(once, request.build()).execute().use(::read) } catch (error: IOException) { throw failure(error, change = true) }
        return if (answer.ok) answer else throw failure(answer, change = true)
    }

    private fun unreadable() = OtherCloudProblem(OtherCloudProblem.Kind.REFUSED, "ANSWER_NOT_READABLE")

    // ── Signing in ───────────────────────────────────────

    /**
     * Whether the device is online now. Needs no sign-in. [withinMs]: the longest that the online service gets to say so, also
     * while it wakes up. Without an answer this is a problem and not a no: nobody knows then.
     */
    fun online(withinMs: Long? = null): Boolean {
        if (near()?.answers() == true) return true
        val url = url("api/node/${nodeId.uppercase()}/status")
        return (if (withinMs == null) get(url) else get(url, withinMs, client.newBuilder().callTimeout(withinMs, java.util.concurrent.TimeUnit.MILLISECONDS).build()))["online"]?.asBoolean == true
    }

    fun signIn(username: String, password: String): OtherCloudSignIn {
        if (!online()) throw OtherCloudProblem(OtherCloudProblem.Kind.OFF, "NODE_OFFLINE")
        val body = JsonObject().apply { addProperty("username", username); addProperty("password", password) }
        val answer = try { call(once, request(url("api/auth/verify")).post(body.toString().toRequestBody(JSON)).build()).execute().use(::read) }
            catch (error: IOException) { throw failure(error, change = false) }
        if (!answer.ok) throw when (answer.status) {
            401 -> OtherCloudProblem(OtherCloudProblem.Kind.WRONG_SIGN_IN, "AUTH_FAILED_401")
            423 -> OtherCloudProblem(OtherCloudProblem.Kind.NOT_SET_UP, "OWNER_SETUP_423")
            429 -> OtherCloudProblem(OtherCloudProblem.Kind.TOO_MANY_TRIES, "TRIES_429")
            else -> failure(answer, change = false)
        }
        val given = answer.json ?: throw unreadable()
        return try {
            OtherCloudSignIn(given["token"].asString.also { require(it.isNotBlank()) }, given["username"].asString, given["expiresAt"].asLong,
                given["permissions"].asJsonArray.mapTo(LinkedHashSet()) { it.asString })
        } catch (error: RuntimeException) { throw unreadable() }
    }

    /** Who helps to make a direct link: the relay's own list, with TURN when it has any. */
    fun helpers(): List<Map<String, String>> = try {
        val given = ask(url("api/turn-credentials")).takeIf { it.ok }?.let { JsonParser.parseString(it.body).asJsonArray.toList() }.orEmpty()
        given.map { it.asJsonObject }.flatMap { one ->
            val urls = one["urls"].let { if (it.isJsonArray) it.asJsonArray.map { url -> url.asString } else listOf(it.asString) }
            urls.map { url -> listOf("username", "credential").mapNotNull { name -> one[name]?.asString?.let { name to it } }.toMap() + ("urls" to url) }
        }
    } catch (error: Exception) { DebugEventLogger.failure("DIRECT_HELPERS", error); emptyList<Map<String, String>>() }.ifEmpty { listOf(mapOf("urls" to "stun:stun.l.google.com:19302")) }

    fun signOut() { change(request(url("api/auth/logout")).post(NOTHING)) }

    // ── Looking ──────────────────────────────────────────

    /** The drive or folder the device keeps online; null when it doesn't say. */
    fun drive(): OtherCloudDrive? = drive(patienceMs)
    private fun drive(patienceMs: Long): OtherCloudDrive? = get(url("api/storage"), patienceMs).let { given ->
        try {
            if (!given["isReady"].asBoolean) null
            else OtherCloudDrive(given["mountPoint"].asString, given["totalBytes"].asLong, given["freeBytes"].asLong, given["thumbnails"]?.asBoolean == true,
                DeviceName.clean(given["deviceName"]?.takeIf { it.isJsonPrimitive }?.asString)).also { makesPictures = it.makesPictures }
        } catch (error: RuntimeException) { throw unreadable() }
    }

    /** Everything in the folder at [path], whole or not at all: part of a folder is never shown as all of it. */
    fun list(path: CanonicalStoragePath): List<OtherCloudItem> {
        // A folder that changes while its pages are read is read once more from its start.
        return page(path, null) ?: page(path, null) ?: throw OtherCloudProblem(OtherCloudProblem.Kind.BUSY, "FOLDER_CHANGING")
    }

    private fun page(path: CanonicalStoragePath, named: String?): List<OtherCloudItem>? {
        val items = LinkedHashMap<String, OtherCloudItem>()
        var offset = 0
        var total: Int? = null
        while (true) {
            val query = listOfNotNull("path" to "/${path.relative}", "offset" to "$offset", "limit" to "$PAGE", named?.let { "q" to it })
            val given = get(url("api/files", *query.toTypedArray()))
            try {
                val now = given["total"].asInt
                if (now > MAX_ITEMS) throw OtherCloudProblem(OtherCloudProblem.Kind.TOO_BIG, "FOLDER_TOO_LARGE")
                if (total != null && total != now) return null
                total = now
                val page = given["items"].asJsonArray.map { it.asJsonObject }
                for (item in page) {
                    val name = item["name"].asString
                    // A name that can't be a path here (it starts like an address, say) can't be opened either.
                    val child = try { path.child(name) } catch (error: IllegalArgumentException) { DebugEventLogger.log("OTHER_CLOUD_LIST name_skipped"); continue }
                    val entry = OtherCloudItem(name, child.relative, item["isDirectory"].asBoolean, item["size"].asLong.coerceAtLeast(0),
                        item["lastModified"].asLong.coerceAtLeast(0), item["mimeType"]?.takeIf { it.isJsonPrimitive }?.asString)
                    if (items.put(child.relative, entry) != null) return null
                }
                offset += page.size
                if (!given["hasMore"].asBoolean) return items.values.toList().takeIf { offset == now }
                if (page.isEmpty()) return null
            } catch (error: RuntimeException) { throw unreadable() }
        }
    }

    /** What is called [name] in [parent], whatever its capitals: many drives take both spellings for the same name. */
    fun find(parent: CanonicalStoragePath, name: String): OtherCloudItem? =
        (page(parent, name) ?: list(parent)).let { found -> found.firstOrNull { it.name == name } ?: found.firstOrNull { it.name.equals(name, ignoreCase = true) } }

    /** What the device last said about it; null until it was asked. An older app answers a request for a small picture with the whole file. */
    @Volatile private var makesPictures: Boolean? = null
    private val askingForPictures = Mutex()

    /** The device's own small JPEG of a file, or null when it has none. Whether it makes any is asked first, once: a list asks for its pictures before anything is known about the drive. */
    suspend fun picture(path: String, pixels: Int): ByteArray? {
        if (makesPictures == null) askingForPictures.withLock { if (makesPictures == null) withContext(Dispatchers.IO) { drive(patienceMs = 0) } }
        if (makesPictures != true) return null
        return exchange(client, request(url("api/file-content", "path" to path, "thumb" to "$pixels")).build()) { response ->
            when {
                response.code == 404 -> null
                !response.isSuccessful -> throw failure(read(response), change = false)
                else -> response.body!!.source().let { if (it.request(MAX_PICTURE + 1L)) null else it.readByteArray() }
            }
        }
    }

    /** The first [bytes] of a file of [size] bytes. */
    suspend fun beginning(path: String, size: Long, bytes: Int): ByteArray = if (size <= 0) ByteArray(0) // An empty file has no part to ask for.
    else exchange(client, request(url("api/file-content", "path" to path)).header("Range", "bytes=0-${minOf(size, bytes.toLong()) - 1}").build()) { response ->
        if (!response.isSuccessful) throw failure(read(response), change = false)
        else response.body!!.source().let { it.request(bytes.toLong()); it.readByteArray(minOf(it.buffer.size, bytes.toLong())) }
    }

    /**
     * Writes the file at [path], [size] bytes long when it was listed, into [out] and gives its size. A file that ends
     * early is INCOMPLETE. [counted]: the other device lists it among its transfers; not for files only looked at.
     * [straight]: whether it may take the direct way, which large files need.
     */
    suspend fun download(path: CanonicalStoragePath, size: Long, out: OutputStream, counted: Boolean, straight: Boolean = counted, progress: (Long) -> Unit = {}): Long {
        val direct = direct
        if (direct != null && straight) {
            val large = size > RELAY_MOST
            if (direct.wait(if (large) LARGE_WAIT_MS else WAIT_MS, insist = large)) straight(direct, path, large, counted, out, progress)?.let { return it }
            if (large) throw OtherCloudProblem(OtherCloudProblem.Kind.NEEDS_DIRECT, "NOT_CONNECTED")
        }
        val address = if (counted) url("api/download", "path" to CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/")).relative, "file" to path.segments.last())
            else url("api/file-content", "path" to path.relative, LOOKING to "true")
        // Compressed on the way, the length would be of something else than the file.
        val (count, told) = exchange(client, request(address).header("Accept-Encoding", "identity").build()) { response ->
            if (!response.isSuccessful) throw failure(read(response), change = false)
            val told = response.body!!.contentLength()
            var count = 0L
            val buffer = ByteArray(64 * 1024)
            response.body!!.byteStream().use { input ->
                while (true) {
                    val read = try { input.read(buffer) } catch (error: IOException) { throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, error.javaClass.simpleName, error) }
                    if (read < 0) break
                    try { out.write(buffer, 0, read) } catch (error: IOException) { throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, error.javaClass.simpleName, error) }
                    count += read
                    progress(count)
                }
            }
            count to told
        }
        // The online service passes a file on without saying how long it is, so the folder is what tells. It is asked
        // again when the file may just have changed since.
        val whole = if (told >= 0) count == told else count == size || withContext(Dispatchers.IO) {
            find(CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/")), path.segments.last())?.size == count
        }
        if (!whole) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "LENGTH")
        return count
    }

    /**
     * The file over the direct link. When that breaks, the online service sends the rest from the very next byte, until the
     * link is back. The parts are joined only when both are of the same version of the file. Null when nothing came:
     * the link broke before the first byte, or the other app is too old to say which version it sends. A [large] file has
     * no other way to start, so for it the link is made anew, and what is wrong is said.
     */
    private suspend fun straight(way: DirectWay, path: CanonicalStoragePath, large: Boolean, counted: Boolean, out: OutputStream, progress: (Long) -> Unit): Long? {
        val address = if (counted) url("api/file-content", "path" to path.relative) else url("api/file-content", "path" to path.relative, LOOKING to "true")
        var count = 0L; var total = -1L; var version: String? = null
        var breaks = 0; var proven = 0L; var newsAt = System.nanoTime(); var tries = 0
        var refused: Answer? = null // Such as a drive that is away; not a fault of the link.
        fun mayGoStraight() = breaks < MOST_BREAKS && way.ready
        fun keep(bytes: ByteArray, size: Int) {
            try { out.write(bytes, 0, size) } catch (error: IOException) { throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_SAVED_HERE, error.javaClass.simpleName, error) }
            count += size; newsAt = System.nanoTime(); tries = 0
            progress(count)
        }
        fun sameFile(range: String?, given: String?) {
            if (range != "bytes $count-${total - 1}/$total" || given != version) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "FILE_CHANGED")
        }
        fun rest() = request(address).header("Accept-Encoding", "identity").apply { if (count > 0) header("Range", "bytes=$count-") }.build()

        while (total < 0 || count < total) {
            currentCoroutineContext().ensureActive()
            if (mayGoStraight()) {
                try {
                    val reply = rest().let { way.get(it.url.encodedPath, it.url.encodedQuery.orEmpty(), it.headers.toMap()) }
                    try {
                        when {
                            reply.status == 200 && count == 0L -> {
                                version = reply.header(FILE_VERSION_HEADER) ?: if (large) throw OtherCloudProblem(OtherCloudProblem.Kind.NEEDS_DIRECT, "OLD_APP") else return null
                                total = reply.header("Content-Length")?.toLongOrNull() ?: return null
                            }
                            reply.status == 206 -> sameFile(reply.header("Content-Range"), reply.header(FILE_VERSION_HEADER))
                            else -> {
                                val answer = Answer(reply.status, buildString { while (true) append(String(reply.read() ?: break)) })
                                if (reply.status < 500) throw failure(answer, change = false)
                                throw WayLost("ANSWER_${reply.status}").also { refused = answer }
                            }
                        }
                        withContext(Dispatchers.IO) {
                            while (true) {
                                val bytes = reply.read() ?: break
                                keep(bytes, bytes.size)
                                proven += bytes.size; if (proven >= PROVEN) breaks = 0
                            }
                        }
                        if (count < total) throw WayLost("SHORT")
                    } finally { reply.cancel() }
                } catch (lost: WayLost) {
                    breaks++; proven = 0; if (lost.message?.startsWith("ANSWER_") != true) refused = null
                    DebugEventLogger.log("OTHER_CLOUD_DIRECT broke ${lost.message} breaks=$breaks"); way.want()
                }
            } else {
                if (total < 0) {
                    if (large && breaks < MOST_BREAKS && way.wait(LARGE_WAIT_MS, insist = true)) continue
                    if (large) refused?.let { throw failure(it, change = false) }
                    return null
                }
                way.want()
                try {
                    exchange(client, rest()) { response ->
                        if (response.code != 206 && !(count == 0L && response.code == 200)) throw if (response.isSuccessful) OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "FILE_CHANGED") else failure(read(response), change = false)
                        if (response.code == 206) sameFile(response.header("Content-Range"), response.header(FILE_VERSION_HEADER))
                        else if (response.header(FILE_VERSION_HEADER) != version) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "FILE_CHANGED")
                        val buffer = ByteArray(64 * 1024)
                        val input = response.body!!.byteStream()
                        while (count < total && !(mayGoStraight() && total - count > WORTH_CHANGING)) {
                            // Asked again and again: the link may have failed since, and this can be the rest of a very large file.
                            if (breaks < MOST_BREAKS && total - count > WORTH_CHANGING) way.want()
                            val read = try { input.read(buffer, 0, minOf(buffer.size.toLong(), total - count).toInt()) } catch (error: IOException) { throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "BROKE", error) }
                            if (read < 0) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "BROKE")
                            keep(buffer, read)
                        }
                    }
                } catch (problem: OtherCloudProblem) {
                    // A new relay takes up to a minute and a half to know the other device again.
                    val passes = problem.kind in setOf(OtherCloudProblem.Kind.NO_INTERNET, OtherCloudProblem.Kind.SERVICE_DOWN, OtherCloudProblem.Kind.OFF, OtherCloudProblem.Kind.BUSY) || problem.code == "BROKE"
                    if (!passes || System.nanoTime() - newsAt > GIVE_UP_MS * 1_000_000) throw problem
                    delay(minOf(5_000L, 250L shl minOf(tries++, 5)))
                }
            }
        }
        return count
    }

    // ── Changing ─────────────────────────────────────────

    fun createFolder(parent: CanonicalStoragePath, name: String) {
        if (find(parent, name) != null) throw OtherCloudProblem(OtherCloudProblem.Kind.NAME_TAKEN, "CREATE")
        settle({ find(parent, name)?.takeIf { it.name == name && it.directory } != null }) {
            change(request(url("api/mkdir")).post(FormBody.Builder().add("path", "/${parent.relative}").add("name", name).build()))
        }
    }

    fun rename(parent: CanonicalStoragePath, old: String, new: String) {
        // Only its capitals change: the name found is the item itself.
        if (find(parent, new)?.takeIf { it.name != old } != null) throw OtherCloudProblem(OtherCloudProblem.Kind.NAME_TAKEN, "RENAME")
        settle({ find(parent, new)?.name == new && find(parent, old)?.name != old }) {
            change(request(url("api/rename")).post(FormBody.Builder().add("path", "/${parent.relative}").add("oldName", old).add("newName", new).build()))
        }
    }

    /** To the other device's Bin, kept there for 30 days. */
    fun delete(path: CanonicalStoragePath) {
        val parent = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/"))
        val name = path.segments.last()
        settle({ find(parent, name)?.name != name }) {
            val answer = change(request(url("api/delete", "path" to "/${path.relative}")).delete())
            answer.json?.get("working")?.asString?.let { follow(it) }
        }
    }

    /** Into [destination], which keeps the name. */
    fun move(path: CanonicalStoragePath, destination: CanonicalStoragePath) {
        val parent = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/"))
        val name = path.segments.last()
        val body = JsonObject().apply {
            addProperty("action", "move"); addProperty("destinationPath", destination.relative)
            add("items", JsonArray().apply { add(JsonObject().apply { addProperty("path", parent.relative); addProperty("name", name) }) })
        }
        settle({ find(destination, name)?.name == name && find(parent, name)?.name != name }) {
            val answer = change(request(url("api/bulk_action")).post(body.toString().toRequestBody(JSON)))
            val working = answer.json?.get("working")?.asString
            val outcome = if (working != null) follow(working)?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() } else answer.json
            if (outcome == null) throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_CONFIRMED, "MOVE_RESULT")
            val stayed = outcome["stayed"]?.asJsonArray?.firstOrNull()?.asJsonObject?.get("reason")?.asString
            if (stayed != null || outcome["moved"]?.asInt != 1) throw OtherCloudProblem(when (stayed) {
                "NAME_TAKEN" -> OtherCloudProblem.Kind.NAME_TAKEN
                "NOT_FOUND" -> OtherCloudProblem.Kind.GONE
                "INTO_ITSELF", "ALREADY_THERE" -> OtherCloudProblem.Kind.INTO_ITSELF
                else -> OtherCloudProblem.Kind.REFUSED
            }, "MOVE_${stayed?.takeIf { it.matches(Regex("[A-Z_]{1,40}")) } ?: "NONE"}")
        }
    }

    /** Does [work]; when nobody said how it went, [done] looks. */
    private fun settle(done: () -> Boolean, work: () -> Unit) {
        try { work() } catch (problem: OtherCloudProblem) {
            if (problem.kind != OtherCloudProblem.Kind.NOT_CONFIRMED) throw problem
            val happened = try { done() } catch (error: OtherCloudProblem) { false }
            if (!happened) throw problem
        }
    }

    /** Waits for work the other device goes on with after answering, a folder of thousands of files say; its result, if it gives one. */
    private fun follow(job: String): String? {
        val until = System.nanoTime() + 30L * 60 * 1_000_000_000
        var unknown = 0
        var turn = 0
        while (System.nanoTime() < until) {
            Thread.sleep(minOf(8_000L, pollMs + 250L * turn++))
            val work = try { get(url("api/bin"))["working"]?.asJsonArray?.map { it.asJsonObject }?.firstOrNull { it["id"]?.asString == job } }
                catch (problem: OtherCloudProblem) {
                    // A moment without a connection says nothing about the work.
                    if (problem.kind == OtherCloudProblem.Kind.SIGN_IN_AGAIN) throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_CONFIRMED, "SIGNED_OUT", problem)
                    if (++unknown >= 20) break else continue
                }
            when (work?.get("state")?.asString) {
                "RUNNING" -> unknown = 0
                "DONE" -> return work["result"]?.takeIf { it.isJsonPrimitive }?.asString
                "FAILED" -> throw OtherCloudProblem(when (work["error"]?.takeIf { it.isJsonPrimitive }?.asString) {
                    "PATH_NOT_ALLOWED" -> OtherCloudProblem.Kind.NOT_ALLOWED
                    "NOT_FOUND" -> OtherCloudProblem.Kind.GONE
                    else -> OtherCloudProblem.Kind.REFUSED
                }, "WORK_FAILED")
                else -> if (++unknown >= 5) break
            }
        }
        throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_CONFIRMED, "WORK_UNKNOWN")
    }

    // ── Sending files ────────────────────────────────────

    /**
     * Sends [file] into [folder], in pieces that are each checked, and gives the name it got there: a name that is taken
     * gets a number. Stopping takes back what was already sent.
     */
    suspend fun upload(file: FileToSend, folder: CanonicalStoragePath, progress: (sent: Long, total: Long) -> Unit = { _, _ -> }, checking: () -> Unit = {}): String {
        // Too large to go another way: said before a long file is read twice.
        suspend fun straightOnly(size: Long) {
            val direct = direct
            if (direct == null || size <= RELAY_MOST) return
            direct.wait(LARGE_WAIT_MS, insist = true)
            // Over a slow link the other app's word that it takes parts may come a moment later.
            for (i in 1..20) if (direct.ready && !direct.takesParts) delay(200)
            if (!direct.takesParts) throw OtherCloudProblem(OtherCloudProblem.Kind.NEEDS_DIRECT, if (direct.ready) "OLD_APP" else "NOT_CONNECTED")
        }
        file.size?.let { straightOnly(it) } ?: direct?.want()
        val (size, hash) = withContext(Dispatchers.IO) { file.open().use { TransferIntegrity.sha256Hex(it) } }
        val name = withContext(Dispatchers.IO) { freeName(folder, file.name) }
        progress(0, size)
        val storage = withContext(Dispatchers.IO) { get(url("api/uploads/v1/context")) }["storageId"]?.asString ?: throw unreadable()
        fun call(url: HttpUrl) = request(url).header("X-Storage-Context", storage)
        straightOnly(size)
        if (size <= RELAY_MOST) direct?.wait(WAIT_MS)
        val chunks = maxOf(1, ((size + CHUNK - 1) / CHUNK).toInt())
        val fingerprint = offlineHash(UUID.randomUUID().toString().toByteArray())
        val body = JsonObject().apply {
            addProperty("version", 1); addProperty("filename", name); addProperty("targetPath", folder.relative); addProperty("totalSize", size)
            addProperty("totalChunks", chunks); addProperty("chunkSize", CHUNK); addProperty("sha256", hash); addProperty("fingerprint", fingerprint)
        }
        // Stopped in the middle of this, nobody would know the id, and the other device would go on waiting for the file.
        val id = toTheEnd { send(call(url("api/uploads/v1/init")).post(body.toString().toRequestBody(JSON))) }["uploadId"]?.asString
            ?.takeIf { it.matches(Regex("[a-f0-9]{64}")) } ?: throw unreadable()
        var publishing = false
        try {
            currentCoroutineContext().ensureActive()
            file.open().use { input ->
                val reading = Mutex()
                val counting = Mutex()
                var next = 0
                var sent = 0L
                coroutineScope {
                    // Two pieces on their way at a time, so at most two are in memory.
                    repeat(minOf(CHUNKS_AT_ONCE, chunks)) {
                        launch {
                            while (true) {
                                val (index, bytes) = reading.withLock {
                                    val index = next++
                                    if (index >= chunks) null
                                    else index to withContext(Dispatchers.IO) { piece(input, minOf(CHUNK.toLong(), size - index * CHUNK.toLong()).toInt()) }
                                } ?: break
                                val answer = sendPiece(call(url("api/uploads/v1/$id/chunk", "chunkIndex" to "$index")).header("X-Chunk-Sha256", offlineHash(bytes)), bytes)
                                if (answer["chunkIndex"]?.asInt != index) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "CHUNK_MISMATCH")
                                counting.withLock { sent += bytes.size; progress(sent, size) }
                            }
                        }
                    }
                }
            }
            checking()
            publishing = true
            val proof = try { send(call(url("api/uploads/v1/$id/complete")).post(NOTHING)) } catch (problem: OtherCloudProblem) {
                if (problem.kind != OtherCloudProblem.Kind.NOT_CONFIRMED) throw problem
                published(id, ::call)
            }
            if (proof["state"]?.asString != "COMPLETED" || proof["sha256"]?.takeIf { it.isJsonPrimitive }?.asString != hash || proof["bytesWritten"]?.takeIf { it.isJsonPrimitive }?.asLong != size)
                throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "PROOF")
            return name
        } catch (error: Throwable) {
            // While it is being put in place, the other device finishes or throws it away by itself.
            if (!publishing) withContext(NonCancellable) {
                runCatching { withTimeoutOrNull(STOP_MS) { send(call(url("api/uploads/v1/$id")).delete()) } ?: DebugEventLogger.log("OTHER_CLOUD_UPLOAD_CLEANUP no answer") }
                    .onFailure { DebugEventLogger.log("OTHER_CLOUD_UPLOAD_CLEANUP ${(it as? OtherCloudProblem)?.code ?: it.javaClass.simpleName}") }
            }
            throw error
        }
    }

    /** Does [work] even when it is stopped on the way, but then waits no longer than a person would. */
    private suspend fun <T> toTheEnd(work: suspend () -> T): T {
        val going = CoroutineScope(currentCoroutineContext() + NonCancellable).async { work() }
        return try { going.await() } catch (stopped: CancellationException) {
            withContext(NonCancellable) { if (withTimeoutOrNull(STOP_MS) { going.join() } == null) { going.cancel(); throw stopped }; going.await() }
        }
    }

    private suspend fun send(request: Request.Builder): JsonObject {
        val answer = try { exchange(once, request.build(), ::read) } catch (error: IOException) { throw failure(error, change = true) }
        return if (answer.ok) answer.json ?: throw unreadable() else throw failure(answer, change = true)
    }

    /** The one thing that may be sent again: a piece says which one it is, and arrives once however often it is sent. */
    private suspend fun sendPiece(piece: Request.Builder, bytes: ByteArray): JsonObject {
        val direct = direct
        if (direct?.takesParts == true) try {
            val (status, text) = piece.build().let { direct.put(it.url.encodedPath, it.url.encodedQuery.orEmpty(), it.headers.toMap() + ("Content-Type" to "application/octet-stream"), bytes) }
            val answer = Answer(status, text)
            if (answer.ok) return answer.json ?: throw unreadable()
            // What another try may put right is asked for over the online service.
            if (status < 500 && status != 429 && status != 400) throw failure(answer, change = true)
        } catch (lost: WayLost) { DebugEventLogger.log("OTHER_CLOUD_DIRECT part ${lost.message}") } else direct?.want()
        val request = piece.put(bytes.toRequestBody(BYTES))
        for (wait in listOf(1_000L, 3_000L, 8_000L)) {
            try { return send(request) } catch (problem: OtherCloudProblem) {
                if (problem.kind !in setOf(OtherCloudProblem.Kind.NOT_CONFIRMED, OtherCloudProblem.Kind.NO_INTERNET, OtherCloudProblem.Kind.BUSY)) throw problem
            }
            delay(wait)
        }
        return send(request)
    }

    /** A large file is still being put together when the service stops waiting for the answer. */
    private suspend fun published(id: String, call: (HttpUrl) -> Request.Builder): JsonObject {
        val until = System.nanoTime() + 10L * 60 * 1_000_000_000
        while (System.nanoTime() < until) {
            delay(pollMs)
            val answer = try { send(call(url("api/uploads/v1/$id/status"))) } catch (problem: OtherCloudProblem) {
                if (problem.kind == OtherCloudProblem.Kind.NOT_CONFIRMED || problem.kind == OtherCloudProblem.Kind.OFF || problem.kind == OtherCloudProblem.Kind.NO_INTERNET) continue
                throw problem
            }
            if (answer["state"]?.asString !in setOf("VERIFYING", "PUBLISHING")) return answer
        }
        throw OtherCloudProblem(OtherCloudProblem.Kind.NOT_CONFIRMED, "UPLOAD_UNKNOWN")
    }

    private fun piece(input: InputStream, size: Int): ByteArray {
        val bytes = ByteArray(size)
        var count = 0
        while (count < size) {
            val read = input.read(bytes, count, size - count)
            if (read < 0) throw OtherCloudProblem(OtherCloudProblem.Kind.INCOMPLETE, "FILE_CHANGED")
            count += read
        }
        return bytes
    }

    private fun freeName(folder: CanonicalStoragePath, wanted: String): String {
        if (find(folder, wanted) == null) return wanted
        val dot = wanted.lastIndexOf('.').takeIf { it > 0 } ?: wanted.length
        return (1..99).asSequence().map { "${wanted.take(dot)} ($it)${wanted.drop(dot)}" }.firstOrNull { find(folder, it) == null }
            ?: throw OtherCloudProblem(OtherCloudProblem.Kind.NAME_TAKEN, "UPLOAD")
    }

    /** One request that stops at once when nobody waits for it any more. [read] runs while the answer comes in. */
    private suspend fun <T> exchange(with: OkHttpClient, request: Request, read: (Response) -> T): T = suspendCancellableCoroutine { waiting ->
        val call = call(with, request)
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { waiting.resumeWithException(if (request.method == "GET") failure(e, change = false) else e) }
            override fun onResponse(call: Call, response: Response) {
                val result = try { Result.success(response.use(read)) } catch (error: IOException) { Result.failure(if (request.method == "GET") failure(error, change = false) else error) }
                    catch (error: Exception) { Result.failure(error) }
                result.fold({ waiting.resume(it) }, { waiting.resumeWithException(it) })
            }
        })
    }

    companion object {
        const val PAGE = 500
        const val MAX_ITEMS = 50_000
        /** As the console sends them (uploadContract.ts). */
        const val CHUNK = 5 * 1024 * 1024
        private const val CHUNKS_AT_ONCE = 2
        /** The most that starts over the online service when there can be a direct link, as in the web console. After a break a larger file may end there. */
        const val RELAY_MOST = 64L * 1024 * 1024
        /** Shorter than a person waits before they wonder; a large file has no other way. */
        private const val WAIT_MS = 4_000L
        private const val STOP_MS = 8_000L
        private const val LARGE_WAIT_MS = 17_000L
        /** The rest as in fileDownload.ts. */
        private const val MOST_BREAKS = 3
        private const val PROVEN = 8L * 1024 * 1024
        private const val WORTH_CHANGING = 1024 * 1024
        private const val GIVE_UP_MS = 120_000L
        private const val MAX_ANSWER = 4 * 1024 * 1024
        private const val MAX_PICTURE = 1024 * 1024
        private val SILENT = setOf("STORAGE_NOT_ANSWERING", "STORAGE_ROOT_CHANGED", "STORAGE_UNAVAILABLE", "UPLOAD_STORAGE_UNAVAILABLE", "BIN_UNAVAILABLE")
        private val JSON = "application/json".toMediaType()
        private val BYTES = "application/octet-stream".toMediaType()
        private val NOTHING: RequestBody = ByteArray(0).toRequestBody()

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(RelayConnectionPolicy.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                // The sign-in must not follow the service to another address.
                .followRedirects(false).followSslRedirects(false)
                .dispatcher(Dispatcher().apply { maxRequestsPerHost = 8 })
                .build()
        }
    }
}
