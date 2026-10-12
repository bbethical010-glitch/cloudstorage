# S16 — Verified synchronization and conflict recovery

Checkpoint: `2026-10-12T18:12:00+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-09**. Status **ACTIVE**: the local source-authoritative synchronization slice is implemented and locally verified; device/provider/process-death and broader multi-endpoint acceptance remain open.

## Root cause

The previous `SyncManager` scanned one SAF folder, compared only `lastModified`, emitted `SYNC_CHANGE_DETECTED` logs and persisted a new snapshot. It never copied bytes, calculated content hashes, represented a destination, detected destination edits, handled deletion, verified publication or returned worker failure/retry outcomes. The API accepted only a source path and the UI presented `SYNCED` even when no synchronization occurred.

## Implemented local contract

- Each sync entry has an explicit canonical `path` source and `destinationPath` on the selected SAF root. New API configuration requires both; legacy callers without a destination are retained as an error record and never run.
- The source is authoritative only when the destination is absent or still equals the destination recorded by the last successful sync. Destination-only files are retained. A destination modified outside the engine is a `CONFLICT`; it is never silently overwritten.
- Source changes and new source files are copied through a unique temporary file, hashed after staging, atomically renamed into place, and verified again by scanning the destination.
- A source deletion removes a destination file only when the destination still equals the last successfully published fingerprint. An edited destination becomes a conflict instead of being deleted.
- Snapshots store source and destination SHA-256 plus byte size per relative path. Timestamps are not used as content identity.
- The journal and snapshots use checked `SharedPreferences.commit()` writes. Corrupt journal/snapshot data fails the run rather than becoming an empty successful state.
- File count, depth, buffer and path boundaries are bounded. Cancellation records `NEEDS_REVIEW`; provider/full-disk/readback/publication errors remain `ERROR` with retryability, never `SYNCED`.
- WorkManager returns success only for verified `SYNCED`, retry for retryable storage failures, and failure for conflicts, interrupted/review states and permanent errors.
- The API trigger runs the sync and returns `SYNCED`, `CONFLICT`, `NEEDS_REVIEW` or `ERROR`; it no longer returns an unconditional accepted response before work completes.
- The browser Sync dashboard requires a destination, displays the destination path, and exposes conflict/review/error state instead of rendering every configured folder as a successful sync.

## Deliberate scope boundary

This slice synchronizes source and destination folders within the selected SAF root. It does not claim cloud/remote endpoint synchronization, metered-network policy, cross-device transfer, or arbitrary two-node replication. Those require an explicit endpoint and transport contract and remain tracked under the later S16 acceptance work rather than being inferred from the existing HTTP node.

## Local verification

Environment: macOS arm64, OpenJDK 17, Gradle 8.7, installed Chrome channel for Playwright. No Android target is attached.

```text
./gradlew :app:testDebugUnitTest --tests '*SyncContractTest' --tests '*NodeAuthorizationTest' --console=plain
  PASS

./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :relay:test --console=plain
  PASS; app aggregate 257 tests/38 suites, relay 30/4, Android-test compilation

PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- tests/relay-auth/s16-sync.spec.ts --workers=1
  PASS; S16 UI 1/1

PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
  PASS; Chrome 96/96

npm run typecheck:offline
  PASS

npm run build:embedded
  PASS; current Vite bundle packaged into app and relay

./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:bundleRelease :app:compileDebugAndroidTestKotlin :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease :relay:test :relay:build --console=plain
  PASS; matching APK/JAR artifacts rebuilt, app/relay tests, Android-test compilation and lint pass

python3 session/20261004_025831/verify_s04_artifacts.py
  PASS; app 257/38, relay 30/4, 5 embedded assets, 36 evidence documents, 150 links, status invariants
```

Durable regressions cover new/changed copies, destination drift conflicts, safe source deletion, destination-only retention, canonical source/destination authorization and the browser destination/conflict UI.

## Remaining S16 acceptance

- Add provider-boundary tests for actual SAF copy/rename/readback, full disk, revoked grant and process death between stage/publication/verification.
- Execute S16-D01/D02/D03 from [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md): two-endpoint/real destination hashes, changed/deleted/conflicting files, restart/retry/idempotency, offline and WorkManager behavior.
- Decide and implement a separately reviewed remote/multi-device synchronization adapter if S16 requires more than same-root SAF synchronization.

S16 remains ACTIVE and is not production approval.

## Publication

The local S16 implementation, tests, generated web assets and evidence were committed and pushed:

```text
0a881bd4 feat: implement verified synchronization
remote: origin/main
```

The commit publishes the implementation checkpoint only. S16-D01, S16-D02 and S16-D03 remain open.

## Rebuilt local artifacts

```text
version: 1.18 / code18
debug APK SHA-256: aea48be9dc7c7b41457a9e895e203148548fd57fdfd7b02a66830ad1d31cc201
test APK SHA-256: 0a2aeafdce11170cd773aecc4623563587960f5da313c0fa8493359c2f9c5963
release unsigned APK SHA-256: 57d52246066b1a4d3e5f241c181dfccc32cd4e681ad5387596419174961dd448
relay JAR SHA-256: 1a312975542a76a10ca652cec918c0fc72b54482ed5e6fb97c3da96db87c4a9b
source-set SHA-256: 45b2b2f702e6ff42676bee7e51c56662f57db5af253ec726614c3fa94ac7d580
```
