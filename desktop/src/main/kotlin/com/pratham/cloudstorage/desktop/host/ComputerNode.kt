package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.DirectEngine
import com.pratham.cloudstorage.DirectPeers
import com.pratham.cloudstorage.FileAuditJournal
import com.pratham.cloudstorage.FileTransferJournal
import com.pratham.cloudstorage.LOCAL_BIND_HOST
import com.pratham.cloudstorage.NodeActivityLog
import com.pratham.cloudstorage.NodeHost
import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.NodeUrlBuilder
import com.pratham.cloudstorage.RelayTunnelClient
import com.pratham.cloudstorage.RelayTunnelHost
import com.pratham.cloudstorage.SignInLimiter
import com.pratham.cloudstorage.StorageNotAnsweringException
import com.pratham.cloudstorage.TransferManager
import com.pratham.cloudstorage.TransferSource
import com.pratham.cloudstorage.TransferStatus
import com.pratham.cloudstorage.TunnelStatus
import com.pratham.cloudstorage.UploadRefused
import com.pratham.cloudstorage.desktop.drives.DriveChoice
import com.pratham.cloudstorage.desktop.drives.DriveHosting
import com.pratham.cloudstorage.desktop.drives.NoFolderCopies
import com.pratham.cloudstorage.desktop.secrets.ComputerData
import com.pratham.cloudstorage.nodeEngine
import com.pratham.cloudstorage.nodeServer
import com.pratham.cloudstorage.offlineHash
import io.ktor.server.engine.ApplicationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Whether this computer's cloud is on, and what the app has to show about it. */
data class NodeState(
    val power: Power = Power.OFF,
    /** The way to the internet. Only means something while [power] is ON. */
    val tunnel: TunnelStatus = TunnelStatus.Offline,
    /** Where the cloud answers on this computer itself; null while it is off. */
    val localPort: Int? = null,
    /** Why it did not start: [SetupUnfinished], `KeyUnavailable`, `StoreDamaged` or another error. */
    val failure: Throwable? = null,
) {
    enum class Power { OFF, STARTING, ON, STOPPING }
}

/** There is no owner yet, or no drive was chosen. */
class SetupUnfinished : IllegalStateException("Setup is not finished")

/**
 * This computer's cloud: the same server and tunnel as the phone's, over the chosen drive. A pulled drive does not turn
 * it off: it stays online and says that the drive isn't plugged in.
 *
 * Starting, stopping and changing the drive happen one after another. None of it belongs on the window's own thread.
 */
