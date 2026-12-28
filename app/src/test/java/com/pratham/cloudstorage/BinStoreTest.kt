package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.gson.gson
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Real local disk standing in for SAF: `.trash/<id>/<name>` exactly as [SafBinStorage] lays it out. */
class DiskBinStorage(private val root: File) : BinStorage {
    var refuseMoves = false
    /** Runs when the item is about to move, and when it has moved. */
    var onMove: (moved: Boolean) -> Unit = {}
    private fun at(path: CanonicalStoragePath) = File(root, path.relative)
    private fun bin() = File(root, BinStore.BIN_FOLDER)
    override fun item(path: CanonicalStoragePath) = at(path).takeIf { it.exists() }?.let { BinStorage.Item(it.name, it.isDirectory, if (it.isDirectory) 0 else it.length()) }
    override fun moveIntoBin(path: CanonicalStoragePath, id: String): Boolean {
        if (refuseMoves) return false
        val folder = File(bin(), id).apply { mkdirs() }
        onMove(false)
        return at(path).renameTo(File(folder, at(path).name)).also { onMove(true) }
    }
    override fun childNames(parent: CanonicalStoragePath) = at(parent).takeIf { it.isDirectory }?.list()?.toSet()
    override fun restore(id: String, name: String, parent: CanonicalStoragePath, newName: String): Boolean {
        val source = File(File(bin(), id), name)
        return source.exists() && at(parent).apply { mkdirs() }.let { source.renameTo(File(it, newName)) }
    }
    override fun erase(id: String) = File(bin(), id).let { !it.exists() || it.deleteRecursively() }
    override fun binFolders() = bin().listFiles()?.filter { it.isDirectory }?.map { it.name to it.lastModified() }.orEmpty()
}

class BinStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private var now = 1_000_000L
    private fun principal(role: String, profileId: String, scope: String? = null) = StoragePrincipal(
        SecuritySession("hash-$profileId", role, 0, Long.MAX_VALUE, profileId, "g", profileId)
    )
    private fun setup(): Triple<File, DiskBinStorage, BinStore> {
        val root = temporary.newFolder("root")
        File(root, "Photos").mkdirs(); File(root, "Photos/beach.jpg").writeText("sun")
        File(root, "notes.txt").writeText("hello")
        val storage = DiskBinStorage(root)
        return Triple(root, storage, BinStore(File(temporary.newFolder("app"), "bin.json"), storage, { "root-a" }) { now })
    }

    @Test fun deleteRestoreAndEraseRoundTrip() {
        val (root, _, bin) = setup()
        val owner = principal("OWNER", "owner")
        val entry = bin.moveToBin("Photos/beach.jpg", "owner", "Pat")
        assertFalse(File(root, "Photos/beach.jpg").exists())
        assertEquals("sun", File(root, ".trash/${entry.id}/beach.jpg").readText())
        assertEquals(listOf("Photos/beach.jpg"), bin.visibleTo(owner).map { it.originalPath })
        assertEquals("Photos/beach.jpg", bin.restore(entry.id, owner))
        assertEquals("sun", File(root, "Photos/beach.jpg").readText())
        assertTrue(bin.entries().isEmpty())
        assertFalse(File(root, ".trash/${entry.id}").exists())

        val gone = bin.moveToBin("notes.txt", "owner", "Pat")
        bin.erase(gone.id, owner)
        assertFalse(File(root, ".trash/${gone.id}").exists())
        assertTrue(bin.entries().isEmpty())
    }

    @Test fun deletedInTheSameMomentTheLastOneStillComesFirst() {
        val (root, _, bin) = setup()
        for (name in listOf("one.txt", "two.txt", "three.txt")) { File(root, name).writeText(name); bin.moveToBin(name, "owner", "Owner") }
        assertEquals(listOf("three.txt", "two.txt", "one.txt"), bin.entries().map { it.name })
    }

    @Test fun restoreRecreatesMissingFoldersAndNeverOverwrites() {
        val (root, _, bin) = setup()
        val owner = principal("OWNER", "owner")
        val folder = bin.moveToBin("Photos", "owner", "Pat")
        val file = bin.moveToBin("notes.txt", "owner", "Pat")
        File(root, "notes.txt").writeText("a new file with the same name")
        assertEquals("notes (restored).txt", bin.restore(file.id, owner))
        assertEquals("a new file with the same name", File(root, "notes.txt").readText())
        assertEquals("Photos", bin.restore(folder.id, owner))
        assertEquals("sun", File(root, "Photos/beach.jpg").readText())
        assertEquals("a (restored 2).b", BinStore.uniqueName("a.b", setOf("a.b", "a (restored).b")))
        assertEquals("README (restored)", BinStore.uniqueName("README", setOf("README")))
    }

    @Test fun ownerSeesAllOthersOnlyTheirOwnInScopeAndViewersNothing() {
        val (_, _, bin) = setup()
        bin.moveToBin("Photos/beach.jpg", "alice", "Alice")
        bin.moveToBin("notes.txt", "bob", "Bob")
        assertEquals(2, bin.visibleTo(principal("OWNER", "owner")).size)
        assertEquals(listOf("Photos/beach.jpg"), bin.visibleTo(principal("MANAGER", "alice")).map { it.originalPath })
        assertEquals(emptyList<BinEntry>(), bin.visibleTo(principal("VIEWER", "bob"))) // viewers cannot delete
        val alice = bin.visibleTo(principal("MANAGER", "alice")).single()
        assertThrows(BinItemNotFoundException::class.java) { bin.restore(alice.id, principal("MANAGER", "bob")) }
        assertEquals(1, bin.empty(principal("MANAGER", "alice")))
        assertEquals(listOf("notes.txt"), bin.entries().map { it.originalPath })
    }

    @Test fun refusesTheMainFolderTheBinItselfMissingItemsAndAStorageThatCannotMove() {
        val (root, storage, bin) = setup()
        assertThrows(IllegalArgumentException::class.java) { bin.moveToBin("", "owner", "Pat") }
        assertThrows(IllegalArgumentException::class.java) { bin.moveToBin(".Trash/x", "owner", "Pat") }
        assertThrows(BinItemNotFoundException::class.java) { bin.moveToBin("nope.txt", "owner", "Pat") }
        storage.refuseMoves = true
        assertThrows(BinUnavailableException::class.java) { bin.moveToBin("notes.txt", "owner", "Pat") }
        assertTrue(File(root, "notes.txt").exists()) // nothing erased when the Bin can't take it
        assertTrue(bin.entries().isEmpty())
    }

    @Test fun aDeletedItemIsWrittenDownBeforeItMoves() {
        val (root, storage, bin) = setup()
        val index = File(temporary.root, "app/bin.json")
        storage.onMove = { moved ->
            assertTrue("on the list before it leaves its folder", index.readText().contains("notes.txt"))
            assertTrue("but not shown until it is there", bin.entries().isEmpty())
            if (moved) throw StorageNotAnsweringException() // The drive was pulled out: nobody hears that it moved.
        }
        assertThrows(StorageNotAnsweringException::class.java) { bin.moveToBin("notes.txt", "owner", "Pat") }
        assertFalse(File(root, "notes.txt").exists())
        val entry = bin.entries().single()
        assertEquals("notes.txt", bin.restore(entry.id, principal("OWNER", "owner")))
        assertEquals("hello", File(root, "notes.txt").readText())
    }

    @Test fun nothingLeavesItsFolderWhenTheListCannotBeSaved() {
        val (root, _, bin) = setup()
        val index = File(temporary.root, "app/bin.json")
        File(index.path + ".tmp").mkdirs() // Stands in for full storage.
        assertThrows(java.io.IOException::class.java) { bin.moveToBin("notes.txt", "owner", "Pat") }
        assertTrue(File(root, "notes.txt").exists())
        File(index.path + ".tmp").delete()

        val many = List(BinStore.MAX_ENTRIES) { BinEntry("%032x".format(it), "a.txt", "a.txt", false, 1, now, "owner", "Pat", "root-a") }
        index.writeText(com.google.gson.Gson().toJson(many))
        assertEquals("BIN_FULL", BinWork.code(assertThrows(BinFullException::class.java) { bin.moveToBin("notes.txt", "owner", "Pat") }))
        assertEquals("hello", File(root, "notes.txt").readText())
    }

    @Test fun purgesAfterThirtyDaysIncludingLostFoldersButNeverOtherContent() {
        val (root, _, bin) = setup()
        val old = bin.moveToBin("notes.txt", "owner", "Pat")
        now += BinStore.RETENTION_MS - 1
        val fresh = bin.moveToBin("Photos/beach.jpg", "owner", "Pat")
        File(root, ".trash/" + "f".repeat(32)).apply { mkdirs(); setLastModified(0) }   // a folder the index lost
        File(root, ".trash/kept-by-an-old-version.txt").apply { writeText("x"); setLastModified(0) }
        assertEquals(1, bin.purgeExpired()) // only the lost folder is old enough so far
        now += 1
        assertEquals(1, bin.purgeExpired())
        assertEquals(listOf(fresh.id), bin.entries().map { it.id })
        assertFalse(File(root, ".trash/${old.id}").exists())
        assertTrue(File(root, ".trash/kept-by-an-old-version.txt").exists())
    }

    @Test fun aDifferentStorageFolderHasItsOwnBin() {
        val (_, storage, bin) = setup()
        bin.moveToBin("notes.txt", "owner", "Pat")
        val other = BinStore(File(temporary.root, "app/bin.json"), storage, { "root-b" }) { now }
        assertTrue(other.entries().isEmpty())
        assertEquals(1, bin.entries().size)
    }
}

