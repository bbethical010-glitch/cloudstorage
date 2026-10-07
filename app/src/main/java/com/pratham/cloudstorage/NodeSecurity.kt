package com.pratham.cloudstorage

import android.content.SharedPreferences
import com.google.gson.Gson
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class SecuritySession(
    val tokenHash: String,
    val role: String,
    val createdAt: Long,
    val expiresAt: Long,
    val displayName: String,
    val generation: String
)

data class SecurityInvite(
    val code: String,
    val role: String,
    val createdAt: Long,
    val expiresAt: Long,
    val redemptionLimit: Int,
    val redemptionCount: Int = 0,
    val generation: String
) {
    val isSingleUse: Boolean get() = redemptionLimit == 1
}

/** One authority for all owner/role sessions; no independent in-memory session cache. */
object NodeSecurity {
    const val PREFS_NAME = "NodeAuthSettings"
    internal const val STATE_KEY = "auth_state_v3"
    const val SESSION_TTL_MS = 24L * 60L * 60L * 1000L
    private const val ITERATIONS = 120_000
    private val gson = Gson()
    private val random = SecureRandom()
    private val roles = setOf("VIEWER", "EDITOR", "MANAGER", "OWNER")
    // Android SharedPreferences may update memory even when commit fails. Never trust
    // that state after an unsuccessful security write; a successful explicit reset can recover.
    private val failedStores = Collections.newSetFromMap(IdentityHashMap<SharedPreferences, Boolean>())

    private data class State(
        val version: Int = 3,
        val generation: String = UUID.randomUUID().toString(),
        val locallyConfirmed: Boolean = false,
        val sessions: Map<String, SecuritySession> = emptyMap(),
        val invites: Map<String, SecurityInvite> = emptyMap()
    )

    sealed class SessionStatus {
        data class Valid(val record: SecuritySession) : SessionStatus()
        object Expired : SessionStatus()
        object Invalid : SessionStatus()
    }

    private fun commit(prefs: SharedPreferences, edit: SharedPreferences.Editor) {
        if (!edit.commit()) {
            failedStores.add(prefs)
            throw IOException("Authentication state could not be saved")
        }
    }

    private fun SharedPreferences.Editor.removeLegacySessions(): SharedPreferences.Editor =
        remove("active_token").remove("active_token_hash").remove("active_token_expires_at").remove("role_sessions")

    private fun state(prefs: SharedPreferences): State {
        check(prefs !in failedStores) { "Authentication storage requires recovery" }
        val encoded = prefs.getString(STATE_KEY, null)
        if (encoded == null) {
            // Old sessions have no shared revocation generation. Retain password credentials,
            // require local confirmation once, and force every client to sign in again.
            val migrated = State()
            commit(prefs, prefs.edit().removeLegacySessions().putString(STATE_KEY, gson.toJson(migrated)))
            return migrated
        }
        require(encoded.length <= 2_000_000) { "Invalid authentication state" }
        val loaded = gson.fromJson(encoded, State::class.java) ?: throw IOException("Invalid authentication state")
        require(loaded.version == 3 && loaded.generation.length in 1..128) { "Unsupported authentication state" }
        require(loaded.sessions.size <= 1024 && loaded.invites.size <= 1024) { "Invalid authentication state" }
        require(loaded.sessions.all { (hash, record) ->
            record.tokenHash == hash && decode(hash).size == 32 && record.generation == loaded.generation &&
                record.role in roles && record.displayName.length in 1..64 && record.createdAt >= 0 &&
                record.expiresAt > record.createdAt && record.expiresAt - record.createdAt <= SESSION_TTL_MS
        }) { "Invalid authentication session" }
        require(loaded.invites.all { (code, invite) ->
            invite.code == code && code.matches(Regex("[A-Za-z0-9_-]{32}")) && invite.generation == loaded.generation &&
                invite.role in roles && invite.createdAt >= 0 && invite.expiresAt > invite.createdAt &&
                invite.expiresAt - invite.createdAt <= 168L * 3_600_000L && invite.redemptionLimit > 0 &&
                invite.redemptionCount in 0..invite.redemptionLimit
        }) { "Invalid authentication invitation" }
        return loaded
    }

    private fun save(prefs: SharedPreferences, state: State) =
        commit(prefs, prefs.edit().removeLegacySessions().putString(STATE_KEY, gson.toJson(state)))

