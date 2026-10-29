# S03 — Local owner and session lifecycle contract

Implementation checkpoint: 2026-10-07. Issues C1-04/C1-05. Status is owned by [the master table](../PRODUCTION_REPAIR_PLAN.md), not this document. **Android runtime verification remains deferred; this is not production approval.**

## Ownership and local recovery

- An Android host must establish its owner on-device before the HTTP listener or authenticated relay agent can start. MainActivity, service intent startup, delayed listener publication, tunnel/reconnect and boot all enforce the owner gate. A start intent/password/share code cannot create an owner.
- First-run setup accepts a username of 1–64 characters (trimmed, normalized with `Locale.ROOT`; control characters rejected) and a password of 12–1024 characters. Passwords use PBKDF2-HMAC-SHA256, 120,000 iterations, a random 32-byte salt and a 256-bit result. Local setup performs one credential/state commit and does not mint a browser session.
- A pre-S03 SHA-256 owner is retained but cannot serve until the existing owner confirms the credentials locally. Successful confirmation upgrades the hash to PBKDF2; old shorter passwords may be confirmed for migration. New/replacement passwords require the current minimum.
- Forgotten credentials or malformed/failed authentication storage have an explicit **Reset owner locally** recovery action available in the blocking setup dialog as well as native settings. Reset requires a second confirmation, stops the actual service independently of the UI running flag, revokes all sessions and role invites, and returns to local setup. There is no remote signup/password-recovery fallback.
- Reset retains user files, the selected storage folder, relay settings and the S02 Keystore node identity/address. A person with access to the unlocked Android app can deliberately replace the owner; physical-device/app access is the local recovery authority. Do not present reset as deleting user files or rotating the node identity.
- `replaceLocalPassword` verifies the current password and atomically writes the replacement credentials, a new generation and empty session/invite maps. No browser password-change route is exposed in S03. Native reset followed by setup is the exposed replacement/recovery flow.

## State, expiry and revocation

`NodeSecurity` is the single authority. `NodeAuthSettings` stores versioned `auth_state_v3`, a revocation generation, local confirmation, sessions indexed by SHA-256 token hash, and role invites. There is no second in-memory role-session authority. New owner setup, replacement and reset do not retain old privileges.

- Browser login verifies credentials and issues an OWNER token in one synchronized operation. Concurrent reset/replacement cannot split verification from issuance. Tokens contain 32 random bytes and only hashes are stored in the session map.
- Roles are VIEWER, EDITOR, MANAGER and OWNER; permissions come from production `VaultRole`. Reauthentication with a valid token preserves its token, role, display name and original expiry. It never upgrades an invited token to OWNER or revives a revoked/expired token.
- Sessions have an absolute 24-hour lifetime from issuance. Revalidation/reconnect does not extend it. Future-created, structurally invalid, foreign-generation or expired sessions are denied. Malformed persisted records disable serving until deliberate local recovery.
- Logout revokes **only the supplied session**. Repeating logout is harmless. Password replacement/reset revoke every role session and invite. Session-scoped invitation mutations recheck the owner under the same lock as their storage mutation.
- Ordinary stop/start, service destruction and process restart retain persisted sessions/invites until their original expiry. Stopping transport is not logout/reset. In-memory media capabilities are cleared on service stop; newly requested capabilities are bound to a session hash and cannot survive that session's logout, expiry, password replacement or reset.
- Sessions/invites from the pre-S03 `active_token*` and `role_sessions` stores are discarded during migration; all clients must log in again. Memory-only legacy invites cannot be recovered and must be regenerated.
- Commit failure is surfaced as an error, never reported as successful login/logout/reset. Because Android preferences can change memory before a failed disk write, the affected preference instance fails closed until a successful deliberate local recovery. A failed persistence operation does **not** guarantee durable revocation across process death; the node must remain stopped and recovery must succeed before serving again.
- Session revocation denies subsequent authenticated requests and newly validated media capabilities. It does not roll back an already accepted operation or promise to retract bytes already sent. Route-wide storage/transport authorization, complete stream cancellation and stable profile IDs remain S04/S07/S08/S15.

## HTTP contract

Production routes are implemented in `app/src/main/java/com/pratham/cloudstorage/NodeAuthRoutes.kt` and mounted by `ServerService` under `/api`. The JVM integration suite mounts **that exact route implementation**, not a copied test server.

All auth responses are `Cache-Control: no-store`. Tokens may be sent as `Authorization: Bearer <token>` or `X-Session-Token`; both may be present only when identical. Malformed schemes, duplicated headers and conflicting tokens do not authenticate. Public node IDs, `pwd` and peer IDs are not session credentials.

