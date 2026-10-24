package com.pratham.cloudstorage

import java.security.MessageDigest
import java.util.Base64

/**
 * The integrity metadata understood by native transfer producers and relay
 * responses.  Hashes are intentionally hex encoded at the application
 * boundary so they can be persisted and compared without retaining bytes.
 */
object TransferIntegrity {
    private val sha256Pattern = Regex("[a-fA-F0-9]{64}")

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun sha256Hex(input: java.io.InputStream, bufferSize: Int = 64 * 1024): Pair<Long, String> {
        require(bufferSize > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(bufferSize)
        var count = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            digest.update(buffer, 0, read)
            count += read
        }
        return count to digest.digest().toHex()
    }

    fun normalizeHash(value: String?): String? = value
        ?.trim()
        ?.takeIf { sha256Pattern.matches(it) }
        ?.lowercase()

    /** Supports the explicit SHA-256 header used by the native contract and RFC 9530 Digest. */
    fun expectedHash(headers: Map<String, String>): String? {
        val explicit = headers.entries.firstOrNull { it.key.equals("X-Content-SHA256", true) }
            ?.value
            ?.let(::normalizeHash)
        if (explicit != null) return explicit

        val digest = headers.entries.firstOrNull { it.key.equals("Digest", true) }?.value.orEmpty()
        val encoded = digest.split(',')
            .firstOrNull { it.trim().startsWith("sha-256=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.trim()
            ?.trim(':')
            ?: return null
        return runCatching { Base64.getDecoder().decode(encoded).toHex() }.getOrNull()
    }

    fun validate(
        expectedBytes: Long,
        actualBytes: Long,
        expectedHash: String?,
        actualHash: String?,
        responseStatus: Int? = null
    ): String? {
        if (responseStatus != null && responseStatus !in 200..299) return "HTTP_STATUS_REJECTED"
        if (expectedBytes >= 0 && actualBytes != expectedBytes) return "LENGTH_MISMATCH"
        val normalizedExpected = normalizeHash(expectedHash)
        if (normalizedExpected != null && normalizeHash(actualHash) != normalizedExpected) return "HASH_MISMATCH"
        if (normalizedExpected != null && actualHash == null) return "HASH_UNAVAILABLE"
        return null
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
