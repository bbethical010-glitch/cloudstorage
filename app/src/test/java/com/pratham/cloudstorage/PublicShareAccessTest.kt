package com.pratham.cloudstorage

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PublicShareAccessTest {
    private var now = 1_000_000L
    private var generation: String? = "owner-generation"
    private fun manager(limits: PublicShareAccess.Limits = PublicShareAccess.Limits()) =
        PublicShareAccess({ generation }, { now }, limits)
    private fun principal(role: String = "MANAGER", hash: String = "creator-hash", profile: String = "creator-profile") =
        PublicShareAccess.Principal(generation ?: "old-generation", hash, role, profile, Long.MAX_VALUE)
    private fun <T> allowed(result: PublicShareAccess.Result<T>): T {
        assertTrue("Expected allowance, got $result", result is PublicShareAccess.Result.Allowed)
        return (result as PublicShareAccess.Result.Allowed).value
    }
    private fun denied(error: PublicShareAccess.Error, result: PublicShareAccess.Result<*>) {
        assertTrue("Expected $error, got $result", result is PublicShareAccess.Result.Denied)
        assertEquals(error, (result as PublicShareAccess.Result.Denied).error)
    }
    private fun create(
        access: PublicShareAccess,
        path: String = "Shared/docs",
        directory: Boolean = true,
        password: String? = null,
        permission: PublicShareAccess.Permission = PublicShareAccess.Permission.READ_ONLY,
        creator: PublicShareAccess.Principal = principal()
    ) = allowed(access.create(creator, CanonicalStoragePath.parse(path), directory, permission,
        passwordProtected = password != null, password = password))

    @Test fun `only current valid owner or manager may create`() {
        val access = manager()
        for (role in listOf("", "VIEWER", "EDITOR", "spoofed-owner")) {
            denied(PublicShareAccess.Error.PERMISSION_DENIED, access.create(principal(role), CanonicalStoragePath.parse("Shared"), true))
        }
        create(access, creator = principal("OWNER"))
        val expired = principal().copy(expiresAt = now)
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.create(expired, CanonicalStoragePath.parse("Shared"), true))
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.create(principal().copy(ownerGeneration = "old"), CanonicalStoragePath.parse("Shared"), true))
        generation = null
        denied(PublicShareAccess.Error.OWNER_UNAVAILABLE, access.create(principal(), CanonicalStoragePath.parse("Shared"), true))
    }

    @Test fun `password flag cannot silently degrade to an unprotected share`() {
        val access = manager()
        for (password in listOf(null, "", "   ", "short", "x".repeat(1025))) {
            denied(PublicShareAccess.Error.INVALID_REQUEST, access.create(principal(), CanonicalStoragePath.parse("Shared"), true,
                passwordProtected = true, password = password))
        }
        denied(PublicShareAccess.Error.INVALID_REQUEST, access.create(principal(), CanonicalStoragePath.parse("Shared"), true,
            passwordProtected = false, password = "unexpected password"))
        assertEquals(0, access.usage().shares)
    }

    @Test fun `missing wrong and correct passwords gate every operation without plaintext metadata`() {
        val access = manager()
        val share = create(access, password = "synthetic share password", permission = PublicShareAccess.Permission.READ_WRITE)
        assertTrue(share.passwordProtected)
        assertFalse(share.toString().contains("synthetic share password"))
        for (operation in PublicShareAccess.Operation.values()) {
            denied(PublicShareAccess.Error.SHARE_PASSWORD_REQUIRED, access.authorize(share.token, operation, "Shared/docs/file.txt"))
        }
        for (password in listOf(null, "", "wrong password")) {
            denied(PublicShareAccess.Error.SHARE_PASSWORD_INVALID, access.unlock(share.token, password))
        }
        val grant = allowed(access.unlock(share.token, "synthetic share password"))
        assertEquals(now + PublicShareAccess.GRANT_TTL_MS, grant.expiresAt)
        for (operation in PublicShareAccess.Operation.values()) {
            allowed(access.authorize(share.token, operation, "Shared/docs/file.txt", grant.accessToken))
        }
    }

    @Test fun `actual session logout preserves share while owner password replacement revokes it`() {
        val prefs = MemoryPreferences()
        NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
        val sessionToken = NodeSecurity.issueRoleSessionForContext(prefs, "MANAGER", "Share creator", now = now)
        val session = (NodeSecurity.sessionStatus(prefs, sessionToken, now) as NodeSecurity.SessionStatus.Valid).record
        val access = PublicShareAccess({ NodeSecurity.ownerGeneration(prefs) }, { now })
        val creator = PublicShareAccess.Principal.fromSession(session)
        val share = create(access, path = "Private/${creator.profileId}", creator = creator)
        NodeSecurity.logout(prefs, sessionToken)
        assertTrue(NodeSecurity.sessionStatus(prefs, sessionToken, now) is NodeSecurity.SessionStatus.Invalid)
        allowed(access.authorize(share.token, PublicShareAccess.Operation.LIST))
        NodeSecurity.storePassword(prefs, "owner", "replacement owner password")
        denied(PublicShareAccess.Error.SHARE_GONE, access.authorize(share.token, PublicShareAccess.Operation.LIST))
    }

    @Test fun `unprotected links need no grant and tokens are opaque random full capabilities`() {
        val access = manager()
        val first = create(access)
        val second = create(access)
        assertTrue(first.token.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertNotEquals(first.token, second.token)
        assertFalse(first.passwordProtected)
        allowed(access.authorize(first.token, PublicShareAccess.Operation.LIST))
        denied(PublicShareAccess.Error.INVALID_REQUEST, access.unlock(first.token, "irrelevant"))
    }

    @Test fun `folder scope is canonical segment safe and file scope is exact`() {
        val access = manager()
        val folder = create(access)
        for (path in listOf("Shared/docs", "/Shared/docs/file.txt", "\\Shared\\docs\\sub\\file.txt")) {
            allowed(access.authorize(folder.token, PublicShareAccess.Operation.LIST, path))
        }
        for (path in listOf("Shared/docs-sibling/file.txt", "Shared/other/file.txt", "Shared/docs/../other", "../outside", "content://provider/secret", "Shared/docs/\u0000secret")) {
            denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE, access.authorize(folder.token, PublicShareAccess.Operation.DOWNLOAD, path))
        }
        val file = create(access, "Shared/docs/file.txt", directory = false)
        allowed(access.authorize(file.token, PublicShareAccess.Operation.LIST))
        allowed(access.authorize(file.token, PublicShareAccess.Operation.DOWNLOAD, "/Shared/docs/file.txt"))
        for (path in listOf("Shared/docs/file.txt/child", "Shared/docs/file.txt-sibling", "Shared/docs")) {
            denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE, access.authorize(file.token, PublicShareAccess.Operation.LIST, path))
        }
    }

    @Test fun `returned canonical metadata cannot be mutated to widen the stored capability`() {
        val access = manager()
        val share = create(access)
        (share.path.segments as MutableList<String>).clear()
        denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE,
            access.authorize(share.token, PublicShareAccess.Operation.LIST, "Unshared/file"))
        val authorized = allowed(access.authorize(share.token, PublicShareAccess.Operation.LIST))
        (authorized.share.path.segments as MutableList<String>).clear()
        val listing = allowed(access.list(principal()))
        assertEquals("Shared/docs", listing.single().path.relative)
        (listing.single().path.segments as MutableList<String>).clear()
        denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE,
            access.authorize(share.token, PublicShareAccess.Operation.LIST, "Unshared/file"))
    }

    @Test fun `root share cannot leak foreign private workspaces or nested internal paths even for owner`() {
        val access = manager()
        for (role in listOf("OWNER", "MANAGER")) {
            val creator = principal(role)
            val root = create(access, "", creator = creator)
            for (path in listOf("Private", "Private/other/file", "Workspace/creator-profile-sibling/file", ".Profiles/users", "Shared/.Trash/file", "Shared/.VaultCryptoSettings/key", "Shared/Private/other/file")) {
                assertFalse(path, access.canReadChild(root.token, path))
                denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE,
                    access.create(creator, CanonicalStoragePath.parse(path), true))
            }
            assertTrue(access.canReadChild(root.token, "Private/creator-profile/file"))
            assertTrue(access.canReadChild(root.token, "Workspace/creator-profile/file"))
        }
    }

    @Test fun `frozen creator scope survives logout but new manager cannot inherit authority`() {
        val access = manager()
        val old = principal()
        val share = create(access, "Private/creator-profile", creator = old)
        // No current creator session is queried on public access. A new login has a new hash/profile.
        allowed(access.authorize(share.token, PublicShareAccess.Operation.DOWNLOAD, "Private/creator-profile/file"))
        val replacement = principal(hash = "new-hash", profile = "new-profile")
        assertTrue(allowed(access.list(replacement)).isEmpty())
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.revoke(replacement, share.token))
        denied(PublicShareAccess.Error.SHARE_PATH_OUT_OF_SCOPE,
            access.authorize(share.token, PublicShareAccess.Operation.DOWNLOAD, "Private/new-profile/file"))
    }

    @Test fun `read only and file shares cannot upload while read write folder may`() {
        val access = manager()
        val readOnly = create(access)
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.authorize(readOnly.token, PublicShareAccess.Operation.UPLOAD, "Shared/docs/new.txt"))
        val writable = create(access, permission = PublicShareAccess.Permission.READ_WRITE)
        allowed(access.authorize(writable.token, PublicShareAccess.Operation.UPLOAD, "Shared/docs/sub/new.txt"))
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.authorize(writable.token, PublicShareAccess.Operation.UPLOAD))
        val file = create(access, "Shared/file.txt", false, permission = PublicShareAccess.Permission.READ_WRITE)
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.authorize(file.token, PublicShareAccess.Operation.UPLOAD))
    }

    @Test fun `grants deny cross share expiry revocation and generation replacement`() {
        val access = manager()
        val a = create(access, password = "shared synthetic password")
        val b = create(access, password = "shared synthetic password")
        val grant = allowed(access.unlock(a.token, "shared synthetic password"))
        denied(PublicShareAccess.Error.SHARE_PASSWORD_REQUIRED, access.authorize(b.token, PublicShareAccess.Operation.LIST, accessToken = grant.accessToken))
        now = grant.expiresAt
        denied(PublicShareAccess.Error.SHARE_PASSWORD_REQUIRED, access.authorize(a.token, PublicShareAccess.Operation.LIST, accessToken = grant.accessToken))
        val renewed = allowed(access.unlock(a.token, "shared synthetic password"))
        allowed(access.revoke(principal("OWNER"), a.token))
        denied(PublicShareAccess.Error.SHARE_GONE, access.authorize(a.token, PublicShareAccess.Operation.LIST, accessToken = renewed.accessToken))
        generation = "replacement-generation"
        denied(PublicShareAccess.Error.SHARE_GONE, access.authorize(b.token, PublicShareAccess.Operation.LIST))
        assertEquals(PublicShareAccess.Usage(0, 0), access.usage())
    }

    @Test fun `a download that began may go on after unlocking ends but not after the link does`() {
        val access = manager()
        fun begin(token: String, password: String): PublicShareAccess.Access {
            val grant = allowed(access.unlock(token, password))
            return allowed(access.authorize(token, PublicShareAccess.Operation.DOWNLOAD, "Shared/docs/film.mp4", grant.accessToken))
                .also { now += PublicShareAccess.GRANT_TTL_MS
                    denied(PublicShareAccess.Error.SHARE_PASSWORD_REQUIRED, access.authorize(token, PublicShareAccess.Operation.DOWNLOAD, "Shared/docs/film.mp4", grant.accessToken)) }
        }
        val share = create(access, password = "synthetic share password", permission = PublicShareAccess.Permission.READ_WRITE)
        val started = begin(share.token, "synthetic share password")
        assertTrue(access.mayGoOn(started, "Shared/docs/film.mp4"))
        for (other in listOf("Shared/docs/other.txt", "Shared/docs", "Shared", "Private/x", "../x")) assertFalse(other, access.mayGoOn(started, other))
        // Being let in to look at the list, or to add a file, is not a download.
        val grant = allowed(access.unlock(share.token, "synthetic share password"))
        for (operation in listOf(PublicShareAccess.Operation.LIST, PublicShareAccess.Operation.UPLOAD))
            assertFalse(access.mayGoOn(allowed(access.authorize(share.token, operation, "Shared/docs/film.mp4", grant.accessToken)), "Shared/docs/film.mp4"))

        allowed(access.revoke(principal(), share.token))
        assertFalse(access.mayGoOn(started, "Shared/docs/film.mp4"))

        val second = create(access, password = "synthetic share password")
        val ending = begin(second.token, "synthetic share password")
        now = second.expiresAt
        assertFalse(access.mayGoOn(ending, "Shared/docs/film.mp4"))

        val third = begin(create(access, password = "synthetic share password").token, "synthetic share password")
        generation = "another-owner"
        assertFalse(access.mayGoOn(third, "Shared/docs/film.mp4"))
    }

    @Test fun `share expiry cleans grants and manager list returns only own full token records`() {
        val access = manager()
        val mine = create(access, password = "test share password")
        val theirs = create(access, creator = principal(hash = "different-hash"))
        assertEquals(listOf(mine.token), allowed(access.list(principal())).map { it.token })
        assertEquals(setOf(mine.token, theirs.token), allowed(access.list(principal("OWNER"))).map { it.token }.toSet())
        denied(PublicShareAccess.Error.INVALID_REQUEST, access.revoke(principal(), mine.token.take(8)))
        denied(PublicShareAccess.Error.PERMISSION_DENIED, access.revoke(principal().copy(profileId = "foreign"), mine.token))
        allowed(access.unlock(mine.token, "test share password"))
        now = mine.expiresAt
        denied(PublicShareAccess.Error.SHARE_GONE, access.unlock(mine.token, "test share password"))
        assertTrue(allowed(access.list(principal("OWNER"))).isEmpty())
        assertEquals(PublicShareAccess.Usage(0, 0), access.usage())
    }

    @Test fun `per share failed password budget blocks even correct passwords then recovers`() {
        val access = manager(PublicShareAccess.Limits(failuresPerShare = 2, failureWindowMs = 10_000))
        val a = create(access, password = "test password")
        val b = create(access, password = "test password")
        repeat(2) { denied(PublicShareAccess.Error.SHARE_PASSWORD_INVALID, access.unlock(a.token, "wrong")) }
        val blocked = access.unlock(a.token, "test password")
        denied(PublicShareAccess.Error.SHARE_RATE_LIMITED, blocked)
        assertEquals(10L, (blocked as PublicShareAccess.Result.Denied).retryAfterSeconds)
        allowed(access.unlock(b.token, "test password"))
        now += 10_000
        allowed(access.unlock(a.token, "test password"))
    }

    @Test fun `global failed budget includes unknown tokens and recovers without unbounded token maps`() {
        val access = manager(PublicShareAccess.Limits(failuresGlobal = 2, failureWindowMs = 10_000))
        val a = create(access, password = "test password")
        denied(PublicShareAccess.Error.SHARE_GONE, access.unlock("unknown-token-one", "guess"))
        denied(PublicShareAccess.Error.SHARE_GONE, access.unlock("unknown-token-two", "guess"))
        denied(PublicShareAccess.Error.SHARE_RATE_LIMITED, access.unlock(a.token, "test password"))
        assertEquals(PublicShareAccess.Usage(1, 0), access.usage())
        now += 10_000
        allowed(access.unlock(a.token, "test password"))
    }

    @Test fun `share and grant capacities reject without evicting existing capabilities and recover`() {
        val access = manager(PublicShareAccess.Limits(maxShares = 2, maxGrants = 2, maxGrantsPerShare = 1))
        val a = create(access, password = "test password")
        val b = create(access, password = "test password")
        denied(PublicShareAccess.Error.SHARE_CAPACITY_REACHED, access.create(principal(), CanonicalStoragePath.parse("Shared"), true))
        val grantA = allowed(access.unlock(a.token, "test password"))
        denied(PublicShareAccess.Error.SHARE_CAPACITY_REACHED, access.unlock(a.token, "test password"))
        allowed(access.unlock(b.token, "test password"))
        assertEquals(PublicShareAccess.Usage(2, 2), access.usage())
        allowed(access.authorize(a.token, PublicShareAccess.Operation.LIST, accessToken = grantA.accessToken))
        allowed(access.revoke(principal(), b.token))
        create(access)
        now += PublicShareAccess.GRANT_TTL_MS
        allowed(access.unlock(a.token, "test password"))
    }

    @Test fun `global grant capacity rejects new grants without disturbing existing grants`() {
        val access = manager(PublicShareAccess.Limits(maxGrants = 2, maxGrantsPerShare = 2))
        val a = create(access, password = "test password")
        val b = create(access, password = "test password")
        val c = create(access, password = "test password")
        val first = allowed(access.unlock(a.token, "test password"))
        allowed(access.unlock(b.token, "test password"))
        denied(PublicShareAccess.Error.SHARE_CAPACITY_REACHED, access.unlock(c.token, "test password"))
        allowed(access.authorize(a.token, PublicShareAccess.Operation.LIST, accessToken = first.accessToken))
        assertEquals(2, access.usage().grants)
    }

    @Test fun `grants never outlive the shared link`() {
        val access = manager()
        val share = create(access, password = "test password")
        now = share.expiresAt - 1000
        val grant = allowed(access.unlock(share.token, "test password"))
        assertEquals(share.expiresAt, grant.expiresAt)
        now = share.expiresAt
        denied(PublicShareAccess.Error.SHARE_GONE, access.authorize(share.token, PublicShareAccess.Operation.LIST, accessToken = grant.accessToken))
    }

    @Test fun `concurrent creation is bounded and never replaces an existing share`() {
        val access = manager(PublicShareAccess.Limits(maxShares = 4))
        val pool = Executors.newFixedThreadPool(8)
        val results = (1..20).map { pool.submit<PublicShareAccess.Result<PublicShareAccess.Share>> {
            access.create(principal(), CanonicalStoragePath.parse("Shared"), true)
        } }.map { it.get(10, TimeUnit.SECONDS) }
        pool.shutdownNow()
        val tokens = results.filterIsInstance<PublicShareAccess.Result.Allowed<PublicShareAccess.Share>>().map { it.value.token }
        assertEquals(4, tokens.size)
        assertEquals(4, tokens.toSet().size)
        assertEquals(4, access.usage().shares)
    }

    @Test fun `expiry bounds and fresh authority memory only semantics are explicit`() {
        val access = manager()
        for (hours in listOf(0, -1, 721, Int.MAX_VALUE)) {
            denied(PublicShareAccess.Error.INVALID_REQUEST, access.create(principal(), CanonicalStoragePath.parse("Shared"), true, expiresInHours = hours))
        }
        val share = create(access)
        denied(PublicShareAccess.Error.SHARE_GONE, manager().authorize(share.token, PublicShareAccess.Operation.LIST))
    }

    @Test fun `persisted public links survive manager recreation while grants remain ephemeral`() {
        val prefs = MemoryPreferences()
        val persistence = PublicShareAccess.SharedPreferencesPersistence(prefs)
        val first = PublicShareAccess({ generation }, { now }, persistence = persistence)
        val share = create(first, password = "persistent share password")

        val recreated = PublicShareAccess({ generation }, { now }, persistence = persistence)
        denied(PublicShareAccess.Error.SHARE_PASSWORD_REQUIRED,
            recreated.authorize(share.token, PublicShareAccess.Operation.LIST))
        val grant = allowed(recreated.unlock(share.token, "persistent share password"))
        allowed(recreated.authorize(share.token, PublicShareAccess.Operation.LIST, accessToken = grant.accessToken))

        generation = "replacement-generation"
        val afterOwnerReplacement = PublicShareAccess({ generation }, { now }, persistence = persistence)
        denied(PublicShareAccess.Error.SHARE_GONE,
            afterOwnerReplacement.authorize(share.token, PublicShareAccess.Operation.LIST))
        assertEquals(0, afterOwnerReplacement.usage().shares)
    }

    @Test fun `failed durable revoke cannot keep serving a capability`() {
        val prefs = MemoryPreferences()
        val store = PublicShareAccess.SharedPreferencesPersistence(prefs)
        val access = PublicShareAccess({ generation }, { now }, persistence = store)
        val share = create(access)
        prefs.failCommit = true
        runCatching { access.revoke(principal("OWNER"), share.token) }
        val afterFailure = runCatching { access.authorize(share.token, PublicShareAccess.Operation.LIST) }
        assertTrue(afterFailure.isFailure || afterFailure.getOrNull() !is PublicShareAccess.Result.Allowed)
    }

    @Test fun `corrupt durable state is reported without erasing evidence`() {
        val prefs = MemoryPreferences(mapOf(PublicShareAccess.PERSISTENCE_KEY to "{broken"))
        val access = PublicShareAccess({ generation }, { now }, persistence = PublicShareAccess.SharedPreferencesPersistence(prefs))
        val before = prefs.snapshot()
        val result = runCatching { access.list(principal("OWNER")) }
        assertTrue(result.isFailure || result.getOrNull() is PublicShareAccess.Result.Denied)
        assertEquals(before, prefs.snapshot())
    }

    @Test fun `duplicate persisted capability tokens fail closed without rewriting state`() {
        val prefs = MemoryPreferences()
        val store = PublicShareAccess.SharedPreferencesPersistence(prefs)
        val first = PublicShareAccess({ generation }, { now }, persistence = store)
        create(first)
        val state = Gson().fromJson(
            prefs.getString(PublicShareAccess.PERSISTENCE_KEY, null),
            PublicShareAccess.PersistedState::class.java
        )
        prefs.edit().putString(
            PublicShareAccess.PERSISTENCE_KEY,
            Gson().toJson(state.copy(shares = state.shares + state.shares.single()))
        ).commit()
        val before = prefs.snapshot()
        val recreated = PublicShareAccess({ generation }, { now }, persistence = store)
        val result = runCatching { recreated.list(principal("OWNER")) }
        assertTrue(result.isFailure || result.getOrNull() is PublicShareAccess.Result.Denied)
        assertEquals(before, prefs.snapshot())
    }

    @Test fun `temporary authority unavailability does not erase durable links`() {
        val prefs = MemoryPreferences()
        val access = PublicShareAccess({ generation }, { now }, persistence = PublicShareAccess.SharedPreferencesPersistence(prefs))
        val share = create(access)
        generation = null
        assertFalse(access.authorize(share.token, PublicShareAccess.Operation.LIST) is PublicShareAccess.Result.Allowed)
        generation = "owner-generation"
        allowed(access.authorize(share.token, PublicShareAccess.Operation.LIST))
    }
}
