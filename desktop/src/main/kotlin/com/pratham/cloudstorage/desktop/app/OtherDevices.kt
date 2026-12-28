package com.pratham.cloudstorage.desktop.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DeviceTransfers
import com.pratham.cloudstorage.DirectCaller
import com.pratham.cloudstorage.DirectDevice
import com.pratham.cloudstorage.DirectWay
import com.pratham.cloudstorage.FileToSend
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.OtherCloud
import com.pratham.cloudstorage.OtherCloudProblem
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.OtherDeviceStore
import com.pratham.cloudstorage.ProblemWords
import com.pratham.cloudstorage.SameWifi
import com.pratham.cloudstorage.VaultPathPolicy
import com.pratham.cloudstorage.WifiIdentity
import com.pratham.cloudstorage.desktop.host.ComputerDirectEngine
import com.pratham.cloudstorage.desktop.host.ComputerNode
import com.pratham.cloudstorage.desktop.host.InDownloads
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.words
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

/** Another device as the window shows it. [online] is null until it was asked, and when nobody could say: then it is [unsure]. [near]: on this Wi-Fi. */
data class DeviceCard(val id: String, val name: String, val kind: OtherDevice.Kind, val drive: String?, val user: String, val online: Boolean?, private val may: Set<String>, val unsure: Boolean = false, val near: Boolean = false) {
    fun may(what: String) = what in may
}

/** A device found on this Wi-Fi. [known]: what this computer calls it already. */
data class NearDevice(val id: String, val kind: OtherDevice.Kind, val known: String?, val signedIn: Boolean) {
    val name get() = known ?: SameWifi.plainName(kind, id)
}

/** The files of the open device, or what is in the way of them. */
sealed interface FarFiles {
    object Loading : FarFiles
    data class Here(val files: List<CloudFile>) : FarFiles
    data class Trouble(val title: String, val why: String, val way: Way, val problem: AppProblem) : FarFiles
    enum class Way { SIGN_IN, UNREACHABLE, OTHER }
}

/** What the screens show of other devices. */
class FarView {
    var devices by mutableStateOf<List<DeviceCard>>(emptyList())
    /** The device whose files are open; null is this computer. */
    var open by mutableStateOf<String?>(null)
    var folder by mutableStateOf("")
    var files by mutableStateOf<FarFiles>(FarFiles.Loading)
    var words by mutableStateOf("")
    /** Files in this folder that are on this computer already. */
    var saved by mutableStateOf<Set<String>>(emptySet())
    val device get() = devices.firstOrNull { it.id == open }
    /** On this Wi-Fi now; null where this app can't look for them. */
    var near by mutableStateOf<List<NearDevice>?>(null)
}

/** Questions about another device. Each knows its device and file, as another one may be open by the time it is answered. */
sealed interface FarAsk : Ask {
    object Add : FarAsk
    data class SignIn(val id: String, val kind: OtherDevice.Kind, val name: String, val user: String, val known: Boolean, val online: Boolean,
                      /** Whose device it is, when their invitation said so. */ val from: String? = null,
                      /** Of a new device from this Wi-Fi: what it has to show on its own screen too. */ val code: String? = null) : FarAsk
    data class DeviceMenu(val device: DeviceCard) : FarAsk
    data class NameDevice(val device: DeviceCard) : FarAsk
    data class Remove(val device: DeviceCard) : FarAsk
    data class FileMenu(val device: DeviceCard, val file: CloudFile, val saved: Boolean) : FarAsk
    data class NewFolder(val device: DeviceCard, val folder: String) : FarAsk
    data class Rename(val device: DeviceCard, val file: CloudFile) : FarAsk
    data class Move(val device: DeviceCard, val files: List<CloudFile>) : FarAsk
    data class Delete(val device: DeviceCard, val files: List<CloudFile>) : FarAsk
    data class SavedBefore(val device: DeviceCard, val file: CloudFile) : FarAsk
}

/** What went wrong with a device, in words for the person. The device's name is only in those: this also goes into the log. */
internal class FarProblem(val of: OtherCloudProblem, name: String) : IOException(of.message, of) {
    val says: ProblemWords = of.onComputer(name)
    /** Something else to type or pick puts it right. */
    val typed get() = of.kind in setOf(OtherCloudProblem.Kind.NAME_TAKEN, OtherCloudProblem.Kind.NAME_NOT_ALLOWED, OtherCloudProblem.Kind.INTO_ITSELF)
    val code get() = "${of.kind} ${of.code}"
}