    @Synchronized fun prepare(prefs: SharedPreferences) { state(prefs) }

    @Synchronized fun hasAccount(prefs: SharedPreferences): Boolean = runCatching {
        val username = prefs.getString("username", null)
        val hash = prefs.getString("password_hash", null)?.let(::decode)
        val version = prefs.getInt("password_hash_version", 1)
        !username.isNullOrBlank() && hash?.size == 32 && (version == 1 ||
            (version == 2 && prefs.getString("password_salt", null)?.let(::decode)?.size == 32 &&
                prefs.getInt("password_hash_iterations", ITERATIONS) in 60_000..1_000_000))
    }.getOrDefault(false)

    @Synchronized fun canServe(prefs: SharedPreferences): Boolean = runCatching {
        hasAccount(prefs) && state(prefs).locallyConfirmed
    }.getOrDefault(false)

    @Synchronized fun ownerGeneration(prefs: SharedPreferences): String? =
        if (canServe(prefs)) state(prefs).generation else null

    /** Used to serialize listener/tunnel start against local credential replacement. */
    @Synchronized fun withOwnerGeneration(prefs: SharedPreferences, generation: String, start: () -> Unit): Boolean {
        if (ownerGeneration(prefs) != generation) return false
        start()
        return true
    }

    @Synchronized fun getStoredUsername(prefs: SharedPreferences): String? = prefs.getString("username", null)

    private fun validateCredentials(username: String, password: String) {
        require(username.trim().length in 1..64 && username.none { it.isISOControl() }) { "Enter a username (1–64 characters)" }
        require(password.length in 12..1024) { "Use a password of 12–1024 characters" }
    }

    /** Local native call only; never exposed through an HTTP signup handler. */
    @Synchronized fun establishLocalOwner(prefs: SharedPreferences, username: String, password: String) {
        require(!canServe(prefs)) { "Owner already established" }
        if (hasAccount(prefs)) {
            require(verifyPasswordAndUpgradeIfNeeded(prefs, username, password)) { "Existing owner credentials did not match" }
            save(prefs, state(prefs).copy(locallyConfirmed = true))
        } else {
            storePassword(prefs, username, password)
        }
    }

    /** Credential replacement commits password + new generation + empty sessions/invites together. */
    @Synchronized fun storePassword(prefs: SharedPreferences, username: String, password: String) {
        validateCredentials(username, password)
        val salt = randomBytes(32)
        val hash = pbkdf2(password, salt, ITERATIONS)
        val next = State(locallyConfirmed = true)
        commit(prefs, prefs.edit()
            .putString("username", username.trim().lowercase(Locale.ROOT))
            .putString("password_salt", encode(salt)).putString("password_hash", encode(hash))
            .putInt("password_hash_version", 2).putInt("password_hash_iterations", ITERATIONS)
            .putBoolean("guest_access_enabled", false)
            .removeLegacySessions().putString(STATE_KEY, gson.toJson(next)))
        failedStores.remove(prefs)
        // Local setup/replacement is not a remote login: do not create an unused session
        // or introduce a second write after the atomic credential/revocation commit.
    }

    @Synchronized fun replaceLocalPassword(prefs: SharedPreferences, currentPassword: String, newPassword: String) {
        val username = getStoredUsername(prefs) ?: throw IllegalStateException("No owner configured")
        require(verifyPasswordAndUpgradeIfNeeded(prefs, username, currentPassword)) { "Current password did not match" }
        storePassword(prefs, username, newPassword)
    }

