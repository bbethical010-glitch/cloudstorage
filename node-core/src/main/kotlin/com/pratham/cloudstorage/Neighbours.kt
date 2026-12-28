package com.pratham.cloudstorage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.asExecutor
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Timeout
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** How a device says on the Wi-Fi that it is there. Never what its owner calls it: only who is signed in learns that. */
object WifiNotice {
    const val SERVICE = "_enablit._tcp"
    private const val ID = "id"
    private const val KIND = "kind"

    fun name(nodeId: String) = "Enablit ${WifiIdentity.code(nodeId).take(4)}"
    fun fields(nodeId: String, kind: OtherDevice.Kind): Map<String, String> = mapOf(ID to nodeId.uppercase(), KIND to kind.name.lowercase(java.util.Locale.ROOT))
    /** The id and kind in what was heard, or null when it isn't one of ours. */
    fun read(fields: Map<String, ByteArray?>): Pair<String, OtherDevice.Kind>? {
        val id = fields[ID]?.let { String(it, Charsets.US_ASCII) }?.uppercase()?.takeIf(::isValidNodeId) ?: return null
        return id to when (fields[KIND]?.let { String(it, Charsets.US_ASCII) }) { "phone" -> OtherDevice.Kind.PHONE; "computer" -> OtherDevice.Kind.COMPUTER; else -> OtherDevice.Kind.UNKNOWN }
    }
}

/** A device on the same Wi-Fi, at one address. Every connection to it checks that it has the key its id stands for. */
class Neighbour(val nodeId: String, val kind: OtherDevice.Kind, val address: InetAddress, val port: Int, private val sockets: SocketFactory? = null, private val lost: (Neighbour) -> Unit = {}) {
    private val base: HttpUrl = "https://$HOST:$port/".toHttpUrl()
    private val client: OkHttpClient by lazy {
        val expecting = WifiIdentity.Expecting(nodeId)
        CLIENT.newBuilder()
            .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(expecting), SecureRandom()) }.socketFactory, expecting)
            // There is no name to compare; the id is checked once more instead.
            .hostnameVerifier(HostnameVerifier { _, session -> try { WifiIdentity.check(session.peerCertificates[0] as X509Certificate, nodeId); true }
                catch (other: java.security.cert.CertificateException) { false } catch (none: SSLPeerUnverifiedException) { false } })
            .dns(object : Dns { override fun lookup(hostname: String) = listOf(address) })
            .apply { sockets?.let(::socketFactory) }
            .build()
    }

    /** [request], which is made for the online service, sent here instead. [left] turns true once any of it is on its way. */
    internal fun call(request: Request, left: AtomicBoolean): Call = client.newCall(request.newBuilder()
        .url(request.url.newBuilder().scheme(base.scheme).host(base.host).port(base.port).build()).tag(AtomicBoolean::class.java, left).build())
    internal fun url(path: String, query: String): HttpUrl = base.newBuilder().encodedPath(path).encodedQuery(query.ifEmpty { null }).build()

    /** Whether it is there and is who it says. Takes a few seconds at most. */
    fun answers(): Boolean = try {
        client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build().newCall(Request.Builder().url(url("/api/health", "")).build()).execute().use { it.isSuccessful }.also { if (!it) gone() }
    } catch (error: IOException) { DebugEventLogger.log("WIFI_DEVICE no answer ${error.javaClass.simpleName}"); gone(); false }

    internal fun gone() = lost(this)
    fun sameAs(other: Neighbour) = nodeId == other.nodeId && address == other.address && port == other.port

    private companion object {
        /** Stands for the address found on the Wi-Fi. `.invalid` is no name anywhere, so nothing else can be meant by it. */
        const val HOST = "enablit-wifi.invalid"
        val CLIENT: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS).writeTimeout(RelayConnectionPolicy.NETWORK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
                .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 8 })
                // Runs once there is a connection to a device whose key was checked.
                .addNetworkInterceptor { chain -> chain.request().tag(AtomicBoolean::class.java)?.set(true); chain.proceed(chain.request()) }
                .build()
        }
    }
}

/**
 * The devices found on this Wi-Fi. What is only heard there can come from anyone, so a device is listed once it has shown
 * that it is the one it says it is; whose it is, people see by its code.
 */
class Neighbours(private val sockets: (InetAddress) -> SocketFactory? = { null }) {
    private val found = MutableStateFlow<Map<String, Neighbour>>(emptyMap())
    val all: StateFlow<Map<String, Neighbour>> = found.asStateFlow()
    /** Where each one was said to be, the newest first. */
    private val said = LinkedHashMap<String, List<Neighbour>>()

    operator fun get(nodeId: String): Neighbour? = found.value[nodeId.uppercase()]

    /** Something was heard at [address]. Asks it, so not for a thread that must not wait. */
    fun heard(nodeId: String, kind: OtherDevice.Kind, address: InetAddress, port: Int) {
        if (port !in 1..65535 || !isValidNodeId(nodeId)) return
        val now = Neighbour(nodeId.uppercase(), kind, address, port, sockets(address), ::lost)
        synchronized(said) {
            if (now.nodeId !in said && said.size >= MOST) return
            said[now.nodeId] = (listOf(now) + said[now.nodeId].orEmpty().filterNot(now::sameAs)).take(MOST_PLACES)
        }
        // One that still works stays where it is: a stranger can say that a device moved.
        if (get(now.nodeId) == null) ask(now)
    }
    private fun ask(one: Neighbour): Boolean {
        if (!one.answers()) return false
        if (synchronized(said) { said[one.nodeId]?.contains(one) != true }) return false // It left meanwhile.
        found.update { if (one.nodeId in it) it else it + (one.nodeId to one) }
        DebugEventLogger.log("WIFI_DEVICE found kind=${one.kind}")
        return true
    }
    /** Asks those that were heard and didn't answer, or were lost, once more. Takes a while. */
    fun askAgain() = synchronized(said) { said.values.toList() }.forEach { places -> if (get(places[0].nodeId) == null) places.any(::ask) }

