package com.pratham.cloudstorage

import com.google.gson.JsonParser
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.serialization.gson.gson
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers

class NodeShareRoutesTest {
    private class Storage : ShareStorage {
        val files = linkedMapOf("Common/a.txt" to "synthetic bytes".toByteArray(), "CommonSibling/secret" to byteArrayOf(9))
        var aborted = 0
        var opened = 0
        var onWrite: (() -> Unit)? = null
        var failWrites = false
        override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? {
            val dir = path.relative in setOf("", "Common", "CommonSibling", "Private", "Private/other")
            return if (dir || path.relative in files) ShareStorage.Entry(path.segments.lastOrNull() ?: "root", path.relative, dir, files[path.relative]?.size?.toLong() ?: 0, 0) else null
        }
        override fun children(path: CanonicalStoragePath): List<ShareStorage.Entry> = if (path.relative == "") listOf("Common", "Private", "CommonSibling").mapNotNull { entry(CanonicalStoragePath.parse(it)) } else files.keys.filter { it.substringBeforeLast('/') == path.relative }.mapNotNull { entry(CanonicalStoragePath.parse(it)) }
        override fun input(path: CanonicalStoragePath) = files[path.relative]?.let { opened++; ByteArrayInputStream(it) }
        override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload {
            val bytes = object : ByteArrayOutputStream() {
                override fun write(buffer: ByteArray, offset: Int, length: Int) {
                    if (failWrites) throw java.io.IOException("synthetic provider write failure")
                    super.write(buffer, offset, length)
                    onWrite?.invoke()
                }
            }
            return object : ShareStorage.PendingUpload {
                override val output = bytes
                override fun commit(): Boolean { files[parent.child(name).relative] = bytes.toByteArray(); return true }
                override fun abort() { aborted++ }
            }
        }
    }
    private val created = mutableListOf<String>()
    private fun ApplicationTestBuilder.setup(prefs: MemoryPreferences, shares: PublicShareAccess, storage: Storage) {
        application {
            install(ContentNegotiation) { gson() }; install(DoubleReceive)
            routing {
                nodeAuthorization(prefs)
                route("/api") { nodeShareRoutes(prefs, shares, storage, onShareCreated = { path, _ -> created += path }) { _, token -> "http://localhost/#/share/$token?nodeId=test-node" } }
            }
        }
    }
    private suspend fun HttpResponse.json() = JsonParser.parseString(bodyAsText()).asJsonObject
    private fun owner(): Pair<MemoryPreferences,String> {
        val prefs = MemoryPreferences(); NodeSecurity.establishLocalOwner(prefs,"owner","synthetic owner password")
        return prefs to NodeSecurity.login(prefs,"owner","synthetic owner password")!!
    }
    @Test fun `actual share routes require password grant and deny sibling traversal revoked and conflicting grants`() = testApplication {
        val (prefs, owner) = owner(); val storage = Storage(); val shares = PublicShareAccess({NodeSecurity.ownerGeneration(prefs)})
        setup(prefs,shares,storage)
        val created = client.post("/api/shares") { bearerAuth(owner); setBody("""{"path":"Common","passwordProtected":true,"password":"synthetic share password"}""") }
        assertEquals(HttpStatusCode.OK,created.status)
        val token = created.json()["token"].asString
        assertEquals(HttpStatusCode.Unauthorized,client.get("/api/share/$token/files").status)
        assertEquals(HttpStatusCode.Unauthorized,client.get("/api/share/$token/download?path=Common/a.txt").status)
        assertEquals(0,storage.opened)
        assertEquals(HttpStatusCode.Unauthorized,client.post("/api/share/$token/unlock") { setBody("""{"password":"wrong"}""") }.status)
        val unlocked = client.post("/api/share/$token/unlock") { setBody("""{"password":"synthetic share password"}""") }
        assertEquals(HttpStatusCode.OK,unlocked.status)
        val grant = unlocked.json()["accessToken"].asString
        assertEquals(HttpStatusCode.OK,client.get("/api/share/$token/files") { header("X-Share-Access",grant) }.status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/api/share/$token/download?path=CommonSibling/secret&shareAccess=$grant").status)
        assertEquals(HttpStatusCode.Forbidden,client.get("/api/share/$token/download?path=Common%2F..%2FCommonSibling%2Fsecret&shareAccess=$grant").status)
        assertEquals(HttpStatusCode.BadRequest,client.get("/api/share/$token/files?shareAccess=other") { header("X-Share-Access",grant) }.status)
        val downloaded = client.get("/api/share/$token/download?path=Common/a.txt&shareAccess=$grant")
        assertEquals(HttpStatusCode.OK,downloaded.status)
        assertEquals("synthetic bytes",downloaded.bodyAsText())
        assertEquals("no-store",downloaded.headers["Cache-Control"])
        assertEquals(HttpStatusCode.OK,client.delete("/api/shares/$token") { bearerAuth(owner) }.status)
        assertEquals(HttpStatusCode.Gone,client.get("/api/share/$token/download?path=Common/a.txt&shareAccess=$grant").status)
    }
    @Test fun `a slow download behind a password finishes and a stopped link still ends it`() = testApplication {
        val (prefs, owner) = owner(); var now = System.currentTimeMillis(); var onRead: () -> Unit = {}
        val big = ByteArray(200_000) { (it % 251).toByte() }
        val inner = Storage().apply { files["Common/a.txt"] = big }
        val slow = object : ShareStorage by inner {
            override fun input(path: CanonicalStoragePath) = object : java.io.FilterInputStream(ByteArrayInputStream(big)) {
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int { onRead(); return super.read(buffer, offset, length) }
            }
        }
        val shares = PublicShareAccess({ NodeSecurity.ownerGeneration(prefs) }, { now })
        application {
            install(ContentNegotiation) { gson() }; install(DoubleReceive)
            routing { nodeAuthorization(prefs); route("/api") { nodeShareRoutes(prefs, shares, slow) { _, token -> token } } }
        }
        val token = client.post("/api/shares") { bearerAuth(owner); setBody("""{"path":"Common","passwordProtected":true,"password":"synthetic share password"}""") }.json()["token"].asString
        suspend fun unlock() = client.post("/api/share/$token/unlock") { setBody("""{"password":"synthetic share password"}""") }.json()["accessToken"].asString
        onRead = { now += 10 * 60_000 } // Every 64 KB takes ten minutes.
        val grant = unlock()
        assertArrayEquals(big, client.get("/api/share/$token/download?path=Common/a.txt&shareAccess=$grant").readBytes())
        assertEquals("a new one needs the password", HttpStatusCode.Unauthorized, client.get("/api/share/$token/download?path=Common/a.txt&shareAccess=$grant").status)
        assertTrue(client.get("/api/share/$token/download-archive?path=Common&shareAccess=${unlock()}").readBytes().size > 1_000)

        var reads = 0
        val again = unlock()
        onRead = { if (++reads == 2) shares.managementTransaction { NodeSecurity.withSession(prefs, owner) { shares.revoke(PublicShareAccess.Principal.fromSession(it), token) } } }
        val cut = runCatching { client.get("/api/share/$token/download?path=Common/a.txt&shareAccess=$again").readBytes().size }.getOrDefault(0)
        assertTrue("$cut bytes after the link was stopped", cut < big.size)
    }
    @Test fun `bounded writable share uploads exact bytes but never overwrites or accepts cross scope`() = testApplication {
        val (prefs,owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        val created=client.post("/api/shares") { bearerAuth(owner);setBody("""{"path":"Common","permission":"READ_WRITE"}""") }.json()
        val token=created["token"].asString
        assertEquals(HttpStatusCode.OK,client.post("/api/share/$token/upload?filename=new.txt") { setBody("exact new bytes") }.status)
        assertEquals("exact new bytes",storage.files["Common/new.txt"]!!.toString(Charsets.UTF_8))
        assertEquals(HttpStatusCode.Conflict,client.post("/api/share/$token/upload?filename=new.txt") { setBody("overwrite") }.status)
        assertEquals(HttpStatusCode.BadRequest,client.post("/api/share/$token/upload?filename=../other.txt") { setBody("x") }.status)
        assertEquals(HttpStatusCode.Forbidden,client.post("/api/share/$token/upload?path=CommonSibling&filename=file") { setBody("x") }.status)
        assertEquals(HttpStatusCode.PayloadTooLarge,client.post("/api/share/$token/upload?filename=big") { setBody(ByteArray(25*1024*1024+1)) }.status)
        assertFalse(storage.files.containsKey("Common/big"))
    }
    @Test fun `folder share archive is authorized and streamed as a zip`() = testApplication {
        val (prefs, owner) = owner(); val storage = Storage(); val shares = PublicShareAccess({ NodeSecurity.ownerGeneration(prefs) }); setup(prefs, shares, storage)
        val token = client.post("/api/shares") { bearerAuth(owner); setBody("""{"path":"Common"}""") }.json()["token"].asString
        val archive = client.get("/api/share/$token/download-archive?path=Common")
        assertEquals(HttpStatusCode.OK, archive.status)
        assertTrue(archive.headers[HttpHeaders.ContentDisposition]!!.contains("attachment"))
        val bytes: ByteArray = archive.body()
        assertTrue(bytes.size > 4)
        assertEquals('P'.code.toByte(), bytes[0])
        assertEquals('K'.code.toByte(), bytes[1])
    }
    @Test fun `read only share rejects writes and root share filters private metadata`() = testApplication {
        val (prefs,owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        val token=client.post("/api/shares") { bearerAuth(owner);setBody("""{"path":"/"}""") }.json()["token"].asString
        val response=client.get("/api/share/$token/files")
        assertEquals(HttpStatusCode.OK,response.status)
        assertFalse(response.bodyAsText().contains("Private"))
        assertEquals(HttpStatusCode.Forbidden,client.post("/api/share/$token/upload?filename=new") { setBody("x") }.status)
    }
    @Test fun `public upload aborts on storage failure or revocation and never publishes a partial success`() = testApplication {
        val (prefs, owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        val token=client.post("/api/shares") { bearerAuth(owner);setBody("""{"path":"Common","permission":"READ_WRITE"}""") }.json()["token"].asString
        storage.failWrites = true
        assertEquals(HttpStatusCode.ServiceUnavailable, client.post("/api/share/$token/upload?filename=failure") { setBody("synthetic bytes") }.status)
        assertEquals(1, storage.aborted)
        assertFalse(storage.files.containsKey("Common/failure"))
        storage.failWrites = false
        val principal = PublicShareAccess.Principal.fromSession((NodeSecurity.sessionStatus(prefs,owner) as NodeSecurity.SessionStatus.Valid).record)
        storage.onWrite = { shares.revoke(principal, token) }
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/share/$token/upload?filename=revoked") { setBody(ByteArray(100000)) }.status)
        assertEquals(2, storage.aborted)
        assertFalse(storage.files.containsKey("Common/revoked"))
        assertEquals(HttpStatusCode.Gone,client.get("/api/share/$token/files").status)
    }
    @Test fun `malformed share fields cannot produce an unprotected or overflowed successful link`() = testApplication {
        val (prefs,owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        for (body in listOf(
            """{"path":"Common","passwordProtected":true,"password":""}""",
            """{"path":"Common","passwordProtected":"true","password":"synthetic"}""",
            """{"path":"Common","expiresInHours":4294967320}""",
            """{"path":"Common","expiresInHours":1.5}""",
            """{"path":"Common","passwordProtected":false,"password":"synthetic"}"""
        )) assertEquals(HttpStatusCode.BadRequest,client.post("/api/shares") { bearerAuth(owner);setBody(body) }.status)
        assertEquals(0,client.get("/api/shares") { bearerAuth(owner) }.json()["shares"].asJsonArray.size())
    }
    @Test(timeout = 15000) fun `concurrent public reads and session atomic share creation use one lock order`() = testApplication {
        val (prefs,owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        val token=client.post("/api/shares") { bearerAuth(owner);setBody("""{"path":"Common"}""") }.json()["token"].asString
        withTimeout(10000) { coroutineScope {
            (0 until 40).map { index -> async(Dispatchers.Default) {
                val response = if (index % 2 == 0) client.post("/api/shares") { bearerAuth(owner);setBody("""{"path":"Common"}""") }
                    else client.get("/api/share/$token/files")
                assertEquals(HttpStatusCode.OK,response.status)
            } }.awaitAll()
        } }
    }
    @Test fun `share HTTP management only permits valid owner manager and creator isolation`() = testApplication {
        val (prefs,owner)=owner();val storage=Storage();val shares=PublicShareAccess({NodeSecurity.ownerGeneration(prefs)});setup(prefs,shares,storage)
        val viewer=NodeSecurity.issueRoleSessionForContext(prefs,"VIEWER","guest")
        assertEquals(HttpStatusCode.Unauthorized,client.post("/api/shares") { setBody("{}") }.status)
        assertEquals(HttpStatusCode.Forbidden,client.post("/api/shares") { bearerAuth(viewer);setBody("{}") }.status)
        val manager=NodeSecurity.issueRoleSessionForContext(prefs,"MANAGER","manager")
        val other=NodeSecurity.issueRoleSessionForContext(prefs,"MANAGER","manager")
        val token=client.post("/api/shares") { bearerAuth(manager);setBody("""{"path":"Common"}""") }.json()["token"].asString
        assertFalse(client.get("/api/shares") { bearerAuth(other) }.bodyAsText().contains(token))
        assertEquals(HttpStatusCode.Forbidden,client.delete("/api/shares/$token") { bearerAuth(other) }.status)
        assertTrue(client.get("/api/shares") { bearerAuth(owner) }.bodyAsText().contains(token))
        assertEquals(HttpStatusCode.OK,client.delete("/api/shares/$token") { bearerAuth(manager) }.status)
    }

    @Test fun `share-created hook fires only after a share really exists`() = testApplication {
        val (prefs, owner) = owner(); val storage = Storage(); val shares = PublicShareAccess({ NodeSecurity.ownerGeneration(prefs) }); setup(prefs, shares, storage)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/shares") { setBody("""{"path":"Common"}""") }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/shares") { bearerAuth(owner); setBody("""{"path":"Missing"}""") }.status)
        assertTrue(created.isEmpty())
        assertEquals(HttpStatusCode.OK, client.post("/api/shares") { bearerAuth(owner); setBody("""{"path":"Common"}""") }.status)
        assertEquals(listOf("Common"), created)
    }
}
