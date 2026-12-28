package com.pratham.cloudstorage

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket

/**
 * The door for devices on the same Wi-Fi (docs/production/SAME_WIFI.md). The node's own server goes on listening on this
 * device only; this is a small encrypted entrance before it, open only while the owner wants to be found. It passes on
 * what the relay may pass on ([LocalForwardingPolicy]) and nothing else, one request to a connection, and never holds a file
 * in memory. Who may do what is decided behind it, as always: a sign-in is needed here too.
 */
class WifiDoor(
    private val signer: NodeSigner,
    /** Where this device's own server listens. */
    private val localPort: Int,
    private val traffic: RouteTraffic? = null,
    private val headMs: Int = 15_000,
) : AutoCloseable {
    private val socket = ServerSocket()
    private val open = HashMap<Socket, InetAddress>()
    private val threads: ExecutorService = ThreadPoolExecutor(0, 2 * MOST, 30, TimeUnit.SECONDS, SynchronousQueue(), ThreadFactory { Thread(it, "enablit-wifi").apply { isDaemon = true } })
    @Volatile private var identity = WifiIdentity.server(signer)

    /** Where it can be reached. The system picks a free one. */
    val port: Int

    init {
        try { socket.bind(InetSocketAddress(0), 50); port = socket.localPort } catch (failure: Throwable) { close(); throw failure }
        Thread({ accept() }, "enablit-wifi-door").apply { isDaemon = true }.start()
    }

    private fun accept() {
        while (!socket.isClosed) {
            val caller = try { socket.accept() } catch (error: IOException) { if (!socket.isClosed) { DebugEventLogger.failure("WIFI_DOOR_ACCEPT", error); Thread.sleep(200) }; continue }
            val from = caller.inetAddress
            val welcome = synchronized(open) { (!socket.isClosed && open.size < MOST && open.values.count { it == from } < MOST_EACH).also { if (it) open[caller] = from } }
            try { if (welcome) threads.execute { serve(caller) } else caller.close() }
            catch (full: RejectedExecutionException) { end(caller) }
        }
    }
    private fun end(caller: Socket) { synchronized(open) { open -= caller }; try { caller.close() } catch (gone: IOException) { /* It is gone, which was the wish. */ } }

    private fun serve(caller: Socket) {
        try {
            if (!sameNetwork(caller.localAddress, caller.inetAddress)) return DebugEventLogger.log("WIFI_DOOR refused another network")
            caller.soTimeout = headMs; caller.tcpNoDelay = true
            if (identity.until - System.currentTimeMillis() / 1000 < WifiIdentity.VALID_S / 2) identity = WifiIdentity.server(signer)
            val secure = identity.context.socketFactory.createSocket(caller, null, caller.port, true) as SSLSocket
            secure.useClientMode = false
            secure.enabledProtocols = secure.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            secure.use { it.startHandshake(); answer(it, caller) }
        } catch (gone: IOException) { /* Whoever asked left, or wasn't one of ours: nothing of this device failed. */ }
        catch (error: Exception) { DebugEventLogger.failure("WIFI_DOOR", error) }
        finally { end(caller) }
    }

    private class Head(val first: String, val fields: List<Pair<String, String>>) {
        fun all(name: String) = fields.filter { it.first.equals(name, true) }.map { it.second }
    }

    private fun answer(secure: SSLSocket, caller: Socket) {
        val input = secure.inputStream.buffered(BUFFER); val output = secure.outputStream
        val head = head(input, headMs) ?: return
        val request = try { local(head, caller.inetAddress) } catch (bad: IllegalArgumentException) { return refuse(output, bad.message == "UPLOAD_CONTRACT_V1_REQUIRED") }
        // Long work, such as looking through a large drive, answers late: the time from here on is the server's.
        caller.soTimeout = QUIET_MS
        Socket().use { server ->
            server.connect(InetSocketAddress(InetAddress.getByName(LOCAL_BIND_HOST), localPort), 5_000)
            server.soTimeout = ANSWER_MS
            server.getOutputStream().write(request.head)
            var sent = request.size == 0L
            val sending = if (sent) null else threads.submit {
                try { pass(input, server.getOutputStream(), request.size); sent = true }
                // The server can have answered already, and then takes no more. When the caller left, it has to know that nothing more comes.
                catch (stopped: IOException) { if (!server.isClosed) try { server.shutdownOutput() } catch (gone: IOException) { /* Closed by now. */ } }
            }
            val from = server.getInputStream().buffered(BUFFER)
            val reply = head(from, ANSWER_MS) ?: return refuse(output, false, 502)
            output.write(reply(reply)); output.flush()
            pass(from, output, null)
            output.flush()
            // A caller that is still sending would lose the answer if this closed on it now.
            if (sending != null && !sent) try { sending.get(2, TimeUnit.SECONDS) } catch (late: Exception) { sending.cancel(true) }
        }
    }

    private class Request(val head: ByteArray, val size: Long)

    /** The request as this device's own server gets it, or [IllegalArgumentException]. */
    private fun local(head: Head, from: InetAddress): Request {
        val parts = head.first.split(' ')
        require(parts.size == 3 && parts[0] in METHODS && parts[2] == "HTTP/1.1")
        val path = parts[1].substringBefore('?'); val query = parts[1].substringAfter('?', "")
        val target = LocalForwardingPolicy.url(path, query, localPort)
        // Two ways to say how long it is, or two lengths, are how requests are smuggled past a door.
        require(head.all("Transfer-Encoding").isEmpty() && head.all("Upgrade").isEmpty() && head.all("Expect").isEmpty())
        val lengths = head.all("Content-Length"); require(lengths.size <= 1)
        val size = lengths.singleOrNull()?.let { require(it.matches(Regex("\\d{1,18}"))); it.toLong() } ?: 0L
        require(head.fields.map { it.first.lowercase(java.util.Locale.ROOT) }.let { it.size == it.toSet().size })
        val fields = LocalForwardingPolicy.headers(head.fields.toMap()).filterKeys { !it.equals("X-Forwarded-For", true) } +
            // Who it is, for the limit on wrong passwords. Only this door says it; what the caller wrote was dropped.
            mapOf("Host" to "$LOCAL_BIND_HOST:$localPort", "Connection" to "close", "X-Forwarded-For" to from.hostAddress!!.substringBefore('%'), "Content-Length" to "$size")
        return Request(text("${parts[0]} ${target.substringAfter(":$localPort")} HTTP/1.1", fields.toList()), size)
    }

    private fun reply(head: Head) = text(head.first, head.fields.filterNot { it.first.equals("Connection", true) || it.first.equals("Keep-Alive", true) } + ("Connection" to "close"))
    private fun text(first: String, fields: List<Pair<String, String>>) = buildString {
        append(first).append("\r\n"); fields.forEach { (name, value) -> append(name).append(": ").append(value).append("\r\n") }; append("\r\n")
    }.toByteArray(Charsets.ISO_8859_1)

    private fun refuse(output: OutputStream, upload: Boolean, status: Int = 400) {
        val body = if (status == 502) """{"error":"NODE_UNREACHABLE"}""" else if (upload) """{"error":"UPLOAD_CONTRACT_V1_REQUIRED"}""" else """{"error":"REQUEST_NOT_ALLOWED"}"""
        output.write(text("HTTP/1.1 $status Refused", listOf("Content-Type" to "application/json", "Content-Length" to "${body.length}", "Connection" to "close")) + body.toByteArray()); output.flush()
    }

    /** The first line and the fields, or null when nothing came. */
    private fun head(input: InputStream, withinMs: Int): Head? {
        val until = System.nanoTime() + withinMs * 1_000_000L
        val bytes = java.io.ByteArrayOutputStream()
        var line = 0
        while (true) {
            val one = input.read()
            if (one < 0) return if (bytes.size() == 0) null else throw IOException("Ended early")
            bytes.write(one)
            if (bytes.size() > MOST_HEAD || System.nanoTime() > until) throw IOException("Too long")
            if (one == '\n'.code) { if (line == 0) break; line = 0 } else if (one != '\r'.code) line++
        }
        val lines = String(bytes.toByteArray(), Charsets.ISO_8859_1).split("\r\n").dropLast(2)
        if (lines.isEmpty() || lines.any { it.any { c -> c == '\n' || c == '\r' || c == '\u0000' } }) throw IOException("Not a request")
        return Head(lines[0], lines.drop(1).map { field ->
            val colon = field.indexOf(':'); if (colon <= 0 || field[0] == ' ' || field[0] == '\t' || field[colon - 1] == ' ') throw IOException("Not a field")
            field.take(colon) to field.drop(colon + 1).trim()
        })
    }

    /** [size]: how much; null is all there is. */
    private fun pass(from: InputStream, to: OutputStream, size: Long?) {
        val buffer = ByteArray(BUFFER); var left = size ?: Long.MAX_VALUE
        while (left > 0) {
            val read = from.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) { if (size != null) throw IOException("Ended early"); return }
            to.write(buffer, 0, read); left -= read
            traffic?.add(DataRoute.DIRECT, read.toLong())
        }
    }

    override fun close() {
        try { socket.close() } catch (gone: IOException) { /* Nothing listens any more. */ }
        synchronized(open) { open.keys.toList().also { open.clear() } }.forEach { try { it.close() } catch (gone: IOException) { /* Closed already. */ } }
        threads.shutdown()
    }

    companion object {
        private const val MOST = 48
        private const val MOST_EACH = 16
        private const val MOST_HEAD = 32 * 1024
        private const val BUFFER = 64 * 1024
        private const val QUIET_MS = 120_000
        private const val ANSWER_MS = 600_000
        private val METHODS = setOf("GET", "HEAD", "POST", "PUT", "DELETE", "PATCH")

        /**
         * Whether [caller] is in the same network as [here], the address it came in on. The door listens on every connection
         * of the device, and one of them may be mobile data: whoever comes from further away stays out.
         */
        internal fun sameNetwork(here: InetAddress, caller: InetAddress): Boolean {
            val net = NetworkInterface.getByInetAddress(here) ?: return false
            if (net.isPointToPoint) return false
            return net.interfaceAddresses.any { it.address.address.size == caller.address.size && samePrefix(it.address.address, caller.address, it.networkPrefixLength.toInt()) }
        }
        internal fun samePrefix(one: ByteArray, other: ByteArray, bits: Int): Boolean =
            bits in 1..one.size * 8 && (0 until bits).all { (one[it / 8].toInt() xor other[it / 8].toInt()) shr (7 - it % 8) and 1 == 0 }
    }
}
