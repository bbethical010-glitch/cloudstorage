package com.pratham.cloudstorage

import com.google.gson.JsonParser
import io.ktor.client.request.delete
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.parametersOf
import io.ktor.server.application.plugin
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.Route
import io.ktor.server.routing.Routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The whole node over an ordinary folder, with no Android: what the Mac and Windows app will run (DT2 replaces these
 * stand-ins with real drive storage). The phone's exact answers are pinned by `HostRoutesContractTest` in `:app`.
 */
class NodeServerOnAComputerTest {
    @get:Rule val temporary = TemporaryFolder()

    private class Folder(private val root: File) : HostStorage, OfflineStorage, BinStorage {
        var pluggedIn = true
        var refusal: StorageRefusal? = null
        var whyUnavailable: String? = null
        override fun refusal(path: CanonicalStoragePath, size: Long) = refusal
        override val unavailableCode get() = whyUnavailable ?: super<HostStorage>.unavailableCode
        private fun file(path: CanonicalStoragePath) = path.segments.fold(root) { parent, name -> File(parent, name) }
        override val rootId = "volume-1"
        override fun available() = pluggedIn
        override fun root(): HostNode = Node(root)
        override fun folderId(path: String) = resolveFilePath(root(), path)?.id
        override fun list(folderId: String) = File(folderId).listFiles().orEmpty().sortedBy { it.name }
            .map { HostEntry(it.path, it.name, if (it.isDirectory) null else "text/plain", it.isDirectory, it.length(), it.lastModified()) }
        override fun capacity() = HostCapacity(1_000, 400)
        override fun availableBytes() = 400L
        override fun totalBytes() = 1_000L
        override fun mimeTypeForExtension(extension: String): String? = null
        override val makesThumbnails get() = true
        @Volatile var holdMoves: java.util.concurrent.CountDownLatch? = null

        private inner class Node(val file: File) : HostNode {
            override val id get() = file.path
            override val name get() = file.name
            override val isDirectory get() = file.isDirectory
            override val isFile get() = file.isFile
            override val size get() = file.length()
            override val lastModified get() = file.lastModified()
            override val mimeType get() = if (file.isDirectory) null else "text/plain"
            override fun exists() = file.exists()
            override fun canRead() = file.canRead()
            override fun children() = file.listFiles().orEmpty().map { Node(it) }
            override fun child(name: String) = File(file, name).takeIf { it.exists() }?.let { Node(it) }
            override fun input() = file.inputStream()
            override fun output() = file.outputStream()
            override fun createFolder(name: String) = File(file, name).takeIf { it.mkdir() }?.let { Node(it) }
            override fun createFile(mimeType: String, name: String) = File(file, name).takeIf { it.createNewFile() }?.let { Node(it) }
            override fun renameTo(name: String) = file.renameTo(File(file.parentFile, name))
            override fun moveTo(parent: HostNode, folder: HostNode): Boolean {
                holdMoves?.await()
                if (file.name == "stuck.txt") throw IllegalStateException("The drive refused")
                return file.renameTo(File((folder as Node).file, file.name))
            }
            override fun thumbnail(maxPixels: Int) = if (file.extension == "jpg") "picture of ${file.name} at $maxPixels".toByteArray() else null
            override fun delete() = file.deleteRecursively()
        }

        private fun entry(file: File, path: CanonicalStoragePath) = ShareStorage.Entry(file.name, path.relative, file.isDirectory, file.length(), file.lastModified())
        override fun entry(path: CanonicalStoragePath) = file(path).takeIf { it.exists() }?.let { entry(it, path) }
        override fun children(path: CanonicalStoragePath) = file(path).listFiles().orEmpty().map { entry(it, path.child(it.name)) }
        override fun input(path: CanonicalStoragePath): InputStream? = file(path).takeIf { it.isFile }?.inputStream()
        override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload? = null
        override fun mkdir(path: CanonicalStoragePath) = file(path).mkdir()
        override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath) = file(source).renameTo(file(destination))
        override fun delete(path: CanonicalStoragePath) = file(path).deleteRecursively()

