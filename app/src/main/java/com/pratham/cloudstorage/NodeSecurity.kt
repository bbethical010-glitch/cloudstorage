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
    val generation: String,
    /** Stable profile identity; blank is accepted only for legacy test/record construction. */
    val profileId: String = ""
)

data class SecurityProfile(
    val profileId: String,
    val displayName: String,
    val role: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isOwner: Boolean = false,
    val revision: Long = 1,
    val canLogin: Boolean = false
)

class ProfileConflictException : IllegalStateException("Profile changed; refresh before retrying")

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
    private const val STATE_VERSION = 4
    const val SESSION_TTL_MS = 24L * 60L * 60L * 1000L
    const val MAX_INVITE_HOURS = 8760
    private const val ITERATIONS = 120_000
    private val gson = Gson()
    private val random = SecureRandom()
    private val roles = setOf("VIEWER", "EDITOR", "MANAGER", "OWNER")
    // Android SharedPreferences may update memory even when commit fails. Never trust
    // that state after an unsuccessful security write; a successful explicit reset can recover.
    private val failedStores = Collections.newSetFromMap(IdentityHashMap<SharedPreferences, Boolean>())

    private data class State(
        val version: Int = STATE_VERSION,
        val generation: String = UUID.randomUUID().toString(),
        val locallyConfirmed: Boolean = false,
        val sessions: Map<String, SecuritySession> = emptyMap(),
        val invites: Map<String, SecurityInvite> = emptyMap(),
        val profiles: Map<String, SecurityProfile> = emptyMap(),
        val ownerProfileId: String? = null,
        val credentials: Map<String, ProfileCredential> = emptyMap()
    )

    private data class ProfileCredential(val salt: String, val hash: String, val iterations: Int = ITERATIONS)

    /** Nullable fields let v3 auth state migrate without trusting missing profile IDs. */
    private data class PersistedState(
        val version: Int = STATE_VERSION,
        val generation: String? = null,
        val locallyConfirmed: Boolean = false,
        val sessions: Map<String, SecuritySession>? = null,
        val invites: Map<String, SecurityInvite>? = null,
        val profiles: Map<String, SecurityProfile>? = null,
        val ownerProfileId: String? = null,
        val credentials: Map<String, ProfileCredential>? = null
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

    private fun newProfileId(): String = "profile_" + UUID.randomUUID().toString().replace("-", "")

    private fun normalizeDisplayName(value: String): String {
        val normalized = value.trim()
        require(normalized.length in 1..64 && normalized.none { it.isISOControl() }) { "Invalid profile display name" }
        return normalized
    }

    private fun ownerProfile(profileId: String, displayName: String, now: Long = System.currentTimeMillis()): SecurityProfile =
        SecurityProfile(profileId, normalizeDisplayName(displayName), "OWNER", now, now, isOwner = true, canLogin = true)

    private fun state(prefs: SharedPreferences): State {
        check(prefs !in failedStores) { "Authentication storage requires recovery" }
        val encoded = prefs.getString(STATE_KEY, null)
        if (encoded == null) {
            // Old sessions have no shared revocation generation. Retain password credentials,
            // require local confirmation once, and force every client to sign in again.
            val fresh = State()
            commit(prefs, prefs.edit().removeLegacySessions().putString(STATE_KEY, gson.toJson(fresh)))
            return fresh
        }
        require(encoded.length <= 2_000_000) { "Invalid authentication state" }
        val json = strictAuthorizationJson(encoded).asJsonObject
        require(json.has("version") && json.has("generation") && json.has("locallyConfirmed") &&
            json["sessions"]?.isJsonObject == true && json["invites"]?.isJsonObject == true) { "Invalid authentication state" }
        val persisted = gson.fromJson(json, PersistedState::class.java) ?: throw IOException("Invalid authentication state")
        val generation = persisted.generation ?: throw IOException("Invalid authentication state")
        require(generation.length in 1..128) { "Invalid authentication generation" }
        val sessions = persisted.sessions.orEmpty()
        val invites = persisted.invites.orEmpty()
        val profiles = persisted.profiles.orEmpty()
        val credentials = persisted.credentials.orEmpty()

        // Validate old authority BEFORE migration; corrupt input must never become valid state.
        require(sessions.size <= 1024 && invites.size <= 1024) { "Invalid authentication state" }
        require(sessions.all { (hash, record) ->
            record.tokenHash == hash && decode(hash).size == 32 && record.generation == generation &&
                record.role in roles && record.displayName.length in 1..64 && record.createdAt >= 0 &&
                record.expiresAt > record.createdAt && record.expiresAt - record.createdAt <= SESSION_TTL_MS
        }) { "Invalid authentication session" }
        require(invites.all { (code, invite) ->
            invite.code == code && code.matches(Regex("[A-Za-z0-9_-]{32}")) && invite.generation == generation &&
                invite.role in roles && invite.createdAt >= 0 && invite.expiresAt > invite.createdAt &&
                invite.expiresAt - invite.createdAt <= MAX_INVITE_HOURS * 3_600_000L && invite.redemptionLimit > 0 &&
                invite.redemptionCount in 0..invite.redemptionLimit
        }) { "Invalid authentication invitation" }

        if (persisted.version == 3) {
            // v3 sessions were keyed only by token/display name. Invalidate them rather than
            // guessing which stable profile they belonged to; preserve only the local owner.
            val migratedOwner = if (hasAccount(prefs)) {
                val id = newProfileId()
                id to ownerProfile(id, prefs.getString("username", "owner").orEmpty())
            } else null
            val migrated = State(
                generation = UUID.randomUUID().toString(),
                locallyConfirmed = persisted.locallyConfirmed,
                profiles = migratedOwner?.let { mapOf(it.first to it.second) }.orEmpty(),
                ownerProfileId = migratedOwner?.first
            )
            save(prefs, migrated)
            return migrated
        }

        require(persisted.version == STATE_VERSION) { "Unsupported authentication state" }
        require(json["profiles"]?.isJsonObject == true && json["credentials"]?.isJsonObject == true) { "Invalid profile state" }
        require(sessions.size <= 1024 && invites.size <= 1024 && profiles.size <= 1024) { "Invalid authentication state" }
        require(profiles.all { (id, profile) ->
            profile.profileId == id && id.matches(Regex("profile_[a-f0-9]{32}")) &&
                profile.displayName.length in 1..64 && profile.displayName.none { it.isISOControl() } &&
                profile.role in roles && profile.createdAt >= 0 && profile.updatedAt >= profile.createdAt &&
                profile.isOwner == (id == persisted.ownerProfileId) && profile.revision > 0 &&
                (!profile.isOwner || profile.role == "OWNER") &&
                profile.canLogin == (profile.isOwner || credentials.containsKey(id))
        }) { "Invalid profile metadata" }
        require(credentials.all { (id, credential) ->
            profiles.containsKey(id) && !profiles.getValue(id).isOwner && credential.iterations == ITERATIONS &&
                decode(credential.salt).size == 32 && decode(credential.hash).size == 32
        }) { "Invalid profile credentials" }
        require((persisted.ownerProfileId == null || profiles[persisted.ownerProfileId]?.isOwner == true) &&
            (!persisted.locallyConfirmed || persisted.ownerProfileId != null)) { "Invalid owner profile" }
        require(sessions.all { (hash, record) ->
            record.tokenHash == hash && decode(hash).size == 32 && record.generation == generation &&
                record.profileId.matches(Regex("profile_[a-f0-9]{32}")) && profiles.containsKey(record.profileId) &&
                profiles[record.profileId]?.role == record.role && profiles[record.profileId]?.displayName == record.displayName &&
                record.role in roles && record.displayName.length in 1..64 && record.createdAt >= 0 &&
                record.expiresAt > record.createdAt && record.expiresAt - record.createdAt <= SESSION_TTL_MS
        }) { "Invalid authentication session" }
        require(invites.all { (code, invite) ->
            invite.code == code && code.matches(Regex("[A-Za-z0-9_-]{32}")) && invite.generation == generation &&
                invite.role in roles && invite.createdAt >= 0 && invite.expiresAt > invite.createdAt &&
                invite.expiresAt - invite.createdAt <= MAX_INVITE_HOURS * 3_600_000L && invite.redemptionLimit > 0 &&
                invite.redemptionCount in 0..invite.redemptionLimit
        }) { "Invalid authentication invitation" }
        return State(STATE_VERSION, generation, persisted.locallyConfirmed, sessions, invites, profiles, persisted.ownerProfileId, credentials)
    }

    private fun save(prefs: SharedPreferences, state: State) {
        val encoded = gson.toJson(state)
        check(encoded.length <= 2_000_000) { "Authentication capacity reached" }
        commit(prefs, prefs.edit().removeLegacySessions().putString(STATE_KEY, encoded))
    }

    private fun currentOrFreshState(prefs: SharedPreferences): State =
        if (prefs.contains(STATE_KEY)) state(prefs) else State()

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
        require(password.length in 8..1024) { "Use a password of 8–1024 characters" }
    }

    /** Local native call only; never exposed through an HTTP signup handler. */
    @Synchronized fun establishLocalOwner(prefs: SharedPreferences, username: String, password: String) {
        require(!canServe(prefs)) { "Owner already established" }
        if (hasAccount(prefs)) {
            require(verifyPasswordAndUpgradeIfNeeded(prefs, username, password)) { "Existing owner credentials did not match" }
            val current = state(prefs)
            val ownerId = current.ownerProfileId ?: newProfileId()
            val owner = current.profiles[ownerId]?.copy(
                displayName = normalizeDisplayName(username), updatedAt = System.currentTimeMillis(), role = "OWNER", isOwner = true
            ) ?: ownerProfile(ownerId, username)
            save(prefs, current.copy(locallyConfirmed = true, profiles = current.profiles + (ownerId to owner), ownerProfileId = ownerId))
        } else {
            storePassword(prefs, username, password)
        }
    }

    /** Credential replacement commits password + new generation + empty sessions/invites together. */
    @Synchronized fun storePassword(prefs: SharedPreferences, username: String, password: String) {
        validateCredentials(username, password)
        val salt = randomBytes(32)
        val hash = pbkdf2(password, salt, ITERATIONS)
        val current = currentOrFreshState(prefs)
        val ownerId = current.ownerProfileId ?: newProfileId()
        val owner = current.profiles[ownerId]?.copy(
            displayName = normalizeDisplayName(username), updatedAt = System.currentTimeMillis(), role = "OWNER", isOwner = true
        ) ?: ownerProfile(ownerId, username)
        val next = current.copy(
            generation = UUID.randomUUID().toString(), locallyConfirmed = true,
            sessions = emptyMap(), invites = emptyMap(), profiles = current.profiles + (ownerId to owner), ownerProfileId = ownerId
        )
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

    /** Verify the locally configured owner credentials without issuing an owner session. */
    @Synchronized fun verifyOwnerCredentials(prefs: SharedPreferences, username: String, password: String): Boolean =
        canServe(prefs) && verifyPasswordAndUpgradeIfNeeded(prefs, username, password)

    @Synchronized fun login(prefs: SharedPreferences, username: String, password: String, now: Long = System.currentTimeMillis()): String? {
        if (!canServe(prefs) || password.length !in 8..1024) return null
        val current = state(prefs)
        val loginName = username.trim()
        // Owner credentials keep their original namespace. Stable profile IDs remain
        // usable for older clients; human usernames resolve only to one login account.
        val isOwnerName = loginName.equals(getStoredUsername(prefs), ignoreCase = true)
        val profile = if (isOwnerName) null else current.profiles[loginName]
            ?: current.profiles.values.filter {
                !it.isOwner && it.canLogin && it.displayName.equals(loginName, ignoreCase = true)
            }.singleOrNull()
        if (profile != null && !profile.isOwner) {
            val credential = current.credentials[profile.profileId] ?: return null
            if (!MessageDigest.isEqual(pbkdf2(password, decode(credential.salt), credential.iterations), decode(credential.hash))) return null
            return issueRoleSessionInternal(prefs, profile.role, profile.displayName, null, now, profile.profileId)
        }
        if (!verifyPasswordAndUpgradeIfNeeded(prefs, if (profile?.isOwner == true) getStoredUsername(prefs)!! else username, password)) return null
        return issueRoleSessionInternal(prefs, "OWNER", getStoredUsername(prefs)!!, null, now, state(prefs).ownerProfileId)
    }

    @Synchronized fun issueSessionToken(prefs: SharedPreferences): String =
        issueRoleSessionInternal(prefs, "OWNER", getStoredUsername(prefs).orEmpty(), null, profileId = state(prefs).ownerProfileId)

    @Synchronized fun isValidSessionToken(prefs: SharedPreferences, token: String?): Boolean =
        sessionStatus(prefs, token) is SessionStatus.Valid

    @Synchronized fun issueRoleSessionForContext(
        prefs: SharedPreferences,
        role: String,
        displayName: String,
        existingToken: String? = null,
        now: Long = System.currentTimeMillis()
    ): String = issueRoleSessionInternal(prefs, role, displayName, existingToken, now)

    @Synchronized private fun issueRoleSessionInternal(
        prefs: SharedPreferences, role: String, displayName: String, existingToken: String?, now: Long = System.currentTimeMillis(), profileId: String? = null
    ): String {
        check(canServe(prefs)) { "Local owner setup required" }
        require(role in roles) { "Unknown role" }
        if (existingToken != null) {
            val existing = sessionStatus(prefs, existingToken, now)
            require(existing is SessionStatus.Valid && existing.record.role == role) { "Cannot reissue or elevate a session" }
            return existingToken // Reauthentication does not change role, identity or expiry.
        }
        val current = state(prefs)
        check(profileId != null || current.profiles.size < 1024) { "Too many profiles" }
        val safeName = normalizeDisplayName(displayName.trim().take(64).ifBlank { "Guest" })
        val authoritativeProfileId = profileId ?: if (role == "OWNER") current.ownerProfileId else null
        val profile = authoritativeProfileId?.let { id ->
            current.profiles[id]?.also { require(it.role == role) { "Profile role does not match session role" } }
                ?: throw IllegalArgumentException("Unknown profile")
        } ?: SecurityProfile(newProfileId(), safeName, role, now, now)
        val sessions = current.sessions.filterValues { it.expiresAt > now }.toMutableMap()
        check(sessions.size < 1024) { "Too many active sessions" }
        val token = encode(randomBytes(32))
        val hash = hashToken(token)
        sessions[hash] = SecuritySession(hash, profile.role, now, now + SESSION_TTL_MS, profile.displayName, current.generation, profile.profileId)
        save(prefs, current.copy(sessions = sessions, profiles = current.profiles + (profile.profileId to profile)))
        return token
    }

    @Synchronized fun sessionStatus(prefs: SharedPreferences, token: String?, now: Long = System.currentTimeMillis()): SessionStatus {
        if (token.isNullOrBlank() || token.length > 4096 || !canServe(prefs)) return SessionStatus.Invalid
        return runCatching {
            val current = state(prefs)
            val hash = hashToken(token)
            val record = current.sessions[hash] ?: return SessionStatus.Invalid
            if (record.tokenHash != hash || record.generation != current.generation || record.role !in roles ||
                record.profileId.isBlank() || current.profiles[record.profileId]?.role != record.role ||
                current.profiles[record.profileId]?.displayName != record.displayName || record.displayName.isBlank() ||
                record.createdAt > now || record.expiresAt <= record.createdAt ||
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

    @Synchronized fun listProfiles(prefs: SharedPreferences): List<SecurityProfile> {
        check(canServe(prefs)) { "Profile authority unavailable" }
        return state(prefs).profiles.values.sortedWith(compareBy<SecurityProfile> { !it.isOwner }.thenBy { it.createdAt })
    }

    private fun profileCredential(password: String): ProfileCredential {
        require(password.length in 8..1024) { "Use a password of 8–1024 characters" }
        val salt = randomBytes(32)
        return ProfileCredential(encode(salt), encode(pbkdf2(password, salt, ITERATIONS)))
    }

    private fun requireAvailableLoginName(prefs: SharedPreferences, name: String, excluding: String? = null) {
        require(!name.startsWith("profile_", ignoreCase = true) &&
            !name.equals(getStoredUsername(prefs), ignoreCase = true) &&
            state(prefs).profiles.values.none {
                it.profileId != excluding && it.canLogin && it.displayName.equals(name, ignoreCase = true)
            }) { "Username is already in use or reserved. Choose another username." }
    }

    @Synchronized fun createProfile(prefs: SharedPreferences, displayName: String, role: String, password: String, now: Long = System.currentTimeMillis()): SecurityProfile {
        check(canServe(prefs)) { "Local owner setup required" }
        require(role in roles - "OWNER") { "Only the local owner profile may have OWNER role" }
        val current = state(prefs)
        check(current.profiles.size < 1024) { "Too many profiles" }
        val name = normalizeDisplayName(displayName)
        requireAvailableLoginName(prefs, name)
        val profile = SecurityProfile(newProfileId(), name, role, now, now, canLogin = true)
        val credential = profileCredential(password)
        save(prefs, current.copy(profiles = current.profiles + (profile.profileId to profile), credentials = current.credentials + (profile.profileId to credential)))
        return profile
    }

    @Synchronized fun updateProfile(
        prefs: SharedPreferences, profileId: String, displayName: String? = null, role: String? = null,
        now: Long = System.currentTimeMillis(), password: String? = null, expectedRevision: Long? = null
    ): SecurityProfile? {
        check(canServe(prefs)) { "Local owner setup required" }
        val current = state(prefs)
        val existing = current.profiles[profileId] ?: return null
        if (expectedRevision != null && expectedRevision != existing.revision) throw ProfileConflictException()
        if (existing.isOwner) {
            require(role == null || role == "OWNER") { "Owner role cannot be changed remotely" }
            require(displayName == null || normalizeDisplayName(displayName) == existing.displayName) { "Owner profile is managed locally" }
            require(password == null) { "Owner credentials are managed locally" }
            return existing
        }
        val updated = existing.copy(
            displayName = displayName?.let(::normalizeDisplayName) ?: existing.displayName,
            role = role?.also { require(it in roles - "OWNER") { "Invalid profile role" } } ?: existing.role,
            updatedAt = maxOf(now, existing.updatedAt), revision = Math.addExact(existing.revision, 1),
            canLogin = existing.canLogin || password != null
        )
        if (updated.canLogin) requireAvailableLoginName(prefs, updated.displayName, profileId)
        // A changed role/name revokes every existing session for that profile. The next
        // authenticated flow must issue a session from the updated authoritative record.
        val credentials = password?.let { current.credentials + (profileId to profileCredential(it)) } ?: current.credentials
        save(prefs, current.copy(profiles = current.profiles + (profileId to updated), credentials = credentials,
            sessions = current.sessions.filterValues { it.profileId != profileId }))
        return updated
    }

    @Synchronized fun deleteProfile(prefs: SharedPreferences, profileId: String, expectedRevision: Long? = null): Boolean {
        check(canServe(prefs)) { "Local owner setup required" }
        val current = state(prefs)
        val profile = current.profiles[profileId] ?: return false
        if (expectedRevision != null && expectedRevision != profile.revision) throw ProfileConflictException()
        require(!profile.isOwner) { "Cannot delete owner profile" }
        save(prefs, current.copy(profiles = current.profiles - profileId, credentials = current.credentials - profileId,
            sessions = current.sessions.filterValues { it.profileId != profileId }))
        return true
    }

    @Synchronized fun createInvite(prefs: SharedPreferences, role: String, expiryHours: Int = 24, now: Long = System.currentTimeMillis()): SecurityInvite {
        check(canServe(prefs)) { "Local owner setup required" }
        require(role in roles - "OWNER") { "Invitations cannot grant the OWNER role" } // S15: one local owner only
        val current = state(prefs)
        val invites = current.invites.filterValues { it.expiresAt > now }.toMutableMap()
        check(invites.size < 1024) { "Too many active invitations" }
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(24))
        val invite = SecurityInvite(code, role, now, now + expiryHours.coerceIn(1, MAX_INVITE_HOURS) * 3_600_000L,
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

    @Synchronized fun redeemInvite(
        prefs: SharedPreferences,
        code: String,
        displayName: String,
        username: String,
        password: String,
        now: Long = System.currentTimeMillis()
    ): Pair<String, String>? {
        if (!canServe(prefs)) return null
        val current = state(prefs)
        val invite = current.invites[code] ?: return null
        if (invite.role !in roles - "OWNER" || invite.generation != current.generation || invite.expiresAt <= now || invite.redemptionCount >= invite.redemptionLimit) return null
        if (!verifyOwnerCredentials(prefs, username, password)) return null
        val sessions = current.sessions.filterValues { it.expiresAt > now }.toMutableMap()
        check(sessions.size < 1024) { "Too many active sessions" }
        check(current.profiles.size < 1024) { "Too many profiles" }
        val profile = SecurityProfile(newProfileId(), normalizeDisplayName(displayName.trim().take(64).ifBlank { "Guest" }), invite.role, now, now)
        val token = encode(randomBytes(32))
        val hash = hashToken(token)
        sessions[hash] = SecuritySession(hash, profile.role, now, now + SESSION_TTL_MS, profile.displayName, current.generation, profile.profileId)
        save(prefs, current.copy(
            sessions = sessions,
            profiles = current.profiles + (profile.profileId to profile),
            invites = current.invites + (code to invite.copy(redemptionCount = invite.redemptionCount + 1))
        ))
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
