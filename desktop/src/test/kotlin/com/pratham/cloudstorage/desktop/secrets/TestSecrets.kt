package com.pratham.cloudstorage.desktop.secrets

import java.nio.file.Files
import java.nio.file.Path

/** A key store that fails on demand, the way a locked Keychain or a file from another account does. */
internal class TestSecret : SecretSlot {
    var stored: ByteArray? = null
    var refuses = false
    var refusesDelete = false
    var reads = 0
    private fun refuse(): Nothing = throw KeyUnavailable(KeyUnavailable.Reason.REFUSED, "refused")
    override fun read(): ByteArray? { reads++; if (refuses) refuse(); return stored?.copyOf() }
    override fun create(secret: ByteArray) { if (refuses || stored != null) refuse(); stored = secret.copyOf() }
    override fun delete() { if (refusesDelete) refuse(); stored = null }
}

internal fun filesIn(folder: Path): List<Path> = Files.walk(folder).use { all -> all.filter { Files.isRegularFile(it) }.toList() }
