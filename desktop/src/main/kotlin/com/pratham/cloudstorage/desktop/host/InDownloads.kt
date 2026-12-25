package com.pratham.cloudstorage.desktop.host

import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.SavedFile
import com.pratham.cloudstorage.desktop.drives.DriveNames
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * A file from another device on its way into [folder]. It has a hidden name until it is whole, and never takes the place of
 * another file. [name] comes from the other device, so only what is safe here is kept of it ([nameHere]).
 */
internal class InDownloads(private val folder: Path, name: String, private val size: Long) : SavedFile {
    private val wanted = nameHere(name)
    private val part = folder.resolve("$HIDDEN${UUID.randomUUID()}$PART")
    private var kept: Path? = null
    override val place: String? get() = kept?.toString()

    override fun open(): OutputStream = try {
        if (!Files.isDirectory(folder)) Files.createDirectories(folder)
        tidy()
        if (size > 0 && Files.getFileStore(folder).usableSpace < size) throw IOException("Not enough room")
        Files.newOutputStream(part, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).also { hide(true) }
    } catch (error: FileSystemException) {
        // How macOS says that the owner didn't allow it.
        throw if (error.reason.orEmpty().contains("not permitted", ignoreCase = true)) AccessDeniedException(null) else error
    }

    override fun keep() {
        hide(false)
        while (true) {
            val target = folder.resolve(ComputerNode.freeName(wanted) { Files.exists(folder.resolve(it), LinkOption.NOFOLLOW_LINKS) })
            if (target.parent != folder) throw IOException("Not in the folder")
            try { Files.move(part, target); kept = target; return } catch (_: FileAlreadyExistsException) { } // Taken just now: the next number.
        }
    }

    override fun drop() { Files.deleteIfExists(part) }

    private fun hide(on: Boolean) { if (DriveNames.onWindows) Files.setAttribute(part, "dos:hidden", on) }

    /** What was left when Enablit or the computer was stopped halfway. Another Enablit may be saving here now, so only what is old. */
    private fun tidy() = try {
        Files.newDirectoryStream(folder, "$HIDDEN*$PART").use { all -> all.filter { Files.getLastModifiedTime(it).toMillis() < System.currentTimeMillis() - 86_400_000L }.forEach(Files::deleteIfExists) }
    } catch (error: IOException) { DebugEventLogger.failure("DOWNLOADS_TIDY", error) }

    companion object {
        const val HIDDEN = ".enablit-"; const val PART = ".part"

        /** [name] as this computer can hold it: no folders, nothing hidden, no letters that make a name read as another one. */
        fun nameHere(name: String, windows: Boolean = DriveNames.onWindows): String {
            val not = if (windows) "<>:\"|?*\\/" else "/:"
            var safe = name.filterNot { it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }.map { if (it.isISOControl() || it in not) '_' else it }.joinToString("").trim()
            if (safe.startsWith(".")) safe = "_" + safe.drop(1)
            if (windows) safe = safe.trimEnd('.', ' ')
            val dot = safe.lastIndexOf('.').takeIf { it > 0 && safe.length - it <= 16 } ?: safe.length
            var stem = safe.take(dot); val ending = safe.drop(dot)
            // Room for a number, and for the letters that take several bytes.
            while ((stem + ending).toByteArray().size > 230) stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
            safe = (stem + ending).ifEmpty { "File" }
            return if (windows && !DriveNames.windowsHolds(safe)) "_$safe" else safe
        }

        /** The copy at [place], if it is still there, whole. */
        fun stillThere(place: String?, size: Long): Path? = place?.let { try { java.nio.file.Paths.get(it) } catch (_: java.nio.file.InvalidPathException) { null } }
            ?.takeIf { Files.isRegularFile(it) && try { Files.size(it) == size } catch (_: IOException) { false } } // Gone or kept back: then it is fetched again.
    }
}
