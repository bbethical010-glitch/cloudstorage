package com.pratham.cloudstorage

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** Store a confirmed incoming download privately without overwriting an existing user file. */
fun persistNativeDownload(source: File, directory: File, expectedBytes: Long): File {
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Download storage unavailable")
    if (expectedBytes >= 0 && source.length() != expectedBytes) throw IOException("Download size mismatch")
    val destination = File.createTempFile("download_", ".bin", directory)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        FileOutputStream(destination).use { output ->
            source.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer); if (read < 0) break
                    output.write(buffer, 0, read); digest.update(buffer, 0, read); count += read
                }
            }
            output.fd.sync()
        }
        if (expectedBytes >= 0 && count != expectedBytes) throw IOException("Download size mismatch")
        val verified = MessageDigest.getInstance("SHA-256")
        destination.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val read = input.read(buffer); if (read < 0) break; verified.update(buffer, 0, read) }
        }
        if (!MessageDigest.isEqual(digest.digest(), verified.digest())) throw IOException("Download readback mismatch")
        return destination
    } catch (failure: Exception) { destination.delete(); throw failure }
}

fun sha256File(file: File): String = file.inputStream().use { TransferIntegrity.sha256Hex(it).second }
