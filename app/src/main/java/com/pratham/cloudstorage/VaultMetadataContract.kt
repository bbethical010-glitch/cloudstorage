package com.pratham.cloudstorage

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64

/** Versioned, non-secret vault metadata shared by the Android host and browser. */
object VaultMetadataContract {
    const val FORMAT = "easy-storage-vault"
    const val VERSION = 1
    const val KDF_VERSION = 1
    const val KDF_ALGORITHM = "PBKDF2-HMAC-SHA-256"
    const val MIN_ITERATIONS = 600_000
    const val MAX_ITERATIONS = 1_500_000
    const val SALT_BYTES = 16
    const val MIN_VERIFIER_BYTES = 34
    const val METADATA_FILE = ".VaultCryptoSettings"
    const val MAX_METADATA_BYTES = 64 * 1024

    enum class State { UNCONFIGURED, CONFIGURED, LEGACY_DATA_PRESENT, CORRUPT }

    data class Validated(val json: JsonObject, val canonical: String)

    fun validate(raw: String): Validated {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_METADATA_BYTES) { "Vault metadata is too large" }
        val root = JsonParser.parseString(raw).asJsonObject
        require(root.keySet() == setOf("format", "version", "kdf", "verifier")) { "Unexpected vault metadata fields" }
        require(root["format"]?.isJsonPrimitive == true && root["format"].asString == FORMAT)
        require(root["version"]?.isJsonPrimitive == true && root["version"].asInt == VERSION)
        val kdf = root["kdf"].asJsonObject
        require(kdf.keySet() == setOf("version", "algorithm", "iterations", "salt")) { "Invalid vault KDF fields" }
        require(kdf["version"]?.isJsonPrimitive == true && kdf["version"].asInt == KDF_VERSION)
        require(kdf["algorithm"]?.isJsonPrimitive == true && kdf["algorithm"].asString == KDF_ALGORITHM)
        val iterations = kdf["iterations"]?.asLong ?: error("Invalid vault KDF iterations")
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS)
        val salt = decodeUrl(kdf["salt"]?.asString.orEmpty())
        require(salt.size == SALT_BYTES)
        val verifier = decodeUrl(root["verifier"]?.asString.orEmpty())
        require(verifier.size >= MIN_VERIFIER_BYTES)
        return Validated(root, root.toString())
    }

    private fun decodeUrl(raw: String): ByteArray {
        require(raw.isNotBlank() && raw.matches(Regex("[A-Za-z0-9_-]+")))
        return Base64.getUrlDecoder().decode(raw)
    }
}