    /** Everyone once more: who left goes from the list, who is back comes on it. */
    fun refresh() { found.value.values.forEach { it.answers() }; askAgain() }
    /** It isn't heard any more. It stays as long as it answers. */
    fun quiet(nodeId: String) { synchronized(said) { said -= nodeId.uppercase() }; get(nodeId)?.answers() }

    private fun lost(which: Neighbour) = found.update { if (it[which.nodeId] === which) it - which.nodeId else it }
    fun left(nodeId: String) { synchronized(said) { said -= nodeId.uppercase() }; found.update { it - nodeId.uppercase() } }
    /** This device left the Wi-Fi, or stopped looking. */
    fun clear() { synchronized(said) { said.clear() }; found.value = emptyMap() }

    private companion object { const val MOST = 64; const val MOST_PLACES = 4 }
}

/** A call that goes over the Wi-Fi, and to the online service when the device turns out not to be there. A change that may have arrived is never sent again. */
internal class NearCall(private val to: Neighbour, private val request: Request, private val otherwise: () -> Call) : Call {
    private val left = AtomicBoolean()
    private var current = to.call(request, left)
    private var stopped = false

    /** The call over the online service, or null when it must not be made. */
    @Synchronized private fun next(error: IOException): Call? {
        if (stopped) return null
        to.gone()
        if (left.get() && request.method != "GET") return null
        DebugEventLogger.log("WIFI_DEVICE left, going online ${error.javaClass.simpleName}")
        return otherwise().also { current = it }
    }
    override fun execute(): Response {
        val first = synchronized(this) { current }
        return try { first.execute() } catch (error: IOException) { (next(error) ?: throw error).execute() }
    }
    override fun enqueue(responseCallback: Callback) = synchronized(this) { current }.enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = responseCallback.onResponse(this@NearCall, response)
        override fun onFailure(call: Call, e: IOException) { next(e)?.enqueue(responseCallback) ?: responseCallback.onFailure(this@NearCall, e) }
    })
    @Synchronized override fun cancel() { stopped = true; current.cancel() }
    @Synchronized override fun isCanceled() = stopped
    @Synchronized override fun isExecuted() = current.isExecuted()
    override fun request() = request
    @Synchronized override fun timeout(): Timeout = current.timeout()
    override fun clone(): Call = NearCall(to, request, otherwise)
}

/** Files over the Wi-Fi. When the device goes, [OtherCloud] gets the rest another way. */
internal class NearWay(private val near: () -> Neighbour?) : DirectWay {
    override val ready get() = near() != null
    override val takesParts get() = ready
    override suspend fun wait(ms: Long, insist: Boolean) = ready
    override fun want() = Unit

    private fun request(to: Neighbour, path: String, query: String, headers: Map<String, String>) =
        Request.Builder().url(to.url(path, query)).apply { headers.forEach { (name, value) -> header(name, value) } }
    private fun lost(to: Neighbour, error: IOException): WayLost { to.gone(); return WayLost("WIFI_${error.javaClass.simpleName}") }

    override suspend fun get(path: String, query: String, headers: Map<String, String>): DirectReply {
        val to = near() ?: throw WayLost("NOT_CONNECTED")
        val call = to.call(request(to, path, query, headers).build(), AtomicBoolean())
        val response = off(call) { try { call.execute() } catch (error: IOException) { throw lost(to, error) } }
        return object : DirectReply {
            private val buffer = ByteArray(256 * 1024)
            override val status = response.code
            override fun header(name: String) = response.header(name)
            override suspend fun read(): ByteArray? = off(call) {
                val read = try { response.body!!.byteStream().read(buffer) } catch (error: IOException) { throw lost(to, error) }
                if (read < 0) null else buffer.copyOf(read)
            }
            override fun cancel() { call.cancel(); response.close() }
        }
    }

    override suspend fun put(path: String, query: String, headers: Map<String, String>, part: ByteArray): Pair<Int, String> {
        val to = near() ?: throw WayLost("NOT_CONNECTED")
        val type = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value?.toMediaType()
        val call = to.call(request(to, path, query, headers).put(part.toRequestBody(type)).build(), AtomicBoolean())
        return off(call) { try { call.execute().use { it.code to it.body!!.source().let { body -> body.request(MOST_ANSWER); body.buffer.clone().readUtf8() } } } catch (error: IOException) { throw lost(to, error) } }
    }

    /** Waits for [work] on a thread that may, and ends [call] when nobody waits any more. */
    private suspend fun <T> off(call: Call, work: () -> T): T = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { call.cancel() }
        THREADS.execute { try { val it = work(); waiting.resume(it) } catch (error: Throwable) { waiting.resumeWithException(error) } }
    }
    private companion object { val THREADS = Dispatchers.IO.asExecutor(); const val MOST_ANSWER = 1024 * 1024L }
}