    @Synchronized fun verifyPasswordAndUpgradeIfNeeded(prefs: SharedPreferences, username: String, password: String): Boolean {
        if (!hasAccount(prefs) || password.length > 1024 || username.trim().lowercase(Locale.ROOT) != getStoredUsername(prefs)?.lowercase(Locale.ROOT)) return false
        return runCatching {
            val version = prefs.getInt("password_hash_version", 1)
            val stored = decode(prefs.getString("password_hash", "")!!)
            val verified = if (version == 1) {
                MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(password.toByteArray()), stored)
            } else {
                val salt = decode(prefs.getString("password_salt", "")!!)
                MessageDigest.isEqual(pbkdf2(password, salt, prefs.getInt("password_hash_iterations", ITERATIONS)), stored)
            }
            if (verified && version == 1) {
                val salt = randomBytes(32)
                commit(prefs, prefs.edit().putString("password_salt", encode(salt))
                    .putString("password_hash", encode(pbkdf2(password, salt, ITERATIONS)))
                    .putInt("password_hash_version", 2).putInt("password_hash_iterations", ITERATIONS))
            }
            verified
        }.getOrDefault(false)
    }

    @Synchronized fun login(prefs: SharedPreferences, username: String, password: String, now: Long = System.currentTimeMillis()): String? {
        if (!canServe(prefs) || !verifyPasswordAndUpgradeIfNeeded(prefs, username, password)) return null
        return issueRoleSessionInternal(prefs, "OWNER", getStoredUsername(prefs)!!, null, now)
    }

    @Synchronized fun issueSessionToken(prefs: SharedPreferences): String =
        issueRoleSessionInternal(prefs, "OWNER", getStoredUsername(prefs).orEmpty(), null)

    @Synchronized fun isValidSessionToken(prefs: SharedPreferences, token: String?): Boolean =
        sessionStatus(prefs, token) is SessionStatus.Valid

    @Synchronized fun issueRoleSessionForContext(
        prefs: SharedPreferences,
        role: String,
        displayName: String,
        existingToken: String? = null,
        now: Long = System.currentTimeMillis()
    ): String = issueRoleSessionInternal(prefs, role, displayName, existingToken, now)

    @Synchronized private fun issueRoleSessionInternal(prefs: SharedPreferences, role: String, displayName: String, existingToken: String?, now: Long = System.currentTimeMillis()): String {
        check(canServe(prefs)) { "Local owner setup required" }
        require(role in roles) { "Unknown role" }
        if (existingToken != null) {
            val existing = sessionStatus(prefs, existingToken, now)
            require(existing is SessionStatus.Valid && existing.record.role == role) { "Cannot reissue or elevate a session" }
            return existingToken // Reauthentication does not change role, identity or expiry.
        }
        val current = state(prefs)
        val sessions = current.sessions.filterValues { it.expiresAt > now }.toMutableMap()
        check(sessions.size < 1024) { "Too many active sessions" }
        val token = encode(randomBytes(32))
        val hash = hashToken(token)
        sessions[hash] = SecuritySession(hash, role, now, now + SESSION_TTL_MS, displayName.trim().take(64).ifBlank { "Guest" }, current.generation)
        save(prefs, current.copy(sessions = sessions))
        return token
    }

    @Synchronized fun sessionStatus(prefs: SharedPreferences, token: String?, now: Long = System.currentTimeMillis()): SessionStatus {
        if (token.isNullOrBlank() || token.length > 4096 || !canServe(prefs)) return SessionStatus.Invalid
        return runCatching {
            val current = state(prefs)
            val hash = hashToken(token)
            val record = current.sessions[hash] ?: return SessionStatus.Invalid
            if (record.tokenHash != hash || record.generation != current.generation || record.role !in roles ||
                record.displayName.isBlank() || record.createdAt > now || record.expiresAt <= record.createdAt ||
                record.expiresAt - record.createdAt > SESSION_TTL_MS) return SessionStatus.Invalid
            if (record.expiresAt <= now) SessionStatus.Expired else SessionStatus.Valid(record)
        }.getOrDefault(SessionStatus.Invalid)
    }

    /** Recheck the caller under the same lock as an owner/session-scoped mutation. */
    @Synchronized fun <T> withSession(
        prefs: SharedPreferences, token: String?, requiredRole: String? = null,
        now: Long = System.currentTimeMillis(), action: (SecuritySession) -> T
    ): T? {
        val valid = sessionStatus(prefs, token, now) as? SessionStatus.Valid ?: return null
        if (requiredRole != null && valid.record.role != requiredRole) return null
        return action(valid.record)
    }

    @Synchronized fun logout(prefs: SharedPreferences, token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val current = state(prefs)
        val hash = hashToken(token)
        if (!current.sessions.containsKey(hash)) return false
        save(prefs, current.copy(sessions = current.sessions - hash))
        return true
    }

    @Synchronized fun clearSession(prefs: SharedPreferences) {
        val current = state(prefs)
        save(prefs, current.copy(generation = UUID.randomUUID().toString(), sessions = emptyMap(), invites = emptyMap()))
    }

    @Synchronized fun resetLocalOwner(prefs: SharedPreferences) {
        commit(prefs, prefs.edit().removeLegacySessions()
            .remove(STATE_KEY).remove("username").remove("password_hash")
            .remove("password_salt").remove("password_hash_version")
            .remove("password_hash_iterations").remove("guest_access_enabled"))
        failedStores.remove(prefs)
    }

    /** Derived capabilities (e.g. media previews) never outlive their authoritative session. */
    @Synchronized fun isSessionHashValid(prefs: SharedPreferences, hash: String, now: Long = System.currentTimeMillis()): Boolean = runCatching {
        if (!canServe(prefs)) return false
        val record = state(prefs).sessions[hash] ?: return false
        record.createdAt <= now && record.expiresAt > now
    }.getOrDefault(false)

    @Synchronized fun sessionByHash(prefs: SharedPreferences, hash: String, now: Long = System.currentTimeMillis()): SecuritySession? =
        if (isSessionHashValid(prefs, hash, now)) state(prefs).sessions[hash] else null

    @Synchronized fun sessionCount(prefs: SharedPreferences): Int =
        if (canServe(prefs)) state(prefs).sessions.values.count { it.createdAt <= System.currentTimeMillis() && it.expiresAt > System.currentTimeMillis() } else 0

    @Synchronized fun createInvite(prefs: SharedPreferences, role: String, expiryHours: Int = 24, now: Long = System.currentTimeMillis()): SecurityInvite {
        check(canServe(prefs)) { "Local owner setup required" }
        require(role in roles)
        val current = state(prefs)
        val invites = current.invites.filterValues { it.expiresAt > now }.toMutableMap()
        check(invites.size < 1024) { "Too many active invitations" }
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(24))
        val invite = SecurityInvite(code, role, now, now + expiryHours.coerceIn(1, 168) * 3_600_000L,
            if (role in setOf("OWNER", "MANAGER")) 1 else Int.MAX_VALUE, generation = current.generation)
        invites[code] = invite
        save(prefs, current.copy(invites = invites))
        return invite
    }

    @Synchronized private fun listInvitesInternal(prefs: SharedPreferences, now: Long = System.currentTimeMillis()): List<SecurityInvite> =
        if (!canServe(prefs)) emptyList() else state(prefs).let { current ->
            current.invites.values.filter { it.generation == current.generation && it.expiresAt > now && it.role in roles }
        }

    @Synchronized fun listInvites(prefs: SharedPreferences, now: Long = System.currentTimeMillis()): List<SecurityInvite> =
        listInvitesInternal(prefs, now)

    @Synchronized fun findInvite(prefs: SharedPreferences, code: String): SecurityInvite? =
        if (!canServe(prefs)) null else state(prefs).invites[code]

    @Synchronized fun revokeInvite(prefs: SharedPreferences, code: String): Boolean {
        val current = state(prefs)
        if (!current.invites.containsKey(code)) return false
        save(prefs, current.copy(invites = current.invites - code))
        return true
    }

    @Synchronized fun redeemInvite(prefs: SharedPreferences, code: String, displayName: String, now: Long = System.currentTimeMillis()): Pair<String, String>? {
        if (!canServe(prefs)) return null
        val current = state(prefs)
        val invite = current.invites[code] ?: return null
        if (invite.role !in roles || invite.generation != current.generation || invite.expiresAt <= now || invite.redemptionCount >= invite.redemptionLimit) return null
        val sessions = current.sessions.filterValues { it.expiresAt > now }.toMutableMap()
        check(sessions.size < 1024) { "Too many active sessions" }
        val token = encode(randomBytes(32))
        val hash = hashToken(token)
        sessions[hash] = SecuritySession(hash, invite.role, now, now + SESSION_TTL_MS, displayName.trim().take(64).ifBlank { "Guest" }, current.generation)
        save(prefs, current.copy(sessions = sessions, invites = current.invites + (code to invite.copy(redemptionCount = invite.redemptionCount + 1))))
        return token to invite.role
    }

    fun hashToken(token: String): String = encode(MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))
    private fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun decode(value: String) = Base64.getDecoder().decode(value)
    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
}
