package com.pratham.cloudstorage

/**
 * A folder's listing, kept for a few seconds so the pages of one large folder are cut from a single read.
 *
 * The console asks for a folder page by page, and every page used to list the whole folder again: a 3 320-item camera
 * roll took about 20 s a page, 34 pages, so "Opening your files" sat for over ten minutes (device run 2026-12-22).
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
    private var generation = 0L
    private var changesRunning = 0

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

    @Synchronized fun changeStarted() { changesRunning++; generation++; kept.clear() }
    @Synchronized fun changeFinished() { changesRunning = (changesRunning - 1).coerceAtLeast(0); generation++; kept.clear() }
}
