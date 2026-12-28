package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.os.Process
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.pratham.cloudstorage.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A pen drive that is pulled out of the phone and plugged back in, with the permission for it kept all along, as Android does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PhoneDriveTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val pen: Uri = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "1A2B-3C4D:")
    private lateinit var drive: File
    private val volumes get() = shadowOf(context.getSystemService(StorageManager::class.java))

    @Before fun start() {
        drive = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.order = { it }
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = pen.authority; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        context.contentResolver.takePersistableUriPermission(pen, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        choose(pen); plugIn()
    }

    @After fun forget() {
        context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        PhoneDrive.look(context)
    }

    private fun choose(tree: Uri) {
        context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit().putString(MainActivity.PREF_SELECTED_URI, tree.toString()).commit()
        PhoneDrive.look(context)
    }
    private fun list(state: String) {
        volumes.resetStorageVolumeList()
        volumes.addStorageVolume(StorageVolumeBuilder("public:8,1", File("/storage/1A2B-3C4D"), "Pen drive", Process.myUserHandle(), state)
            .setFsUuid("1A2B-3C4D").setIsRemovable(true).build())
    }
    private fun plugIn() { FakeDriveProvider.root = drive; list(Environment.MEDIA_MOUNTED) }
    private fun pullOut() { FakeDriveProvider.root = File(drive.parentFile, "gone"); volumes.resetStorageVolumeList() }
    private fun here(): Boolean { PhoneDrive.look(context); return PhoneDrive.here(pen.toString()) }

    @Test fun onlyADriveThatIsKnownToBeAwayIsGone() {
        val storage = SafHostStorage(context, pen)
        assertTrue(here()); assertTrue(storage.available())
        pullOut()
        assertFalse(here()); assertFalse(storage.available()); assertTrue(PhoneDrive.isGone)
        assertEquals("DRIVE_UNPLUGGED", storage.unavailableCode)
        list(Environment.MEDIA_UNMOUNTED)
        assertFalse("listed, but not mounted", here())
        plugIn()
        assertTrue(here()); assertTrue(storage.available()); assertEquals("STORAGE_ROOT_CHANGED", storage.unavailableCode)
        volumes.resetStorageVolumeList()
        assertTrue("a phone that doesn't list the drive, while its files answer", here())
    }

    @Test fun builtInStorageAndOtherAppsAreNeverGoneAndAnotherChoiceStartsAnew() {
        pullOut(); assertFalse(here())
        for (tree in listOf(DocumentsContract.buildTreeDocumentUri(pen.authority, "primary:Backup"),
            DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "1A2B-3C4D:"))) {
            choose(tree)
            assertTrue("$tree", PhoneDrive.here(tree.toString())); assertFalse(PhoneDrive.isGone)
        }
    }

    @Test fun pullingItOutIsNoticedWithoutAnyoneAsking() {
        val scope = CoroutineScope(Dispatchers.IO)
        try {
            scope.launch { PhoneDrive.watch(context) }
            fun soon(gone: Boolean) {
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8) // Less than the wait between two looks.
                while (PhoneDrive.isGone != gone) {
                    assertTrue("not noticed", System.nanoTime() < until)
                    context.sendBroadcast(Intent(if (gone) Intent.ACTION_MEDIA_REMOVED else Intent.ACTION_MEDIA_MOUNTED, Uri.parse("file:///storage/1A2B-3C4D")))
                    shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50)
                }
            }
            Thread.sleep(300)
            pullOut(); soon(gone = true)
            plugIn(); soon(gone = false)
        } finally { scope.cancel() }
    }

    /** The cloud stays on, says why nothing works, and goes on by itself: the same link and sign-in work again. */
    @Test fun theRunningCloudSaysTheDriveIsUnpluggedAndGoesOnWhenItIsBack() {
        assumeTrue("Port $DEFAULT_PORT is in use on this machine", runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess)
        FakeAndroidKeyStore.install(); AuditLogger.forget()
        File(drive, "Photos").mkdirs(); File(drive, "Photos/beach.jpg").writeText("sun and sea")
        val auth = context.nodeAuthStore()
        NodeSecurity.establishLocalOwner(auth, "owner", "synthetic owner password")
        val token = NodeSecurity.login(auth, "owner", "synthetic owner password")!!
        val http = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
        fun ask(method: String, path: String, body: RequestBody? = null, signedIn: Boolean = true, hash: String? = null): Pair<Int, String> {
            val request = Request.Builder().url("http://127.0.0.1:$DEFAULT_PORT$path").method(method, body)
            if (signedIn) request.header("X-Session-Token", token)
            hash?.let { request.header("X-Chunk-Sha256", it) }
            return http.newCall(request.build()).execute().use { it.code to it.body!!.string() }
        }
        val service = Robolectric.buildService(ServerService::class.java).create()
        try {
            val started = CountDownLatch(1)
            ServerService::class.java.getDeclaredMethod("startKtorServer", Uri::class.java, String::class.java, kotlin.jvm.functions.Function0::class.java)
                .apply { isAccessible = true }.invoke(service.get(), pen, NodeSecurity.ownerGeneration(auth)!!, { started.countDown() })
            assertTrue("The node did not start", started.await(60, TimeUnit.SECONDS))
            ServerService::class.java.getDeclaredMethod("followDrive", Uri::class.java).apply { isAccessible = true }.invoke(service.get(), pen)
            Thread.sleep(300) // It listens from now on.
            fun uploadIs(status: TransferStatus) {
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                fun now() = TransferManager.snapshot.value.items.filter { it.id.startsWith("upload:") }.map { it.status }
                while (now() != listOf(status)) { assertTrue("${now()} instead of $status", System.nanoTime() < until); Thread.sleep(20) }
            }
            TransferManager.clear()
            val json = "application/json".toMediaType()
            val share = Regex("\"token\": \"([^\"]+)\"").find(ask("POST", "/api/shares", """{"path":"Photos"}""".toRequestBody(json)).second)!!.groupValues[1]
            val bytes = "abcdef".toByteArray()
            val begun = ask("POST", "/api/uploads/v1/init", """{"version":1,"filename":"new.txt","targetPath":"Photos","totalSize":6,"chunkSize":3,"totalChunks":2,"sha256":"${offlineHash(bytes)}","fingerprint":"${"1".repeat(64)}"}""".toRequestBody(json))
            val id = Regex("\"uploadId\": ?\"([0-9a-f]{64})\"").find(begun.second)?.groupValues?.get(1) ?: error("$begun")
            fun part(index: Int) = bytes.copyOfRange(index * 3, index * 3 + 3).let { ask("PUT", "/api/uploads/v1/$id/chunk?chunkIndex=$index", it.toRequestBody(), hash = offlineHash(it)) }
            assertEquals(200, part(0).first)
            assertEquals(200, ask("GET", "/api/share/$share/files", signedIn = false).first)

            pullOut(); PhoneDrive.look(context)
            uploadIs(TransferStatus.INTERRUPTED)
            for ((status, body) in listOf(ask("GET", "/api/files?path=Photos"), part(1), ask("POST", "/api/delete?path=Photos/beach.jpg", ByteArray(0).toRequestBody()))) {
                assertEquals(body, 503, status); assertTrue(body, body.contains("DRIVE_UNPLUGGED"))
            }
            ask("GET", "/api/share/$share/files", signedIn = false).let { (status, body) -> assertEquals(body, 503, status); assertTrue(body, body.contains("SHARE_STORAGE_UNAVAILABLE")) }
            assertTrue("nobody is signed out", ask("GET", "/api/auth/me").first.let { it == 200 || it == 503 })

            plugIn(); PhoneDrive.look(context)
            assertTrue(ask("GET", "/api/files?path=Photos").second.contains("beach.jpg"))
            ask("GET", "/api/share/$share/files", signedIn = false).let { (status, body) -> assertEquals(body, 200, status); assertTrue(body.contains("beach.jpg")) }
            assertEquals("the upload goes on where it was", 200, part(1).first)
            ask("POST", "/api/uploads/v1/$id/complete", ByteArray(0).toRequestBody()).let { (status, body) -> assertEquals(body, 200, status) }
            assertEquals("abcdef", File(drive, "Photos/new.txt").readText())
            uploadIs(TransferStatus.COMPLETED)
            pullOut(); PhoneDrive.look(context); Thread.sleep(200)
            plugIn(); PhoneDrive.look(context); Thread.sleep(200)
            assertEquals("again and again", 200, ask("GET", "/api/files?path=Photos").first)
        } finally {
            ServerService::class.java.getDeclaredMethod("stopServer").apply { isAccessible = true }.invoke(service.get())
            for (turn in 0 until 100) { if (runCatching { ServerSocket(DEFAULT_PORT, 1, InetAddress.getByName("127.0.0.1")).close() }.isSuccess) break; Thread.sleep(50) }
        }
    }
}
