package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.BinItemNotFoundException
import com.pratham.cloudstorage.BinStorage
import com.pratham.cloudstorage.BinStore
import com.pratham.cloudstorage.BinUnavailableException
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.HostCapacity
import com.pratham.cloudstorage.HostEntry
import com.pratham.cloudstorage.HostNode
import com.pratham.cloudstorage.HostStorage
import com.pratham.cloudstorage.NodeLog
import com.pratham.cloudstorage.OfflineConflict
import com.pratham.cloudstorage.OfflineStorage
import com.pratham.cloudstorage.ShareStorage
import com.pratham.cloudstorage.StorageDeniedException
import com.pratham.cloudstorage.StorageNotAnsweringException
import com.pratham.cloudstorage.StoragePrincipal
import com.pratham.cloudstorage.StorageRefusal
import com.pratham.cloudstorage.offlineHash
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.DirectoryIteratorException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale
import java.util.TreeSet
import java.util.UUID

/**
 * The files of the chosen drive on a Mac or Windows computer, for every part of the node.
 *
 * Two rules hold everywhere:
 *  - **Nothing outside the chosen folder, and nothing under another name.** [locate] is the only way from a path to a
 *    file. It asks the drive for the real path of what it found and wants exactly the path it was asked for. A link, a
 *    Windows junction, `PRIVAT~1` for `Private`, or `PHOTOS` for `Photos` all come back as something else and count as
 *    not there; the role checks in [com.pratham.cloudstorage.StorageAccessPolicy] only ever saw the name that was asked for.
 *  - **A drive that isn't here is an error, never an empty folder or a missing file** ([StorageNotAnsweringException]).
 *    Otherwise a pulled drive could make the Bin forget files that are still on it.
 */
