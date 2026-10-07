package com.pratham.cloudstorage

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Memory-only public capabilities. S13 owns persistence; reconstructing this manager loses links.
 * Principals must come from a freshly validated NodeSecurity session, never request headers.
 * No session lookup is required for public access: creator logout does not revoke a share.
 */
class PublicShareAccess(
    private val ownerGeneration: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val limits: Limits = Limits()
) {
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
    data class Access(val share: Share, val path: CanonicalStoragePath)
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
    private var globalFailures = Window(clock())

    companion object {
        const val GRANT_TTL_MS = 15L * 60L * 1000L
        const val MAX_EXPIRY_HOURS = 720
        const val PASSWORD_MIN_LENGTH = 8
        const val PASSWORD_MAX_LENGTH = 1024
        private const val PBKDF2_ITERATIONS = 120_000
        private val TOKEN_PATTERN = Regex("[A-Za-z0-9_-]{43}")
    }

    private fun synchronizeGeneration(now: Long): String? {
        val current = ownerGeneration()
        if (current != generation) {
            shares.clear()
            grants.clear()
            globalFailures = Window(now)
            generation = current
        }
        shares.entries.removeAll { it.value.share.expiresAt <= now }
        grants.entries.removeAll { it.value.expiresAt <= now || it.value.shareToken !in shares }
        return current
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
        return Result.Allowed(Access(snapshot(share), path))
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
