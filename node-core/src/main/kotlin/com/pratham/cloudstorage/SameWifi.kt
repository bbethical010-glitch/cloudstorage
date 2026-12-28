package com.pratham.cloudstorage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/** The system's part in finding devices on the same Wi-Fi ([WifiNotice.SERVICE]). None of it is called on a screen's thread, and never two at once. */
interface WifiRadio {
    /** Says that this device is there, until [silence]. */
    fun announce(name: String, port: Int, fields: Map<String, String>)
    fun silence()
    /** Listens for others until [stopListening]. [heard] may come from any thread, also twice, and for this device itself. */
    fun listen(heard: (name: String, fields: Map<String, ByteArray?>, address: InetAddress, port: Int) -> Unit, left: (name: String) -> Unit)
    fun stopListening()
    /** For connections to [to], where the system would otherwise take another way, such as mobile data; null when it finds the way itself. */
    fun sockets(to: InetAddress): SocketFactory? = null
}

/**
 * This device and the others on the same Wi-Fi (docs/production/SAME_WIFI.md). It can be found only while its owner allows
 * it and its cloud is on. Looking for others is separate from that. Everything here returns at once.
 */
class SameWifi(private val radio: WifiRadio, private val kind: OtherDevice.Kind, private val signer: () -> NodeSigner, private val traffic: () -> RouteTraffic?) {
    enum class Door { SHUT, OPEN, FAILED }
    private val doors = MutableStateFlow(Door.SHUT)
    /** Whether others can find and reach this device now. */
    val door: StateFlow<Door> = doors.asStateFlow()
    val neighbours = Neighbours(radio::sockets)

    private fun threads(most: Int, name: String): ExecutorService = Executors.newFixedThreadPool(most) { Thread(it, name).apply { isDaemon = true } }
    /** One thing after another. */
    private val turns = threads(1, "enablit-wifi-turns")
    private val asks = threads(4, "enablit-wifi-asks")
    private fun ExecutorService.go(work: () -> Unit) = try { execute { try { work() } catch (failure: Exception) { DebugEventLogger.failure("SAME_WIFI", failure) } } } catch (closed: RejectedExecutionException) { /* Enablit ends. */ }

    @Volatile private var allowed = false
    @Volatile private var cloudPort: Int? = null
    @Volatile private var ownId: String? = null
    private var open: Pair<Int, WifiDoor>? = null
    private var listening = false
    private val named = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The owner's switch. */
    fun allow(on: Boolean) { allowed = on; settle() }
    /** Where this device's own server listens; null while its cloud is off. */
    fun cloud(port: Int?) { cloudPort = port; settle() }
    /** Tries again after [Door.FAILED], and after the device's id changed. */
    fun again() { turns.go { shut() }; settle() }

    private fun settle() = turns.go {
        val port = cloudPort.takeIf { allowed }
        if (open?.first == port) return@go
        shut()
        if (port == null) return@go
        try {
            val signer = signer(); val id = signer.identity().nodeId
            ownId = id; neighbours.left(id)
            val door = WifiDoor(signer, port, traffic()); open = port to door
            radio.announce(WifiNotice.name(id), door.port, WifiNotice.fields(id, kind))
            doors.value = Door.OPEN; DebugEventLogger.log("WIFI_DOOR open")
        } catch (failure: Exception) {
            DebugEventLogger.failure("WIFI_DOOR_OPEN", failure); shut(); doors.value = Door.FAILED
        }
    }
    private fun shut() {
        val was = open ?: run { doors.value = Door.SHUT; return }
        open = null; ownId = null; doors.value = Door.SHUT
        try { radio.silence() } catch (failure: Exception) { DebugEventLogger.failure("WIFI_SILENCE", failure) }
        was.second.close(); DebugEventLogger.log("WIFI_DOOR shut")
    }

    /** Looks for others, or stops. Who was found stays: a file may be on its way. */
    fun look(on: Boolean) = turns.go {
        if (listening == on) return@go
        listening = on
        if (!on) return@go radio.stopListening()
        try { radio.listen(::heard, ::left) } catch (failure: Exception) { listening = false; DebugEventLogger.failure("WIFI_LISTEN", failure) }
    }
    private fun heard(name: String, fields: Map<String, ByteArray?>, address: InetAddress, port: Int) {
        val (id, kind) = WifiNotice.read(fields) ?: return
        if (id == ownId || named.size > 200) return
        named[name] = id
        asks.go { neighbours.heard(id, kind, address, port) }
    }
    private fun left(name: String) { named.remove(name)?.let { id -> asks.go { neighbours.quiet(id) } } }

    /** Asks everyone again whether they are still there. Not for a thread that must not wait. */
    fun refresh() = neighbours.refresh()

    /** Enablit ends. */
    fun close() {
        allowed = false; cloudPort = null
        turns.go { shut(); if (listening) radio.stopListening() }
        turns.shutdown(); asks.shutdown()
        turns.awaitTermination(2, TimeUnit.SECONDS)
    }

    companion object {
        /** The owner's switch in the settings of both apps. Off at first. */
        const val SETTING = "same_wifi_visible"
        /** "Phone 42XD": how a device is called that this one doesn't know yet. */
        fun plainName(kind: OtherDevice.Kind, nodeId: String) = when (kind) { OtherDevice.Kind.PHONE -> "Phone"; OtherDevice.Kind.COMPUTER -> "Computer"; OtherDevice.Kind.UNKNOWN -> "Device" } + " " + WifiIdentity.code(nodeId).take(4)
    }
}