internal fun OtherCloudProblem.onComputer(name: String): ProblemWords {
    fun here(text: String) = text.replace('\'', '’').replace("username", "name")
    if (kind == OtherCloudProblem.Kind.NOT_SAVED_HERE && "AccessDenied" in code) return ProblemWords("Your computer keeps the Downloads folder closed", "Allow Enablit to use it in your system settings, then try again.")
    return words(name, phone = false).let { ProblemWords(here(it.title), here(it.why)) }
}

/**
 * The files of other devices in this window (docs/production/OTHER_DEVICES.md): which devices are known, which one is open,
 * and what is done with its files. The phone's `OtherDevicesModel` does the same for its screens. State is written on the
 * window's thread, everything that waits runs off it.
 */
internal class OtherDevices(
    private val view: View, private val scope: CoroutineScope, private val relay: String, private val downloads: () -> Path, private val data: () -> ComputerData,
    /** Says that something failed, and logs it. The last is what the report calls it, without any name in it. */
    private val say: (text: String, code: String, failure: Exception, title: String) -> Unit,
    private val transfers: DeviceTransfers = DeviceTransfers(),
    /** The library for direct links; null where it doesn't work. Loaded when the first device is opened. */
    private val library: () -> DirectCaller? = { ComputerDirectEngine.orNull() },
    private val wifi: SameWifi? = null
) {
    private val far = view.far
    private val store: OtherDeviceStore get() = data().devices
    /** What was last heard of each device; null when nobody could say. */
    private val online = HashMap<String, Boolean?>()

    private class Connection(val device: OtherDevice, val cloud: OtherCloud)
    private val connections = HashMap<String, Connection>()
    /** The direct links. They stay when the sign-in changes: what is asked over them carries its own. */
    private val ways = HashMap<Pair<String, String>, DirectDevice>()
    private val loaded = lazy(library)
    private fun way(relay: String, id: String) = synchronized(connections) { ways.getOrPut(relay to id) { DirectDevice(relay, id, { loaded.value }, { connection(id).cloud.helpers() }, scope) } }
    private fun part(id: String) = synchronized(connections) { ways.keys.filter { it.second == id }.mapNotNull(ways::remove) }.forEach { it.close() }

    /** Reads the sign-in, which may ask the system for its key: never on the window's thread. */
    private fun connection(id: String): Connection = synchronized(connections) {
        val device = store.get(id) ?: throw FarProblem(OtherCloudProblem(OtherCloudProblem.Kind.OFF, "REMOVED"), "that device")
        connections[id]?.takeIf { it.device == device }?.let { return it }
        val token = store.token(device) ?: throw FarProblem(OtherCloudProblem(OtherCloudProblem.Kind.SIGN_IN_AGAIN, "NO_SIGN_IN"), device.name)
        Connection(device, cloud(device.relay, id, token, way(device.relay, id))).also { connections[id] = it }
    }
    private fun cloud(address: String, id: String, token: String?, way: DirectWay? = null) = try { OtherCloud(address, id, token, linked = way, near = { wifi?.neighbours?.get(id) }) }
        catch (error: IllegalArgumentException) { throw OtherCloudProblem(OtherCloudProblem.Kind.SERVICE_DOWN, "ADDRESS_NOT_USABLE", error) }

    /** Asks the device something, and learns from a no. */
    private suspend fun <T> asking(id: String, work: suspend (Connection) -> T): T = withContext(Dispatchers.IO) {
        val to = connection(id)
        try { work(to) } catch (problem: OtherCloudProblem) { learn(to.device, problem); throw FarProblem(problem, to.device.name) }
    }

    private fun learn(device: OtherDevice, problem: OtherCloudProblem) {
        if (problem.kind == OtherCloudProblem.Kind.OFF) scope.launch { online[device.nodeId] = false; show() }
        // Something that waited for its turn may still hold an old sign-in. A newer one stays.
        if (problem.kind != OtherCloudProblem.Kind.SIGN_IN_AGAIN || device.sealed == null || store.get(device.nodeId)?.sealed != device.sealed) return
        try { store.change(device.nodeId) { if (it.sealed == device.sealed) it.copy(sealed = null) else it } } catch (error: IOException) { DebugEventLogger.failure("OTHER_DEVICES_WRITE", error) }
        scope.launch { show(); if (far.open == device.nodeId && far.files is FarFiles.Here) load(quietly = true) }
    }

    private fun card(it: OtherDevice) = DeviceCard(it.nodeId, it.name, it.kind, it.storage, it.username, online[it.nodeId], it.permissions, it.nodeId in online && online[it.nodeId] == null, wifi?.neighbours?.get(it.nodeId) != null)
    private fun show() {
        far.devices = store.all().map(::card)
        far.near = wifi?.neighbours?.all?.value?.values?.map { near -> store.get(near.nodeId).let { NearDevice(near.nodeId, near.kind, it?.name, it?.sealed != null) } }?.sortedWith(compareBy({ it.known == null }, { it.name.lowercase() }))
        // Only with a reason: macOS asks its owner whether an app may look around in their network.
        if (far.devices.isNotEmpty() || view.ask == FarAsk.Add || view.findable) wifi?.look(true)
        if (far.open != null && far.device == null) far.open = null
    }

    suspend fun begin() { withContext(Dispatchers.IO) { store }; show(); look() }
    /** Somebody wants to see who is here. */
    fun lookAround() = show()
    /** For as long as the app runs: who comes to this Wi-Fi and who leaves it. */
    suspend fun watchWifi(seen: () -> Boolean) = coroutineScope {
        val wifi = wifi ?: return@coroutineScope
        launch {
            var before = emptySet<String>()
            wifi.neighbours.all.collect { now ->
                show()
                // One that couldn't be reached opens by itself; one that went is asked for online.
                if (far.open in now.keys - before && (far.files as? FarFiles.Trouble)?.way == FarFiles.Way.UNREACHABLE) load(quietly = true)
                if (now.keys != before) look()
                before = now.keys
            }
        }
        while (true) { delay(if (view.ask == FarAsk.Add) 3_000 else 10_000); if (seen()) withContext(Dispatchers.IO) { wifi.refresh() } }
    }
    /** Everything about other devices was deleted. */
    fun forgotten() {
        val clouds = synchronized(connections) { connections.values.map { it.cloud }.also { connections.clear(); ways.values.forEach { it.close() }; ways.clear() } }
        wifi?.look(false); wifi?.neighbours?.clear(); online.clear(); far.open = null; far.files = FarFiles.Loading; far.saved = emptySet(); show()
        signOut(clouds)
    }
    private fun signOut(clouds: List<OtherCloud>) = clouds.forEach { cloud ->
        scope.launch(Dispatchers.IO) { try { cloud.signOut() } catch (problem: OtherCloudProblem) { DebugEventLogger.log("OTHER_DEVICE_SIGN_OUT ${problem.kind} ${problem.code}") } }
    }
    suspend fun stopAll() = transfers.stopAll()
    /** Enablit ends. */
    fun close() {
        synchronized(connections) { ways.values.forEach { it.close() }; ways.clear() }
        if (loaded.isInitialized()) DirectDevice.afterClosing { loaded.value?.close() }
    }

    // ---- Adding, signing in, opening ----

    /** Not for long: the service may be asleep or gone, and "Looking…" for ever says nothing. */
    private suspend fun isOnline(address: String, id: String, withinMs: Long = LOOK_MS): Boolean = withContext(Dispatchers.IO) { cloud(address, id, null).online(withinMs) }

    /** The device a pasted link leads to, or [Typed]. [own] is this computer's link. */
    private fun idIn(link: String, own: String?): Pair<String, OtherDevice.Kind> {
        val id = nodeIdFromUserInput(link) ?: throw Typed("That isn’t an Enablit link yet. Copy it on the other device once more.")
        if (id == own?.let(::nodeIdFromUserInput)) throw Typed("That’s the link of this computer. Copy the one on the other device.")
        val target = JoinLinkContract.parseWebLink(link, relay) ?: JoinLinkContract.parseQr(link, "") ?: throw Typed("That device uses another online address than this computer.")
        // A phone's link to its cloud looks the same as a computer's.
        return id to if (target.source == JoinLinkContract.Source.WEB_LINK) OtherDevice.Kind.UNKNOWN else OtherDevice.Kind.PHONE
    }

    /** Null when the device is known and open now, else the sign-in to ask for. */
    suspend fun find(pasted: String): FarAsk.SignIn? {
        val invited = Invitation.read(pasted)
        val (id, kind) = idIn(invited?.link ?: pasted.trim(), view.link)
        val known = store.get(id)
        if (known?.sealed != null) { if (view.ask == FarAsk.Add) { view.ask = null; choose(id) }; return null }
        val there = try { isOnline(known?.relay ?: relay, id, FIND_MS) } catch (problem: OtherCloudProblem) { throw FarProblem(problem, known?.name ?: "it") }
        return FarAsk.SignIn(id, known?.kind ?: kind, known?.name ?: freeName(kind, invited?.from), invited?.name ?: known?.username.orEmpty(), known != null, there, invited?.from)
    }
    /** One from the list of this Wi-Fi. Null when its files open now. */
    fun meet(id: String): FarAsk.SignIn? {
        val known = store.get(id); val kind = wifi?.neighbours?.get(id)?.kind ?: known?.kind ?: OtherDevice.Kind.UNKNOWN
        if (known?.sealed != null) { choose(id); return null }
        return FarAsk.SignIn(id, kind, known?.name ?: store.free(SameWifi.plainName(kind, id)), known?.username.orEmpty(), known != null, true, code = if (known == null) WifiIdentity.code(id) else null)
    }
    fun signInAgain() { store.get(far.open ?: return)?.let { view.ask = FarAsk.SignIn(it.nodeId, it.kind, it.name, it.username, true, true) } }

    private fun freeName(kind: OtherDevice.Kind, of: String?): String {
        val plain = if (of != null) "${of.take(28)}’s device" else if (kind == OtherDevice.Kind.PHONE) "Phone" else "Other device"
        return store.free(plain)
    }

    suspend fun signIn(to: FarAsk.SignIn, user: String, password: String, called: String) {
        val name = called.trim().take(40).ifEmpty { to.name }
        withContext(Dispatchers.IO) {
            val address = store.get(to.id)?.relay ?: relay
            val given = try { cloud(address, to.id, null).signIn(user.trim(), password) } catch (problem: OtherCloudProblem) {
                if (problem.kind == OtherCloudProblem.Kind.WRONG_SIGN_IN) throw Typed("That name or password isn’t right. Use the ones for that device, not the ones for this computer.")
                if (problem.kind == OtherCloudProblem.Kind.TOO_MANY_TRIES) throw Typed("Too many tries. Wait a few minutes, then try again.")
                throw FarProblem(problem, name)
            }
            store.signedIn(to.id, name, to.kind, address, given, chosen = name != to.name)
        }
        DebugEventLogger.log("OTHER_DEVICE_SIGNED_IN kind=${to.kind}")
        online[to.id] = true; show()
        if (view.ask == to) choose(to.id) // Else they thought better of it, and find it in the row.
    }

    /** Opens the files of a device; null is this computer. */
    fun choose(id: String?) {
        view.choosing = false; view.chosen = emptyList()
        far.words = ""; far.saved = emptySet(); far.folder = ""; far.files = FarFiles.Loading; far.open = id
        if (id == null) { loading?.cancel(); return }
        view.page = Page.FILES
        load(); describe(id)
        // So that the first file finds the direct link made.
        scope.launch(Dispatchers.IO) { store.get(id)?.takeIf { it.sealed != null }?.let { way(it.relay, id).want() } }
    }
    fun openFolder(path: String) { view.choosing = false; view.chosen = emptyList(); far.words = ""; far.saved = emptySet(); far.folder = path; far.files = FarFiles.Loading; load() }
    fun reload() { far.files = FarFiles.Loading; load(); far.open?.let(::describe) }
    /** Coming back to the page: what was there shows at once and is read again behind it. */
    fun comeBack() { if (far.open != null) load(quietly = far.files is FarFiles.Here); look() }

    private var loading: Job? = null
    private fun load(quietly: Boolean = false, after: Long = 0) {
        val id = far.open ?: return; val folder = far.folder
        loading?.cancel()
        loading = scope.launch {
            if (after > 0) delay(after)
            val got = try {
                FarFiles.Here(asking(id) { to -> to.cloud.list(CanonicalStoragePath.parse(folder)) }.filterNot { it.name.startsWith(".") || it.directory && it.path == VaultPathPolicy.VAULT_FOLDER }
                    .map { CloudFile(it.name, it.path, it.directory, it.size, it.modified) }.sortedWith(compareBy({ !it.isFolder }, { it.name.lowercase() }, { it.name })))
            } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
                DebugEventLogger.failure("OTHER_DEVICE_LIST", failure)
                // Only a hiccup: what is there is still true.
                if (quietly && far.files is FarFiles.Here && (failure as? FarProblem)?.of?.kind in setOf(OtherCloudProblem.Kind.BUSY, OtherCloudProblem.Kind.SERVICE_DOWN)) return@launch
                trouble(failure, store.get(id)?.name.orEmpty())
            }
            far.files = got
            if (got is FarFiles.Here) { online[id] = true; show(); view.chosen = view.chosen.filter { it in got.files }; mark(id, got.files) }
        }
    }

    private fun trouble(failure: Exception, name: String): FarFiles.Trouble {
        val far = failure as? FarProblem
        val words = far?.says ?: ProblemWords("Your computer kept back the sign-in to $name", "When it asks about Enablit, choose “Allow”. Then try again.")
        val way = when (far?.of?.kind) { OtherCloudProblem.Kind.SIGN_IN_AGAIN -> FarFiles.Way.SIGN_IN; OtherCloudProblem.Kind.OFF -> FarFiles.Way.UNREACHABLE; else -> FarFiles.Way.OTHER }
        return FarFiles.Trouble(words.title, words.why, way, AppProblem("Another device's files can't be shown", "OTHER_DEVICE_LIST ${far?.code ?: failure::class.simpleName}", happenedAt = System.currentTimeMillis(), screen = "other device"))
    }

    private val heardAt = HashMap<String, Long>()
    /** Learns what drive the device has and what it is called. Its files don't wait for it. */
    private fun describe(id: String) { scope.launch {
        try {
            asking(id) { to -> to.cloud.drive()?.let { drive -> store.heard(id, drive) } }
            heardAt[id] = System.nanoTime(); show()
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { DebugEventLogger.failure("OTHER_DEVICE_DRIVE", failure) }
    } }

    /** Asks every device whether it is online. */
    fun look() = store.all().forEach { device -> scope.launch {
        try {
            val on = isOnline(device.relay, device.nodeId); online[device.nodeId] = on; show()
            // Its owner may have renamed it, or put another drive in it.
            if (on && device.sealed != null && heardAt[device.nodeId].let { it == null || System.nanoTime() - it > HEARD_NS }) describe(device.nodeId)
        }
        catch (problem: OtherCloudProblem) { DebugEventLogger.log("OTHER_DEVICE_ONLINE ${problem.kind} ${problem.code}"); online[device.nodeId] = if (problem.kind == OtherCloudProblem.Kind.OFF) false else null; show() }
    } }

    /** While Home or Files is on the screen: who is online, and a device that couldn't be reached opens by itself once it is back. */
    suspend fun watch(everyMs: Long, seen: () -> Boolean) {
        var turn = 0
        while (true) {
            delay(everyMs); turn++
            if (!seen() || !view.inside || view.page != Page.FILES && view.page != Page.HOME || far.devices.isEmpty()) continue
            val trouble = far.files as? FarFiles.Trouble
            if (view.page == Page.FILES && far.open != null && trouble != null && trouble.way != FarFiles.Way.SIGN_IN && (trouble.way == FarFiles.Way.UNREACHABLE || turn % 3 == 0)) load(quietly = true)
            if (turn % 3 == 0) look()
        }
    }

    // ---- The device itself ----

    suspend fun name(device: DeviceCard, called: String) {
        val name = called.trim().take(40).ifEmpty { throw Typed("Type a name first.") }
        withContext(Dispatchers.IO) { store.name(device.id, name) }; show()
    }
    suspend fun remove(device: DeviceCard) {
        val cloud = synchronized(connections) { connections.remove(device.id) }?.cloud
        withContext(Dispatchers.IO) { store.remove(device.id) }
        part(device.id)
        online -= device.id
        if (far.open == device.id) choose(null)
        show()
        // This computer has forgotten the sign-in; the other device is told when it can be reached.
        signOut(listOfNotNull(cloud))
    }

    // ---- Its files ----

    private fun nameFor(name: String): String {
        val new = name.trim()
        if (new.isEmpty()) throw Typed("Type a name first.")
        if (new.any { it in "/\\" } || new.any { it.isISOControl() } || new.startsWith(".")) throw Typed("A name can’t start with a dot or have a slash in it.")
        if (new.toByteArray().size > 255) throw Typed("That name is too long.")
        return new
    }
    private suspend fun change(device: DeviceCard, work: (OtherCloud) -> Unit) {
        try { asking(device.id) { work(it.cloud) } } finally { if (far.open == device.id) load(quietly = true) }
    }
    private fun path(value: String) = CanonicalStoragePath.parse(value)

    suspend fun makeFolder(ask: FarAsk.NewFolder, name: String) { val new = nameFor(name); change(ask.device) { it.createFolder(path(ask.folder), new) } }
    suspend fun rename(ask: FarAsk.Rename, name: String) {
        val new = nameFor(name); if (new == ask.file.name) return
        val inside = far.open == ask.device.id && far.folder == ask.file.path
        change(ask.device) { it.rename(path(LocalCloud.parentOf(ask.file.path)), ask.file.name, new) }
        if (inside) openFolder(LocalCloud.parentOf(ask.file.path))
    }
    /** Gives why some stayed where they were. One alone that can't go fails instead, so that it is said where it was asked. */
    suspend fun move(ask: FarAsk.Move, to: String): List<FarProblem> = left(ask.device, ask.files) { cloud, file -> cloud.move(path(file.path), path(to)) }
    suspend fun delete(ask: FarAsk.Delete): List<FarProblem> = left(ask.device, ask.files) { cloud, file -> cloud.delete(path(file.path)) }
    /** The [files] are no longer where they were. A folder that is open then gives way to the one it was in. */
    private suspend fun left(device: DeviceCard, files: List<CloudFile>, work: (OtherCloud, CloudFile) -> Unit): List<FarProblem> {
        val inside = files.firstOrNull { far.open == device.id && far.folder == it.path }
        val stayed = mutableListOf<FarProblem>()
        change(device) { cloud ->
            if (files.size == 1) work(cloud, files[0])
            else for ((n, file) in files.withIndex()) try { work(cloud, file) } catch (no: OtherCloudProblem) {
                // About this one only: the others can still go. Anything else would stop them all, after a wait for each.
                if (no.kind in ABOUT_ONE) stayed += FarProblem(no, device.name)
                else if (n == 0) throw no
                else { repeat(files.size - n) { stayed += FarProblem(no, device.name) }; break }
            }
        }
        if (inside != null && stayed.isEmpty()) openFolder(LocalCloud.parentOf(inside.path))
        return stayed
    }
    private val ABOUT_ONE = setOf(OtherCloudProblem.Kind.NAME_TAKEN, OtherCloudProblem.Kind.NAME_NOT_ALLOWED, OtherCloudProblem.Kind.INTO_ITSELF, OtherCloudProblem.Kind.GONE, OtherCloudProblem.Kind.NOT_ALLOWED, OtherCloudProblem.Kind.REFUSED)

    private var choosing: Job? = null
    /** The folders in [folder], to move something into. */
    fun folders(device: DeviceCard, folder: String) {
        view.target = folder; view.targets = Loaded.Loading
        choosing?.cancel()
        choosing = scope.launch {
            view.targets = try { Loaded.Here(asking(device.id) { to -> to.cloud.list(path(folder)) }.filter { it.directory && !it.name.startsWith(".") && it.path != VaultPathPolicy.VAULT_FOLDER }.map { it.path }.sortedBy { it.lowercase() }) }
                catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
                    DebugEventLogger.failure("OTHER_DEVICE_FOLDERS", failure)
                    Loaded.Failed(AppProblem("Another device's folders can't be shown", "OTHER_DEVICE_FOLDERS ${(failure as? FarProblem)?.code ?: failure::class.simpleName}", screen = "other device"))
                }
        }
    }

    // ---- Looking at files here, without keeping them ----

    /** Larger ones than this take the direct way between the devices, and are listed there like any other. */
    private val LOOKED_AT = 4L * 1024 * 1024
    /** Whether the device makes small pictures; asked of it when it was opened. */
    suspend fun picture(device: DeviceCard, file: CloudFile, pixels: Int): ByteArray? = if (store.get(device.id)?.pictures != true) null else asking(device.id) { it.cloud.picture(file.path, pixels) }
    suspend fun read(device: DeviceCard, file: CloudFile): ByteArray = asking(device.id) { to -> java.io.ByteArrayOutputStream().also { to.cloud.download(path(file.path), file.size, it, counted = file.size > LOOKED_AT) }.toByteArray() }
    suspend fun beginning(device: DeviceCard, file: CloudFile, bytes: Int): ByteArray = asking(device.id) { it.cloud.beginning(file.path, file.size, bytes) }

    // ---- Saving and sending ----

    private fun copyOf(id: String, file: CloudFile): Path? = InDownloads.stillThere(data().savedFiles.placeOf(id, file.path, file.size, file.changedAt), file.size)
    private suspend fun mark(id: String, files: List<CloudFile>) {
        val saved = withContext(Dispatchers.IO) { files.filter { !it.isFolder && copyOf(id, it) != null }.mapTo(HashSet()) { it.path } }
        if (far.open == id) far.saved = saved
    }

    /** The copy on this computer of a file that was saved before. */
    suspend fun copy(device: DeviceCard, file: CloudFile): Path = withContext(Dispatchers.IO) { copyOf(device.id, file) } ?: throw java.nio.file.NoSuchFileException("")

    private fun keep(from: Connection, device: DeviceCard, file: CloudFile, saved: (String?) -> Unit, ended: () -> Unit = {}) =
        transfers.save(from.cloud, path(file.path), file.name, file.size, { InDownloads(downloads(), file.name, file.size) }, "Downloads", device.name,
            saved = { place ->
                if (place != null) data().savedFiles.remember(device.id, file.path, file.size, file.changedAt, place)
                scope.launch { if (far.open == device.id) far.saved = far.saved + file.path; saved(place) }
            }) { failed(from.device, it, "Couldn’t save “${short(file.name)}”", "A file from another device wasn't saved", "OTHER_DEVICE_SAVE"); ended() }

    /** Several at once. What is on this computer already is not fetched again. */
    fun saveAll(device: DeviceCard, files: List<CloudFile>) { scope.launch {
        try {
            val new = withContext(Dispatchers.IO) { files.filter { !it.isFolder && copyOf(device.id, it) == null } }
            if (new.isEmpty()) { view.toast = Toast("These are in your Downloads folder already"); return@launch }
            var left = new.size; var arrived = 0; var last: String? = null
            fun oneDone(place: String?) {
                left--; if (place != null) { arrived++; last = place }
                val show = last
                if (left == 0 && show != null) view.toast = Toast("Saved in Downloads: ${Words.files(arrived)}", act = "Show them" to { showSaved(Paths.get(show)) })
            }
            asking(device.id) { from -> new.forEach { keep(from, device, it, ::oneDone) { scope.launch { oneDone(null) } } } }
            onTheWay("Saving ${Words.files(new.size)}")
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { saidNo(failure, device.name, "OTHER_DEVICE_SAVE", "Files from another device weren't saved") }
    } }

    fun save(device: DeviceCard, file: CloudFile, again: Boolean = false) { scope.launch {
        try {
            if (!again && withContext(Dispatchers.IO) { copyOf(device.id, file) } != null) { view.ask = FarAsk.SavedBefore(device, file); return@launch }
            asking(device.id) { from ->
                keep(from, device, file, { place -> if (place != null) view.toast = Toast("Saved in Downloads: ${short(file.name)}", act = "Show it" to { showSaved(Paths.get(place)) }) })
            }
            onTheWay("Saving ${short(file.name)}")
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { saidNo(failure, device.name, "OTHER_DEVICE_SAVE", "A file from another device wasn't saved") }
    } }
    fun showSaved(place: Path) { scope.launch { try { withContext(Dispatchers.IO) { ThisComputer.show(place) } } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { say("The folder didn’t open", "FILE_SHOW", failure, "The folder didn't open") } } }

    private fun short(name: String) = if (name.length > 44) name.take(28) + "…" + name.takeLast(14) else name
    private fun onTheWay(what: String) { if (view.page != Page.ACTIVITY) view.toast = Toast(what, act = "See progress" to { view.ask = null; view.page = Page.ACTIVITY }) }

    /** A copy that ended by itself. Called from its own thread. */
    private fun failed(device: OtherDevice, error: Exception, what: String, title: String, code: String) {
        if (error is OtherCloudProblem) learn(device, error)
        val problem = (error as? OtherCloudProblem)?.let { FarProblem(it, device.name) }
        scope.launch { say(what + ". " + (problem?.says?.why ?: "This computer couldn’t read it. Try again."), "$code ${problem?.code.orEmpty()}".trim(), error, title) }
    }
    fun saidNo(failure: Exception, name: String, code: String, title: String) {
        if (failure is FarProblem) say("${failure.says.title}. ${failure.says.why}", "$code ${failure.code}", failure, title)
        else say("This didn’t work with $name. Try again", code, failure, title)
    }

    private class OnThisComputer(private val file: Path) : FileToSend { override val name = file.fileName.toString(); override val size get() = Files.size(file); override fun open() = Files.newInputStream(file) }

    /** Sends what was picked or dropped into the folder that was open then. A folder takes what is in it along. */
    fun send(device: DeviceCard, folder: String, files: List<Path>) { scope.launch {
        try {
            if (!device.may("UPLOAD")) throw FarProblem(OtherCloudProblem(OtherCloudProblem.Kind.NOT_ALLOWED, "NO_UPLOAD"), device.name)
            var left = 0; var arrived = 0
            fun oneDone(ok: Boolean) { scope.launch {
                left--; if (ok) arrived++
                if (ok && far.open == device.id && far.folder == folder) load(quietly = true, after = 700)
                if (left == 0 && arrived > 0) view.toast = Toast(if (arrived == 1) "Arrived on ${device.name}" else "$arrived files arrived on ${device.name}")
            } }
            val all = asking(device.id) { to -> places(files, folder, to.cloud).map { (file, into) -> Triple(file, into, Files.size(file)) } }
            if (all.isEmpty()) return@launch
            left = all.size
            asking(device.id) { to -> for ((file, into, size) in all) transfers.send(to.cloud, OnThisComputer(file), size, path(into), device.name, arrived = { oneDone(true) }) {
                failed(to.device, it, "Couldn’t send “${short(file.fileName.toString())}”", "A file wasn't sent to another device", "OTHER_DEVICE_SEND"); oneDone(false)
            } }
            onTheWay(if (all.size == 1) "Sending ${short(all[0].first.fileName.toString())}" else "Sending ${Words.files(all.size)}")
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) { saidNo(failure, device.name, "OTHER_DEVICE_SEND", "Files weren't sent to another device") }
    } }

    /** Every file and the folder there it goes to, which is made on the way. Links are left out: they could lead anywhere. */
    private fun places(files: List<Path>, folder: String, to: OtherCloud): List<Pair<Path, String>> = files.flatMap { top ->
        if (Files.isRegularFile(top, LinkOption.NOFOLLOW_LINKS)) return@flatMap listOf(top to folder)
        if (!Files.isDirectory(top, LinkOption.NOFOLLOW_LINKS)) return@flatMap emptyList()
        val inside = Files.walk(top).use { all -> all.filter { found -> found == top || top.relativize(found).none { it.toString().startsWith(".") } }.toList() }
        // Never into a folder that happens to have the same name.
        val name = ComputerNode.freeName(top.fileName.toString()) { to.find(path(folder), it) != null }
        val there = HashMap<Path, String>()
        for (dir in inside.filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }) {
            val (parent, called) = if (dir == top) folder to name else there.getValue(dir.parent) to dir.fileName.toString()
            to.createFolder(path(parent), called); there[dir] = path(parent).child(called).relative
        }
        inside.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.map { it to there.getValue(it.parent) }
    }
}

/** How long the online service gets to say whether a device is there: while its state is shown, and when somebody waits for it. */
private const val LOOK_MS = 8_000L
private const val FIND_MS = 15_000L
private const val HEARD_NS = 5 * 60 * 1_000_000_000L

/** Not an error: something typed that can't be taken, said where it was typed. */
internal class Typed(message: String) : Exception(message)
