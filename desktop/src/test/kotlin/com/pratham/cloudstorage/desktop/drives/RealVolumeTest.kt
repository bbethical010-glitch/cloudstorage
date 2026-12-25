package com.pratham.cloudstorage.desktop.drives

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeActivityLog
import com.pratham.cloudstorage.NodeHost
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.SignInLimiter
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.nodeServer
import com.pratham.cloudstorage.offlineHash
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The whole node on a real volume that is torn out while a file is being written, and comes back in another place: a
 * small disk image on a Mac, a virtual disk on Windows (CI only: it needs administrator rights, ENABLIT_VHD_TEST=1).
 */
class RealVolumeTest {
    @get:Rule val temporary = TemporaryFolder()
    @get:Rule val limit: Timeout = Timeout.seconds(150)

    private interface Volume {
        val lister: DriveLister
        /** Plugs it in; the second place is another path or letter. */
        fun plugIn(second: Boolean): File
        fun pull()
        fun close()
    }

    private fun run(vararg command: String) = SystemCommand.run(60, *command).also { check(it.exit == 0) { "${command.toList()}: ${it.errors}${String(it.out)}" } }

    private inner class MacImage(fileSystem: String, size: String) : Volume {
        private val image = File(temporary.root, "pen.dmg")
        private val places = listOf(temporary.newFolder("place 1"), temporary.newFolder("place 2")).map { it.canonicalFile }
        private var at: File? = null
        init { run("hdiutil", "create", "-quiet", "-size", size, "-fs", fileSystem, "-volname", "PEN", image.path) }
        // Images are left out of the real list on purpose, so this one says it is a USB stick.
        override val lister = object : DriveLister {
            override fun look() = MacDrives.look(places.filter { it == at }, MacDrives::askDiskutil) { info, mount -> MacDrives.fromDiskutil(info + ("BusProtocol" to "USB"), mount) }
            override fun fingerprint() = "$at"
        }
        override fun plugIn(second: Boolean): File {
            val place = places[if (second) 1 else 0]
            run("hdiutil", "attach", "-quiet", "-nobrowse", "-mountpoint", place.path, image.path); at = place
            return place
        }
        override fun pull() {
            // Even with "force", a busy Mac now and then refuses at first.
            for (n in 1..4) if (SystemCommand.run(60, "hdiutil", "detach", "-quiet", "-force", at!!.path).exit == 0) { at = null; return } else Thread.sleep(1_000)
            run("hdiutil", "detach", "-force", at!!.path); at = null
        }
        override fun close() { if (at != null) pull() }
    }

    private inner class WindowsDisk(private val fileSystem: String) : Volume {
        // The long path: under a short one (RUNNER~1) diskpart says an attached disk is "already detached".
        private val disk = File(temporary.root.canonicalFile, "pen.vhdx")
        private var formatted = false
        private fun diskpart(vararg lines: String) {
            val script = File(temporary.root, "diskpart.txt").apply { writeText((listOf("select vdisk file=\"${disk.path}\"") + lines).joinToString("\r\n")) }
            if (!disk.exists()) script.writeText((listOf("create vdisk file=\"${disk.path}\" maximum=128 type=expandable", "attach vdisk") + lines.drop(1)).joinToString("\r\n"))
            run("diskpart", "/s", script.path)
        }
        override val lister = object : DriveLister {
            override fun look() = WindowsDrives.look().let { all -> all.copy(drives = all.drives.map { if (it.mountPoint.first() in "RS") it.copy(external = true) else it }) }
            override fun fingerprint() = WindowsDrives.fingerprint()
        }
        override fun plugIn(second: Boolean): File {
            val letter = if (second) "S" else "R"
            if (!formatted) diskpart("attach vdisk", "create partition primary", "format fs=$fileSystem label=PEN quick", "assign letter=$letter")
            else diskpart("attach vdisk", "select partition 1", "remove noerr", "assign letter=$letter")
            formatted = true
            return File("$letter:\\")
        }
        override fun pull() = diskpart("detach vdisk")
        override fun close() { runCatching { pull() } }
    }