class ComputerNode(
    private val data: ComputerData,
    private val scope: CoroutineScope,
    private val relayBaseUrl: String = LIVE_RELAY,
    private val directEngine: () -> DirectEngine? = { ComputerDirectEngine.orNull() },
    private val openDrive: (DriveChoice, File, CoroutineScope, Mutex) -> DriveHosting =
        { choice, folder, drives, files -> DriveHosting(choice, folder, drives, files) },
) {
    /** One change to the files at a time, also while the drive is being let go. */
    private val fileMutex = Mutex()
    private val turns = Mutex()
    private val signIns = SignInLimiter() // Turning the cloud off and on does not give a guesser new tries.
    val activity = NodeActivityLog()

    private val states = MutableStateFlow(NodeState())
    val state: StateFlow<NodeState> = states.asStateFlow()
    private val pings = MutableStateFlow<Long?>(null)
    val pingMs: StateFlow<Long?> = pings.asStateFlow()
    private val changes = MutableStateFlow(0L)
    /** Counts up when something may have changed files through this node. */
    val filesChanged: StateFlow<Long> = changes.asStateFlow()

    private class Drive(val hosting: DriveHosting, val work: Job)
    private val drives = MutableStateFlow<DriveHosting?>(null)
    /** The chosen drive, watched whether the cloud is on or off; null before one was chosen. */
    val drive: StateFlow<DriveHosting?> = drives.asStateFlow()
    @Volatile private var opened: Drive? = null
    @Volatile private var run: Run? = null

    private class Run(val scope: CoroutineScope, val engine: ApplicationEngine, val host: NodeHost, val id: String, val port: Int) {
        @Volatile var tunnel: RelayTunnelClient? = null
        /** Used and all of the drive's space, as last seen. */
        @Volatile var space = 0L to 0L
    }

    init {
        AuditLogger.attachJournal(FileAuditJournal(data.history.toFile()))
        TransferManager.attachJournal(FileTransferJournal(data.transfers.toFile()))
        DriveChoice.load(data.settings)?.let(::open)
    }

    /** This cloud's address for a browser anywhere. Asks for the key. */
    fun link(): String? = NodeUrlBuilder.buildWebConsoleUrl(relayBaseUrl, data.signer.identity().nodeId)

    /** Puts another drive or folder online. Running transfers end; the cloud goes on if it was on. */
    suspend fun choose(choice: DriveChoice) = turns.withLock {
        // Saved first: if that fails, the drive that is online stays so.
        if (!choice.save(data.settings)) throw IOException("The choice could not be saved")
        val wasOn = run != null
        stopNow()
        opened?.work?.cancel()
        open(choice)
        if (wasOn) startNow()
    }

    private fun open(choice: DriveChoice) {
        val work = SupervisorJob(scope.coroutineContext[Job])
        // A folder of its own: what is noted there, like unfinished files, is about this drive.
        val folder = data.driveNotes.resolve(offlineHash(choice.rootId.toByteArray()).take(32)).toFile().apply { mkdirs() }
        val hosting = openDrive(choice, folder, CoroutineScope(scope.coroutineContext + work), fileMutex)
        hosting.watch()
        opened = Drive(hosting, work)
        drives.value = hosting
    }

    /**
     * Signs everyone out and ends every invitation, so the cloud is off meanwhile. False when [now] isn't the password;
     * then nothing has changed and the cloud was never off.
     */
    suspend fun changePassword(now: String, next: String): Boolean = turns.withLock {
        withContext(Dispatchers.IO) {
            val name = NodeSecurity.getStoredUsername(data.accounts) ?: throw SetupUnfinished()
            if (!NodeSecurity.verifyPasswordAndUpgradeIfNeeded(data.accounts, name, now)) return@withContext false
            whileOff { keepPassword(name, next) }
            true
        }
    }

    /** Like [changePassword], for an owner who forgot the one they have: the window has the system ask first whether it is really them, and nothing on the network leads here. */
    suspend fun newPassword(next: String) = turns.withLock {
        withContext(Dispatchers.IO) {
            val name = NodeSecurity.getStoredUsername(data.accounts) ?: throw SetupUnfinished()
            whileOff { keepPassword(name, next) }
        }
    }

    /** [name] is how the owner signs in, in small letters. They keep the one they typed, "Maya", in the list of people. */
    private fun keepPassword(name: String, next: String) {
        val typed = NodeSecurity.listProfiles(data.accounts).firstOrNull { it.isOwner }?.displayName?.takeIf { it.trim().lowercase(java.util.Locale.ROOT) == name }
        NodeSecurity.storePassword(data.accounts, typed ?: name, next)
    }

    /** A new address. The link so far, and every link to a file, stop working. */
    suspend fun changeLink() = turns.withLock { withContext(Dispatchers.IO) { whileOff { data.newAddress { } } } }

    private suspend fun whileOff(change: () -> Unit) {
        val wasOn = run != null
        stopNow()
        try { change() } finally { if (wasOn) startNow() }
    }

    /**
     * Copies a file of this computer to the drive, as an upload from outside would arrive: under a hidden name until all
     * of it is there, never over another file. Ends with the cloud. Throws [UploadRefused] when the drive can't hold it.
     */
    suspend fun add(source: Path, folder: CanonicalStoragePath): String {
        val cloud = run ?: throw StorageNotAnsweringException()
        val storage = drives.value?.storage ?: throw StorageNotAnsweringException()
        return withContext(cloud.scope.coroutineContext[Job]!! + Dispatchers.IO) {
            val size = Files.size(source)
            val name = freeName(source.fileName.toString()) { storage.entry(folder.child(it)) != null }
            storage.refusal(folder.child(name), size)?.let { throw UploadRefused(it) }
            val id = "added:${UUID.randomUUID()}"
            val work = coroutineContext[Job]!!
            TransferManager.startTransfer(id, name, size, isDownload = false, source = TransferSource.LOCAL, cancel = { work.cancel() })
            val staged = try { storage.stage(folder, name) ?: throw IOException("No place for the file") }
                catch (failure: Throwable) { TransferManager.finish(id, TransferStatus.FAILED); throw failure }
            var arrived = false
            try {
                Files.newInputStream(source).use { input -> staged.output.use { output ->
                    val buffer = ByteArray(256 * 1024); var copied = 0L
                    while (true) {
                        ensureActive()
                        if (!storage.available()) throw StorageNotAnsweringException()
                        val read = input.read(buffer); if (read < 0) break
                        output.write(buffer, 0, read); copied += read
                        TransferManager.updateProgress(id, copied)
                    }
                    output.flush()
                } }
                TransferManager.phase(id, TransferStatus.VERIFYING)
                arrived = changing(cloud) { staged.commit { storage.available() } }
                if (!arrived) throw IOException("The file could not be put in its place")
            } finally {
                if (!arrived) runCatching { staged.abort() }
                TransferManager.finish(id, when { arrived -> TransferStatus.COMPLETED; !work.isActive -> TransferStatus.CANCELLED; else -> TransferStatus.FAILED })
            }
            name
        }
    }

    /** One change to the files at a time, and no old folder listing afterwards. */
    private suspend fun <T> changing(cloud: Run, change: () -> T): T = fileMutex.withLock {
        cloud.host.folderListings.changeStarted()
        try { change() } finally { cloud.host.folderListings.changeFinished(); changes.update { it + 1 } }
    }

    @Volatile private var internet = true
    /**
     * The operator's pause ([CheckIns]). Only the way to the internet closes and opens: the cloud itself, transfers on
     * this computer and the owner's choice to have it on stay as they are.
     */
    suspend fun allowInternet(allowed: Boolean) = turns.withLock {
        if (internet == allowed) return@withLock
        internet = allowed
        val now = run ?: return@withLock
        withContext(Dispatchers.IO) {
            if (allowed) goOnline(now) else {
                now.tunnel?.also { now.tunnel = null }?.stop()
                pings.value = null
                states.update { if (it.power == NodeState.Power.ON) it.copy(tunnel = TunnelStatus.Offline) else it }
            }
        }
        DebugEventLogger.log("COMPUTER_NODE_INTERNET allowed=$allowed")
    }

    /** On, or [NodeState.failure] says why not. */
    suspend fun start() = turns.withLock { startNow() }
    suspend fun stop() = turns.withLock { stopNow() }

    /** For quitting and for [ComputerData.forget]: comes back when everything has ended. */
    fun stopAndWait() = runBlocking { stop() }

    /** Forgets this computer. The files on the drive stay. */
    suspend fun forget() = turns.withLock {
        withContext(Dispatchers.IO) {
            try {
                data.forget {
                    runBlocking { stopNow() }
                    // While the drive is here: the notes about unfinished files go next.
                    opened?.let { runCatching { it.hosting.storage.tidyUp() }; it.work.cancel() }
                    TransferManager.clear()
                    runCatching { AuditLogger.erase() }.onFailure { DebugEventLogger.failure("HISTORY_ERASE", it) } // Its folder goes too.
                }
            } finally { opened = null; drives.value = null; states.value = NodeState() }
        }
    }

    private suspend fun startNow() = withContext(Dispatchers.IO) {
        if (run != null) return@withContext
        states.value = NodeState(NodeState.Power.STARTING)
        try {
            val accounts = data.accounts
            if (!NodeSecurity.canServe(accounts)) throw SetupUnfinished()
            val hosting = drives.value ?: throw SetupUnfinished()
            val id = data.signer.identity().nodeId
            val scope = CoroutineScope(SupervisorJob(this@ComputerNode.scope.coroutineContext[Job]) + Dispatchers.IO)
            try {
                val host = host(hosting, scope, id)
                val engine = listen(host)
                val port = engine.resolvedConnectors().first().port
                val fresh = Run(scope, engine, host, id, port)
                run = fresh
                states.value = NodeState(NodeState.Power.ON, localPort = port)
                DebugEventLogger.log("COMPUTER_NODE_ON")
                if (internet) goOnline(fresh)
                scope.launch { while (isActive) { delay(HEARTBEAT_MS); tellRelay(fresh) } }
                scope.launch { activity.events.collect { (fresh.tunnel?.peers as? DirectPeers)?.announce(it) } }
            } catch (failure: Throwable) { scope.cancel(); throw failure }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { stopNow() }
            if (failure is CancellationException) throw failure
            DebugEventLogger.failure("COMPUTER_NODE_START", failure)
            states.value = NodeState(failure = failure)
        }
    }

    private fun host(hosting: DriveHosting, scope: CoroutineScope, id: String): NodeHost {
        val storage = hosting.storage
        return NodeHost(
            scope = scope, authStore = data.accounts, shareStore = data.settings,
            storage = storage, offlineStorage = storage, shareStorage = storage, bin = storage.bin, search = hosting.search, sync = NoFolderCopies,
            uploadJournal = data.uploads.toFile(), nodeId = { id }, relayBaseUrl = { relayBaseUrl },
            running = { states.value.power == NodeState.Power.ON },
            consoleAsset = { path -> ComputerNode::class.java.getResourceAsStream("/$path") ?: throw FileNotFoundException(path) },
            // Not the phone's list: port 8080 is another program's here. A practice relay on this computer has its own pages.
            localPages = listOfNotNull(java.net.URI(relayBaseUrl).takeIf { it.scheme == "http" && it.host == "127.0.0.1" }?.authority),
            publicAccessChanged = { run?.let { now -> now.scope.launch { tellRelay(now) } } },
            peers = MutableStateFlow(emptyList()), activity = activity, signInLimiter = signIns,
            mediaTokens = ConcurrentHashMap(), fileMutex = fileMutex, filesChanged = { changes.update { it + 1 } },
            onUploaded = { path, actor -> activity.emit("upload", path.substringAfterLast('/'), actor, authorizationPaths = listOf(path)) },
        )
    }

    /**
     * On this computer only, never on its network. On the port of last time if that is free, so that a browser here
     * finds what it kept; port 8080, the phone's, often belongs to another program on a computer.
     */
    private fun listen(host: NodeHost): ApplicationEngine {
        val settings = data.settings
        fun open(port: Int) = nodeEngine(LOCAL_BIND_HOST, port) { nodeServer(host) }.also { engine ->
            try { engine.start(wait = false) } catch (failure: Throwable) { runCatching { engine.stop(0, 0) }; throw failure }
        }
        val last = settings.getInt(PORT, 0)
        // Any failure: Windows refuses a port that it has set aside since then with "Permission denied", not "in use".
        val engine = try { open(last) } catch (taken: Exception) { if (last == 0) throw taken else open(0) }
        val port = runBlocking { engine.resolvedConnectors().first().port }
        if (port != last) settings.edit().putInt(PORT, port).apply()
        return engine
    }

    private fun goOnline(run: Run) {
        var client: RelayTunnelClient? = null
        client = RelayTunnelClient(
            RelayTunnelHost(data.accounts, data.signer::signChallenge, data.cache.toFile(), elapsedMs = { System.nanoTime() / 1_000_000 }, openPeers = { send -> direct(run, send) }, onPing = { pings.value = it }, localPort = run.port, traffic = data.traffic),
            relayBaseUrl, run.id,
            onStatusChange = { status ->
                // A tunnel that is being closed still reports; by then this is not its cloud any more.
                if (this.run === run && run.tunnel === client) {
                    states.update { if (it.power == NodeState.Power.ON) it.copy(tunnel = status) else it }
                    if (status != TunnelStatus.Connected) pings.value = null
                }
            })
        run.tunnel = client
        client.start()
    }

    /** Browsers connected straight to this computer, without the relay in between: the only way for large files. */
    private fun direct(run: Run, send: suspend (String) -> Unit): DirectPeers? = directEngine()?.let { engine ->
        DirectPeers(engine, data.accounts, data.cache.toFile(), run.port, data.traffic, send)
    }

    /** Space on the drive and whether the cloud is listed, as the phone reports them. */
    private suspend fun tellRelay(run: Run) {
        try {
            val total = run.host.storage.totalBytes(); val free = run.host.storage.availableBytes()
            if (total != null && free != null) run.space = total - free to total // Else the drive is out: what it was before.
            run.tunnel?.sendHeartbeatStats(run.space.first, run.space.second, run.host.authStore.getBoolean("node_is_public", true))
        } catch (stopped: CancellationException) { throw stopped } catch (failure: Exception) {
            NodeLog.w("ComputerNode", "The relay could not be told about the drive (${failure::class.simpleName})")
        }
    }

    private suspend fun stopNow() = withContext(Dispatchers.IO + NonCancellable) {
        val ending = run ?: return@withContext
        states.value = NodeState(NodeState.Power.STOPPING)
        run = null
        // First the way in from the internet, then the work, then the server with what is still being answered.
        ending.tunnel?.stop()
        TransferManager.interrupt(TransferSource.HOST_API)
        TransferManager.interrupt(TransferSource.LOCAL)
        ending.host.mediaTokens.clear()
        ending.scope.cancel()
        runCatching { ending.engine.stop(1_000, 2_000) }.onFailure { DebugEventLogger.failure("COMPUTER_NODE_STOP", it) }
        pings.value = null
        states.value = NodeState()
        DebugEventLogger.log("COMPUTER_NODE_OFF")
    }

    companion object {
        const val LIVE_RELAY = "https://easy-storage-relay.onrender.com"
        internal const val PORT = "local_port"
        private const val HEARTBEAT_MS = 15_000L

        /** "Film.mp4", or "Film (2).mp4" when there already is one. */
        internal fun freeName(wanted: String, taken: (String) -> Boolean): String {
            if (!taken(wanted)) return wanted
            val dot = wanted.lastIndexOf('.').takeIf { it > 0 } ?: wanted.length
            return generateSequence(2) { it + 1 }.map { wanted.take(dot) + " ($it)" + wanted.drop(dot) }.first { !taken(it) }
        }
    }
}
