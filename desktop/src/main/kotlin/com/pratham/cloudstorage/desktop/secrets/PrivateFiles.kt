package com.pratham.cloudstorage.desktop.secrets

import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions

/** Files only this computer account may read. On Windows the folder under `%LOCALAPPDATA%` passes that on by itself. */
internal object PrivateFiles {
    fun folder(path: Path) {
        val onlyOwner = PosixFilePermissions.fromString("rwx------")
        if (!posix(path)) { Files.createDirectories(path); return }
        path.toAbsolutePath().parent?.let(Files::createDirectories)
        try { Files.createDirectory(path, PosixFilePermissions.asFileAttribute(onlyOwner)) } catch (_: FileAlreadyExistsException) {}
        if (Files.getPosixFilePermissions(path) != onlyOwner) Files.setPosixFilePermissions(path, onlyOwner)
    }

    /** All of [bytes] or none: written beside [file], onto the disk, then put in its place. Throws when that fails. */
    fun write(file: Path, bytes: ByteArray, replace: Boolean) {
        // Private from the start: Java gives temporary files 0600 where the system has such permissions.
        val fresh = Files.createTempFile(file.parent, "." + file.fileName, ".new")
        try {
            FileChannel.open(fresh, StandardOpenOption.WRITE).use { out ->
                val left = java.nio.ByteBuffer.wrap(bytes)
                while (left.hasRemaining()) out.write(left)
                out.force(true)
            }
            // Without REPLACE a move onto an existing file fails, so nothing is ever overwritten by mistake.
            if (replace) patiently { Files.move(fresh, file, StandardCopyOption.ATOMIC_MOVE) } else Files.move(fresh, file)
            // So the new name survives a power cut too. Windows has no such call for folders.
            if (posix(file)) runCatching { FileChannel.open(file.parent, StandardOpenOption.READ).use { it.force(true) } }
        } finally {
            Files.deleteIfExists(fresh)
        }
    }

    /** What [write] left in [folder] when Enablit was killed halfway: it may hold accounts. */
    fun removeLeftovers(folder: Path) = Files.newDirectoryStream(folder, ".*.new").use { it.forEach(Files::delete) }

    /** On Windows a virus scanner or backup may hold a file for a moment. */
    private fun patiently(move: () -> Unit) {
        repeat(5) { attempt ->
            try { return move() } catch (error: FileSystemException) { if (posix(null)) throw error; Thread.sleep(40L * (attempt + 1)) }
        }
        move()
    }

    private fun posix(path: Path?) = "posix" in (path?.fileSystem ?: java.nio.file.FileSystems.getDefault()).supportedFileAttributeViews()
}