    @Test fun aFat32StickPulledOutHalfWay() = onVolume("MS-DOS FAT32", "40m", "fat32") { !it.contains("APFS") }
    @Test fun anExfatStickPulledOutHalfWay() = onVolume("ExFAT", "20m", "exfat") { it.contains("FAT", true) }
    @Test fun aComputersOwnFileSystemPulledOutHalfWay() = onVolume("APFS", "20m", "ntfs") { true }

    /** The system's own eject: refused while a program has a file open there, and the drive is gone afterwards. */
    @Test fun ejectingARealVolumeOnAMac() {
        assumeTrue(System.getProperty("os.name").startsWith("Mac"))
        val volume = MacImage("MS-DOS FAT32", "40m")
        try {
            val place = volume.plugIn(second = false); val info = volume.lister.list().single()
            val open = File(place, "a.txt").apply { writeText("a") }.inputStream()
            assertEquals(EjectResult.IN_USE, MacEjector.eject(info)); assertTrue(File(place, "a.txt").exists())
            open.close()
            assertEquals(EjectResult.SAFE_TO_UNPLUG, MacEjector.eject(info)); assertFalse(File(place, "a.txt").exists())
        } finally { runCatching { volume.close() } }
    }

    private fun onVolume(mac: String, size: String, windows: String, expected: (String) -> Boolean) {
        val volume = when {
            System.getProperty("os.name").startsWith("Mac") -> MacImage(mac, size)
            else -> { assumeTrue(DriveNames.onWindows && System.getenv("ENABLIT_VHD_TEST") == "1"); WindowsDisk(windows) }
        }
        try { check(volume, expected) } finally { volume.close() }
    }

