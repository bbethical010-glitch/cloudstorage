# S06 Engineering APK Procedure — Verified Uploads

This procedure belongs to S06/C1-09. It is the exact target procedure for the device rows in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md). It does not count as executed until a matching APK, source, relay, browser, phone/OS/provider and network are recorded with actual byte/status evidence.

## 1. Matching artifacts and setup

1. Build the current source with the S06 command from `PROGRESS.md`. Record the source-set digest, debug APK SHA-256, test APK SHA-256, relay JAR/container identity and UI asset parity.
2. Install the matching debug APK on a disposable Android phone or emulator. Do not use a storage tree containing files that must be preserved.
3. Establish the local owner, select a writable SAF tree, start the node and connect the matching browser/relay. Record Android version, device model, provider type/location, browser version, relay endpoint, node ID and network path.
4. For instrumentation, set the granted disposable tree only in the local shell; never put the URI in evidence:

```bash
export SAF_TREE_URI='content://<disposable-granted-tree>'
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.OfflineStorageInstrumentedTest \
  -Pandroid.testInstrumentationRunnerArguments.s05_tree_uri="$SAF_TREE_URI" \
  --console=plain
```

The command must execute non-skipped tests. A missing device, missing emulator binary/AVD or missing tree is `DEVICE-BLOCKED`, not a pass.

## 2. Versioned HTTP/relay upload matrix

Use harmless files and record source SHA-256, final SHA-256, byte count, final canonical path, response status/body classification and whether the staging directory is empty afterward.

| Case | Expected result |
| --- | --- |
| Empty root file | One zero-length chunk is accepted; final proof is `COMPLETED`, `bytesWritten=0`, empty-file SHA-256 and exact Unicode filename. |
| Nested folder and Unicode/space name | Init/chunks/final proof preserve exact segment boundaries and filename; no truncation or sanitized substitution. |
| `chunkSize + 1`, exact boundary and out-of-order chunks | Valid bounded chunks complete only after all acknowledgements; short, long, duplicate-index, bad hash and malformed status are rejected without publication. |
| Existing destination | Init or completion reports conflict; the original bytes remain byte-identical. No implicit overwrite/delete is allowed. |
| Two same-destination jobs | Distinct fingerprints/staging; one successful publication cannot cause the other to replace or delete it. |
| Session logout, generation/root change and stale `X-Storage-Context` | Current request fails closed; no later chunk/finalization is accepted under the old authority. |
| Full/failing provider and process death during verification/publication | Unpublished staging is cleaned only when confirmed; uncertain publication becomes reviewable and is never blindly resent. Restart must recover the journal state honestly. |
| Legacy route probe | `/api/uploads/init`, `/api/upload_chunk`, `/api/upload_complete`, folder-manifest/folder-complete and archive/archive-chunk return `410 UPLOAD_CONTRACT_V1_REQUIRED` before provider mutation or stream buffering. |

Run the same matrix through the relay endpoint and, where supported, through the browser’s forced HTTP path. A successful UI label without final proof is a failure.

## 3. Forced native P2P/DataChannel matrix

Use the installed matching app/browser and force the native WebRTC path; do not accept HTTP fallback as evidence. Capture the selected ICE transport and actual request path. For a file selected through the native remote-client flow:

1. Confirm the authenticated DataChannel is open and the remote v1 context contains `UPLOAD` and the expected storage identity.
2. Upload empty, Unicode/root, nested and boundary-sized files. Verify source/final SHA-256 and exact bytes on the phone’s SAF tree.
3. Interrupt during context, init, an acknowledged chunk, an unacknowledged chunk and finalization. The caller must wait for matching acknowledgements and final proof; it must report unconfirmed/review rather than completed when the result is unknown.
4. Change session, root or destination while an asynchronous hash/chunk is active. The original transfer must stop and must not substitute the current global credential or destination.
5. Retry a matching acknowledged chunk and replay a persisted journal after process restart. The host must be idempotent for the same hash and reject mismatched retries.
6. Cancel before publication, during review and after confirmed publication. Only the first case may remove unpublished bytes; a published/or uncertain destination must be preserved for inspection.

Record every subcase separately. If the P2P channel is unavailable, record the exact fallback/connection result and mark the native row `NOT RUN`; do not convert it into an HTTP pass.

## 4. Evidence and cleanup

Record command output, test counts, APK/source/relay identities, device/OS/browser/provider/network, expected versus actual status, source/final hashes, staging cleanup and screenshots/log references with tokens, full URLs, tree URIs and private filenames redacted. Remove the disposable owner, test files, staging and links after completion. Append failures; do not replace earlier device-blocked history.
