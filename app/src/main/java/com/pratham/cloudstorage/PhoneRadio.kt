package com.pratham.cloudstorage

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/** Finding devices on the same Wi-Fi with what Android has for it (docs/production/SAME_WIFI.md). It needs no permission. */
@Suppress("DEPRECATION") // What replaces it came with Android 14.
class PhoneRadio(context: Context) : WifiRadio {
    private val app = context.applicationContext
    private val nsd by lazy { app.getSystemService(Context.NSD_SERVICE) as NsdManager }
    private var said: NsdManager.RegistrationListener? = null
    private var hearing: NsdManager.DiscoveryListener? = null

    /** Waits for Android's answer: it comes later, on another thread. */
    private class Answer { private val here = CountDownLatch(1); @Volatile private var problem: String? = null
        fun yes() = here.countDown()
        fun no(what: String) { problem = what; here.countDown() }
        fun await(what: String) { if (!here.await(WAIT_S, TimeUnit.SECONDS)) throw IOException("$what: no answer"); problem?.let { throw IOException("$what: $it") } }
    }

    @Synchronized override fun announce(name: String, port: Int, fields: Map<String, String>) {
        silence()
        val answer = Answer()
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = answer.yes()
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) = answer.no("code $code")
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = DebugEventLogger.log("WIFI_SILENCE code=$code")
        }
        nsd.registerService(NsdServiceInfo().apply { serviceName = name; serviceType = WifiNotice.SERVICE; setPort(port); fields.forEach(::setAttribute) }, NsdManager.PROTOCOL_DNS_SD, listener)
        said = listener
        answer.await("Announcing")
    }
    @Synchronized override fun silence() {
        val listener = said ?: return; said = null
        try { nsd.unregisterService(listener) } catch (unknown: IllegalArgumentException) { DebugEventLogger.log("WIFI_SILENCE wasn't announced") }
    }

    @Synchronized override fun listen(heard: (String, Map<String, ByteArray?>, InetAddress, Int) -> Unit, left: (String) -> Unit) {
        stopListening()
        val answer = Answer()
        // Before Android 14 it looks up one device at a time and refuses a second.
        val queue = Executors.newSingleThreadExecutor { Thread(it, "enablit-wifi-lookup").apply { isDaemon = true } }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = answer.yes()
            override fun onStartDiscoveryFailed(type: String, code: Int) = answer.no("code $code")
            override fun onStopDiscoveryFailed(type: String, code: Int) = DebugEventLogger.log("WIFI_LISTEN_STOP code=$code")
            override fun onDiscoveryStopped(type: String) { queue.shutdownNow() }
            override fun onServiceFound(info: NsdServiceInfo) {
                try { queue.execute { try { lookUp(info, heard) } catch (stopped: InterruptedException) { /* Nobody listens any more. */ } catch (error: RuntimeException) { DebugEventLogger.failure("WIFI_LOOKUP", error) } } }
                catch (stopped: RejectedExecutionException) { /* The same. */ }
            }
            override fun onServiceLost(info: NsdServiceInfo) = left(info.serviceName)
        }
        nsd.discoverServices(WifiNotice.SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
        hearing = listener
        answer.await("Listening")
    }
    @Synchronized override fun stopListening() {
        val listener = hearing ?: return; hearing = null
        try { nsd.stopServiceDiscovery(listener) } catch (unknown: IllegalArgumentException) { DebugEventLogger.log("WIFI_LISTEN_STOP wasn't listening") }
    }

    private fun lookUp(what: NsdServiceInfo, heard: (String, Map<String, ByteArray?>, InetAddress, Int) -> Unit) {
        repeat(TRIES) {
            val here = CountDownLatch(1); var found: NsdServiceInfo? = null; var busy = false
            nsd.resolveService(what, object : NsdManager.ResolveListener {
                override fun onServiceResolved(info: NsdServiceInfo) { found = info; here.countDown() }
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) { busy = code == NsdManager.FAILURE_ALREADY_ACTIVE; here.countDown() }
            })
            here.await(WAIT_S, TimeUnit.SECONDS)
            found?.let { info ->
                val addresses = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                return addresses.take(4).forEach { heard(what.serviceName, info.attributes, it, info.port) }
            }
            if (!busy) return DebugEventLogger.log("WIFI_LOOKUP nothing")
            Thread.sleep(1_000)
        }
    }

    /**
     * On a Wi-Fi without internet Android sends an app's connections over mobile data, where nobody next to it can be reached.
     * So they are tied to the network the other device is in. Asked at every connection, as a phone changes networks.
     */
    override fun sockets(to: InetAddress): SocketFactory = object : SocketFactory() {
        private fun way() = network(to)?.socketFactory ?: getDefault()
        override fun createSocket(): Socket = way().createSocket()
        override fun createSocket(host: String, port: Int): Socket = way().createSocket(host, port)
        override fun createSocket(host: String, port: Int, from: InetAddress, fromPort: Int): Socket = way().createSocket(host, port, from, fromPort)
        override fun createSocket(host: InetAddress, port: Int): Socket = way().createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int, from: InetAddress, fromPort: Int): Socket = way().createSocket(host, port, from, fromPort)
    }

    /** Null while this phone is the hotspot: then the usual way leads there. */
    private fun network(to: InetAddress): Network? {
        val networks = app.getSystemService(ConnectivityManager::class.java) ?: return null
        return networks.allNetworks.firstOrNull { one -> networks.getLinkProperties(one)?.routes.orEmpty().any { !it.isDefaultRoute && it.matches(to) } }
    }

    private companion object { const val WAIT_S = 5L; const val TRIES = 3 }
}

/** This phone on its Wi-Fi: one for the whole app, as the cloud runs on while the screens come and go. */
object PhoneWifi {
    @Volatile private var one: SameWifi? = null
    fun of(context: Context): SameWifi = one ?: synchronized(this) {
        one ?: context.applicationContext.let { app ->
            SameWifi(PhoneRadio(app), OtherDevice.Kind.PHONE, { NodeIdentity.signer }, { app.routeTraffic() })
                .also { it.allow(settings(app).getBoolean(SameWifi.SETTING, false)); one = it }
        }
    }
    /** Where the owner's switch is kept. */
    fun settings(context: Context): KeyValueStore = context.keyValueStore(MainActivity.PREFS_NAME)
}
