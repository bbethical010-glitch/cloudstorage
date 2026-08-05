package com.pratham.cloudstorage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Simple Profile manager storing profiles in .profiles.json at the SAF root.
 * Uses PBKDF2 with the same parameters as NodeSecurity for password hashing.
 */
class ProfileManager(private val context: Context, private val rootUri: Uri) {
    private val gson = Gson()
    private val fileName = ".profiles.json"
    private val lock = Any()

    data class UserProfile(
        val profileId: String,
        var displayName: String,
        var role: String,
        var passwordHash: String,
        var salt: String,
        val createdAt: Long,
        var isOwner: Boolean = false
    )

    private fun getRootDoc(): DocumentFile? = DocumentFile.fromTreeUri(context, rootUri)

    private fun readProfilesFile(): MutableMap<String, UserProfile> {
        synchronized(lock) {
            val root = getRootDoc() ?: return mutableMapOf()
            val file = root.findFile(fileName) ?: return mutableMapOf()
            try {
                context.contentResolver.openInputStream(file.uri)?.use { input ->
                    val bytes = input.readBytes()
                    val json = String(bytes, StandardCharsets.UTF_8)
                    if (json.isBlank()) return mutableMapOf()
                    val type = object : TypeToken<MutableMap<String, UserProfile>>() {}.type
                    val map: MutableMap<String, UserProfile> = gson.fromJson(json, type) ?: mutableMapOf()
                    return map
                }
            } catch (e: Exception) {
                Log.w("ProfileManager", "Failed to read profiles file: ${e.message}")
            }
            return mutableMapOf()
        }
    }

    private fun writeProfilesFile(map: Map<String, UserProfile>) {
        synchronized(lock) {
            val root = getRootDoc() ?: throw java.io.IOException("Storage root not available")
            var file = root.findFile(fileName)
            val json = gson.toJson(map)
            try {
                if (file == null) {
                    file = root.createFile("application/json", fileName)
                }
                if (file == null) throw java.io.IOException("Failed to create profiles file")
                context.contentResolver.openOutputStream(file.uri, "w")?.use { out ->
                    out.write(json.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
            } catch (e: Exception) {
                throw java.io.IOException("Failed to write profiles file: ${e.message}")
            }
        }
    }

    // PBKDF2 parameters match NodeSecurity: HmacSHA256, 120_000 iterations, 256-bit key, 32-byte salt
    private val algorithm = "PBKDF2WithHmacSHA256"
    private val iterations = 120_000
    private val keyLength = 256
    private val saltBytes = 32

    private fun randomSalt(): ByteArray = ByteArray(saltBytes).also { SecureRandom().nextBytes(it) }

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int = this.iterations, keyLenBits: Int = keyLength): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, keyLenBits)
        val skf = SecretKeyFactory.getInstance(algorithm)
        return skf.generateSecret(spec).encoded
    }

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun fromB64(s: String): ByteArray = Base64.getDecoder().decode(s)

    fun listProfilesPublic(): List<Map<String, Any>> {
        val map = readProfilesFile()
        return map.values.map { p ->
            mapOf(
                "profileId" to p.profileId,
                "displayName" to p.displayName,
                "role" to p.role,
                "createdAt" to p.createdAt,
                "isOwner" to p.isOwner
            )
        }
    }

    fun createProfile(displayName: String, role: String, password: String, makeOwner: Boolean = false): UserProfile {
        val map = readProfilesFile()
        if (makeOwner) {
            // ensure no other owner
            val existingOwner = map.values.find { it.isOwner }
            if (existingOwner != null) throw IllegalStateException("Owner already exists: ${existingOwner.profileId}")
        }
        val id = UUID.randomUUID().toString()
        val salt = randomSalt()
        val hash = pbkdf2(password, salt)
        val profile = UserProfile(
            profileId = id,
            displayName = displayName,
            role = role,
            passwordHash = b64(hash),
            salt = b64(salt),
            createdAt = System.currentTimeMillis(),
            isOwner = makeOwner
        )
        map[id] = profile
        writeProfilesFile(map)
        return profile
    }

    fun updateProfile(profileId: String, displayName: String?, role: String?): UserProfile? {
        val map = readProfilesFile()
        val p = map[profileId] ?: return null
        if (!displayName.isNullOrBlank()) p.displayName = displayName
        if (!role.isNullOrBlank()) p.role = role
        writeProfilesFile(map)
        return p
    }

    fun changePassword(profileId: String, newPassword: String): Boolean {
        val map = readProfilesFile()
        val p = map[profileId] ?: return false
        val salt = randomSalt()
        val hash = pbkdf2(newPassword, salt)
        p.salt = b64(salt)
        p.passwordHash = b64(hash)
        writeProfilesFile(map)
        return true
    }

    fun deleteProfile(profileId: String): Boolean {
        val map = readProfilesFile()
        val p = map[profileId] ?: return false
        if (p.isOwner) throw IllegalStateException("Cannot delete owner profile")
        map.remove(profileId)
        writeProfilesFile(map)
        return true
    }

    fun authenticate(profileId: String, password: String): UserProfile? {
        val map = readProfilesFile()
        val p = map[profileId] ?: return null
        val salt = try { fromB64(p.salt) } catch (_: Exception) { return null }
        val expected = try { fromB64(p.passwordHash) } catch (_: Exception) { return null }
        val got = pbkdf2(password, salt)
        if (java.security.MessageDigest.isEqual(got, expected)) return p
        return null
    }

    fun getProfile(profileId: String): UserProfile? = readProfilesFile()[profileId]
}
