package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.WifiNotice
import com.pratham.cloudstorage.WifiRadio
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * Finding devices on the same Wi-Fi, from a computer (docs/production/SAME_WIFI.md): the usual way (DNS-SD), with JmDNS, as
 * Windows has nothing of its own that every version understands. One [JmDNS] for each network this computer is in; the networks
 * are looked at again now and then, because a laptop moves. Nothing is sent before somebody wants to find or be found.
 */
class ComputerRadio(private val networks: () -> Set<InetAddress> = ::privateNetworks) : WifiRadio {
    private class Notice(val name: String, val port: Int, val fields: Map<String, String>)
    private val open = HashMap<InetAddress, JmDNS>()
    private var notice: Notice? = null
    private var listener: ServiceListener? = null
    private val clock = Executors.newSingleThreadScheduledExecutor { Thread(it, "enablit-wifi-networks").apply { isDaemon = true } }
    private var watching = false

    @Synchronized override fun announce(name: String, port: Int, fields: Map<String, String>) {
        silence(); notice = Notice(name, port, fields); follow()
        open.values.forEach(::say)
    }
    @Synchronized override fun silence() { notice = null; open.values.forEach { it.unregisterAllServices() }; rest() }
    @Synchronized override fun listen(heard: (String, Map<String, ByteArray?>, InetAddress, Int) -> Unit, left: (String) -> Unit) {
        stopListening()
        listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) = event.dns.requestServiceInfo(event.type, event.name, 1)
            override fun serviceRemoved(event: ServiceEvent) = left(event.name)
            override fun serviceResolved(event: ServiceEvent) {
                val info = event.info ?: return
                val fields = info.propertyNames.asSequence().take(8).associateWith { info.getPropertyBytes(it) }
                (info.inet4Addresses.toList<InetAddress>() + info.inet6Addresses).take(4).forEach { heard(event.name, fields, it, info.port) }
            }
        }
        follow(); open.values.forEach { it.addServiceListener(TYPE, listener) }
    }
    @Synchronized override fun stopListening() { listener?.let { old -> open.values.forEach { it.removeServiceListener(TYPE, old) } }; listener = null; rest() }

    private fun say(on: JmDNS) { notice?.let { on.registerService(ServiceInfo.create(TYPE, it.name, "", it.port, 0, 0, it.fields)) } }

    /** In every network the computer is in now, and in no other. */
    private fun follow() {
        if (!watching) { watching = true; clock.scheduleWithFixedDelay({ try { again() } catch (failure: Exception) { DebugEventLogger.failure("WIFI_NETWORKS", failure) } }, 10, 10, TimeUnit.SECONDS) }
        val now = networks()
        (open.keys - now).toList().forEach { gone -> open.remove(gone)?.let(::end) }
        for (new in now - open.keys) try {
            // Its own name for this computer: the one it would take by itself is what the owner called their machine.
            open[new] = JmDNS.create(new, "enablit-" + java.lang.Long.toString(System.nanoTime() and 0xffffff, 36)).also { fresh -> listener?.let { fresh.addServiceListener(TYPE, it) } }
        } catch (failure: IOException) { DebugEventLogger.failure("WIFI_NETWORK", failure) }
    }
    @Synchronized private fun again() {
        if (notice == null && listener == null) return
        val before = open.keys.toSet(); follow()
        (open.keys - before).forEach { new -> open[new]?.let(::say) }
    }
    /** Nobody wants anything any more. */
    private fun rest() { if (notice == null && listener == null) { open.values.toList().also { open.clear() }.forEach(::end) } }
    /** Saying goodbye takes JmDNS seconds, and nothing waits for it. */
    private fun end(old: JmDNS) { Thread({ try { old.close() } catch (failure: Exception) { DebugEventLogger.failure("WIFI_NETWORK_CLOSE", failure) } }, "enablit-wifi-bye").apply { isDaemon = true }.start() }

    companion object {
        private const val TYPE = "${WifiNotice.SERVICE}.local."
        /** Home and office networks. Not a VPN, which reaches further than this Wi-Fi. */
        fun privateNetworks(): Set<InetAddress> = NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { try { it.isUp && !it.isLoopback && !it.isPointToPoint && it.supportsMulticast() } catch (gone: java.net.SocketException) { false } }
            .flatMap { it.inetAddresses.asSequence() }.filter { it is Inet4Address && (it.isSiteLocalAddress || it.isLinkLocalAddress) }.take(4).toSet()
    }
}