    private fun check(volume: Volume, expected: (String) -> Boolean) = testApplication {
        val first = volume.plugIn(second = false)
        val info = volume.lister.list().single { File(it.mountPoint) == first }
        assertTrue(expected(info.fileSystem), info.fileSystem); assertTrue(info.recognisable, info.id)
        File(first, "Photos").mkdir(); File(first, "Photos/sun.txt").writeText("sun and sea"); File(first, "old.txt").writeText("old")

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); val mutex = Mutex(); val auth = Store()
        val drive = DriveHosting(DriveChoice.of(info), temporary.newFolder("app data"), scope, mutex, volume.lister, { EjectResult.SAFE_TO_UNPLUG })
        val storage = drive.storage
        try {
            drive.check(); assertEquals(DriveState.ONLINE, drive.state.value)
            NodeSecurity.establishLocalOwner(auth, "owner", "synthetic owner password")
            application {
                nodeServer(NodeHost(scope = scope, authStore = auth, shareStore = Store(), storage = storage, offlineStorage = storage, shareStorage = storage,
                    bin = storage.bin, search = drive.search, sync = NoFolderCopies, uploadJournal = temporary.newFolder("uploads"), nodeId = { "A".repeat(64) },
                    relayBaseUrl = { "https://relay.example" }, running = { true }, consoleAsset = { throw java.io.FileNotFoundException(it) }, publicAccessChanged = {},
                    peers = MutableStateFlow(emptyList()), activity = NodeActivityLog(), signInLimiter = SignInLimiter(), mediaTokens = ConcurrentHashMap(), fileMutex = mutex))
            }
            val token = client.post("/api/auth/login") { setBody("""{"username":"owner","password":"synthetic owner password"}""") }.json()["token"].asString
            suspend fun get(path: String) = client.get(path) { header("X-Session-Token", token) }
            suspend fun post(path: String, body: String = "") = client.post(path) { header("X-Session-Token", token); setBody(body) }

            assertEquals(setOf("Photos", "old.txt"), get("/api/files").json()["items"].asJsonArray.map { it.asJsonObject["name"].asString }.toSet() - "System Volume Information")
            val share = post("/api/shares", """{"path":"Photos"}""").json()["token"].asString
            assertEquals(HttpStatusCode.OK, post("/api/delete?path=old.txt").status)
            val file = ByteArray(300_000) { (it * 31).toByte() }
            val upload = post("/api/uploads/v1/init", """{"version":1,"filename":"film.mp4","targetPath":"Photos","totalSize":${file.size},"totalChunks":1,"chunkSize":${file.size},"sha256":"${offlineHash(file)}","fingerprint":"${"b".repeat(64)}"}""").json()["uploadId"].asString
            assertEquals(HttpStatusCode.OK, client.put("/api/uploads/v1/$upload/chunk?chunkIndex=0") { header("X-Session-Token", token); header("X-Chunk-Sha256", offlineHash(file)); setBody(file) }.status)

            // Another file is half written when the stick is pulled out.
            val staged = storage.stage(CanonicalStoragePath.parse("Photos"), "torn.mp4")!!; staged.output.write(file)
            volume.pull()
            val failed = runCatching { repeat(200) { staged.output.write(file) }; staged.output.close(); staged.commit { storage.available() } }
            assertTrue(failed.exceptionOrNull() != null, "a write to a pulled drive went through")
            staged.abort()
            delay(60)
            get("/api/files").let { assertEquals(HttpStatusCode.ServiceUnavailable to "DRIVE_UNPLUGGED", it.status to it.json()["error"].asString) }
            assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/status").status)
            assertFalse(client.get("/api/share/$share/files").status == HttpStatusCode.OK)
            post("/api/uploads/v1/$upload/complete").let { assertEquals("DRIVE_UNPLUGGED", it.json()["error"].asString) }
            drive.check(); assertEquals(DriveState.UNPLUGGED, drive.state.value)
            if (first.exists()) assertEquals(emptyList(), first.list()!!.toList(), "something was written where the drive used to be")

            val second = volume.plugIn(second = true)
            assertFalse(second == first); drive.check()
            assertEquals(DriveState.ONLINE, drive.state.value)
            assertEquals("sun and sea", get("/api/file-content?path=Photos/sun.txt").bodyAsText())
            assertFalse(File(second, "Photos/torn.mp4").exists())
            withTimeout(10_000) { while (File(second, "Photos").list()!!.any { ".partial_" in it }) delay(20) }
            // The upload, the Bin and the link go on where they were.
            assertEquals("COMPLETED", post("/api/uploads/v1/$upload/complete").json()["state"].asString)
            assertEquals(offlineHash(file), offlineHash(File(second, "Photos/film.mp4").readBytes()))
            val binned = get("/api/bin").json()["items"].asJsonArray.single().asJsonObject["id"].asString
            assertEquals(HttpStatusCode.OK, post("/api/bin/$binned/restore").status); assertEquals("old", File(second, "old.txt").readText())
            val shared = client.get("/api/share/$share/files"); assertEquals(HttpStatusCode.OK, shared.status)
            assertEquals(setOf("sun.txt", "film.mp4"), shared.json()["items"].asJsonArray.map { it.asJsonObject["name"].asString }.toSet())
            withTimeout(10_000) { while (runCatching { get("/api/search?q=film").json()["total"].asInt }.getOrDefault(0) != 1) { drive.search.buildIndex(); delay(20) } }
        } finally { scope.cancel() }
    }

    private suspend fun HttpResponse.json(): JsonObject = bodyAsText().let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrElse { _ -> throw IOException("$status: $it") } }

    private class Store : KeyValueStore {
        private val all = ConcurrentHashMap<String, Any>()
        override fun contains(key: String) = all.containsKey(key)
        override fun getString(key: String, defValue: String?) = all[key] as String? ?: defValue
        override fun getInt(key: String, defValue: Int) = all[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long) = all[key] as Long? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = all[key] as Boolean? ?: defValue
        override fun edit() = object : KeyValueStore.Editor {
            private val changes = LinkedHashMap<String, Any?>()
            override fun putString(key: String, value: String?) = apply { changes[key] = value }
            override fun putInt(key: String, value: Int) = apply { changes[key] = value }
            override fun putLong(key: String, value: Long) = apply { changes[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
            override fun remove(key: String) = apply { changes[key] = null }
            override fun commit(): Boolean { changes.forEach { (key, value) -> if (value == null) all.remove(key) else all[key] = value }; return true }
            override fun apply() { commit() }
        }
    }
}
