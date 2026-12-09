# S09 Truthful Critical UI Evidence

**Status:** `ACTIVE` / local implementation and verification checkpoint; not production approval.

**Checkpoint:** 2026-10-11T03:50:25+0530, session `20261004_025831`, branch `main`.

## Scope

S09 addresses C1-13: false security/status claims and the simulated browser vault. S02–S08 target/device checks remain `DEFERRED_TESTS`; S14 owns the production encrypted-vault format, key lifecycle, migration and recovery contract.

Implemented locally:

- Replaced both web vault entry points with an honest unavailable/locked state. No unlock, protected-file upload or successful encrypted-vault state is claimed.
- Removed the legacy browser PBKDF2/fixed-salt/raw-session-key path from active use until S14 defines and verifies the vault contract. Stale `sessionStorage` vault keys are cleared.
- Made SecureVault list/download/upload/delete/rename/folder operations fail closed rather than sending plaintext or falling back to unauthenticated/plain relay bytes.
- Corrected security settings: vault encryption is unavailable, transfer protection is transport-scoped, session wording reflects the 24-hour absolute node policy, and automatic cleanup is explicitly non-configurable.
- Replaced fabricated Connection Health storage/latency/peer details and Android Dashboard optimistic/default values with actual, not-checked or unavailable states.
- Preserved the existing curated native diagnostics boundary: bounded event retention and redaction remain in `DebugEventLogger.kt`/`DiagnosticReport.kt`; no raw payload/logcat path was added.

## Durable regressions

`ui/tests/relay-auth/s09-truthful-ui.spec.ts` covers:

1. Vault has no unlock/protected-upload success controls before S14.
2. Security settings expose unavailable/scoped policy wording and omit the old fabricated claims.
3. SecureVault download failure cannot fall back to plaintext relay bytes.
4. Stale browser vault keys are removed and derivation remains unavailable.

Focused result: **5/5 PASS**.

## Local verification

All commands were run against the current S09 working tree:

```text
PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
86/86 PASS

npm run typecheck:offline
PASS

npm run build:embedded
PASS

./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug \
  :app:assembleRelease :app:lintRelease \
  :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest \
  :app:bundleRelease :relay:test :relay:build \
  :app:validateDebugScreenshotTest --console=plain
PASS; 186 app tests/25 suites, 30 relay tests/4 suites, \
debug/release lint 104/103 warnings with no errors, screenshot validation 1/1

python3 session/20261004_025831/verify_s04_artifacts.py
PASS; five byte-identical UI/app/relay assets, exact embedded APK/JAR assets, \
29 workflow/evidence documents and 139 local links

git diff --check
PASS
```

Debug APK v2 signature verification also passed with the installed Android SDK `apksigner`.

## Artifact identities

| Artifact | SHA-256 |
|---|---|
| Debug APK `app/build/outputs/apk/debug/app-debug.apk` | `40a02b51f35ddbb111c47c73bf576a555b3c92226068e6a7648e576ccba4068f` |
| Instrumentation APK `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `85251368ba9d4e847c2cbd0dded7896842c6a4d88aa2903652848d8ff17b007f` |
| Release APK `app/build/outputs/apk/release/app-release-unsigned.apk` | `ab0c9b089caed0fdfb92b463858f2b34eec6418a0d8200e7a063ee83fed11c0e` |
| Relay JAR `relay/build/libs/relay.jar` | `4e581014d3016f0f572413733d635e3458c88387ea51e25a0b4a387d82bf7ff5` |

Source/resource/test/build digest: `fec8b8c47b2ac64e74c16c837d9e8b8e678cfca41ed8b6d177d06891579ee04e` over 283 files.

## Published commit and rebuild

- S09 source/evidence commit: `e55b233a31a0960bcc39a65e549927bb8aa0f5cd` (`feat: make security status truthful`), pushed to `origin/main`.
- Fresh post-push command: `./gradlew :app:assembleDebug --rerun-tasks --console=plain` — **BUILD SUCCESSFUL**.
- Fresh debug APK v2 verification passed with the installed Android SDK `apksigner`.

## 2026-12-07 — V2 revalidation

The October evidence above predates the V2 console and native V2 rebuild, so both were re-audited.

- **Web console (V2):** no change needed.
  - The security wording is truthful: transport and encryption status are reported as "unavailable".
  - Vault upload, create, move and download fail with explicit "not integrated" or "unavailable" messages.
  - There are no hard-coded Connected, Online or Encrypted labels.
  - Typed upload errors (S08) replace bare HTTP codes.
- **Native V2, fabricated states removed:**
  - **Home:** it said "ONLINE" / "DEVICE ONLINE • READY TO CONNECT" whenever the node ran, even with the relay tunnel down. It now uses `hostStatusText()`, from real `TunnelStatus`: ONLINE only when the tunnel is connected; otherwise CONNECTING…, RELAY ERROR, or LOCAL ONLY.
  - **Shared:** removed the unconditional "PROTECTED & SECURE" banner, which is now factual "who can open your files" copy checked against `NodeSecurity.redeemInvite`: expiry, use limit and sign-in required.
  - **Shared:** removed the hard-coded "ACTIVE GUEST SESSIONS: 0 CONNECTED", which also promised revocation with no control. It is replaced by "People and sign-ins", which opens the real Users screen.
  - **Shared:** removed the placeholder target folder `/storage/emulated/0/SecureVault`. It now shows the owner's real SAF folder (`storageFolderLabel`).
  - **Shared:** the "PERMISSIONS ACTIVE" badge became "ROLE-BASED ACCESS".
- **Regressions:** `TruthfulHostStatusTest` (3 tests): Online only when Connected; the real folder label; no banned fabricated or absolute claims in any `ui_v2` source.
- **Combined gate:** full `npm test` (check:ci). See PROGRESS for the result.

## Open acceptance

- Real browser/native inspection of successful, denied and offline vault/transport states is not executed because no Android device or configured emulator is available.
- S02–S08 target checks remain in `docs/production/DEVICE_TEST_LEDGER.md` as deferred, not passed.
- S09 remains `ACTIVE`; this record proves the local implementation and regression/build gates only. S14 remains open for the actual encrypted-vault implementation.
