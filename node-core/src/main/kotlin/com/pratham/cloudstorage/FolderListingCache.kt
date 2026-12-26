package com.pratham.cloudstorage

/**
 * Folders first, then by name, whatever order the drive reports. The console shows a large folder in pages, and pages
 * only mean something when every request cuts them from the same order.
 */
internal val LISTING_ORDER: Comparator<HostEntry> = compareBy<HostEntry> { !it.isDirectory }
    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    .thenBy { it.name }

/** What a list may be asked to begin with (`sort=` of `/files` and `/search`). Folders always come before files; equal ones by name. */
enum class ListOrder(/** Not "entries": every enum has that already, and code compiled on its own took the wrong one. */ internal val listed: Comparator<HostEntry>, internal val found: Comparator<IndexEntry>?) {
    NAME(LISTING_ORDER, null),
    NEWEST(compareBy<HostEntry> { !it.isDirectory }.thenByDescending { it.lastModified }.then(LISTING_ORDER), compareByDescending<IndexEntry> { it.modifiedAt }.thenBy { it.path }),
    LARGEST(compareBy<HostEntry> { !it.isDirectory }.thenByDescending { if (it.isDirectory) 0L else it.size }.then(LISTING_ORDER), compareByDescending<IndexEntry> { it.size }.thenBy { it.path });

    companion object { fun of(asked: String?): ListOrder = values().firstOrNull { it.name.equals(asked, ignoreCase = true) } ?: NAME }
}

/**
 * A folder's listing, kept for a few seconds so the pages of one large folder are cut from a single read.
 *
 * The console asks for a folder page by page, and every page used to list the whole folder again: a 3 320-item camera
 * roll took about 20 s a page, 34 pages, so "Opening your files" sat for over ten minutes (device run 2026-12-22).
 *
 * Where the folder is ([folderId]) is kept too: finding it lists every folder above it, so each page of a small folder
 * inside a 3 320-item one still took 1-4 s (device run 2026-12-23).
 *
 * Any change made through the node (an upload, delete, move, rename, new folder, Bin restore…) clears it, before and
 * after the change runs ([changeStarted]/[changeFinished]); a listing read while a change was running is not kept.
 * Changes made outside the node (a photo taken, the phone's own Files screen) show once [ttlMillis] passes.
 */
class FolderListingCache(
    private val ttlMillis: Long = 8_000,
    private val maxFolders: Int = 8,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Kept(val at: Long, val generation: Long, val entries: List<HostEntry>)
    private val kept = LinkedHashMap<String, Kept>()
    private class Found(val at: Long, val id: String)
    private val found = LinkedHashMap<String, Found>()
    private var generation = 0L
    private var changesRunning = 0

    /** The ID of the folder at [path], from the cache when it is fresh, else from [find]. A missing folder is not kept. */
    fun folderId(path: String, find: (String) -> String?): String? {
        val started = synchronized(this) {
            found[path]?.let { if (clock() - it.at <= ttlMillis) return it.id }
            generation
        }
        val id = find(path) ?: return null
        synchronized(this) {
            if (started == generation && changesRunning == 0) {
                found.remove(path)
                found[path] = Found(clock(), id)
                while (found.size > maxFolders) found.remove(found.keys.first())
            }
        }
        return id
    }

    /** The listing of [folderId], from the cache when it is fresh, else from [read]. */
    fun list(folderId: String, read: (String) -> List<HostEntry>): List<HostEntry> {
        val started = synchronized(this) {
            kept[folderId]?.let { if (clock() - it.at <= ttlMillis && it.generation == generation) return it.entries }
            generation
        }
        val entries = read(folderId)
        synchronized(this) {
            // A change that started or finished meanwhile may not be in what was read: use it once, do not keep it.
            if (started == generation && changesRunning == 0) {
                kept.remove(folderId)
                kept[folderId] = Kept(clock(), generation, entries)
                while (kept.size > maxFolders) kept.remove(kept.keys.first())
            }
        }
        return entries
    }

    @Synchronized fun changeStarted() { changesRunning++; generation++; clear() }
    @Synchronized fun changeFinished() { changesRunning = (changesRunning - 1).coerceAtLeast(0); generation++; clear() }
    private fun clear() { kept.clear(); found.clear() }
}