        private fun binned(id: String) = File(root, ".trash/$id")
        override fun item(path: CanonicalStoragePath) = file(path).takeIf { it.exists() }?.let { BinStorage.Item(it.name, it.isDirectory, it.length()) }
        /** Holds a move, like a phone working through thousands of files. */
        @Volatile var slow: java.util.concurrent.CountDownLatch? = null
        @Volatile var refuseMoves = false
        override fun moveIntoBin(path: CanonicalStoragePath, id: String): Boolean { slow?.await(); if (refuseMoves) return false; binned(id).mkdirs(); return file(path).let { it.renameTo(File(binned(id), it.name)) } }
        override fun childNames(parent: CanonicalStoragePath) = file(parent).list()?.toSet()
        override fun restore(id: String, name: String, parent: CanonicalStoragePath, newName: String): Boolean { slow?.await(); return File(binned(id), name).renameTo(File(file(parent), newName)) }
        override fun erase(id: String) = binned(id).deleteRecursively()
        override fun binFolders() = emptyList<Pair<String, Long>>()
    }

    private object NoSync : HostSync {
        override fun listEntries() = emptyList<SyncEntry>()
        override fun addEntry(path: String, destinationPath: String, intervalHours: Int, rootUri: String?) = error("off")
        override fun removeEntry(path: String) = Unit
        override suspend fun triggerSync(path: String) = SyncRunResult(SyncStatus.ERROR)
    }

    private object NoSearch : HostSearch {
        override suspend fun buildIndex() = Unit
        override fun startPeriodicRebuild(scope: CoroutineScope) = Unit
        override suspend fun refreshIfOlderThan(maxAgeMs: Long, timeoutMs: Long) = Unit
        override fun search(query: SearchQuery, pathAllowed: (String) -> Boolean) = throw SearchIndexUnavailableException()
        override fun recent(limit: Int, pathAllowed: (String) -> Boolean) = throw SearchIndexUnavailableException()
    }

    /** Every route the server has, as method and path pattern. */
    private fun registeredRoutes(route: Route): List<Pair<HttpMethod, String>> =
        listOfNotNull((route.selector as? HttpMethodRouteSelector)?.let { it.method to route.parent.toString() }) + route.children.flatMap(::registeredRoutes)

    @Test fun `every route refuses a stranger, except the ones listed here`() = computer {
        val open = setOf(
            "GET /health", "GET /api/health", "GET /api/status", "GET /{...}", // The last one is the web console itself.
            "GET /api/auth/status", "POST /api/auth/login", "POST /api/auth/signup", "POST /api/auth/verify", "POST /api/auth/redeem-invite", "POST /api/auth/logout",
            "GET /api/auth/invite/{code}", // Invitation codes are 24 random bytes.
            "GET /api/guest/files", // Only the Public folder, and only while its owner allows it.
            // A link's own token and password are the permission.
            "GET /api/share/{token}/files", "GET /api/share/{token}/download", "GET /api/share/{token}/download-archive",
            "POST /api/share/{token}/upload", "POST /api/share/{token}/unlock",
        )
        val all = routes.filter { it.first != HttpMethod.Options }.map { (method, path) -> "${method.value} $path" }.toSet()
        assertTrue(all.size > 50, "Only ${all.size} routes were found")
        assertEquals(emptySet(), open - all, "Listed as open but no longer there")
        val answered = (all - open).filter { route ->
            val (method, path) = route.split(" ", limit = 2)
            val url = path.replace("{id}", (if ("/uploads/" in path) "a".repeat(64) else "a".repeat(32))).replace(Regex("\\{\\w+}"), "x1")
            val answer = client.request(url) { this.method = HttpMethod(method) }
            // 404 with this code: the central list doesn't know the route, so nobody can use it at all.
            !(answer.status == HttpStatusCode.Unauthorized || answer.status == HttpStatusCode.NotFound && "UNKNOWN_API_ROUTE" in answer.bodyAsText())
        }
        assertEquals(emptyList(), answered, "These answer without a sign-in")
    }

    private val auth = MemoryStore()
    private lateinit var drive: File
    private var routes = emptyList<Pair<HttpMethod, String>>()
    private lateinit var storage: Folder
    private lateinit var host: NodeHost
    private val scope = CoroutineScope(SupervisorJob())
    private val fileChanges = java.util.concurrent.atomic.AtomicInteger()

    private fun computer(test: suspend ApplicationTestBuilder.(token: String) -> Unit) = testApplication {
        drive = temporary.newFolder("Pen drive").canonicalFile
        File(drive, "Photos").mkdir(); File(drive, "Photos/beach.txt").writeText("sun and sea")
        storage = Folder(drive)
        NodeSecurity.establishLocalOwner(auth, "owner", "synthetic owner password")
        host = NodeHost(
            scope = scope, authStore = auth, shareStore = MemoryStore(), storage = storage, offlineStorage = storage, shareStorage = storage,
            bin = BinStore(File(temporary.root, "bin.json"), storage, rootKey = { "volume-1" }), search = NoSearch, sync = NoSync,
            uploadJournal = temporary.newFolder(), nodeId = { "A".repeat(64) }, relayBaseUrl = { "https://relay.example" }, running = { true },
            consoleAsset = { path -> if (path == "web/index.html") "<html>console</html>".byteInputStream() else throw java.io.FileNotFoundException(path) },
            publicAccessChanged = {}, peers = MutableStateFlow(emptyList()), activity = NodeActivityLog(), signInLimiter = SignInLimiter(),
            mediaTokens = ConcurrentHashMap(), fileMutex = Mutex(), filesChanged = { fileChanges.incrementAndGet() },
            binAnswerWithinMs = 400,
        )
        application { nodeServer(host); routes = registeredRoutes(plugin(Routing)) }
        try {
            val signedIn = client.post("/api/auth/login") { setBody("""{"username":"owner","password":"synthetic owner password"}""") }
            test(signedIn.json()["token"].asString)
        } finally { scope.cancel() }
    }

    private suspend fun HttpResponse.json() = JsonParser.parseString(bodyAsText()).asJsonObject

    @Test fun theConsolePageIsAskedForEveryTimeSoAnUpdateReachesTheBrowser() = computer { _ ->
        for (path in listOf("/", "/anything")) {
            val page = client.get(path)
            assertEquals("<html>console</html>" to "no-cache", page.bodyAsText() to page.headers[HttpHeaders.CacheControl], path)
        }
    }

    /** Said before the file is sent, with a reason the console can explain. */
    @Test fun aFileTheDriveCanNeverHoldIsRefusedAtTheStart() = computer { token ->
        suspend fun start() = client.post("/api/uploads/v1/init") {
            header("X-Session-Token", token)
            setBody("""{"version":1,"filename":"film.mkv","targetPath":"","totalSize":1,"totalChunks":1,"chunkSize":1,"sha256":"${"a".repeat(64)}","fingerprint":"${"b".repeat(64)}"}""")
        }
        for ((reason, status) in mapOf(StorageRefusal.FILE_TOO_BIG_FOR_DRIVE to 413, StorageRefusal.DRIVE_FULL to 507,
            StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE to 422, StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE to 409)) {
            storage.refusal = reason
            val answer = start()
            assertEquals(status to reason.name, answer.status.value to answer.json()["error"].asString)
        }
        storage.refusal = null
        assertEquals(HttpStatusCode.OK, start().status, "a refused file leaves nothing behind that blocks it later")
    }

    @Test fun theStorageSaysWhyItIsNotThere() = computer { token ->
        storage.pluggedIn = false
        suspend fun why() = client.get("/api/files") { header("X-Session-Token", token) }.let { it.status to it.json()["error"].asString }
        assertEquals(HttpStatusCode.ServiceUnavailable to "STORAGE_ROOT_CHANGED", why())
        storage.whyUnavailable = "DRIVE_UNPLUGGED"
        assertEquals(HttpStatusCode.ServiceUnavailable to "DRIVE_UNPLUGGED", why())
    }

    @Test fun signInBrowseDownloadDeleteAndUndo() = computer { token ->
        val photos = client.get("/api/files?path=Photos") { header("X-Session-Token", token) }.json()
        assertEquals("beach.txt", photos["items"].asJsonArray.single().asJsonObject["name"].asString)
        val part = client.get("/api/download?path=Photos&file=beach.txt") { header("X-Session-Token", token); header(HttpHeaders.Range, "bytes=0-2") }
        assertEquals(HttpStatusCode.PartialContent to "sun", part.status to part.bodyAsText())
        assertEquals(HttpStatusCode.OK, client.submitForm("/api/folder", parametersOf("path" to listOf(""), "name" to listOf("New"))) { header("X-Session-Token", token) }.status)
        assertTrue(File(drive, "New").isDirectory)

        assertEquals(HttpStatusCode.OK, client.post("/api/delete?path=Photos/beach.txt") { header("X-Session-Token", token) }.status)
        assertFalse(File(drive, "Photos/beach.txt").exists())
        val id = client.get("/api/bin") { header("X-Session-Token", token) }.json()["items"].asJsonArray.single().asJsonObject["id"].asString
        assertEquals(HttpStatusCode.OK, client.post("/api/bin/$id/restore") { header("X-Session-Token", token) }.status)
        assertEquals("sun and sea", File(drive, "Photos/beach.txt").readText())
        assertEquals(3, fileChanges.get(), "new folder, delete and undo; not the sign-in or the reads")
    }

    private suspend fun ApplicationTestBuilder.working(token: String) =
        client.get("/api/bin") { header("X-Session-Token", token) }.json()["working"].asJsonArray.map { it.asJsonObject }
    private suspend fun ApplicationTestBuilder.waitForEnd(token: String, id: String) = kotlinx.coroutines.withTimeout(10_000) {
        while (true) {
            val job = working(token).single { it["id"].asString == id }
            if (job["state"].asString != "RUNNING") return@withTimeout job
            kotlinx.coroutines.delay(20)
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    private suspend fun ApplicationTestBuilder.move(token: String, to: String, vararg items: Pair<String, String>) = client.post("/api/bulk_action") {
        header("X-Session-Token", token)
        setBody("""{"action":"move","destinationPath":"$to","items":[${items.joinToString { (path, name) -> """{"path":"$path","name":"$name"}""" }}]}""")
    }
    private fun com.google.gson.JsonObject.stayed() = this["stayed"].asJsonArray.map { it.asJsonObject }.associate { it["name"].asString to it["reason"].asString }

    /** The answer used to be "OK" whatever happened to the files. */
    @Test fun aMoveSaysWhatMovedAndWhyTheRestStayed() = computer { token ->
        listOf("free.txt", "taken.txt", "stuck.txt").forEach { File(drive, it).writeText(it) }
        File(drive, "Trip/Inner").mkdirs(); File(drive, "Trip/taken.txt").writeText("already here")
        val some = move(token, "Trip", "" to "free.txt", "" to "taken.txt", "" to "stuck.txt")
        assertEquals(HttpStatusCode.OK, some.status)
        some.json().let {
            assertEquals(1 to 2, it["moved"].asInt to it["notMoved"].asInt)
            assertEquals(mapOf("taken.txt" to "NAME_TAKEN", "stuck.txt" to "MOVE_FAILED"), it.stayed())
        }
        assertEquals("free.txt", File(drive, "Trip/free.txt").readText())
        assertEquals("already here" to "taken.txt", File(drive, "Trip/taken.txt").readText() to File(drive, "taken.txt").readText())

        assertEquals(mapOf("Trip" to "INTO_ITSELF"), move(token, "Trip/Inner", "" to "Trip").json().stayed())
        assertEquals(mapOf("Trip" to "INTO_ITSELF"), move(token, "Trip", "" to "Trip").json().stayed())
        assertEquals(mapOf("free.txt" to "ALREADY_THERE"), move(token, "Trip", "Trip" to "free.txt").json().stayed())
        assertTrue(File(drive, "Trip/Inner").isDirectory)

        assertEquals(HttpStatusCode.NotFound, move(token, "nowhere", "" to "taken.txt").status)
        assertEquals(HttpStatusCode.NotFound, move(token, "Photos/beach.txt", "" to "taken.txt").status, "a file is not a place to move to")
        assertEquals(HttpStatusCode.NotFound, move(token, "Trip", "Trip" to "Inner", "" to "gone.txt").status)
        assertEquals(1, move(token, "", "Trip" to "free.txt").json()["moved"].asInt, "back to the main folder")
    }

    /** Sorted before the first page is cut: the newest file here is the last by name. */
    @Test fun aFolderCanBeginWithItsNewestOrLargestFiles() = computer { token ->
        File(drive, "Mixed/Sub").mkdirs()
        listOf("a.txt" to 5, "b.txt" to 50, "c.txt" to 1).forEachIndexed { n, (name, size) -> File(drive, "Mixed/$name").run { writeText("x".repeat(size)); setLastModified(1_700_000_000_000 + n * 60_000) } }
        suspend fun names(sort: String, limit: Int = 100) = client.get("/api/files?path=/Mixed&limit=$limit$sort") { header("X-Session-Token", token) }.json()["items"].asJsonArray.map { it.asJsonObject["name"].asString }
        assertEquals(listOf("Sub", "a.txt", "b.txt", "c.txt"), names("")); assertEquals(names(""), names("&sort=whatever"))
        assertEquals(listOf("Sub", "c.txt", "b.txt", "a.txt"), names("&sort=newest")); assertEquals(listOf("Sub", "b.txt", "a.txt", "c.txt"), names("&sort=largest"))
        assertEquals(listOf("Sub", "c.txt"), names("&sort=newest", 2)); assertEquals(listOf("Sub", "a.txt"), names("", 2))
        val found = listOf(IndexEntry("old", "old", null, 9, 1, ""), IndexEntry("new", "new", null, 1, 9, ""), IndexEntry("mid", "mid", null, 5, 5, ""))
        fun first(order: ListOrder) = ScopedSearchIndex.search(found, SearchQuery(limit = 1, order = order)) { true }.first.single().name
        assertEquals(listOf("old", "new", "old"), listOf(first(ListOrder.NAME), first(ListOrder.NEWEST), first(ListOrder.LARGEST)))
    }

    @Test fun aFavoriteStaysOneAfterARenameAndAMove() = computer { token ->
        File(drive, "Trip/Deep").mkdirs(); File(drive, "Trip/Deep/a.txt").writeText("a"); File(drive, "Later").mkdir()
        client.post("/api/favorites?path=Trip/Deep/a.txt") { header("X-Session-Token", token) }
        suspend fun favorites() = client.get("/api/favorites") { header("X-Session-Token", token) }.json()["items"].asJsonArray.map { it.asJsonObject }.map { it["path"].asString to it["exists"].asBoolean }
        assertEquals(listOf("Trip/Deep/a.txt" to true), favorites())
        client.post("/api/rename") { header("X-Session-Token", token); setBody(io.ktor.client.request.forms.FormDataContent(io.ktor.http.parametersOf("path" to listOf("/Trip"), "oldName" to listOf("Deep"), "newName" to listOf("Deeper")))) }
        assertEquals(listOf("Trip/Deeper/a.txt" to true), favorites())
        move(token, "Later", "" to "Trip"); assertEquals(listOf("Later/Trip/Deeper/a.txt" to true), favorites())
    }

    @Test fun aLongMoveIsAnsweredWhileItRuns() = computer { token ->
        File(drive, "Trip").mkdir()
        val hold = java.util.concurrent.CountDownLatch(1); storage.holdMoves = hold
        try {
            val answer = move(token, "Trip", "" to "Photos")
            assertEquals(HttpStatusCode.Accepted, answer.status)
            val id = answer.json()["working"].asString
            assertEquals(listOf("move", "Trip", "RUNNING"), working(token).single().let { job -> listOf("action", "path", "state").map { job[it].asString } })
            hold.countDown()
            assertEquals("""{"moved":1,"notMoved":0,"stayed":[]}""", waitForEnd(token, id)["result"].asString)
            assertTrue(File(drive, "Trip/Photos/beach.txt").exists())
        } finally { hold.countDown() }
    }

    /** A card's picture follows the same rules as the file itself. */
    @Test fun aSmallPictureOfAFileIsOnlyForWhoeverMayOpenIt() = computer { token ->
        File(drive, "Photos/sun.jpg").writeText("the whole photo"); File(drive, "Private/someone").mkdirs(); File(drive, "Private/someone/own.jpg").writeText("private")
        suspend fun picture(path: String, size: String = "320", who: String? = token) = client.get("/api/file-content?path=$path&thumb=$size") { who?.let { header("X-Session-Token", it) } }
        picture("Photos/sun.jpg").let { assertEquals(listOf("picture of sun.jpg at 320", "image/jpeg"), listOf(it.bodyAsText(), it.headers[HttpHeaders.ContentType])) }
        assertEquals(HttpStatusCode.NotFound, picture("Photos/beach.txt").status)
        for (size in listOf("0", "5000", "big", "")) assertEquals(HttpStatusCode.BadRequest, picture("Photos/sun.jpg", size).status, size)
        assertEquals(HttpStatusCode.Unauthorized, picture("Photos/sun.jpg", who = null).status)
        NodeSecurity.createProfile(auth, "vic", "VIEWER", "synthetic viewer password")
        val vic = NodeSecurity.login(auth, "vic", "synthetic viewer password")!!
        assertEquals(HttpStatusCode.OK, picture("Photos/sun.jpg", who = vic).status)
        assertEquals(HttpStatusCode.Forbidden, picture("Private/someone/own.jpg", who = vic).status)
        assertTrue(client.get("/api/storage") { header("X-Session-Token", token) }.json()["thumbnails"].asBoolean)
    }

    /** Owner report 2026-12-28: looking at a file on another device was listed here as a transfer to it. */
    @Test fun aFileThatIsOnlyLookedAtIsOpenedAndNotTransferred() = computer { token ->
        TransferManager.clear(); AuditLogger.forget()
        suspend fun get(more: String, range: String? = null) = client.get("/api/file-content?path=Photos/beach.txt$more") { header("X-Session-Token", token); range?.let { header(HttpHeaders.Range, it) } }
        val whole = get("&looking=true").bodyAsText()
        get("&looking=true", "bytes=0-").let { assertEquals(HttpStatusCode.PartialContent, it.status); assertEquals(whole, it.bodyAsText()) }
        assertEquals(emptyList<TransferItem>(), TransferManager.snapshot.value.items)
        assertEquals(1, AuditLogger.history.value.count { it.path == "Photos/beach.txt" })
        assertEquals(whole, get("").bodyAsText())
        assertEquals(listOf("beach.txt"), TransferManager.snapshot.value.items.map { it.filename })
        TransferManager.clear(); AuditLogger.forget()
    }

    @Test fun onlySomeoneSignedInLearnsWhatTheOwnerCallsTheDevice() = computer { token ->
        suspend fun name() = client.get("/api/storage") { header("X-Session-Token", token) }.json()["deviceName"]?.asString
        assertEquals(null, name())
        DeviceName.set(auth, "Maya's Mac"); assertEquals("Maya's Mac", name())
        for (path in listOf("/api/storage", "/api/status", "/api/auth/status")) assertFalse("Maya's Mac" in client.get(path).bodyAsText(), path)
    }

    /** Deleting 3 000 files took 86 s; a request over the internet is given up after 20 s, and everything else waited. */
    @Test fun aLongDeleteIsAnsweredWhileItRunsAndNothingElseWaits() = computer { token ->
        val hold = java.util.concurrent.CountDownLatch(1); storage.slow = hold
        try {
            val answer = client.delete("/api/delete?path=Photos") { header("X-Session-Token", token) }
            assertEquals(HttpStatusCode.Accepted, answer.status)
            val id = answer.json()["working"].asString
            val job = working(token).single()
            assertEquals(listOf(id, "delete", "Photos", "RUNNING"), listOf("id", "action", "path", "state").map { job[it].asString })
            // The Bin above, the folder and a new upload all answer meanwhile.
            assertEquals(HttpStatusCode.OK, client.get("/api/files") { header("X-Session-Token", token) }.status)
            val upload = client.post("/api/uploads/v1/init") {
                header("X-Session-Token", token)
                setBody("{\"version\":1,\"filename\":\"new.txt\",\"targetPath\":\"\",\"totalSize\":0,\"totalChunks\":1,\"chunkSize\":1024,\"sha256\":\"${"a".repeat(64)}\",\"fingerprint\":\"${"b".repeat(64)}\"}")
            }
            assertEquals(HttpStatusCode.OK, upload.status, upload.bodyAsText())
            hold.countDown()
            assertEquals("DONE", waitForEnd(token, id)["state"].asString)
            assertFalse(File(drive, "Photos").exists())
            val item = client.get("/api/bin") { header("X-Session-Token", token) }.json()["items"].asJsonArray.single().asJsonObject
            assertEquals("Photos", item["originalPath"].asString)

            val holdAgain = java.util.concurrent.CountDownLatch(1); storage.slow = holdAgain
            val back = client.post("/api/bin/${item["id"].asString}/restore") { header("X-Session-Token", token) }
            assertEquals(HttpStatusCode.Accepted, back.status)
            holdAgain.countDown()
            assertEquals("Photos", waitForEnd(token, back.json()["working"].asString)["result"].asString)
            assertEquals("sun and sea", File(drive, "Photos/beach.txt").readText())
        } finally { hold.countDown(); storage.slow = null }
    }

    @Test fun aLongDeleteThatFailsSaysSoAndLeavesTheFolder() = computer { token ->
        val hold = java.util.concurrent.CountDownLatch(1); storage.slow = hold; storage.refuseMoves = true
        val answer = client.delete("/api/delete?path=Photos") { header("X-Session-Token", token) }
        hold.countDown()
        val job = waitForEnd(token, answer.json()["working"].asString)
        assertEquals("FAILED" to "BIN_UNAVAILABLE", job["state"].asString to job["error"].asString)
        assertTrue(File(drive, "Photos/beach.txt").exists())
        // A quick failure is still answered in the reply itself, and leaves nothing to follow.
        storage.slow = null
        assertEquals(HttpStatusCode.ServiceUnavailable, client.delete("/api/delete?path=Photos") { header("X-Session-Token", token) }.status)
        assertEquals(1, working(token).size)
    }

    /** Sent twice, a browser joins them ("11, 11") and refuses the file: previews on the phone's own page failed. */
    @Test fun filesAreSentWithOneTypeAndOneLength() = computer { token ->
        for (path in listOf("/api/file-content?path=Photos/beach.txt", "/api/download?path=Photos&file=beach.txt")) {
            val whole = client.get(path) { header("X-Session-Token", token) }
            assertEquals(listOf("11"), whole.headers.getAll(HttpHeaders.ContentLength), path)
            assertEquals(1, whole.headers.getAll(HttpHeaders.ContentType)?.size, path)
            assertEquals("sun and sea", whole.bodyAsText())
            val part = client.get(path) { header("X-Session-Token", token); header(HttpHeaders.Range, "bytes=4-6") }
            assertEquals(listOf("3"), part.headers.getAll(HttpHeaders.ContentLength), path)
            assertEquals(1, part.headers.getAll(HttpHeaders.ContentType)?.size, path)
            assertEquals("and", part.bodyAsText())
        }
    }

    /** A download that changes routes halfway joins two answers only if both name the same version of the file. */
    @Test fun aFileNamesItsVersionInWholeAndInPart() = computer { token ->
        val file = File(drive, "Photos/beach.txt")
        suspend fun version(range: String? = null) = client.get("/api/file-content?path=Photos/beach.txt") {
            header("X-Session-Token", token); range?.let { header(HttpHeaders.Range, it) }
        }.headers["X-File-Version"]
        file.setLastModified(1_700_000_000_000)
        val first = version()
        assertEquals("11-1700000000000", first); assertEquals(first, version("bytes=4-"))
        file.setLastModified(1_700_000_005_000)
        assertNotEquals(first, version("bytes=4-"))
    }

    /** The direct link breaks after four bytes and the relay sends the rest: one download, once in the history. */
    @Test fun aDownloadThatChangesItsRouteIsOneDownload() = computer { token ->
        TransferManager.clear(); AuditLogger.forget()
        try {
            val path = "/api/file-content?path=Photos/beach.txt"
            suspend fun rest(range: String) = client.get(path) { header("X-Session-Token", token); header(HttpHeaders.Range, range) }.bodyAsText()
            assertEquals("and sea", rest("bytes=4-")); assertEquals(0, TransferManager.snapshot.value.items.size, "a player's request is no download")
            client.get(path) { header("X-Session-Token", token); header(LocalForwardingPolicy.DIRECT_REQUEST, "direct-1") }.bodyAsText()
            AuditLogger.forget()
            TransferManager.startTransfer("direct-1", "beach.txt", 11, true, TransferSource.HOST_WEBRTC)
            TransferManager.updateProgress("direct-1", 5); TransferManager.finish("direct-1", TransferStatus.FAILED)
            assertEquals("and sea", rest("bytes=4-"))
            val item = TransferManager.snapshot.value.items.single()
            assertEquals(TransferStatus.COMPLETED, item.status); assertEquals(11L, item.bytesTransferred); assertEquals(11L, item.totalBytes)
            assertEquals(listOf(AuditAction.FILE_DOWNLOAD to "Photos/beach.txt"), AuditLogger.history.value.map { it.action to it.path })
        } finally { TransferManager.clear(); AuditLogger.forget() }
    }

    /** Over the relay a browser asks for a whole file with a plain request. Without an entry the computer fell asleep halfway and quit without a question. */
    @Test fun aFileSentOverTheRelayShowsInActivity() = computer { token ->
        TransferManager.clear(); AuditLogger.forget()
        try {
            File(drive, "empty.txt").writeText("")
            suspend fun get(path: String) = client.get("/api/file-content?path=$path") { header("X-Session-Token", token) }
            assertEquals("sun and sea", get("Photos/beach.txt").bodyAsText()); assertEquals("", get("empty.txt").bodyAsText())
            val item = TransferManager.snapshot.value.items.single()
            assertEquals("beach.txt", item.filename); assertEquals(TransferStatus.COMPLETED, item.status); assertTrue(item.isDownload)
            assertEquals(11L, item.bytesTransferred); assertEquals(11L, item.totalBytes)
            assertEquals(listOf("empty.txt", "Photos/beach.txt"), AuditLogger.history.value.map { it.path })
        } finally { TransferManager.clear(); AuditLogger.forget() }
    }

    @Test fun aStoppedDownloadGetsNoMoreOnEitherRoute() = computer { token ->
        TransferManager.clear()
        try {
            suspend fun ask(range: String?, direct: String?) = client.get("/api/file-content?path=Photos/beach.txt") {
                header("X-Session-Token", token); range?.let { header(HttpHeaders.Range, it) }; direct?.let { header(LocalForwardingPolicy.DIRECT_REQUEST, it) }
            }
            ask(null, "direct-1")
            TransferManager.startTransfer("direct-1", "beach.txt", 11, true, TransferSource.HOST_WEBRTC, cancel = { TransferManager.finish("direct-1", TransferStatus.CANCELLED) })
            TransferManager.requestCancellation("direct-1")
            for (direct in listOf(null, "direct-2")) ask("bytes=4-", direct).let {
                assertEquals(HttpStatusCode.Forbidden, it.status); assertTrue(TransferTracker.STOPPED in it.bodyAsText())
            }
            assertEquals(TransferStatus.CANCELLED, TransferManager.snapshot.value.items.single().status)
            assertEquals("sun and sea", ask(null, null).bodyAsText()); assertEquals("and sea", ask("bytes=4-", null).bodyAsText())
        } finally { TransferManager.clear() }
    }

    /** Phone test 2026-12-26: a download cancelled in the browser was "Interrupted. Send it again." */
    @Test fun aDownloadCancelledInTheBrowserIsStoppedForFilesAndFolders() = computer { token ->
        TransferManager.clear()
        try {
            File(drive, "Films").mkdirs()
            for (name in listOf("film.bin", "Films/film.bin")) File(drive, name).outputStream().use { out -> val part = kotlin.random.Random(7).nextBytes(1 shl 20); repeat(64) { out.write(part) } }
            suspend fun cancelled(path: String) = client.get("/api/file-content?path=$path&cancelled=true") { header("X-Session-Token", token); header(HttpHeaders.Range, "bytes=1-1") }
                .also { assertTrue(it.headers[HttpHeaders.ContentLength] != null, "without a length the direct link would list it as a download") }.bodyAsText().filterNot { it.isWhitespace() }
            // Over a real connection: the test's own client never hangs up.
            val server = nodeEngine("127.0.0.1", 0) { nodeServer(host) }.start()
            try {
                val port = server.resolvedConnectors().single().port
                for ((path, address) in listOf("film.bin" to "/api/file-content?path=film.bin", "Films" to "/api/download-folder?path=/Films")) for (wordFirst in listOf(true, false)) {
                    TransferManager.clear()
                    val asking = java.net.URL("http://127.0.0.1:$port$address").openConnection() as java.net.HttpURLConnection
                    asking.setRequestProperty("X-Session-Token", token)
                    withTimeout(10_000) { kotlinx.coroutines.withContext(Dispatchers.IO) { java.io.DataInputStream(asking.inputStream).readFully(ByteArray(1 shl 20)) } }
                    suspend fun ends(status: TransferStatus) = withTimeout(10_000) { TransferManager.snapshot.first { it.items.single().status == status } }
                    if (!wordFirst) { asking.disconnect(); ends(TransferStatus.WAITING) }
                    assertEquals("""{"cancelled":true}""", cancelled(path), "$path, word first: $wordFirst")
                    if (wordFirst) { ends(TransferStatus.ACTIVE); asking.disconnect() }
                    ends(TransferStatus.CANCELLED)
                    assertEquals("""{"cancelled":false}""", cancelled(path), "it is over")
                }
            } finally { server.stop(0, 0) }
            // One that is left alone finishes.
            TransferManager.clear()
            client.get("/api/download-folder?path=/Photos") { header("X-Session-Token", token) }.let { assertEquals(HttpStatusCode.OK, it.status) }
            withTimeout(10_000) { TransferManager.snapshot.first { now -> now.items.singleOrNull()?.status == TransferStatus.COMPLETED } }
            // Over the direct link, which lists it itself: once, and it can be told the same way.
            TransferManager.clear()
            client.get("/api/download-folder?path=/Photos") { header("X-Session-Token", token); header(LocalForwardingPolicy.DIRECT_REQUEST, "direct-1") }.let { assertEquals(HttpStatusCode.OK, it.status) }
            assertTrue(TransferManager.snapshot.value.items.isEmpty(), "not listed twice")
            TransferManager.startTransfer("direct-1", "Photos.zip", -1, true, TransferSource.HOST_WEBRTC, cancel = {})
            TransferManager.finish("direct-1", TransferStatus.INTERRUPTED)
            assertEquals("""{"cancelled":true}""", cancelled("Photos")); assertEquals(TransferStatus.CANCELLED, TransferManager.snapshot.value.items.single().status)
            client.get("/api/download-folder?path=/Photos") { header("X-Session-Token", token); header(LocalForwardingPolicy.DIRECT_REQUEST, "direct-2") }
            TransferManager.startTransfer("direct-2", "Photos.zip", -1, true, TransferSource.HOST_WEBRTC, cancel = {})
            TransferManager.completeTransferVerified("direct-2", 200, 500, "f".repeat(64))
            assertEquals(TransferStatus.COMPLETED, TransferManager.snapshot.value.items.single { it.id == "direct-2" }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/file-content?path=film.bin&cancelled=true").status)
        } finally { TransferManager.clear() }
    }

    /** The web page asks for the rest after every break, so the answer alone tells it whether the download was stopped here. */
    @Test fun aDownloadThatBeganOverTheRelayCanBeStoppedAndCanGoOn() = computer { token ->
        TransferManager.clear()
        try {
            val size = 64L shl 20
            java.io.RandomAccessFile(File(drive, "film.bin"), "rw").use { it.setLength(size) }
            suspend fun ask(range: String?) = client.get("/api/file-content?path=film.bin") { header("X-Session-Token", token); range?.let { header(HttpHeaders.Range, it) } }
            /** Asks for the whole file, and does [then] once some of it was sent. */
            suspend fun begin(then: (String) -> Unit): TransferItem = kotlinx.coroutines.coroutineScope {
                val before = TransferManager.snapshot.value.items.map { it.id }
                val asking = launch(Dispatchers.IO) { runCatching { ask(null) } }
                val item = withTimeout(10_000) { TransferManager.snapshot.first { now -> now.items.any { it.id !in before && it.bytesTransferred > 1 shl 20 } } }.items.first { it.id !in before }
                then(item.id)
                asking.cancel(); asking.join(); item
            }
            fun entry(id: String) = TransferManager.snapshot.value.items.single { it.id == id }

            val stopped = begin { TransferManager.requestCancellation(it) }
            ask("bytes=1048576-").let { assertEquals(HttpStatusCode.Forbidden, it.status); assertTrue(TransferTracker.STOPPED in it.bodyAsText()) }
            withTimeout(10_000) { TransferManager.snapshot.first { entry(stopped.id).status == TransferStatus.CANCELLED } }

            val broken = begin {} // Only the connection is lost.
            assertEquals(HttpStatusCode.PartialContent, ask("bytes=1048576-").status)
            assertEquals(TransferStatus.COMPLETED, entry(broken.id).status); assertEquals(size, entry(broken.id).bytesTransferred)
            assertEquals(2, TransferManager.snapshot.value.items.size, "the rest is no download of its own")
        } finally { TransferManager.clear() }
    }

    @Test fun nothingIsServedWithoutSigningInOrOutsideTheDrive() = computer { token ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/files").status)
        File(drive.parentFile, "outside.txt").writeText("not on the drive")
        for (path in listOf("../outside.txt", "Photos/../../outside.txt", ".trash")) {
            val response = client.get("/api/file-content?path=$path") { header("X-Session-Token", token) }
            assertTrue(response.status in setOf(HttpStatusCode.BadRequest, HttpStatusCode.Forbidden), "$path gave ${response.status}")
        }
    }

    @Test fun aPulledDriveSaysSoInsteadOfShowingAnEmptyCloud() = computer { token ->
        assertEquals(HttpStatusCode.OK, client.get("/api/status").status)
        storage.pluggedIn = false
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/status").status)
        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/files") { header("X-Session-Token", token) }.status)
    }

    @Test fun servesTheConsole() = computer { _ ->
        assertEquals("<html>console</html>", client.get("/some/page").bodyAsText())
    }
}