| Route | Behavior |
| --- | --- |
| `GET /api/auth/status` | Public account/setup state: `hasAccount`, `ownerSetupRequired`. Account existence is not authentication. |
| `POST /api/auth/signup` | Always rejects remote owner establishment with 403 `LOCAL_OWNER_SETUP_REQUIRED` (or rate-limit denial). |
| `POST /api/auth/login` | Owner username/password login. |
| `POST /api/auth/verify` | Owner credential login or existing-token revalidation via JSON `token`; supplied invalid token cannot fall back to credentials. |
| `GET /api/auth/me` | Authenticated role, displayName/username, profileId and permissions; use this GET route for stored-token validation. |
| `POST /api/auth/logout` | Idempotent revocation of the supplied session only. |
| `POST /api/auth/create-invite` | OWNER-only role invite creation, with expiry clamped to 1–8760 hours; persistence accepts the same bound, including the Android 30-day preset. |
| `GET /api/auth/invite/{code}` | Inspect valid, unexpired, unexhausted invite metadata; does not redeem it. |
| `POST /api/auth/redeem-invite` | Requires the configured owner username/password; atomic redemption count plus invited-role session creation. OWNER/MANAGER invites are single-use, VIEWER/EDITOR reusable until expiry/revoke. Returns distinct `AUTH_FAILED`, `INVITE_NOT_FOUND`, `INVITE_EXPIRED`, or `INVITE_ALREADY_USED` denial codes. |
| `GET /api/auth/invites` | OWNER-only list of active invites. |
| `DELETE /api/auth/invites/{code}` | OWNER-only revoke. Revoking an invite prevents future redemption; existing redeemed sessions retain their original expiry unless separately logged out/reset. |

Successful login/verify/redeem returns `token`, `role`, `username`, `expiresAt`, `permissions`, plus `X-Vault-Role`. Invalid sessions return 401; expired sessions return 410; insufficient owner role returns 403; local setup required returns 423 for login/verify. Authentication request bodies are bounded to 16 KiB and strict JSON; malformed/duplicate/wrong-typed input is 400, oversized input 413. Rate limiting is retained via the service's production callback (429/Retry-After). Storage failures return sanitized 503 responses without raw request/error details.

Browser bootstrap no longer offers remote signup. It directs setup/recovery to the Android host and provides **Check again**. A stored token is checked with `GET /api/auth/me`; 401/410/502/503 or malformed identity is not authenticated success. Explicit caller headers are not overwritten with a stale global session. S13 still owns invite URL parsing/redemption UX and duplicated browser auth-controller consolidation; this change does not claim to finish those flows.

## Verification and remaining Android work

Durable local suites:

```bash
./gradlew :app:testDebugUnitTest --tests '*NodeSecurity*Test' --tests '*NodeAuthRoutesTest' --tests '*SessionMediaTokenTest' --console=plain
./gradlew :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:compileDebugAndroidTestKotlin :relay:build --console=plain
(cd ui && npm run build && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth)
```

Authority tests include preference reload, concurrency, commit failure after memory update, migration, reset/replacement, role preservation, generation gates and media capability revocation. HTTP tests cover real route success, negative, failure and concurrency paths. Browser tests run the production app against controlled HTTP boundaries. These do not establish Android SharedPreferences disk behavior, Compose setup/reset UX, OS service startup/boot, SAF access or a real Android↔relay handshake.

Required execution procedures and attempts are [S03-D01/D02 in DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md#s03-checklist--local-owner-and-session-lifecycle--c1-04-and-c1-05). Preserve S02-D01–D06 as separate outstanding gates. Record actual commands/counts/source fingerprints in [PROGRESS](PROGRESS.md); a deferred test is never a pass.

## Rollout and rollback

1. Build/deploy compatible Android host, browser and relay components together through an independently authorized release process. S03 does not authorize deployment or publication.
2. Existing owners must confirm locally after upgrade; all legacy client sessions and memory-only invites must be replaced. S02 separately changes public node addresses/links; retain its migration warnings.
3. Test with a disposable install and synthetic data first. Back up files separately before upgrade; never put credentials, raw auth-state backups or user files into Git/handoff logs.
4. Do not roll back to an Android build that re-enables remote signup or separate role-session authority. Prefer a forward fix. Downgrading can invalidate credentials/state compatibility and reopen C1-04/C1-05; stop serving, preserve files and complete local owner recovery with a fixed build instead of reviving legacy sessions.
5. This record is an implementation contract, not evidence of successful device migration. Android upgrade/reset/restart checks must pass before production approval.
