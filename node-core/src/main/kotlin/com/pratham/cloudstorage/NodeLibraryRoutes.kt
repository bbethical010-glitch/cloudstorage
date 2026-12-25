package com.pratham.cloudstorage

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/** What the console shows for a favorite or a recent file. Paths are canonical and relative to the storage root. */
data class LibraryItem(val path: String, val name: String, val isDirectory: Boolean, val size: Long, val modifiedAt: Long)

/**
 * Starred files and folders, kept on the phone per person (profile), so they follow a person to any browser.
 * Stored in the node's private preferences; a path is only stored after the central gate checked it against the
 * person's storage scope, and listing filters again in case that scope has since narrowed.
 */
class FavoritesStore(private val prefs: KeyValueStore, private val clock: () -> Long = System::currentTimeMillis) {
    data class Favorite(val path: String, val addedAt: Long)
    class FavoritesFullException : IllegalStateException("Favorites limit reached")

    private val gson = Gson()
    private fun key(profileId: String) = "favorites_v1:$profileId"

    fun list(profileId: String): List<Favorite> = synchronized(lock) {
        val raw = prefs.getString(key(profileId), null) ?: return@synchronized emptyList()
        runCatching {
            JsonParser.parseString(raw).asJsonArray.mapNotNull { element ->
                val item = element.asJsonObject
                val path = item["path"]?.asString ?: return@mapNotNull null
                val addedAt = item["addedAt"]?.asLong ?: 0L
                runCatching { Favorite(CanonicalStoragePath.parse(path).relative, addedAt) }.getOrNull()
            }.filter { it.path.isNotEmpty() }.distinctBy { it.path }
        }.getOrDefault(emptyList()) // A damaged entry must not break the page; the next save rewrites it.
    }

    /** Adds [path] for [profileId]. Returns false when it was already a favorite. */
    fun add(profileId: String, path: String): Boolean = synchronized(lock) {
        val canonical = CanonicalStoragePath.parse(path).relative
        require(canonical.isNotEmpty()) { "The storage root cannot be a favorite" }
        val current = list(profileId)
        if (current.any { it.path == canonical }) return@synchronized false
        if (current.size >= MAX_PER_PERSON) throw FavoritesFullException()
        save(profileId, listOf(Favorite(canonical, clock())) + current)
        true
    }

    /** Removes [path] for [profileId]. Returns false when it was not a favorite. */
    fun remove(profileId: String, path: String): Boolean = synchronized(lock) {
        val canonical = CanonicalStoragePath.parse(path).relative
        val current = list(profileId)
        if (current.none { it.path == canonical }) return@synchronized false
        save(profileId, current.filterNot { it.path == canonical })
        true
    }

    /** What was at [from] is now at [to]: the favorites there, and inside it when it is a folder, stay favorites. */
    fun moved(profileId: String, from: String, to: String): Unit = synchronized(lock) {
        val old = CanonicalStoragePath.parse(from)
        val new = CanonicalStoragePath.parse(to)
        val current = list(profileId)
        val changed = current.map { favorite ->
            val path = CanonicalStoragePath.parse(favorite.path)
            if (path.isWithin(old)) favorite.copy(path = (new.segments + path.segments.drop(old.segments.size)).joinToString("/")) else favorite
        }.distinctBy { it.path }
        if (changed != current) save(profileId, changed)
    }

    private fun save(profileId: String, items: List<Favorite>) {
        val json = gson.toJson(items.map { mapOf("path" to it.path, "addedAt" to it.addedAt) })
        check(prefs.edit().putString(key(profileId), json).commit()) { "Favorites could not be saved" }
    }

    companion object {
        const val MAX_PER_PERSON = 500
        /** One for all: the phone's own screens and its server each have a store over the same preferences. */
        private val lock = Any()
    }
}

/** What was renamed or moved stays a favorite of everyone who had it. A list that can't be written never undoes the change. */
internal fun keepFavorites(store: KeyValueStore, from: String, to: String) {
    try {
        val favorites = FavoritesStore(store)
        NodeSecurity.listProfiles(store).forEach { favorites.moved(it.profileId, from, to) }
    } catch (e: Exception) { NodeLog.w("NodeFiles", "Favorites did not follow a change (${e::class.simpleName})") }
}

/**
 * Favorites and Recent for the web console. Mounted under /api after [nodeAuthorization], which has already checked
 * the session, the BROWSE permission and (for POST/DELETE) the `path` query parameter against the person's scope.
 * [stat] looks a path up in storage (null when it no longer exists); [recent] returns the newest files the caller may
 * see, or null while the phone is still indexing.
 */
fun Route.nodeLibraryRoutes(
    favorites: FavoritesStore,
    stat: suspend (String) -> LibraryItem?,
    recent: suspend (limit: Int, allowed: (String) -> Boolean) -> List<LibraryItem>?,
) {
    fun itemMap(item: LibraryItem) = mapOf(
        "path" to item.path, "name" to item.name, "isDirectory" to item.isDirectory,
        "size" to item.size, "modifiedAt" to item.modifiedAt,
    )
    fun singlePath(values: List<String>?): String? = values?.singleOrNull()?.takeIf { it.isNotBlank() }

    get("/favorites") {
        val principal = call.storagePrincipal()
        val items = favorites.list(principal.profileId).filter { principal.allows(it.path) }.map { favorite ->
            val found = stat(favorite.path)
            mapOf("addedAt" to favorite.addedAt, "exists" to (found != null)) +
                itemMap(found ?: LibraryItem(favorite.path, favorite.path.substringAfterLast('/'), false, 0L, 0L))
        }
        call.respond(mapOf("items" to items))
    }

    post("/favorites") {
        val principal = call.storagePrincipal()
        val raw = singlePath(call.request.queryParameters.getAll("path"))
            ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "PATH_REQUIRED"))
        val path = principal.requirePath(raw).relative
        if (path.isEmpty()) return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "PATH_REQUIRED"))
        val found = stat(path) ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "NOT_FOUND"))
        try {
            favorites.add(principal.profileId, path)
        } catch (_: FavoritesStore.FavoritesFullException) {
            return@post call.respond(HttpStatusCode.Conflict, mapOf("error" to "FAVORITES_FULL", "limit" to FavoritesStore.MAX_PER_PERSON))
        }
        call.respond(mapOf("favorite" to true) + itemMap(found))
    }

    delete("/favorites") {
        val principal = call.storagePrincipal()
        val raw = singlePath(call.request.queryParameters.getAll("path"))
            ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "PATH_REQUIRED"))
        val path = principal.requirePath(raw).relative
        favorites.remove(principal.profileId, path)
        call.respond(mapOf("favorite" to false, "path" to path))
    }

    get("/recent") {
        val principal = call.storagePrincipal()
        val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, 200) ?: 50
        val items = recent(limit, principal::allows)
            ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "RECENT_UNAVAILABLE"))
        call.respond(mapOf("items" to items.map(::itemMap)))
    }
}
