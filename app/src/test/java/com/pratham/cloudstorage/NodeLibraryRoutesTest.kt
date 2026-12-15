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
import org.junit.Test

/** Favorites and Recent through the real central gate (session, permission, scope) with an in-memory storage. */
class NodeLibraryRoutesTest {
    private val prefs = MemoryPreferences()
    private val files = mutableMapOf(
        "Photos" to LibraryItem("Photos", "Photos", true, 0, 1_000),
        "Photos/beach.jpg" to LibraryItem("Photos/beach.jpg", "beach.jpg", false, 2_400, 3_000),
        "Docs/cv.pdf" to LibraryItem("Docs/cv.pdf", "cv.pdf", false, 188, 2_000),
    )
    private var indexReady = true
    private var clock = 10L

    private fun ApplicationTestBuilder.setup() {
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        application {
            install(ContentNegotiation) { gson() }
            routing {
                nodeAuthorization(prefs)
                route("/api") {
                    nodeLibraryRoutes(FavoritesStore(prefs) { clock++ }, stat = { files[it] }) { limit, allowed ->
                        if (!indexReady) null
                        else ScopedSearchIndex.recent(files.values.filterNot { it.isDirectory }.map {
                            IndexEntry(it.name, it.path, null, it.size, it.modifiedAt, it.name.substringAfterLast('.'))
                        } + IndexEntry("x.bin", "SecureVault/x.bin", null, 1, 9_999, "bin"), limit, allowed)
                            .map { LibraryItem(it.path, it.name, false, it.size, it.modifiedAt) }
                    }
                }
            }
        }
    }
    private val owner: String get() = NodeSecurity.login(prefs, "owner", "synthetic owner password")!!
    private suspend fun HttpResponse.json(): JsonObject = JsonParser.parseString(bodyAsText()).asJsonObject
    private suspend fun HttpResponse.paths(): List<String> = json()["items"].asJsonArray.map { it.asJsonObject["path"].asString }

    @Test fun starListAndUnstarAFileAndAFolder() = testApplication {
        setup(); val token = owner
        assertEquals(HttpStatusCode.OK, client.post("/api/favorites?path=Photos/beach.jpg") { bearerAuth(token) }.status)
        val folder = client.post("/api/favorites?path=Photos") { bearerAuth(token) }.json()
        assertTrue(folder["favorite"].asBoolean); assertTrue(folder["isDirectory"].asBoolean)
        // Starring twice keeps one entry; the newest star comes first.
        client.post("/api/favorites?path=Photos/beach.jpg") { bearerAuth(token) }
        val listed = client.get("/api/favorites") { bearerAuth(token) }
        assertEquals(listOf("Photos", "Photos/beach.jpg"), listed.paths())
        val beach = listed.json()["items"].asJsonArray[1].asJsonObject
        assertEquals("beach.jpg", beach["name"].asString); assertEquals(2_400L, beach["size"].asLong); assertTrue(beach["exists"].asBoolean)
        assertFalse(client.delete("/api/favorites?path=Photos") { bearerAuth(token) }.json()["favorite"].asBoolean)
        assertEquals(listOf("Photos/beach.jpg"), client.get("/api/favorites") { bearerAuth(token) }.paths())
    }

    @Test fun aRemovedFileStaysListedAsMissingUntilUnstarred() = testApplication {
        setup(); val token = owner
        client.post("/api/favorites?path=Docs/cv.pdf") { bearerAuth(token) }
        files.remove("Docs/cv.pdf")
        val item = client.get("/api/favorites") { bearerAuth(token) }.json()["items"].asJsonArray.single().asJsonObject
        assertFalse(item["exists"].asBoolean); assertEquals("cv.pdf", item["name"].asString)
    }

