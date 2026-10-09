# S05 offline queue verification — phone and laptop

S05/C1-08; actual Android/provider checks are still unexecuted. Use the current matching host APK, browser and relay identified in [S05 evidence](../../session/20261004_025831/s05_evidence.md). Prior S04 APK hashes identify a different build. Step status/evidence: [PROGRESS](PROGRESS.md), [device ledger](DEVICE_TEST_LEDGER.md), [offline contract](S05_OFFLINE_CONTRACT.md).

## Manual phone-to-laptop checks

These checks use normal controls. No developer tools or USB debugging are required for manual contributions; full engineering verification follows separately.

1. Install the current debug-signed host APK normally. Use a disposable selected folder and harmless files. Establish/login as the host owner using the [phone setup guide](APK_VERIFICATION_S02_S03.md). The browser/relay must support `/api/offline/context`; an old deployed service cannot establish this new protocol.
2. Open **Files** on the laptop while connected so the host/session/root context is verified. Keep this tab/session. Prepare a small text file and a folder with nested/Unicode filenames; total <=25 MiB for each selection. Include a genuinely empty file.
3. Disconnect the laptop network, select the files/folder for upload, and check the **Action Queue**. “Saved locally” is valid only after storage commit. A storage-full/unavailable/oversize error must not add a success row. Reconnect, then reload the **same tab** without signing out. Verify the same queued names/destinations and use **Replay / recover**. Fully closing a tab may discard its session; a new login intentionally isolates previous work rather than guessing ownership.
4. Download each acknowledged file from the phone and compare its original contents/size; record whether the comparison is visual/text or an exact hash. Verify nested folder and Unicode names and zero-byte size. A partial batch must show its acknowledged count and stop on an uncertain file, not falsely report completed.
5. Queue a delete/rename on disposable data while disconnected. On reconnect, it must show **NEEDS_REVIEW** and must not execute automatically. Choose **Review source**, inspect the actual current source and approve deliberately. If the source changes or destination is occupied before execution, require **CONFLICT** and unchanged unrelated files.
6. **Move up** must persist order after reload. **Cancel** before dispatch must remove the local bytes/work. Cancel during an active replay must stop later files and report committed/uncertain effects honestly; already committed files or created parent folders are not rolled back. **Check receipt** can reconcile a lost response only when the original host confirms the matching completion; otherwise it stays stopped.
7. Sign out or switch to a different node/session. Previous work must not appear/replay under the new identity. After phone stop/start or root change, the old listener context must conflict rather than silently target a replacement root. **Discard local offline queues** explicitly removes browser-local queues/bytes, including unreachable expired sessions, without deleting remote files. Inspect original destinations before requeuing.
8. If the browser reports missing/corrupt cached bytes, **Reselect originals** must accept only the same original metadata/paths/content. Legacy metadata must be labelled unusable; its explicit discard controls must not fabricate files. The retained large-file resume manager may report **unconfirmed** after chunks: current legacy host finalization remains S06, so that is not a completed-file pass.

```text
Phone/Android/browser versions and current APK/build identity:
Selected disposable folder/provider and network:
Local save / reload / exact contents and names / empty file: PASS, FAIL or NOT TESTED
Original node/session/root isolation: PASS, FAIL or NOT TESTED
Review/conflict / reorder / cancellation and partial effects: PASS, FAIL or NOT TESTED
Storage/reselection/legacy/receipt recovery: PASS, FAIL or NOT TESTED
Comparison performed (visual/text/size or exact hash):
Actual error and redacted evidence:
Remaining untested cases:
```

## S05-D01 — Actual SAF provider instrumentation

Required: disposable Android installation, test-signed APK/test APK, a genuinely selected read/write SAF tree, installed SDK tools. This test refuses a missing/ungranted tree; it never silently skips. It creates/deletes only a unique `S05_test_<uuid>` directory under the supplied tree. Rotation instrumentation remains a separate disposable-target procedure.

After selecting/granting the disposable tree in the canonical host, set `SAF_TREE_URI` locally to that exact tree URI (do not put its value in published notes), then run from the repository root:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.pratham.cloudstorage.OfflineStorageInstrumentedTest \
  -Pandroid.testInstrumentationRunnerArguments.s05_tree_uri="$SAF_TREE_URI" \
  --console=plain
```

Require one executed passing test, no skip: actual staged readback/final bytes, genuinely empty file, Unicode/spaces exact name, two independent stages competing for one final name (one winner, no overwrite), abort cleanup, and deletion of the test-owned directory. Repeat for every supported provider, not only the default filesystem. Record APK/source/OS/provider identities and test results. A full all-class instrumentation run additionally needs this SAF argument; earlier Keystore-only tests can be selected with their class argument.

## S05-D02 — Native relay/P2P, interruption and authority loss

Use matching installed APK/browser/relay and the disposable tree. Record exact hashes for ordinary/empty/nested/Unicode files and **7 MiB + 17 bytes** (above the old generic-RPC frame boundary), then a selection at the **25 MiB** buffering bound. Inspect actual storage and staging cleanup, not connection/toast labels. Ordinary queue replay uses authenticated HTTP; separately exercise the same `/api/offline/*` handlers through the actual forwarded P2P transport fixture described in [S04 engineering procedure](APK_ENGINEERING_S04.md), without silently substituting HTTP for that transport test.

Execute and preserve each subcase:

- Missing/wrong/expired/revoked session, forged role/profile/peer, wrong node, duplicated context/fingerprint/selector and nested foreign/private/internal paths: denial before storage effects; valid authorized flow still passes.
- During provider read/write/commit, revoke the selected grant, change root, stop the listener, log out/reset owner or fail/full the disposable provider. No partial file is acknowledged complete; original occupied files stay intact; cleanup failure remains visible. Do not revoke grants or fill a provider containing files you need.
- Review a file/tree; replace bytes/provider document or add a descendant before approval/dispatch. Require conflict/denial without destructive mutation or projected private-scope bypass.
- Interrupt after dispatch but before browser acknowledgement; reconnect/reload only under the same valid context. Matching receipt recovers once; missing/running/failed receipt never triggers blind resend. Restart the listener so receipts are lost: context changes and old work stays blocked.
- Two tabs (with and without Web Locks), delayed callback after cancel/local discard, partial folder receipt progress, FIFO/reorder, denied/evicted/quota/corrupt browser storage, matching/mismatching reselection and legacy queues/resumes: no cross-owner exposure/replay or silent success.
- Retained native browser resume caller: freeze original node/session/root/destination/source/transformation, change them during async hash/transform/chunk/status/cancel, verify abort and explicit cleanup failures. Acknowledged chunks without final-file proof must remain unconfirmed; full resumable completion is still S06.

Available local regression commands, which do not replace target execution:

```bash
./gradlew :app:testDebugUnitTest :relay:test --console=plain
```

From `ui/`:

```bash
npm run typecheck:offline
PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
npm run build:embedded
```

Record tested source/artifacts, commands/actual statuses, provider effects, hashes, cleanup, browser/OS/network identities and every executed versus unexecuted subcase. Redact tokens/passwords/full capability URLs, file contents and actual selected-tree URI. JVM I/O fixtures and synthetic relay agents prove production contracts locally, not Android provider/runtime or actual NAT behavior. Missing target evidence is DEFERRED_TESTS, never DONE.