/** The Bin routes through the real central gate. */
class NodeBinRoutesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val prefs = MemoryPreferences()

    @Test fun listRestoreEraseAndEmptyWithPermissions() = testApplication {
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val root = temporary.newFolder("root").apply { File(this, "a.txt").writeText("1"); File(this, "b.txt").writeText("22") }
        val bin = BinStore(File(temporary.newFolder("app"), "bin.json"), DiskBinStorage(root), { "r" })
        val ownerToken = NodeSecurity.login(prefs, "owner", "synthetic owner password")!!
        val ownerProfile = NodeSecurity.sessionStatus(prefs, ownerToken).let { (it as NodeSecurity.SessionStatus.Valid).record.profileId }
        val a = bin.moveToBin("a.txt", ownerProfile, "owner")
        val b = bin.moveToBin("b.txt", ownerProfile, "owner")
        application {
            install(ContentNegotiation) { gson() }
            routing { nodeAuthorization(prefs); route("/api") { nodeBinRoutes(bin, BinWork(this@application)) } }
        }
        suspend fun HttpResponse.json(): JsonObject = JsonParser.parseString(bodyAsText()).asJsonObject

        val listed = client.get("/api/bin") { bearerAuth(ownerToken) }.json()
        assertEquals(30, listed["retentionDays"].asInt)
        assertEquals(listOf("b.txt", "a.txt").toSet(), listed["items"].asJsonArray.map { it.asJsonObject["originalPath"].asString }.toSet())
        assertEquals("owner", listed["items"].asJsonArray[0].asJsonObject["deletedBy"].asString)

        assertEquals("a.txt", client.post("/api/bin/${a.id}/restore") { bearerAuth(ownerToken) }.json()["path"].asString)
        assertTrue(File(root, "a.txt").exists())
        assertEquals(HttpStatusCode.NotFound, client.post("/api/bin/${a.id}/restore") { bearerAuth(ownerToken) }.status)
        assertEquals(HttpStatusCode.OK, client.delete("/api/bin/${b.id}") { bearerAuth(ownerToken) }.status)
        assertEquals(0, client.post("/api/bin/empty") { bearerAuth(ownerToken) }.json()["erased"].asInt)

        // Viewers cannot delete, so the gate refuses the Bin; bad ids and no session are refused too.
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/bin") { bearerAuth(viewer) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/bin").status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/bin/not-an-id/restore") { bearerAuth(ownerToken) }.status)
        // A manager sees an empty Bin: none of these were theirs.
        val manager = NodeSecurity.issueRoleSessionForContext(prefs, "MANAGER", "manager")
        bin.moveToBin("a.txt", ownerProfile, "owner")
        assertEquals(0, client.get("/api/bin") { bearerAuth(manager) }.json()["items"].asJsonArray.size())
    }
}
