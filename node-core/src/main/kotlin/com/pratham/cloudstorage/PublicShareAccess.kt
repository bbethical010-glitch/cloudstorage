package com.pratham.cloudstorage

import com.google.gson.Gson
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PublicShareStateUnavailableException(cause: Throwable? = null) : IllegalStateException("Public share state is unavailable", cause)

/** Public capabilities with optional durable share metadata.
 * Principals must come from a freshly validated NodeSecurity session, never request headers.
 * No session lookup is required for public access: creator logout does not revoke a share.
 */
class PublicShareAccess(
    private val ownerGeneration: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val limits: Limits = Limits(),
    private val persistence: Persistence? = null,
    private val authorityId: () -> String? = ownerGeneration
) {
    interface Persistence {
        fun load(): PersistedState?
        fun save(state: PersistedState)
        fun clear()
    }

    data class PersistedState(
        val version: Int = 1,
        val ownerGeneration: String,
        val authorityId: String? = null,
        val shares: List<PersistedShare>
    )

    data class PersistedShare(
        val token: String,
        val creatorSessionHash: String,
        val creatorRole: String,
        val creatorProfileId: String,
        val path: String,
        val isDirectory: Boolean,
        val permission: String,
        val passwordProtected: Boolean,
        val createdAt: Long,
        val expiresAt: Long,
        val verifierSalt: String? = null,
        val verifierHash: String? = null
    )

    /** SharedPreferences persistence stores only capability metadata and password verifier bytes.
     * Bearer grants remain deliberately process-memory-only and must be reissued after restart.
     */
    class SharedPreferencesPersistence(
        private val preferences: KeyValueStore,
        private val key: String = PERSISTENCE_KEY
    ) : Persistence {
        private val gson = Gson()

        override fun load(): PersistedState? = preferences.getString(key, null)?.let {
            gson.fromJson(it, PersistedState::class.java)
        }

        override fun save(state: PersistedState) {
            check(preferences.edit().putString(key, gson.toJson(state)).commit()) {
                "Public share state could not be saved"
            }
        }

        override fun clear() {
            check(preferences.edit().remove(key).commit()) {
                "Public share state could not be cleared"
            }
        }
    }

    data class Limits(
        val maxShares: Int = 1024,
        val maxGrants: Int = 4096,
        val maxGrantsPerShare: Int = 16,
        val failuresPerShare: Int = 5,
        val failuresGlobal: Int = 50,
        val failureWindowMs: Long = 60_000L
    ) {
        init {
            require(maxShares in 1..1024 && maxGrants in 1..4096 && maxGrantsPerShare in 1..64)
            require(failuresPerShare in 1..100 && failuresGlobal in 1..1000 && failureWindowMs in 1..3_600_000L)
        }
    }

    data class Principal(
        val ownerGeneration: String,
        val sessionHash: String,
        val role: String,
        val profileId: String,
        val expiresAt: Long
    ) {
        companion object {
            fun fromSession(session: SecuritySession): Principal = Principal(
                session.generation, session.tokenHash, session.role, StorageAccessPolicy.profileId(session), session.expiresAt
            )
        }
    }

    enum class Permission { READ_ONLY, READ_WRITE }
    enum class Operation { LIST, DOWNLOAD, UPLOAD }
    enum class Error(val httpStatus: Int) {
        INVALID_REQUEST(400), PERMISSION_DENIED(403), SHARE_PATH_OUT_OF_SCOPE(403),
        SHARE_PASSWORD_REQUIRED(401), SHARE_PASSWORD_INVALID(401), SHARE_GONE(410),
        SHARE_RATE_LIMITED(429), SHARE_CAPACITY_REACHED(429), OWNER_UNAVAILABLE(503)
    }
    sealed class Result<out T> {
        data class Allowed<T>(val value: T) : Result<T>()
        data class Denied(val error: Error, val retryAfterSeconds: Long? = null) : Result<Nothing>()
    }
    data class Share(
        val token: String,
        val ownerGeneration: String,
        val creatorSessionHash: String,
        val creatorRole: String,
        val creatorProfileId: String,
        val path: CanonicalStoragePath,
        val isDirectory: Boolean,
        val permission: Permission,
        val passwordProtected: Boolean,
        val createdAt: Long,
        val expiresAt: Long
    )
    /** Only [authorize] makes these. */
    class Access internal constructor(val share: Share, val path: CanonicalStoragePath, internal val operation: Operation)
    data class Grant(val accessToken: String, val expiresAt: Long)
    data class Usage(val shares: Int, val grants: Int)

    private class PasswordVerifier(val salt: ByteArray, val hash: ByteArray)
    private class Window(var start: Long, var failures: Int = 0)
    private class Record(val share: Share, val verifier: PasswordVerifier?, val failures: Window)
    private class GrantRecord(val shareToken: String, val generation: String, val expiresAt: Long)
    private val random = SecureRandom()
    private val shares = LinkedHashMap<String, Record>()
    // Store grant hashes rather than bearer credentials. Neither passwords nor grants are logged.
    private val grants = LinkedHashMap<String, GrantRecord>()
    private var generation: String? = null
    private var persistedAuthorityId: String? = null
    private var initialized = false
    private var unavailable = false
    private var globalFailures = Window(clock())

    companion object {
        const val GRANT_TTL_MS = 15L * 60L * 1000L
        const val MAX_EXPIRY_HOURS = 720
        const val PASSWORD_MIN_LENGTH = 8
        const val PASSWORD_MAX_LENGTH = 1024
        const val PERSISTENCE_KEY = "public_share_state_v1"
        private const val PBKDF2_ITERATIONS = 120_000
        private val TOKEN_PATTERN = Regex("[A-Za-z0-9_-]{43}")
    }

    private fun synchronizeGeneration(now: Long): String? {
        if (unavailable) throw PublicShareStateUnavailableException()
        val current = ownerGeneration()
        val currentAuthority = authorityId()
        if (current == null || currentAuthority == null) {
            shares.clear()
            grants.clear()
            globalFailures = Window(now)
            generation = null
            persistedAuthorityId = null
            initialized = false
            return null
        }
        if (!initialized || current != generation || currentAuthority != persistedAuthorityId) {
            shares.clear()
            grants.clear()
            globalFailures = Window(now)
            generation = current
            persistedAuthorityId = currentAuthority
            initialized = true
            restore(current, currentAuthority, now)
            persist(current, currentAuthority)
        }
        val beforeShares = shares.size
        shares.entries.removeAll { it.value.share.expiresAt <= now }
        grants.entries.removeAll { it.value.expiresAt <= now || it.value.shareToken !in shares }
        if (beforeShares != shares.size) persist(current, currentAuthority)
        return current
    }

    private fun restore(current: String, currentAuthority: String, now: Long) {
        val state = try { persistence?.load() } catch (failure: Exception) {
            unavailable = true
            shares.clear()
            grants.clear()
            throw PublicShareStateUnavailableException(failure)
        } ?: return
        // A valid state from another owner generation, node identity, or SAF
        // root is stale and is replaced by an empty state. It is never reused.
        if (state.version != 1 || state.ownerGeneration != current || state.authorityId != currentAuthority) return
        val restored = try {
            require(state.shares.size <= limits.maxShares)
            val records = state.shares.map { raw -> restoreRecord(raw, current, now) ?: error("invalid persisted share") }
                .associateBy { it.share.token }
            require(records.size == state.shares.size && records.keys.all(TOKEN_PATTERN::matches))
            records
        } catch (failure: Exception) {
            unavailable = true
            shares.clear()
            grants.clear()
            throw PublicShareStateUnavailableException(failure)
        }
        shares.putAll(restored)
    }

    private fun restoreRecord(raw: PersistedShare, current: String, now: Long): Record? = runCatching {
        require(TOKEN_PATTERN.matches(raw.token))
        require(raw.creatorSessionHash.isNotBlank() && raw.creatorSessionHash.length <= 256)
        require(raw.creatorRole in setOf("OWNER", "MANAGER"))
        require(raw.creatorProfileId.isNotBlank() && raw.creatorProfileId.length <= 256)
        require(raw.createdAt >= 0 && raw.expiresAt > raw.createdAt &&
            raw.expiresAt - raw.createdAt <= MAX_EXPIRY_HOURS * 3_600_000L)
        val path = CanonicalStoragePath.parse(raw.path)
        val permission = Permission.valueOf(raw.permission)
        val salt = raw.verifierSalt?.let { Base64.getDecoder().decode(it) }
        val hash = raw.verifierHash?.let { Base64.getDecoder().decode(it) }
        require(raw.passwordProtected == (salt != null && hash != null))
        if (raw.passwordProtected) require(salt!!.size == 32 && hash!!.size == 32)
        val share = Share(raw.token, current, raw.creatorSessionHash, raw.creatorRole, raw.creatorProfileId,
            path, raw.isDirectory, permission, raw.passwordProtected, raw.createdAt, raw.expiresAt)
        Record(share, if (raw.passwordProtected) PasswordVerifier(salt!!, hash!!) else null, Window(now))
    }.getOrNull()

    private fun persist(current: String?, currentAuthority: String? = current?.let { authorityId() }) {
        val store = persistence ?: return
        try {
            require(!current.isNullOrBlank() && !currentAuthority.isNullOrBlank())
            store.save(PersistedState(
                ownerGeneration = current,
                authorityId = currentAuthority,
                shares = shares.values.map { record ->
                    val verifier = record.verifier
                    PersistedShare(
                        token = record.share.token,
                        creatorSessionHash = record.share.creatorSessionHash,
                        creatorRole = record.share.creatorRole,
                        creatorProfileId = record.share.creatorProfileId,
                        path = record.share.path.relative,
                        isDirectory = record.share.isDirectory,
                        permission = record.share.permission.name,
                        passwordProtected = record.share.passwordProtected,
                        createdAt = record.share.createdAt,
                        expiresAt = record.share.expiresAt,
                        verifierSalt = verifier?.salt?.let { Base64.getEncoder().encodeToString(it) },
                        verifierHash = verifier?.hash?.let { Base64.getEncoder().encodeToString(it) }
                    )
                }
            ))
        } catch (failure: Exception) {
            unavailable = true
            shares.clear()
            grants.clear()
            throw PublicShareStateUnavailableException(failure)
        }
    }

    private fun validPrincipal(principal: Principal, current: String, now: Long): Boolean =
        principal.ownerGeneration == current && principal.expiresAt > now &&
            principal.sessionHash.isNotBlank() && principal.sessionHash.length <= 256 &&
            principal.profileId.isNotBlank() && principal.profileId.length <= 256 &&
            principal.role in setOf("OWNER", "MANAGER")

    /** Public capabilities never inherit OWNER's cross-profile private-storage override.
     * Recheck every descendant, even for a share of the storage root.
     */
    private fun publicPathAllowed(role: String, profileId: String, path: CanonicalStoragePath): Boolean {
        if (role !in setOf("OWNER", "MANAGER") || !StorageAccessPolicy.canAccess("MANAGER", profileId, path.relative)) return false
        return path.segments.withIndex().all { (index, segment) ->
            segment.lowercase(Locale.ROOT) !in setOf("private", "workspace") ||
                path.segments.getOrNull(index + 1) == profileId
        }
    }

    /** Take the share monitor before a caller's NodeSecurity session transaction. All public
     * operations already use share -> NodeSecurity ordering via ownerGeneration; the reverse
     * ordering deadlocks a concurrent create against an authorize/download request.
     */
    @Synchronized fun <T> managementTransaction(block: () -> T): T = block()

    @Synchronized fun create(
        principal: Principal,
        path: CanonicalStoragePath,
        isDirectory: Boolean,
        permission: Permission = Permission.READ_ONLY,
        expiresInHours: Int = 24,
        passwordProtected: Boolean = false,
        password: String? = null
    ): Result<Share> {
        val now = clock()
        val current = synchronizeGeneration(now) ?: return Result.Denied(Error.OWNER_UNAVAILABLE)
        if (!validPrincipal(principal, current, now)) return Result.Denied(Error.PERMISSION_DENIED)
        if (expiresInHours !in 1..MAX_EXPIRY_HOURS || now < 0 ||
            now > Long.MAX_VALUE - MAX_EXPIRY_HOURS * 3_600_000L ||
            (passwordProtected && (password.isNullOrBlank() || password.length !in PASSWORD_MIN_LENGTH..PASSWORD_MAX_LENGTH)) ||
            (!passwordProtected && password != null)) return Result.Denied(Error.INVALID_REQUEST)
        // Own a copy, not a caller's mutable segments list.
        val scope = CanonicalStoragePath.parse(path.relative)
        if (!publicPathAllowed(principal.role, principal.profileId, scope)) return Result.Denied(Error.SHARE_PATH_OUT_OF_SCOPE)
        if (shares.size >= limits.maxShares) return Result.Denied(Error.SHARE_CAPACITY_REACHED)
        val verifier = if (passwordProtected) {
            val salt = randomBytes(32)
            PasswordVerifier(salt, derive(password!!, salt))
        } else null
        val token = uniqueToken { it in shares }
        val share = Share(token, current, principal.sessionHash, principal.role, principal.profileId,
            scope, isDirectory, permission, passwordProtected, now, now + expiresInHours * 3_600_000L)
        shares[token] = Record(share, verifier, Window(now))
        runCatching { persist(current) }.getOrElse { return Result.Denied(Error.OWNER_UNAVAILABLE) }
        return Result.Allowed(snapshot(share))
    }

    // CanonicalStoragePath exposes a List. Defensive copies keep caller mutation of returned
    // metadata from widening the authority's privately held canonical scope.
    private fun snapshot(share: Share): Share = share.copy(path = CanonicalStoragePath.parse(share.path.relative))

    @Synchronized fun list(principal: Principal): Result<List<Share>> {
        val now = clock()
        val current = synchronizeGeneration(now) ?: return Result.Denied(Error.OWNER_UNAVAILABLE)
        if (!validPrincipal(principal, current, now)) return Result.Denied(Error.PERMISSION_DENIED)
        return Result.Allowed(shares.values.map { it.share }.filter { canManage(principal, it) }.map(::snapshot))
    }

    private fun canManage(principal: Principal, share: Share): Boolean = principal.role == "OWNER" ||
        (principal.role == "MANAGER" && share.creatorRole == "MANAGER" &&
            principal.sessionHash == share.creatorSessionHash && principal.profileId == share.creatorProfileId)

    @Synchronized fun revoke(principal: Principal, token: String): Result<Boolean> {
        val now = clock()
        val current = synchronizeGeneration(now) ?: return Result.Denied(Error.OWNER_UNAVAILABLE)
        if (!validPrincipal(principal, current, now)) return Result.Denied(Error.PERMISSION_DENIED)
        if (!TOKEN_PATTERN.matches(token)) return Result.Denied(Error.INVALID_REQUEST)
        val record = shares[token] ?: return Result.Denied(Error.SHARE_GONE)
        if (!canManage(principal, record.share)) return Result.Denied(Error.PERMISSION_DENIED)
        shares.remove(token)
        grants.entries.removeAll { it.value.shareToken == token }
        runCatching { persist(current) }.getOrElse { return Result.Denied(Error.OWNER_UNAVAILABLE) }
        return Result.Allowed(true)
    }

    private fun resetWindow(window: Window, now: Long) {
        if (now < window.start || now - window.start >= limits.failureWindowMs) {
            window.start = now
            window.failures = 0
        }
    }
    private fun rateDenial(record: Record?, now: Long): Result.Denied? {
        resetWindow(globalFailures, now)
        record?.let { resetWindow(it.failures, now) }
        val blocked = listOfNotNull(globalFailures.takeIf { it.failures >= limits.failuresGlobal },
            record?.failures?.takeIf { it.failures >= limits.failuresPerShare })
        if (blocked.isEmpty()) return null
        val waitMs = blocked.maxOf { it.start + limits.failureWindowMs - now }
        return Result.Denied(Error.SHARE_RATE_LIMITED, (waitMs + 999) / 1000)
    }
    private fun failedAttempt(record: Record?) {
        globalFailures.failures++
        record?.failures?.let { it.failures++ }
    }

    @Synchronized fun unlock(token: String, password: String?): Result<Grant> {
        val now = clock()
        synchronizeGeneration(now)
        val record = shares[token]
        rateDenial(record, now)?.let { return it }
        if (record == null) {
            failedAttempt(null)
            return Result.Denied(Error.SHARE_GONE)
        }
        val verifier = record.verifier ?: return Result.Denied(Error.INVALID_REQUEST)
        if (password.isNullOrBlank() || password.length > PASSWORD_MAX_LENGTH ||
            !MessageDigest.isEqual(derive(password, verifier.salt), verifier.hash)) {
            failedAttempt(record)
            return Result.Denied(Error.SHARE_PASSWORD_INVALID)
        }
        if (grants.size >= limits.maxGrants || grants.values.count { it.shareToken == token } >= limits.maxGrantsPerShare)
            return Result.Denied(Error.SHARE_CAPACITY_REACHED)
        val accessToken = uniqueToken { hashToken(it) in grants }
        val expiry = minOf(now + GRANT_TTL_MS, record.share.expiresAt)
        grants[hashToken(accessToken)] = GrantRecord(token, record.share.ownerGeneration, expiry)
        return Result.Allowed(Grant(accessToken, expiry))
    }

    /** requestedPath is storage-relative, not relative to the share. Call before any SAF I/O.
     * UPLOAD authorizes the destination file (directory-share descendants only). Parent must also
     * validate the filename, authorize the parent with LIST, and enforce its body-size/I/O policy.
     */
    @Synchronized fun authorize(
        token: String,
        operation: Operation,
        requestedPath: String? = null,
        accessToken: String? = null
    ): Result<Access> {
        val now = clock()
        synchronizeGeneration(now)
        val record = shares[token] ?: return Result.Denied(Error.SHARE_GONE)
        val share = record.share
        if (share.passwordProtected) {
            val grant = accessToken?.takeIf { TOKEN_PATTERN.matches(it) }?.let { grants[hashToken(it)] }
            if (grant == null || grant.shareToken != token || grant.generation != share.ownerGeneration || grant.expiresAt <= now)
                return Result.Denied(Error.SHARE_PASSWORD_REQUIRED)
        }
        val path = runCatching { CanonicalStoragePath.parse(requestedPath ?: share.path.relative) }.getOrNull()
            ?: return Result.Denied(Error.SHARE_PATH_OUT_OF_SCOPE)
        if (!(if (share.isDirectory) path.isWithin(share.path) else path == share.path) ||
            !publicPathAllowed(share.creatorRole, share.creatorProfileId, path)) return Result.Denied(Error.SHARE_PATH_OUT_OF_SCOPE)
        if (operation == Operation.UPLOAD && (share.permission != Permission.READ_WRITE || !share.isDirectory || path == share.path))
            return Result.Denied(Error.PERMISSION_DENIED)
        return Result.Allowed(Access(snapshot(share), path, operation))
    }

    /**
     * Whether a download that [authorize] let begin may go on with [path]. It asks everything again except for the password:
     * unlocking lasts 15 minutes, and a large file takes longer than that. A link that was stopped or has ended, a new owner
     * or another drive still end the download at its next piece.
     */
    @Synchronized fun mayGoOn(started: Access, path: String): Boolean {
        if (started.operation != Operation.DOWNLOAD) return false
        val current = synchronizeGeneration(clock())
        val share = shares[started.share.token]?.share ?: return false
        if (current != started.share.ownerGeneration || share.ownerGeneration != started.share.ownerGeneration) return false
        val asked = runCatching { CanonicalStoragePath.parse(path) }.getOrNull() ?: return false
        return asked.isWithin(started.path) && asked.isWithin(share.path) && publicPathAllowed(share.creatorRole, share.creatorProfileId, asked)
    }

    /** Filter every listed child using this same authority (including root listings). */
    fun canReadChild(token: String, path: String, accessToken: String? = null): Boolean =
        authorize(token, Operation.LIST, path, accessToken) is Result.Allowed

    @Synchronized fun usage(): Usage {
        synchronizeGeneration(clock())
        return Usage(shares.size, grants.size)
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { chars.fill('\u0000'); spec.clearPassword() }
    }
    private fun randomBytes(length: Int) = ByteArray(length).also { random.nextBytes(it) }
    private fun uniqueToken(exists: (String) -> Boolean): String {
        repeat(8) {
            val token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32))
            if (!exists(token)) return token
        }
        error("Secure capability generation failed")
    }
    private fun hashToken(token: String): String = Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)))
}