    @Test fun favoritesBelongToOnePerson() = testApplication {
        setup(); val token = owner
        client.post("/api/favorites?path=Photos") { bearerAuth(token) }
        val viewer = NodeSecurity.issueRoleSessionForContext(prefs, "VIEWER", "viewer")
        assertEquals(emptyList<String>(), client.get("/api/favorites") { bearerAuth(viewer) }.paths())
        // A viewer may star (it only needs BROWSE) without touching the owner's list.
        assertEquals(HttpStatusCode.OK, client.post("/api/favorites?path=Docs/cv.pdf") { bearerAuth(viewer) }.status)
        assertEquals(listOf("Photos"), client.get("/api/favorites") { bearerAuth(token) }.paths())
    }

    @Test fun guardsRejectMissingBadAndOutOfScopePaths() = testApplication {
        setup(); val token = owner
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/favorites").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/recent").status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/favorites") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/favorites?path=") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/favorites?path=../escape") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/api/favorites?path=a&path=b") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.post("/api/favorites?path=.trash/old.txt") { bearerAuth(token) }.status)
        assertEquals(HttpStatusCode.NotFound, client.post("/api/favorites?path=Nope/missing.txt") { bearerAuth(token) }.status)
        assertEquals(emptyList<String>(), client.get("/api/favorites") { bearerAuth(token) }.paths())
    }

    @Test fun recentIsNewestFirstWithoutTheVaultAndHonestWhileIndexing() = testApplication {
        setup(); val token = owner
        assertEquals(listOf("Photos/beach.jpg", "Docs/cv.pdf"), client.get("/api/recent") { bearerAuth(token) }.paths())
        assertEquals(listOf("Photos/beach.jpg"), client.get("/api/recent?limit=1") { bearerAuth(token) }.paths())
        indexReady = false
        val unavailable = client.get("/api/recent") { bearerAuth(token) }
        assertEquals(HttpStatusCode.ServiceUnavailable, unavailable.status)
        assertEquals("RECENT_UNAVAILABLE", unavailable.json()["error"].asString)
    }
}

class FavoritesStoreTest {
    @Test fun capsEachPersonAndSurvivesDamagedStorage() {
        val prefs = MemoryPreferences()
        val store = FavoritesStore(prefs)
        repeat(FavoritesStore.MAX_PER_PERSON) { store.add("p1", "f/$it.txt") }
        assertThrows(FavoritesStore.FavoritesFullException::class.java) { store.add("p1", "one-more.txt") }
        assertTrue(store.add("p2", "one-more.txt"))
        assertThrows(IllegalArgumentException::class.java) { store.add("p2", "") }
        prefs.edit().putString("favorites_v1:p3", "not json").commit()
        assertEquals(emptyList<FavoritesStore.Favorite>(), store.list("p3"))
        assertTrue(store.add("p3", "fresh.txt"))
        assertEquals(listOf("fresh.txt"), store.list("p3").map { it.path })
    }
}

class ScopedSearchIndexRecentTest {
    private fun e(path: String, at: Long) = IndexEntry(path.substringAfterLast('/'), path, null, 1, at, "")
    @Test fun ordersNewestFirstFiltersScopeAndVaultAndCapsTheLimit() {
        val entries = listOf(e("a.txt", 5), e("Public/b.txt", 9), e("SecureVault/c.enc", 99), e("SecureVault", 98), e("d.txt", 9))
        assertEquals(listOf("Public/b.txt", "d.txt", "a.txt"), ScopedSearchIndex.recent(entries, 10) { true }.map { it.path })
        assertEquals(listOf("Public/b.txt"), ScopedSearchIndex.recent(entries, 10) { it.startsWith("Public/") }.map { it.path })
        assertEquals(1, ScopedSearchIndex.recent(entries, 1) { true }.size)
        assertEquals(3, ScopedSearchIndex.recent(entries, 10_000) { true }.size)
    }

    @Test fun skipsHiddenFilesAndFilesInHiddenFolders() {
        val entries = listOf(e("WhatsApp/.Shared/cache.bin", 50), e(".hidden.txt", 40), e("WhatsApp/Media/.Statuses/s.jpg", 30),
            e("WhatsApp/Media/photo.jpg", 20), e("notes.txt", 10))
        assertEquals(listOf("WhatsApp/Media/photo.jpg", "notes.txt"), ScopedSearchIndex.recent(entries, 10) { true }.map { it.path })
    }
}
