package com.pratham.cloudstorage

import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Centralized node credential/session helpers.
 * Kept Android-framework-light so Activity, Service, and BootReceiver can share behavior.
 */
object NodeSecurity {
    const val PREFS_NAME = "NodeAuthSettings"
    private const val PASSWORD_HASH_VERSION = 2
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PASSWORD_KEY_BITS = 256
    private const val SALT_BYTES = 32
    private const val SESSION_TTL_MS = 24L * 60L * 60L * 1000L

    fun hasAccount(prefs: SharedPreferences): Boolean = prefs.contains("password_hash")

    fun storePassword(prefs: SharedPreferences, username: String, password: String): String {
        val salt = randomBytes(SALT_BYTES)
        val hash = pbkdf2(password, salt, PBKDF2_ITERATIONS)
        val token = newSessionToken()
        prefs.edit()
            .putString("username", username.trim().lowercase())
            .putString("password_salt", b64(salt))
            .putString("password_hash", b64(hash))
            .putInt("password_hash_version", PASSWORD_HASH_VERSION)
            .putInt("password_hash_iterations", PBKDF2_ITERATIONS)
            .putString("password_plain_b64", b64(password.toByteArray(Charsets.UTF_8)))
            .remove("active_token")
            .putString("active_token_hash", hashToken(token))
            .putLong("active_token_expires_at", System.currentTimeMillis() + SESSION_TTL_MS)
            .apply()
        return token
    }

    fun getStoredUsername(prefs: SharedPreferences): String? {
        return prefs.getString("username", null)
    }

    fun getStoredPasswordPlain(prefs: SharedPreferences): String? {
        val b64 = prefs.getString("password_plain_b64", null) ?: return null
        return try {
            String(fromB64(b64), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    fun verifyPasswordAndUpgradeIfNeeded(prefs: SharedPreferences, username: String, password: String): Boolean {
        val existingUsername = prefs.getString("username", null) ?: return false
        if (username.trim().lowercase() != existingUsername.lowercase()) return false

        val storedHash = prefs.getString("password_hash", null) ?: return false
        val version = prefs.getInt("password_hash_version", 1)
        val verified = if (version >= PASSWORD_HASH_VERSION) {
            val salt = prefs.getString("password_salt", null)?.let(::fromB64) ?: return false
            val iterations = prefs.getInt("password_hash_iterations", PBKDF2_ITERATIONS).coerceAtLeast(60_000)
            constantTimeEquals(b64(pbkdf2(password, salt, iterations)), storedHash)
        } else {
            // Legacy migration path for existing SHA-256 accounts.
            val legacyHash = b64(MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8)))
            constantTimeEquals(legacyHash, storedHash)
        }

        if (verified && version < PASSWORD_HASH_VERSION) {
            storePassword(prefs, existingUsername, password)
        }
        return verified
    }

    fun issueSessionToken(prefs: SharedPreferences): String {
        val token = newSessionToken()
        prefs.edit()
            .remove("active_token")
            .putString("active_token_hash", hashToken(token))
            .putLong("active_token_expires_at", System.currentTimeMillis() + SESSION_TTL_MS)
            .apply()
        return token
    }

    fun clearSession(prefs: SharedPreferences) {
        prefs.edit()
            .remove("active_token")
            .remove("active_token_hash")
            .remove("active_token_expires_at")
            .apply()
    }

    fun isValidSessionToken(prefs: SharedPreferences, token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val expiresAt = prefs.getLong("active_token_expires_at", 0L)
        if (expiresAt <= System.currentTimeMillis()) {
            clearSession(prefs)
            return false
        }

        val storedHash = prefs.getString("active_token_hash", null)
        if (!storedHash.isNullOrBlank()) {
            return constantTimeEquals(hashToken(token), storedHash)
        }

        // One-time compatibility with old plaintext token sessions.
        val legacyToken = prefs.getString("active_token", null)
        val matchesLegacy = !legacyToken.isNullOrBlank() && constantTimeEquals(token, legacyToken)
        if (matchesLegacy) {
            prefs.edit()
                .remove("active_token")
                .putString("active_token_hash", hashToken(token))
                .putLong("active_token_expires_at", System.currentTimeMillis() + SESSION_TTL_MS)
                .apply()
        }
        return matchesLegacy
    }

    fun hashToken(token: String): String = b64(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))

    private fun newSessionToken(): String = b64(randomBytes(32))

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, PASSWORD_KEY_BITS)
        return SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
    }

    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun fromB64(value: String): ByteArray = Base64.getDecoder().decode(value)

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }
}