class DriveStorage(
    private val drive: HostedDrive,
    /** Private folder of the app: the Bin's index and the list of unfinished files. */
    dataFolder: File,
) : HostStorage, OfflineStorage, BinStorage {
    val bin = BinStore(File(dataFolder, "bin-index-v1.json"), this, rootKey = { offlineHash(rootId.toByteArray()) })
    private val unfinished = UnfinishedFiles(File(dataFolder, "unfinished-files-v1.txt"))
    private val open = OpenFiles()
    private val pictures = SmallPictures()
    /** Publishing a file and giving something a name happen one at a time, so two never take the same name. */
    private val names = Any()

    // ---- The way to a file ----

    private fun place(): HostedDrive.Place = drive.place() ?: throw StorageNotAnsweringException()
    /**
     * For opening a file. Everything else only needs the drive to be here: while it is being ejected a change that has
     * begun runs to its end, or a file could be in the Bin's folder without the Bin knowing (new requests are refused
     * before they get here).
     */
    private fun accepting(): HostedDrive.Place = place().also { if (!drive.accepting()) throw StorageNotAnsweringException() }

    /** The file or folder at exactly [names], or null when there is none that may be used. */
    private fun locate(names: List<String>, place: HostedDrive.Place = place()): Path? {
        val path = pathFor(names, place) ?: return null
        val real = try { path.toRealPath() }
            catch (_: NoSuchFileException) { place(); return null }
            catch (failure: IOException) {
                place()
                if (Files.isSymbolicLink(path)) return null // A link to itself.
                throw StorageNotAnsweringException().apply { initCause(failure) }
            }
        if (!HostedDrive.sameSpelling(real, path)) return null
        val kind = attributes(path) ?: return null
        // It can go away between two looks at it, as when an unfinished upload is tidied up.
        val here = try { sameVolume(path, place) } catch (_: NoSuchFileException) { place(); return null }
        return if (kind.isSymbolicLink || kind.isOther || !here) null else path
    }

    /** Where [names] would be. Not checked against what is there: use [locate] for that. */
    private fun pathFor(names: List<String>, place: HostedDrive.Place): Path? {
        if (names.any { !DriveNames.canLookUp(it) } || isSystemFolder(names)) return null
        return try { names.fold(place.root) { folder, name -> folder.resolve(name) } } catch (_: InvalidPathException) { null }
    }

    private fun isSystemFolder(names: List<String>) = drive.choice.folder.isEmpty() && names.isNotEmpty() && DriveNames.isSystemFolder(names[0])

    /** Another disk mounted inside the chosen folder is not part of it. On Windows such a place has another real path. */
    private fun sameVolume(path: Path, place: HostedDrive.Place): Boolean =
        DriveNames.onWindows || Files.getAttribute(path, "unix:dev", NOFOLLOW_LINKS) == Files.getAttribute(place.root, "unix:dev", NOFOLLOW_LINKS)

    private fun attributes(path: Path): BasicFileAttributes? =
        try { Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS) } catch (_: NoSuchFileException) { place(); null }

    /** One item as its folder lists it. [kind] is null for an entry the drive names but can't describe, as on a damaged FAT drive. */
    private class Row(val name: String, val kind: BasicFileAttributes?)

    /** What is in the folder at [names]: no links, no system folders, nothing whose name a request couldn't carry. */
    private fun rows(names: List<String>): List<Row> {
        val folder = locate(names)?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) } ?: return emptyList()
        val found = try {
            Files.newDirectoryStream(folder).use { stream ->
                stream.map { path ->
                    val kind = try { Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS) }
                        catch (_: NoSuchFileException) { return@map null }
                        catch (_: IOException) { null }
                    Row(DriveNames.normal(path.fileName.toString()), kind)
                }.filterNotNull()
            }
        } catch (_: NoSuchFileException) { place(); return emptyList() }
          catch (failure: DirectoryIteratorException) { throw StorageNotAnsweringException().apply { initCause(failure) } }
          catch (failure: IOException) { throw StorageNotAnsweringException().apply { initCause(failure) } }
        place() // Pulled out half-way, the list would look complete.
        val all = found.mapTo(HashSet()) { it.name }
        return found.filter { row ->
            row.kind?.let { !it.isSymbolicLink && !it.isOther } != false && DriveNames.canLookUp(row.name) && !isSystemFolder(names + row.name) &&
                DriveNames.companionOf(row.name) !in all && speakable(names + row.name)
        }
    }

    private fun speakable(names: List<String>) = runCatching { CanonicalStoragePath.parse(names.joinToString("/")).segments == names }.getOrDefault(false)

    private fun address(names: List<String>) = ROOT_ID + names.joinToString("/")
    private fun size(kind: BasicFileAttributes?) = if (kind == null || kind.isDirectory) 0L else kind.size()

    // ---- HostStorage ----

    override val rootId: String get() = drive.choice.rootId
    override fun available(): Boolean = drive.accepting()
    override val unavailableCode: String get() = if (drive.state.value == DriveState.FOLDER_MISSING || drive.state.value == DriveState.NOT_ALLOWED) super<HostStorage>.unavailableCode else DRIVE_UNPLUGGED
    override fun root(): HostNode? = if (drive.accepting()) Node(emptyList()) else null

    /** Relative to the drive, so it stays true when the drive comes back elsewhere, and says nothing about this computer. */
    override fun folderId(path: String): String? {
        val names = runCatching { CanonicalStoragePath.parse(path).segments }.getOrNull() ?: return null
        return locate(names)?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) }?.let { address(names) }
    }

    override fun list(folderId: String): List<HostEntry> {
        if (!folderId.startsWith(ROOT_ID)) return emptyList()
        val names = CanonicalStoragePath.parse(folderId.removePrefix(ROOT_ID)).segments
        return rows(names).filter { !DriveNames.isClutter(it.name) }.map { row ->
            val directory = row.kind?.isDirectory == true
            HostEntry(address(names + row.name), row.name, if (directory) null else FileTypes.of(row.name).orEmpty(), directory, size(row.kind),
                row.kind?.lastModifiedTime()?.toMillis() ?: 0L)
        }
    }

    override fun capacity(): HostCapacity = HostCapacity(totalBytes() ?: 0L, availableBytes() ?: 0L)
    override fun availableBytes(): Long? = space { it.usableSpace }
    override fun totalBytes(): Long? = space { it.totalSpace }
    private fun space(read: (java.nio.file.FileStore) -> Long): Long? =
        drive.place()?.let { place -> runCatching { read(Files.getFileStore(place.root)) }.getOrNull() }

    override val makesThumbnails: Boolean get() = true
    override fun mimeTypeForExtension(extension: String): String? = FileTypes.ofExtension(extension)

    private inner class Node(val names: List<String>, private val row: Row? = null) : HostNode {
        private fun kind(): BasicFileAttributes? = if (row != null) row.kind else locate(names)?.let(::attributes)
        override val id: String get() = address(names)
        /** As it was asked for: macOS may keep the same name in another form ([DriveNames.normal]). */
        override val name: String get() = names.lastOrNull() ?: drive.choice.name
        override val isDirectory: Boolean get() = kind()?.isDirectory == true
        override val isFile: Boolean get() = kind()?.isRegularFile == true
        override val size: Long get() = size(kind())
        override val lastModified: Long get() = kind()?.lastModifiedTime()?.toMillis() ?: 0L
        override val mimeType: String? get() = if (isDirectory) null else FileTypes.of(name)
        override fun exists() = locate(names) != null
        override fun canRead() = locate(names)?.let(Files::isReadable) == true
        override fun children(): List<HostNode> = rows(names).map { Node(names + it.name, it) }
        override fun child(name: String): HostNode? = Node(names + name).takeIf { single(name) && it.exists() }
        override fun input(): InputStream? = read(names)
        override fun thumbnail(maxPixels: Int): ByteArray? = if (!isFile) null else pictures.of(id, name, size, lastModified, maxPixels, { locate(names, accepting()) }) { read(names) }
        override fun output(): OutputStream? = locate(names, accepting())?.takeIf { Files.isRegularFile(it, NOFOLLOW_LINKS) }
            ?.let { Written(FileChannel.open(it, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, NOFOLLOW_LINKS)) }
        override fun createFolder(name: String): HostNode? = if (single(name) && makeFolder(names + name)) Node(names + name) else null
        override fun createFile(mimeType: String, name: String): HostNode? {
            if (!single(name)) return null
            val path = freePath(names, name) ?: return null
            return try { Files.createFile(path); Node(names + name).takeIf { it.exists() } } catch (_: FileAlreadyExistsException) { null }
        }
        override fun renameTo(name: String): Boolean = names.isNotEmpty() && single(name) && move(names, names.dropLast(1) + name)
        override fun moveTo(parent: HostNode, folder: HostNode): Boolean {
            val target = (folder as? Node)?.names ?: return false
            if ((parent as? Node)?.names != names.dropLast(1) || names.isEmpty()) return false
            return target.take(names.size) != names && move(names, target + names.last())
        }
        override fun delete(): Boolean = names.isNotEmpty() && locate(names)?.let { deleteTree(it); locate(names) == null } == true
    }

    private fun single(name: String) = name.isNotEmpty() && name != "." && name != ".." && '/' !in name && '\\' !in name

    // ---- Changes ----

    /** The place for a new file or folder [name], or null when the folder is missing, the name can't be used or is taken in any spelling. */
    private fun freePath(parent: List<String>, name: String): Path? {
        val place = place()
        if (!DriveNames.canCreate(name, place.drive.fileSystem) || isSystemFolder(parent + name)) return null
        val folder = locate(parent, place)?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) } ?: return null
        return folder.resolve(name).takeIf { !Files.exists(it, NOFOLLOW_LINKS) }
    }

    private fun makeFolder(names: List<String>): Boolean = synchronized(this.names) {
        val path = freePath(names.dropLast(1), names.last()) ?: return false
        try { Files.createDirectory(path) } catch (_: FileAlreadyExistsException) { return false }
        locate(names) != null
    }

    /** Moves or renames in one step on the drive, never by copying, and never onto something that is there. */
    private fun move(from: List<String>, to: List<String>): Boolean = synchronized(names) {
        val place = place()
        val source = locate(from, place) ?: return false
        val folder = locate(to.dropLast(1), place)?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) } ?: return false
        // A name the item already has may stay as it is; only a new one has to be good everywhere.
        if (from.last() != to.last() && !DriveNames.canCreate(to.last(), place.drive.fileSystem) || isSystemFolder(to)) return false
        val target = folder.resolve(to.last())
        // "photo.jpg" to "Photo.jpg": the drive finds the file itself in the way, and a plain move would do nothing.
        val respelled = from.dropLast(1) == to.dropLast(1) && from.last() != to.last() && Files.exists(target, NOFOLLOW_LINKS) && Files.isSameFile(source, target)
        try {
            if (respelled) Files.move(source, target, StandardCopyOption.ATOMIC_MOVE) else Files.move(source, target)
        } catch (failure: IOException) {
            place()
            NodeLog.w("Drive", "The drive refused a move (${failure::class.simpleName})")
            return false
        }
        syncFolder(folder)
        locate(to) != null
    }

    /** Deletes what is at [path], links themselves and never what they lead to. */
    private fun deleteTree(path: Path) {
        val kind = attributes(path) ?: return
        // A Windows junction says it is a folder; `isOther` tells it apart.
        val folder = kind.isDirectory && !kind.isSymbolicLink && !kind.isOther
        for (attempt in 1..3) {
            if (folder) {
                val inside = try { Files.newDirectoryStream(path).use { it.toList() } } catch (_: NoSuchFileException) { place(); return }
                inside.forEach(::deleteTree)
            }
            try { Files.deleteIfExists(path); return }
            catch (busy: DirectoryNotEmptyException) { if (attempt == 3) throw busy } // Finder just wrote its .DS_Store there.
            catch (denied: java.nio.file.AccessDeniedException) {
                if (attempt == 3 || !DriveNames.onWindows) throw denied
                Files.setAttribute(path, "dos:readonly", false, NOFOLLOW_LINKS)
            }
        }
    }

    /** Asks the drive to keep a new name even if it is pulled out next. Windows writes names at once and has no such call. */
    private fun syncFolder(folder: Path) {
        if (!DriveNames.onWindows) runCatching { FileChannel.open(folder, StandardOpenOption.READ).use { it.force(true) } }
    }

    private fun read(names: List<String>): InputStream? {
        val path = locate(names, accepting())?.takeIf { Files.isRegularFile(it, NOFOLLOW_LINKS) } ?: return null
        val stream = Files.newInputStream(path, StandardOpenOption.READ, NOFOLLOW_LINKS)
        return object : java.io.FilterInputStream(stream) {
            init { open.opened(stream) }
            override fun close() { open.closed(stream); super.close() }
        }
    }

    /** A file being written: closing it waits until the drive really holds the bytes. */
    private inner class Written(private val channel: FileChannel) : OutputStream() {
        init { open.opened(channel) }
        override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            val buffer = java.nio.ByteBuffer.wrap(bytes, offset, length)
            while (buffer.hasRemaining()) channel.write(buffer)
        }
        override fun close() {
            open.closed(channel)
            if (channel.isOpen) channel.use { it.force(true) }
        }
    }

    // ---- ShareStorage and OfflineStorage ----

    private fun entry(names: List<String>, kind: BasicFileAttributes?) = ShareStorage.Entry(
        names.lastOrNull() ?: drive.choice.name, names.joinToString("/"), kind?.isDirectory == true, size(kind), kind?.lastModifiedTime()?.toMillis() ?: 0L,
        // Tells a file from another one put in its place. The drive's own file numbers don't survive being plugged in again.
        identity = kind?.creationTime()?.toMillis()?.let { "created:$it" })

    override fun entry(path: CanonicalStoragePath): ShareStorage.Entry? = locate(path.segments)?.let(::attributes)?.let { entry(path.segments, it) }
    override fun children(path: CanonicalStoragePath): List<ShareStorage.Entry> = rows(path.segments).map { entry(path.segments + it.name, it.kind) }
    override fun input(path: CanonicalStoragePath): InputStream? = read(path.segments)

    override fun refusal(path: CanonicalStoragePath, size: Long): StorageRefusal? {
        val place = place()
        if (path.segments.any { !DriveNames.canCreate(it, place.drive.fileSystem) } || isSystemFolder(path.segments)) return StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE
        place.drive.maxFileBytes?.let { if (size > it) return StorageRefusal.FILE_TOO_BIG_FOR_DRIVE }
        // Every part that exists must be spelled like this: "photos" next to a folder "Photos" can never be made here.
        for (depth in 1..path.segments.size) {
            val names = path.segments.take(depth)
            if (locate(names, place) != null) continue
            if (Files.exists(pathFor(names, place) ?: return StorageRefusal.NAME_NOT_ALLOWED_ON_DRIVE, NOFOLLOW_LINKS)) return StorageRefusal.NAME_DIFFERS_ONLY_IN_CASE
            break
        }
        return availableBytes()?.let { free -> if (size > free) StorageRefusal.DRIVE_FULL else null }
    }

    /**
     * A new file, written under a reserved name nobody is shown and given its real name only when it is complete and on
     * the drive. Pulled out half-way, the drive holds no file that looks finished; [tidyUp] removes the rest later.
     */
    override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload? {
        parent.child(name) // Require exactly one safe child.
        accepting()
        if (freePath(parent.segments, name) == null) return null
        val hidden = parent.segments + (PARTIAL + UUID.randomUUID())
        val identity = drive.choice.rootId + "\n" + hidden.joinToString("/")
        unfinished.add(identity)
        val output = try {
            Written(FileChannel.open(freePath(parent.segments, hidden.last()) ?: throw IOException("No place for the staged file"),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NOFOLLOW_LINKS))
        } catch (failure: Exception) { unfinished.done(identity); throw failure }
        return object : ShareStorage.PendingUpload {
            private var published = false
            override val identity = identity
            override val output: OutputStream = output
            override fun input() = read(hidden)
            override fun commit(): Boolean = commit { true }
            override fun commit(allowed: () -> Boolean): Boolean = synchronized(names) {
                if (!allowed()) throw StorageDeniedException()
                val target = freePath(parent.segments, name) ?: return false
                val source = locate(hidden) ?: return false
                if (!allowed()) throw StorageDeniedException() // The look-up may have taken a while.
                try { Files.move(source, target) } catch (_: FileAlreadyExistsException) { return false }
                published = true
                unfinished.done(identity)
                syncFolder(target.parent)
                // It is on the drive now, so a "no" from here on is an unknown result, never a clean cancellation.
                try { if (!allowed()) throw IOException("Publication requires review") }
                catch (_: Exception) { throw IOException("Publication requires review") }
                locate(parent.segments + name) != null
            }
            override fun abort() {
                runCatching { output.close() }
                if (!published) discard(identity)
            }
        }
    }

    /** Removes a staged file, or leaves it for [tidyUp] when the drive is out. */
    private fun discard(identity: String) {
        val names = identity.substringAfter('\n').split('/')
        val place = drive.place()
        if (place != null) locate(names, place)?.let { Files.deleteIfExists(it) }
        if (place != null && drive.place() != null) unfinished.done(identity) else unfinished.leftBehind(identity)
    }

    override fun discardStaged(identity: String, target: CanonicalStoragePath): Boolean {
        val names = stagedNames(identity) ?: return false
        if (entry(target) != null) return false
        locate(names)?.let { Files.deleteIfExists(it) }
        unfinished.done(identity)
        return locate(names) == null
    }

    /** The hidden file [identity] stands for, if it is one of this drive's. The upload journal keeps these across restarts. */
    private fun stagedNames(identity: String): List<String>? {
        if (identity.substringBefore('\n') != drive.choice.rootId) return null
        val names = runCatching { CanonicalStoragePath.parse(identity.substringAfter('\n')).segments }.getOrNull() ?: return null
        return names.takeIf { it.lastOrNull()?.startsWith(PARTIAL) == true }
    }

    /** Removes what uploads left on this drive when it was pulled out or the app ended. Call when the drive comes online. */
    fun tidyUp() {
        for (identity in unfinished.leftBehind()) {
            val names = stagedNames(identity) ?: continue
            try { locate(names)?.let { Files.deleteIfExists(it) }; unfinished.done(identity) }
            catch (failure: IOException) { NodeLog.w("Drive", "An unfinished file stays for now (${failure::class.simpleName})") }
        }
    }

    /** The file itself, for opening it on this computer or showing it in its folder. Null when it isn't there. */
    fun onThisComputer(path: CanonicalStoragePath): Path? = locate(path.segments)

    override fun mkdir(path: CanonicalStoragePath): Boolean = mkdir(path) {}
    override fun mkdir(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
        beforeMutation()
        require(path.segments.isNotEmpty())
        if (freePath(path.segments.dropLast(1), path.segments.last()) == null) return false
        beforeMutation()
        return makeFolder(path.segments)
    }

    override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath): Boolean = rename(source, destination) {}
    override fun rename(source: CanonicalStoragePath, destination: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean {
        beforeMutation()
        if (source.segments.dropLast(1) != destination.segments.dropLast(1) || entry(destination) != null) return false
        val original = entry(source) ?: return false
        beforeMutation()
        // Look again after the checks: something else may be there by now.
        if (entry(source) != original || entry(destination) != null) throw OfflineConflict()
        beforeMutation()
        return move(source.segments, destination.segments)
    }

    override fun delete(path: CanonicalStoragePath): Boolean = delete(path) {}
    override fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit): Boolean = delete(path, beforeMutation, null)
    /** Every delete goes to the Bin, a change made offline too. */
    override fun delete(path: CanonicalStoragePath, beforeMutation: () -> Unit, principal: StoragePrincipal?): Boolean {
        beforeMutation()
        val original = entry(path) ?: return false
        beforeMutation()
        if (entry(path) != original) throw OfflineConflict()
        beforeMutation()
        return try { bin.moveToBin(path.relative, principal?.profileId, principal?.session?.displayName); true }
            catch (_: BinUnavailableException) { false } catch (_: BinItemNotFoundException) { false }
    }

    // ---- BinStorage ----

    /** The Bin's folder as the drive spells it. A card that was in a phone may have `.Trash` from an older Enablit. */
    private fun binFolder(create: Boolean): List<String>? {
        rows(emptyList()).firstOrNull { it.kind?.isDirectory == true && it.name.lowercase(Locale.ROOT) == BinStore.BIN_FOLDER }?.let { return listOf(it.name) }
        if (!create || !makeFolder(listOf(BinStore.BIN_FOLDER))) return null
        if (DriveNames.onWindows) runCatching { Files.setAttribute(locate(listOf(BinStore.BIN_FOLDER))!!, "dos:hidden", true) }
        return listOf(BinStore.BIN_FOLDER)
    }

    private fun itemFolder(id: String): List<String>? {
        require(BinStore.ID.matches(id))
        return binFolder(false)?.plus(id)?.takeIf { locate(it) != null }
    }

    override fun item(path: CanonicalStoragePath): BinStorage.Item? =
        locate(path.segments)?.let(::attributes)?.let { BinStorage.Item(path.segments.last(), it.isDirectory, size(it)) }

    override fun moveIntoBin(path: CanonicalStoragePath, id: String): Boolean {
        require(BinStore.ID.matches(id) && path.segments.isNotEmpty())
        val folder = binFolder(true)?.plus(id) ?: return false
        if (locate(path.segments) == null || !makeFolder(folder)) return false
        if (move(path.segments, folder + path.segments.last())) return true
        locate(folder)?.let { runCatching { Files.delete(it) } } // Only if it is empty.
        return false
    }

    /** Names a drive that ignores case would take for one another count as taken in any spelling. */
    override fun childNames(parent: CanonicalStoragePath): Set<String>? {
        if (locate(parent.segments)?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) } == null) return null
        return rows(parent.segments).mapTo(TreeSet(String.CASE_INSENSITIVE_ORDER)) { it.name }
    }

    override fun restore(id: String, name: String, parent: CanonicalStoragePath, newName: String): Boolean {
        val item = itemFolder(id)?.plus(name) ?: return false
        if (locate(item) == null) return false
        for (depth in 1..parent.segments.size) {
            val names = parent.segments.take(depth)
            val there = locate(names)
            if (there == null && !makeFolder(names) || there != null && !Files.isDirectory(there, NOFOLLOW_LINKS)) return false
        }
        return move(item, parent.segments + newName)
    }

    override fun erase(id: String): Boolean {
        val folder = itemFolder(id) ?: return true // [itemFolder] throws when the drive isn't here, so this really is "gone".
        try { deleteTree(locate(folder) ?: return true) }
        catch (failure: IOException) { place(); NodeLog.w("Bin", "The drive refused to erase something (${failure::class.simpleName})") }
        return locate(folder) == null
    }

    override fun binFolders(): List<Pair<String, Long>> =
        binFolder(false)?.let(::rows).orEmpty().filter { it.kind?.isDirectory == true }.map { it.name to it.kind!!.lastModifiedTime().toMillis() }

    // ---- Eject ----

    /** Whether every file is closed; waits [millis] for transfers to notice, then closes the rest under them. */
    internal fun closeFiles(millis: Long) = open.closeAll(millis)

    companion object {
        private const val ROOT_ID = "drive:/"
        const val DRIVE_UNPLUGGED = "DRIVE_UNPLUGGED"
        /** Reserved by [com.pratham.cloudstorage.StorageAccessPolicy]: no request can see or name it. */
        private const val PARTIAL = ".partial_share_"
    }
}

