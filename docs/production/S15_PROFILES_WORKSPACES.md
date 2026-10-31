# S15 — Stable profiles and workspaces

## 2026-11-01 — named users and native management

User-authorized PR-15/19/20 repair is tracked under ACTIVE S08; the master plan remains the status authority. Android **Settings → Manage users** now creates, edits and removes app-private accounts, changes Viewer/Contributor/Manager roles, resets individual passwords and copies the normal user sign-in URL. Operations run off the UI thread under owner-generation and profile-revision guards. Failures remain visible; successful updates/removals revoke that user's sessions immediately and preserve other accounts and stored files.

New credentialed profiles use their unique display name as the human username (trimmed, case-insensitive, 1–64 characters); passwords are 8–1024 characters. Owner names and the `profile_` namespace are reserved. Existing stable-ID logins remain supported. Ambiguous legacy duplicate usernames never resolve to an arbitrary account; use the stable ID and rename one account locally. Invitation-only display names do not become logins without assigning a password. Stable workspace identity remains the profile ID, not the username.

| Capability | Viewer | Contributor (`EDITOR`) | Manager | Owner |
| --- | --- | --- | --- | --- |
| Browse/download accessible files | Yes | Yes | Yes | Yes |
| Upload new files/create folders | No | Yes | Yes | Yes |
| Rename/move/delete accessible files | No | No | Yes | Yes |
| Create/revoke share links | No | No | Yes | Yes |
| Read other users' private workspaces | No | No | No | Yes |
| Create/edit/remove users, host settings | No | No | No | Yes |

`VaultRole` is the server authority for file operations, with manager/owner route gates for share administration. Both browser permission hooks match; the active header displays Contributor for `EDITOR` and Manager for `MANAGER`. Browser candidate tokens are bound to node/invitation context so a new invitation cannot reuse the previous role; validated reload does not consume another single-use invite. Ordinary user login does not need an invitation. Invitation redemption still requires owner credentials.

Regressions: `ProfileAuthorityTest`, `NodeAuthRoutesTest`, `NodeAuthorizationTest`, browser `user-roles.spec.ts` and `UsersInstrumentedTest`. Live Android/browser/provider verification remains open in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md). Updated human steps are PR-15/19/20 in [PRODUCTION_TEST_RUNBOOK](PRODUCTION_TEST_RUNBOOK.md).

## Historical 2026-10-12 checkpoint

Checkpoint: `2026-10-12T18:04:00+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-08**. Status **ACTIVE**: the stable profile authority/API/UI slice was published in commit `4a6cd6cb`; final migration/restart/device/browser acceptance and complete credential-management UX remain open.

## Root cause and boundary

The previous `ProfileManager` was unused, stored plaintext `.profiles.json` on the selected SAF root, swallowed read failures as an empty profile list, truncated the live file in place, and was disconnected from authentication. Authenticated sessions instead derived a workspace ID from each session token, so a new session for the same display name received a different workspace while the display name itself remained caller-controlled.

S15 moves the authority into the app-private `NodeSecurity` state. The old SAF profile file is never opened, imported, overwritten or served. Its reserved-path policy denies `.profiles`, `.profiles.*`, `.nodeauthsettings`, `.nodeauthsettings.*`, `.vaultcryptosettings` and their staging variants for every role, including OWNER.

## Implemented local contract

- Stable IDs are `profile_<32 lowercase hex characters>` and are persisted in authentication state version 4.
- `SecuritySession.profileId` is authoritative. `/api/auth/me` and login responses return it; storage authorization and activity/share principals use it instead of deriving identity from the bearer token.
- The local owner profile is generated once, survives preference reload and password replacement, and cannot be remotely renamed, role-changed or deleted.
- Non-owner profiles contain display name, role, revision and salted PBKDF2-HMAC-SHA-256 credential metadata in app-private preferences. Password bytes and credential hashes are never returned by the API or stored on the SAF root.
- Profile creation accepts `displayName`, `role` (`MANAGER`, `EDITOR`, `VIEWER`) and a 12–1024-character password. OWNER cannot be created remotely.
- Profile login uses the stable profile ID as the username. Password changes, display-name/role changes and deletion revoke all active sessions for that profile immediately.
- Mutations use a required positive `revision` compare-and-swap. A stale update/delete returns `PROFILE_CHANGED` / HTTP 409 and cannot overwrite a newer record.
- Legacy v3 auth state invalidates sessions/invites rather than guessing their profile ownership, creates a fresh stable owner profile when local credentials exist, and preserves no inferred display-name workspace mapping.
- `GET /api/profiles` is available to OWNER/MANAGER. Create, patch and delete are OWNER-only and are included in the central route policy.
- The browser Profiles screen now loads persisted records, creates credentialed profiles, edits names/roles, and deletes non-owner profiles with revision-bound mutations. Hardcoded role cards and fabricated creation dates are removed.

## Local verification

Environment: macOS arm64, OpenJDK 17, Gradle 8.7, installed Chrome channel for Playwright. No Android target is attached.

```text
./gradlew :app:testDebugUnitTest --console=plain
  PASS; app 253 tests/37 suites

./gradlew :app:compileDebugAndroidTestKotlin :relay:test :relay:build --console=plain
  PASS; Android-test compilation and relay 30 tests/4 suites

PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
  PASS; Chrome 95/95

PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- tests/relay-auth/s15-profiles.spec.ts --workers=1
  PASS; S15 UI 1/1

npm run typecheck:offline
  PASS

npm run build:embedded
  PASS; current Vite bundle packaged into app and relay

./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:bundleRelease :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease :relay:test :relay:build --console=plain
  PASS; matching APK/JAR artifacts rebuilt, app/relay tests, Android-test compilation and lint pass

python3 session/20261004_025831/verify_s04_artifacts.py
  PASS; app 253/37, relay 30/4, 5 embedded assets, 35 evidence documents, 148 links, status invariants

git diff --check
  PASS
```

Durable regressions include stable identity across reload, duplicate-name workspace isolation, revision/revocation behavior, owner safeguards, v3 corruption/migration denial, reserved metadata isolation, profile login/password replacement, API authorization and the production Profiles UI.

## Remaining S15 acceptance

- Execute S15-D01/D02/D03 from [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md) on an available target/browser/provider.
- Complete independent restart/migration review of legacy `.profiles.json` presence and v3-to-v4 state behavior.
- Add/verify native profile-management entry points if the canonical Android UI is required to manage profiles, and complete password-management UI in the browser.
- Complete the deferred target/browser/migration checks in the ledger; the matching local artifacts are now rebuilt and verified.

## Rebuilt local artifacts

```text
version: 1.18 / code18
debug APK: app/build/outputs/apk/debug/app-debug.apk
debug SHA-256: 6dd4b77a9d649d920c6b3bb9cd0c18e87e2c525fe845920b1856db64a978e669
test APK SHA-256: 0a2aeafdce11170cd773aecc4623563587960f5da313c0fa8493359c2f9c5963
release unsigned APK SHA-256: 3656dace7b1b413fdfb4e149de7c0d513ce0974ed481b5b1e30e0ad79e3f0632
relay JAR SHA-256: 0003f444d124e356f1c82c77d4c8fb968d63a555511e2c31d2be80366a606455
source-set SHA-256: 305048510a680c87902556fd1a855f0046557448c854b940228d20399f93488c
debug APK signature: v2 verified
```

S15 implementation commit `4a6cd6cb` is pushed to `origin/main`. S15 remains ACTIVE and is not production approval.
