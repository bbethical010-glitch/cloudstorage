package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.DEFAULT_PORT
import com.pratham.cloudstorage.NodeActivity
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ServerService
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.offlineHash
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Runs the phone's real service over a fake drive and compares every answer with
 * `host-routes-contract.txt`, recorded before the routes moved out of [ServerService] (DESKTOP_DT1_NODE_CORE.md).
 * To accept an intended change, delete the file, run the test, and review the new file in the diff.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HostRoutesContractTest {
    @get:Rule val temporary = TemporaryFolder()
    private val log = StringBuilder()
    private val http = OkHttpClient.Builder().followRedirects(false).readTimeout(30, TimeUnit.SECONDS).build()
    private lateinit var service: ServiceController<ServerService>
    private lateinit var drive: File
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:")
    private val tokens = linkedMapOf<String, String>()
    private val names = linkedMapOf<String, String>()

    @Before fun start() {
        assumeTrue("Port $DEFAULT_PORT is in use on this machine", runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess)
        FakeAndroidKeyStore.install()
        AuditLogger.forget()
        drive = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.root = drive
        FakeDriveProvider.order = ::stable
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = FakeDriveProvider.AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        ShadowStatFs.registerStats(Environment.getExternalStorageDirectory().absolutePath, 1_000_000, 400_000, 400_000)

        file("notes.txt", "hello notes"); file("Photos/beach.jpg", "sun and sea"); file("Photos/Summer 2024/ünïcode näme.txt", "unicode")
        file("Photos/Summer 2024/deep/one.txt", "1"); file("Docs/report.txt", "0123456789"); file("Docs/empty.txt", "")
        file("Public/hello.txt", "public hello"); file("Public/sub/inner.txt", "inner"); file(".Trashed-old.txt", "old"); file("no extension", "plain")
        file("move me.txt", "move"); file("a/same.txt", "a"); file("b/keep.txt", "b")

        val auth = context.nodeAuthStore()
        NodeSecurity.establishLocalOwner(auth, "owner", "synthetic owner password")
        val generation = NodeSecurity.ownerGeneration(auth)!!
        names[generation] = "<generation>"
        tokens["owner"] = NodeSecurity.login(auth, "owner", "synthetic owner password")!!
        for ((name, role) in listOf("mia" to "MANAGER", "ed" to "EDITOR", "vic" to "VIEWER")) {
            val profile = NodeSecurity.createProfile(auth, name, role, "synthetic $name password")
            names[profile.profileId] = "<$name>"
            tokens[name] = NodeSecurity.login(auth, name, "synthetic $name password")!!
            file("Private/${profile.profileId}/$name secret.txt", "only $name"); file("Workspace/${profile.profileId}/$name draft.txt", "draft $name")
        }
        tokens.forEach { (name, token) -> names[token] = "<token $name>" }

        context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putString("selected_uri", tree.toString()).commit()
        service = Robolectric.buildService(ServerService::class.java).create()
        val started = java.util.concurrent.CountDownLatch(1)
        ServerService::class.java.getDeclaredMethod("startKtorServer", Uri::class.java, String::class.java, kotlin.jvm.functions.Function0::class.java)
            .apply { isAccessible = true }.invoke(service.get(), tree, generation, { started.countDown() })
        assertTrue("The node did not start", started.await(60, TimeUnit.SECONDS))
    }

    @After fun stop() {
        if (::service.isInitialized) {
            ServerService::class.java.getDeclaredMethod("stopServer").apply { isAccessible = true }.invoke(service.get())
            // The engine stops on its own thread; the next test needs the port.
            repeat(100) { if (runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess) return; Thread.sleep(50) }
        }
    }

    private fun file(path: String, text: String) = File(drive, path).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun stable(text: String): String {
        var out = text.replace("\\u003d", "=").replace("\\u0026", "&")
        names.forEach { (value, label) -> out = out.replace(value, label) }
        return out.replace(Regex("\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b"), "<uuid>")
            .replace(Regex("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])"), "<bin id>")
            .replace(Regex("\"(timestamp|connectedAt|deletedAt|expiresAt|createdAt|updatedAt|addedAt)\": \\d{13}"), "\"$1\": <time>")
            .replace(Regex("(?<![0-9a-fA-F])[0-9a-fA-F]{64}(?![0-9a-fA-F])"), "<hash>")
            .replace(Regex("\"(token|accessToken|sessionToken|sessionHash|id|code)\": \"[A-Za-z0-9+/_=\\\\-]{32,}\""), "\"$1\": \"<secret>\"")
            .replace(Regex("/share/[A-Za-z0-9_-]{43}"), "/share/<share>").replace(Regex("/shares/[A-Za-z0-9_-]{43}"), "/shares/<share>")
            .replace(Regex("audit-log-\\d{4}-\\d\\d-\\d\\d"), "audit-log-<date>")
            .replace(Regex("(?m)^([^,\\n]*,)?\\d{13},"), "$1<time>,")
    }

    private val shownHeaders = listOf("Content-Type", "Content-Length", "Content-Disposition", "Content-Range", "Accept-Ranges", "Location",
        "Cache-Control", "X-Vault-Role", "Access-Control-Allow-Origin", "Access-Control-Allow-Headers", "Access-Control-Allow-Methods")

    private fun call(who: String?, method: String, path: String, body: RequestBody? = null, headers: Map<String, String> = emptyMap()): String {
        val needsBody = method in setOf("POST", "PUT", "PATCH")
        val request = Request.Builder().url("http://127.0.0.1:$DEFAULT_PORT$path").method(method, body ?: if (needsBody) ByteArray(0).toRequestBody() else null)
        who?.let { request.header("X-Session-Token", tokens.getValue(it)) }
        headers.forEach { (key, value) -> request.header(key, value) }
        log.append("### ${who ?: "signed out"}: $method ${stable(path)}${headers.entries.joinToString("") { " [${it.key}: ${stable(it.value)}]" }}\n")
        val buffer = okio.Buffer().also { body?.writeTo(it) }
        if (body != null) log.append("> ${stable(buffer.readUtf8().take(400))}\n")
        val text = try {
            http.newCall(request.build()).execute().use { response ->
                log.append(response.code).append('\n')
                shownHeaders.forEach { name -> response.headers(name).takeIf { it.isNotEmpty() }?.let { log.append("$name: ${stable(it.joinToString(" | "))}\n") } }
                val bytes = response.body!!.bytes()
                if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) zip(bytes) else bytes.toString(Charsets.UTF_8)
            }
        } catch (failure: java.io.IOException) { "<connection ended: ${failure.javaClass.simpleName}>" }
        finished("$method ${stable(path)}")
        val answer = stable(text).trimEnd()
        log.append(if (path == "/api/files?path=Private") inLabelOrder(answer) else answer).append("\n\n")
        return text
    }

    /** A download is written into the history after its last byte has gone out. Asking for the next thing before that can swap the two entries. */
    private fun finished(what: String) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (NodeActivity.tracker.activeCount() > 0) { assertTrue("The node is still busy with $what", System.nanoTime() < until); Thread.sleep(1) }
    }

    /** Private holds one folder per person, named by a random ID, so its name order differs every run: list it by label. */
    private fun inLabelOrder(answer: String): String {
        val item = Regex("(?s)(?<=\n)    \\{\n.*?\n    \\}")
        val sorted = item.findAll(answer).map { it.value }.sorted().iterator()
        return item.replace(answer) { sorted.next() }
    }

    private fun zip(bytes: ByteArray) = ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
        generateSequence { input.nextEntry }.map { entry -> "zip ${entry.name} = ${if (entry.isDirectory) "" else input.readBytes().toString(Charsets.UTF_8)}" }.toList()
    }.joinToString("\n")

    private fun form(vararg pairs: Pair<String, String>) = okhttp3.FormBody.Builder().apply { pairs.forEach { add(it.first, it.second) } }.build()
    private fun json(text: String) = text.toRequestBody("application/json".toMediaType())
    private fun q(value: String) = java.net.URLEncoder.encode(value, "UTF-8")
    private fun section(title: String) { log.append("==================== $title\n\n") }
    private fun disk(title: String) {
        section("On the drive: $title")
        drive.walkTopDown().filter { it != drive }.sortedBy { stable(it.path) }.forEach { f ->
            log.append(stable(f.relativeTo(drive).invariantSeparatorsPath)).append(if (f.isDirectory) "/" else " = ${f.readText()}").append('\n')
        }
        log.append('\n')
    }

    /** Every folder lists as empty while the files are all there (vivo V2238, 2026-12-22): said as such, and nothing changes. */
    @Test fun aDriveThatDoesNotAnswerIsNeverShownAsEmpty() {
        fun code(who: String?, method: String, path: String, body: RequestBody? = null): Pair<Int, String> {
            val request = Request.Builder().url("http://127.0.0.1:$DEFAULT_PORT$path").method(method, body)
            who?.let { request.header("X-Session-Token", tokens.getValue(it)) }
            return http.newCall(request.build()).execute().use { it.code to it.body!!.string() }
        }
        context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean("guest_access_enabled", true).commit()
        val share = Regex("\"token\": \"([^\"]+)\"").find(code("owner", "POST", "/api/shares", json("""{"path":"Photos"}""")).second)!!.groupValues[1]
        assertEquals(200, code("owner", "GET", "/api/files").first)
        assertEquals(200, code("owner", "POST", "/api/delete?path=a", ByteArray(0).toRequestBody()).first)
        val binned = Regex("\"id\": \"([0-9a-f]{32})\"").find(code("owner", "GET", "/api/bin").second)!!.groupValues[1]
        val before = drive.walkTopDown().map { it.path }.toSet()
        FakeDriveProvider.silent = true
        try {
            Thread.sleep(8_500) // Longer than a folder listing is kept.
            val asked = listOf(
                code("owner", "GET", "/api/files"), code("owner", "GET", "/api/files?path=Photos"), code("ed", "GET", "/api/files"), code(null, "GET", "/api/guest/files"),
                code("owner", "GET", "/api/download-folder?path=Photos"), code("owner", "GET", "/api/download_folder?folder=Photos"),
                code("owner", "POST", "/api/delete", form("path" to "", "name" to "Photos")), code("owner", "POST", "/api/folder_delete", form("path" to "", "name" to "Photos")),
                code("owner", "POST", "/api/rename", form("path" to "", "oldName" to "Photos", "newName" to "Pictures")), code("owner", "POST", "/api/bin/$binned/restore", ByteArray(0).toRequestBody()),
                code("owner", "POST", "/api/bulk_action", json("""{"action":"delete","items":[{"path":"","name":"Photos"}]}""")))
            asked.forEachIndexed { index, (status, body) -> assertEquals("answer $index: $body", 503, status); assertTrue("answer $index: $body", body.contains("STORAGE_NOT_ANSWERING")) }
            for (path in listOf("files", "download-archive")) code(null, "GET", "/api/share/$share/$path").let { (status, body) ->
                assertEquals("$path: $body", 503, status); assertTrue(body, body.contains("SHARE_STORAGE_UNAVAILABLE")) }
        } finally { FakeDriveProvider.silent = false }
        assertEquals(before, drive.walkTopDown().map { it.path }.toSet())
        assertEquals(200, code("owner", "GET", "/api/files?path=Photos").first)
        assertTrue("still in the Bin", code("owner", "GET", "/api/bin").second.contains(binned))
    }

    /** Both have no path of their own, and the owner must be able to tell them apart in the history. */
    @Test fun aLinkToTheWholeDriveIsNotAnInvitation() {
        assertTrue(call("owner", "POST", "/api/shares", json("""{"path":""}""")).contains("\"token\""))
        assertEquals("/", AuditLogger.history.value.first { it.action == AuditAction.SHARE_CREATED }.path)
    }

    /** One folder deep inside cannot be read: the browser must never get a whole-looking zip with its files missing. */
    @Test fun aZipThatFailsPartWayIsNeverAWholeZip() {
        val share = Regex("\"token\": \"([^\"]+)\"").find(call("owner", "POST", "/api/shares", json("""{"path":"Photos"}""")))!!.groupValues[1]
        val zips = listOf("owner" to "/api/download-folder?path=Photos", "owner" to "/api/download_folder?folder=Photos",
            "owner" to "/api/download_bulk?items=" + q("""[{"path":"","name":"notes.txt"},{"path":"","name":"Photos"}]"""), null to "/api/share/$share/download-archive")
        /** True when a whole zip arrives, with its end record; its entry names are then all there is to go by. */
        fun whole(who: String?, path: String): Boolean = try {
            val request = Request.Builder().url("http://127.0.0.1:$DEFAULT_PORT$path").apply { who?.let { header("X-Session-Token", tokens.getValue(it)) } }.build()
            http.newCall(request).execute().use { response ->
                val bytes = response.body!!.bytes()
                response.code == 200 && bytes.size >= 22 && String(bytes, bytes.size - 22, 4, Charsets.ISO_8859_1) == "PK\u0005\u0006"
            }
        } catch (_: java.io.IOException) { false }
        zips.forEach { (who, path) -> assertTrue("works when all can be read: $path", whole(who, path)) }
        FakeDriveProvider.failing = "primary:Photos/Summer 2024/deep"
        try { zips.forEach { (who, path) -> assertTrue("not whole: $path", !whole(who, path)) } } finally { FakeDriveProvider.failing = null }
    }

    @Test fun everyAnswerMatchesTheRecording() {
        val everyone = listOf("owner", "mia", "ed", "vic", null)
        section("Status and set-up")
        call(null, "GET", "/health"); call(null, "GET", "/api/health"); call(null, "GET", "/api/status"); call(null, "GET", "/api/nothing-here"); call(null, "OPTIONS", "/api/files")
        call("owner", "GET", "/api/status", headers = mapOf("Origin" to "https://easy-storage-relay.onrender.com"))
        call("owner", "GET", "/api/status", headers = mapOf("Origin" to "https://elsewhere.example"))
        call(null, "OPTIONS", "/api/files", headers = mapOf("Origin" to "https://easy-storage-relay.onrender.com", "Access-Control-Request-Method" to "PUT", "Access-Control-Request-Headers" to "x-session-token,x-chunk-sha256"))
        call(null, "GET", "/node/ABC123"); call("owner", "GET", "/api/storage")

        section("Browsing")
        for (who in everyone) { call(who, "GET", "/api/files"); call(who, "GET", "/api/files?path=Photos") }
        call("owner", "GET", "/api/files?path=Photos&limit=1"); call("owner", "GET", "/api/files?path=/&offset=2&limit=2"); call("owner", "GET", "/api/files?q=NOTES")
        call("owner", "GET", "/api/files?path=Missing"); call("owner", "GET", "/api/files?path=../etc"); call("owner", "GET", "/api/files?path=notes.txt"); call("owner", "GET", "/api/files?path=.trash")
        val mia = names.entries.first { it.value == "<mia>" }.key; val ed = names.entries.first { it.value == "<ed>" }.key
        for (who in everyone) { call(who, "GET", "/api/files?path=Private/$ed"); call(who, "GET", "/api/files?path=Private") }
        call("owner", "GET", "/api/trash"); call("mia", "GET", "/api/trash")

        section("Guests")
        call(null, "GET", "/api/guest/files")
        context.getSharedPreferences(NodeSecurity.PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean("guest_access_enabled", true).commit()
        call(null, "GET", "/api/guest/files"); call(null, "GET", "/api/guest/files?path=sub"); call(null, "GET", "/api/guest/files?path=../Docs")
        call(null, "GET", "/api/guest/files?path=missing"); call(null, "GET", "/api/guest/files?path=a&path=b")

        section("Opening files")
        for (who in everyone) call(who, "GET", "/api/file-content?path=Docs/report.txt")
        call("vic", "GET", "/api/file-content?path=Docs/report.txt&download=true"); call("vic", "GET", "/api/file-content?relativePath=Photos/Summer%202024/${q("ünïcode näme.txt").replace("+", "%20")}")
        call("vic", "GET", "/api/file-content?path=no%20extension"); call("vic", "GET", "/api/file-content?path=Docs/empty.txt"); call("vic", "GET", "/api/file-content?path=Docs"); call("vic", "GET", "/api/file-content?path=Docs/none.txt"); call("vic", "GET", "/api/file-content")
        for (range in listOf("bytes=2-5", "bytes=7-", "bytes=0-999", "bytes=20-30", "items=1-2", "bytes=-3")) call("vic", "GET", "/api/file-content?path=Docs/report.txt", headers = mapOf("Range" to range))
        call("vic", "GET", "/api/file-content?path=Private/$ed/${q("ed secret.txt").replace("+", "%20")}")
        call("vic", "GET", "/api/media/token"); call("vic", "GET", "/api/media/token?path=Private/$ed"); call(null, "GET", "/api/media/token?path=Docs/report.txt")
        val media = Regex("\"token\": \"([^\"]+)\"").find(call("vic", "GET", "/api/media/token?path=Docs/report.txt"))!!.groupValues[1]
        call(null, "GET", "/api/file-content?path=Docs/report.txt&token=$media"); call(null, "GET", "/api/file-content?path=notes.txt&token=$media"); call(null, "GET", "/api/files?path=Docs&token=$media")

        section("Downloads")
        for (who in everyone) call(who, "GET", "/api/download?path=Docs&file=report.txt")
        call("vic", "GET", "/api/download?file=notes.txt", headers = mapOf("Range" to "bytes=3-6")); call("vic", "GET", "/api/download?file=notes.txt", headers = mapOf("Range" to "bytes=6-"))
        call("vic", "GET", "/api/download?path=Docs"); call("vic", "GET", "/api/download?path=Docs&file=none.txt"); call("vic", "GET", "/api/download?file=Docs"); call("vic", "GET", "/api/download?file=..")
        call("vic", "GET", "/api/download-folder?path=Photos"); call("owner", "GET", "/api/download-folder"); call("vic", "GET", "/api/download-folder?path=notes.txt"); call("vic", "GET", "/api/download-folder?path=Missing"); call("vic", "GET", "/api/download-folder?path=a/../b")
        call("ed", "GET", "/api/download-folder?path=Private/$ed"); call("vic", "GET", "/api/download-folder?path=Private/$ed")
        call("vic", "GET", "/api/download_folder?path=Photos&folder=${q("Summer 2024").replace("+", "%20")}"); call("vic", "GET", "/api/download_folder?folder=nope"); call("vic", "GET", "/api/download_folder?folder=..%2FDocs"); call("vic", "GET", "/api/download_folder")
        call("vic", "GET", "/api/download_bulk?items=" + q("""[{"path":"","name":"notes.txt"},{"path":"","name":"Photos"},{"path":"","name":"gone.txt"}]""")); call("vic", "GET", "/api/download_bulk"); call("vic", "GET", "/api/download_bulk?items=" + q("""[{"path":"Private","name":"$ed"}]"""))

        section("Search")
        var waited = 0
        while (waited++ < 100) { val r = http.newCall(Request.Builder().url("http://127.0.0.1:$DEFAULT_PORT/api/search?q=notes").header("X-Session-Token", tokens.getValue("owner")).build()).execute().use { it.code }; if (r == 200) break; Thread.sleep(100) }
        for (who in everyone) call(who, "GET", "/api/search?q=secret")
        call("owner", "GET", "/api/search?ext=jpg,txt&minSize=5&limit=3"); call("owner", "GET", "/api/search?q=txt&offset=2&limit=2"); call("vic", "GET", "/api/recent")

        section("Folders and renames")
        for (who in everyone) { call(who, "POST", "/api/folder", form("path" to "", "name" to "New by ${who ?: "nobody"}")); call(who, "POST", "/api/mkdir", form("path" to "Docs", "name" to "Made by ${who ?: "nobody"}")) }
        call("owner", "POST", "/api/folder", form("path" to "Missing", "name" to "x")); call("owner", "POST", "/api/folder", form("path" to "")); call("owner", "POST", "/api/mkdir", form("path" to "", "name" to "a/b")); call("owner", "POST", "/api/mkdir", form("path" to "", "name" to ".trash"))
        call("vic", "POST", "/api/rename", form("path" to "Docs", "oldName" to "report.txt", "newName" to "vic.txt")); call("ed", "POST", "/api/rename", form("path" to "Docs", "oldName" to "report.txt", "newName" to "ed.txt"))
        call("mia", "POST", "/api/rename", form("path" to "Docs", "oldName" to "report.txt", "newName" to "renamed.txt")); call("mia", "POST", "/api/rename", form("path" to "Docs", "id" to "renamed.txt", "newName" to "empty.txt"))
        call("mia", "POST", "/api/rename", form("path" to "Docs", "oldName" to "none.txt", "newName" to "x.txt")); call("mia", "POST", "/api/rename", form("path" to "Docs", "oldName" to "renamed.txt")); call("mia", "POST", "/api/rename", form("path" to "", "oldName" to "Photos", "newName" to "Private")); call("mia", "POST", "/api/rename", form("path" to "", "oldName" to "a", "newName" to "a renamed"))
        disk("after folders and renames")

        section("Deleting")
        for (who in everyone) call(who, "POST", "/api/delete?path=notes.txt")
        call("owner", "POST", "/api/delete", form("path" to "Docs", "name" to "renamed.txt")); call("owner", "POST", "/api/delete?path=Docs&name=empty.txt"); call("owner", "POST", "/api/delete?path=gone.txt"); call("owner", "POST", "/api/delete", form("path" to ""))
        call("ed", "POST", "/api/delete?path=/Workspace/$ed/${q("ed draft.txt").replace("+", "%20")}"); call("ed", "POST", "/api/delete?path=/Workspace/$mia")
        for (who in listOf("vic", "mia", null)) call(who, "DELETE", "/api/delete?path=no%20extension"); call("owner", "DELETE", "/api/delete"); call("owner", "DELETE", "/api/delete?path=a/../b")
        call("mia", "POST", "/api/folder_delete", form("path" to "Photos", "name" to "Summer 2024")); call("mia", "POST", "/api/folder_delete", form("path" to "", "name" to "move me.txt")); call("mia", "POST", "/api/folder_delete", form("path" to "", "name" to "nope")); call("mia", "POST", "/api/folder_delete", form("path" to "")); call("mia", "POST", "/api/folder_delete", form("path" to "none", "name" to "x")); call("vic", "POST", "/api/folder_delete", form("path" to "", "name" to "b"))
        call("owner", "GET", "/api/trash")

        section("Several items at once")
        call("mia", "POST", "/api/bulk_action", json("""{"action":"move","items":[{"path":"","name":"move me.txt"}],"destinationPath":"b"}""")); call("mia", "POST", "/api/bulk_action", json("""{"action":"move","items":[{"path":"","name":"gone"}],"destinationPath":"b"}""")); call("mia", "POST", "/api/bulk_action", json("""{"action":"move","items":[{"path":"","name":"b"}],"destinationPath":"nowhere"}"""))
        call("mia", "POST", "/api/bulk_action", json("""{"action":"delete","items":[{"path":"b","name":"move me.txt"},{"path":"Photos","name":"beach.jpg"}]}""")); call("ed", "POST", "/api/bulk_action", json("""{"action":"delete","items":[{"path":"b","name":"keep.txt"}]}""")); call("mia", "POST", "/api/bulk_action", json("""{"action":"burn","items":[]}""")); call("mia", "POST", "/api/bulk_action", json("not json")); call("mia", "POST", "/api/bulk_action", json("""{"action":"move","items":[{"path":"Private","name":"$ed"}],"destinationPath":"b"}"""))
        file("a/two.txt", "2"); file("b/two.txt", "already here"); file("a/three.txt", "3")
        call("mia", "POST", "/api/bulk_action", json("""{"action":"move","items":[{"path":"a","name":"two.txt"},{"path":"a","name":"three.txt"},{"path":"","name":"b"}],"destinationPath":"b"}"""))
        call("vic", "GET", "/api/file-content?path=b/two.txt&thumb=320"); call("vic", "GET", "/api/file-content?path=b/two.txt&thumb=9"); call("vic", "GET", "/api/file-content?path=Private/$ed&thumb=320")
        disk("after deleting and moving")

        section("Older upload routes are closed")
        for (path in listOf("/api/upload_chunk?filename=x.txt", "/api/folder_manifest", "/api/folder_complete", "/api/upload/archive", "/api/upload/archive/chunk?batchId=b1", "/api/upload_complete", "/api/uploads/init", "/api/uploads/abc/status"))
            for (who in listOf("owner", "vic", null)) call(who, if (path.endsWith("status")) "GET" else "POST", path, if (path == "/api/folder_manifest") json("[]") else if (path.endsWith("init")) json("""{"targetPath":"","filename":"x"}""") else null)

        section("Sync, peers, settings")
        for (who in everyone) { call(who, "GET", "/api/sync/folders"); call(who, "GET", "/api/sync/status"); call(who, "GET", "/api/peers"); call(who, "GET", "/api/activity") }
        call("owner", "POST", "/api/sync/folders", json("""{"path":""}""")); call("owner", "POST", "/api/sync/folders", json("""{"path":"a","destinationPath":"b","rootUri":"content://other"}""")); call("owner", "POST", "/api/sync/trigger", json("{}")); call("owner", "POST", "/api/sync/trigger", json("""{"path":"a"}""")); call("owner", "DELETE", "/api/sync/folders"); call("owner", "DELETE", "/api/sync/folders?path=a")
        call("owner", "POST", "/api/peers/role", json("""{"browserId":"b1","role":"EDITOR"}""")); call("owner", "POST", "/api/peers/role", json("""{"browserId":""}""")); call("owner", "POST", "/api/peers/role", json("")); call("owner", "POST", "/api/peers/role", json("nope")); call("mia", "POST", "/api/peers/role", json("{}"))
        ServerService.connectedPeersFlow.value = listOf(com.pratham.cloudstorage.PeerInfo("b1", 1, "User 1"))
        call("owner", "POST", "/api/peers/role", json("""{"browserId":"b1","role":"contributor"}""")); call("owner", "GET", "/api/peers")
        call("owner", "POST", "/api/node/public", json("""{"isPublic":false}""")); log.append("node_is_public = ${context.nodeAuthStore().getBoolean("node_is_public", true)}\n\n"); call("owner", "POST", "/api/node/public", json("""{"isPublic":"true"}""")); call("owner", "POST", "/api/node/public"); call("owner", "POST", "/api/node/public", json("[1]")); call("mia", "POST", "/api/node/public", json("""{"isPublic":false}"""))

        section("Vault")
        call(null, "GET", "/api/vault/metadata"); call("vic", "GET", "/api/vault/metadata"); call("mia", "PUT", "/api/vault/metadata", json("{}")); call("owner", "PUT", "/api/vault/metadata", json("{}")); file("SecureVault/old.bin", "x"); call("owner", "GET", "/api/vault/metadata"); call("owner", "PUT", "/api/vault/metadata", json("{}")); File(drive, "SecureVault").deleteRecursively()
        file(".VaultCryptoSettings", "damaged"); call("owner", "GET", "/api/vault/metadata"); call("owner", "PUT", "/api/vault/metadata", json("{}"))

        File(drive, ".VaultCryptoSettings").delete()
        val vault = """{"format":"easy-storage-vault","version":1,"kdf":{"version":1,"algorithm":"PBKDF2-HMAC-SHA-256","iterations":600000,"salt":"AAECAwQFBgcICQoLDA0ODw"},"verifier":"RVNDVgEDEBESExQVFhcYGRobaXMOvD2M3Bi52_6t4YUVj31Mt5LjFb_NqlVpx76IlD75ANzoXiNqPRJBxui3vg"}"""
        call("owner", "PUT", "/api/vault/metadata", json(vault)); call("vic", "GET", "/api/vault/metadata"); call("owner", "PUT", "/api/vault/metadata", json(vault))

        section("Uploads")
        for (who in everyone) call(who, "GET", "/api/uploads/v1/context")
        val bytes = "abcdef".toByteArray()
        fun upload(name: String, target: String) = json("""{"version":1,"filename":"$name","targetPath":"$target","totalSize":6,"chunkSize":3,"totalChunks":2,"sha256":"${offlineHash(bytes)}","fingerprint":"${"1".repeat(64)}"}""")
        fun found(text: String, key: String) = Regex("\"$key\": \"([^\"]+)\"").find(text)!!.groupValues[1]
        val id = found(call("ed", "POST", "/api/uploads/v1/init", upload("sent ü.txt", "Docs")), "uploadId")
        for (index in 0..1) bytes.copyOfRange(index * 3, index * 3 + 3).let { part -> call("ed", "PUT", "/api/uploads/v1/$id/chunk?chunkIndex=$index", part.toRequestBody(), mapOf("X-Chunk-Sha256" to offlineHash(part))) }
        call("ed", "GET", "/api/uploads/v1/$id/status"); call("ed", "POST", "/api/uploads/v1/$id/complete"); call("vic", "POST", "/api/uploads/v1/init", upload("x.txt", "Docs")); call("ed", "POST", "/api/uploads/v1/init", upload("x.txt", "Private/$mia"))
        val cancelled = found(call("owner", "POST", "/api/uploads/v1/init", upload("never.txt", "Docs")), "uploadId"); call("owner", "DELETE", "/api/uploads/v1/$cancelled")

        section("Share links")
        val link = found(call("owner", "POST", "/api/shares", json("""{"path":"Docs","passwordProtected":true,"password":"synthetic share password"}""")), "token")
        call("ed", "POST", "/api/shares", json("""{"path":"Docs"}""")); call("owner", "GET", "/api/shares"); call(null, "GET", "/api/share/$link/files"); call(null, "POST", "/api/share/$link/unlock", json("""{"password":"wrong one"}"""))
        val grant = found(call(null, "POST", "/api/share/$link/unlock", json("""{"password":"synthetic share password"}""")), "accessToken")
        names[grant] = "<grant>"
        call(null, "GET", "/api/share/$link/files", headers = mapOf("X-Share-Access" to grant)); call(null, "GET", "/api/share/$link/download?path=${q("Docs/sent ü.txt").replace("+", "%20")}", headers = mapOf("X-Share-Access" to grant)); call(null, "GET", "/api/share/$link/download-archive?path=Docs", headers = mapOf("X-Share-Access" to grant)); call("owner", "DELETE", "/api/shares/$link"); call(null, "GET", "/api/share/$link/files")

        section("Bin, favorites and offline changes")
        for (who in everyone) call(who, "GET", "/api/bin")
        val binned = Regex("\"id\": \"([0-9a-f]{32})\"").find(call("owner", "GET", "/api/bin"))!!.groupValues[1]
        call("owner", "POST", "/api/bin/$binned/restore"); call("owner", "POST", "/api/bin/$binned/restore"); call("owner", "POST", "/api/bin/empty"); call("owner", "GET", "/api/bin")
        call("vic", "POST", "/api/favorites?path=Docs"); call("vic", "GET", "/api/favorites"); call("vic", "DELETE", "/api/favorites?path=Docs"); call("vic", "GET", "/api/offline/context"); call("vic", "GET", "/api/offline/inspect?path=Docs")

        section("Signing in")
        call(null, "GET", "/api/auth/status"); call("ed", "GET", "/api/auth/me"); call(null, "POST", "/api/auth/login", json("""{"username":"mia","password":"synthetic mia password"}""")); call(null, "GET", "/api/auth/me"); call("owner", "GET", "/api/profiles"); call("vic", "GET", "/api/profiles")
        repeat(10) { call(null, "POST", "/api/auth/login", json("""{"username":"owner","password":"wrong"}""")) }
        disk("at the end")

        section("Records")
        for (path in listOf("/audit", "/api/audit", "/api/audit/export", "/api/analytics/summary")) for (who in listOf("owner", "mia", null)) call(who, "GET", path)
        call("owner", "GET", "/api/audit?limit=2&action=FILE_DELETE")

        section("When access to the drive is gone")
        context.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putString("selected_uri", "content://another").commit()
        call(null, "GET", "/api/status"); call("owner", "GET", "/api/files"); call("owner", "GET", "/api/storage"); call(null, "GET", "/api/guest/files")

        val actual = log.toString()
        val recording = File("src/test/resources/host-routes-contract.txt")
        if (!recording.exists()) { recording.parentFile.mkdirs(); recording.writeText(actual); return }
        File("build/host-routes-actual.txt").writeText(actual)
        val expected = recording.readText().split("\n### "); val got = actual.split("\n### ")
        expected.zip(got).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> assertEquals("First answer that changed (all of them: app/build/host-routes-actual.txt)", a, b) }
        assertEquals(expected.size, got.size)
    }
}