/** Files open on the drive, so it can be let go of. */
private class OpenFiles {
    private val files = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<java.io.Closeable, Boolean>())
    @Synchronized fun opened(file: java.io.Closeable) { files += file }
    @Synchronized fun closed(file: java.io.Closeable) { files -= file; (this as Object).notifyAll() }
    fun closeAll(millis: Long) {
        val until = System.nanoTime() + millis * 1_000_000
        val rest = synchronized(this) {
            while (files.isNotEmpty()) {
                val left = (until - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                (this as Object).wait(left)
            }
            files.toList().also { files.clear() }
        }
        rest.forEach { runCatching { it.close() } }
    }
}

/**
 * The hidden files of uploads that have not ended, kept on the computer: after a pulled drive or a crash they are what
 * is left behind, and searching a whole drive for them would take minutes.
 */
private class UnfinishedFiles(private val file: File) {
    private val here = HashSet<String>()
    private fun load(): Set<String> = if (file.isFile) file.readText().split(END).filter { it.isNotBlank() }.toSet() else emptySet()
    private fun save(all: Set<String>) { file.parentFile?.mkdirs(); file.writeText(all.joinToString(END)) }
    @Synchronized fun add(identity: String) { here += identity; save(load() + identity) }
    @Synchronized fun done(identity: String) { here -= identity; load().let { if (identity in it) save(it - identity) } }
    /** Its upload has ended; the file may still be there. */
    @Synchronized fun leftBehind(identity: String) { here -= identity }
    /** Everything no running upload is still writing. */
    @Synchronized fun leftBehind(): List<String> = (load() - here).toList()
    private companion object { const val END = "\n\n" }
}
