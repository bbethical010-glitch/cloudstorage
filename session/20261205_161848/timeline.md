# Timeline — 20261205_161848

- 16:18 Session opened. Day 1 plan: session records → trace streaming upload path → root cause of 3/7 MiB reset → relay JVM reproduction test → checkpoint.

- 2026-12-05 (later): Traced RELAY_TRANSPORT_RESET. It is emitted only in app RelayTunnelClient.kt:584 (handleRelayConnectionFailure) when RelayConnectionPolicy.isRecoverableTransportFailure(error) is true, i.e. the whole tunnel WebSocket dropped. It is not a relay HTTP error code. Relay upload framing (forwardStreamingEnvelope) uses 64 KiB binary frames, so the relay 8 MiB maxFrameSize is not the relay->agent cause. Root cause NOT yet established.

- 2026-12-05 (later): I added relay/src/test/.../RelayUploadResetReproTest.kt, which runs the real relayModule against a synthetic agent in 5 cases: 3 MiB+17, 7 MiB+17, 7 × 1 MiB, a 20 ms/frame slow reader, and a 22 s stall after frame 10. I ran `./gradlew --console=plain :relay:test --tests "*RelayUploadResetRepro*" --tests "*RelayStreaming*"` and got BUILD SUCCESSFUL with all tests passing. The relay JVM code does NOT reproduce the reset. Leading hypotheses: (a) inline SAF writes and SHA-256 hashing in the app's StreamingUploadProxySession block the OkHttp reader thread (ping 15 s, read timeout 45 s); (b) the Render proxy drops the connection while the relay floods 64 KiB frames without flow control. I recorded the device logcat capture as DEFERRED_TESTS in the ledger and updated the PROGRESS pointer. No source fix has been made.

- 2026-12-06 13:35: Check 1 done. Added app/src/test/.../RelayTunnelFloodTest.kt (untracked): fake Netty relay (ping 20 s, timeout 60 s) floods 7 MiB+17 in 64 KiB packets; client uses the app's OkHttp config (ping 15 s, 45 s timeouts, 5 s heartbeat on Dispatchers.IO) and calls the real StreamingUploadProxySession.handlePacket inline, slowness injected via onProgress. Results (app/build/flood-test-results.txt): baseline 5 ms/packet OK; 150 ms/packet OK; 8 s stall OK; 14 s stall OK; 20 s stall and 40 s stall FAIL with SocketException: Broken pipe, relay CLOSED_ABNORMALLY (no close frame), detected when the loop resumes; heartbeat gap stayed ~5 s throughout. Exact close mechanism (OkHttp ping vs relay ping) not pinned. Wrote phone-checks.md for device checks 2 and 4.

- 2026-12-06 13:53: Built a device test kit for a remote tester (Windows + Antigravity): session/20261205_161848/phone-kit/ (+ phone-kit.zip). Render serves console index-D4jruRtx.js = HEAD, so the APK (debug, 1.18, sha256 7fb8e2dd...f901) and the relay installDist were built from `git archive HEAD` in scratch, excluding the uncommitted 1 MiB chunk change so check 4 compares like with like. Kit: PROMPT_FOR_ANTIGRAVITY.md, FRIEND_CHECKLIST.md, REPORT_TEMPLATE.md, phone-check.ps1 (not run here: no PowerShell on this Mac). Binaries excluded via .git/info/exclude; do not commit them.

- 2026-12-07 14:00–14:15: Device run on vivo V2544 / Android 16 over USB (SDK adb; Homebrew adb 35 did not see it). Installed the HEAD debug APK and set log.tag.RelayDebug/RelayTunnelClient=D (vivo hides Log.d; restored afterwards). Through Render on mobile data with the screen on: 1, 3 and 7 MiB PASS. Screen off: a re-upload of the same file gave 409 (duplicate-upload artifact). A fresh 7 MiB file gave 502 after ~23 s of app silence, then RELAY_TRANSPORT_RESET SocketException (socketRead0) and a reconnect; heartbeats stopped again after 14:12:59. isFrozen=false, Doze inactive, Wake Locks size=0, so the CPU suspends because the relay host path holds no partial wake lock. Evidence is in device-20261207/ (redacted). Check 4 was skipped. Side findings: the 409 message is confusing for re-uploads; the analysis script's heartbeat-gap figure does not count the gap from capture start.

- 2026-12-07 14:20–14:55:
  - Implemented the wake lock (NodeWakeLock.kt) and typed error screens (console uploadErrors.ts, requestState/ErrorStateV2; native AndroidErrorCatalog, RelayIssueCardV2, error card kinds).
  - Retest with the wake lock only: FAIL. vivo froze the app on screen-off (`DISABLED mIsFrozen` wake lock, no heartbeats); the 409 was a re-upload of a completed file.
  - An adb deviceidle exemption showed the app stays alive (diagnostic, then reverted). Added BackgroundAccessCardV2, which opens the battery optimization list (no new permission).
  - The owner set the exemption via the card. A screen-off 7 MiB upload through Render PASSED with 0 resets and 5 s heartbeats.
  - Simulated battery: lock churned about every 2 s under console polling; added a 30 s work grace and the re-run showed no churn.
  - 318 app unit tests and lint pass; relay tests, UI typechecks and 29 Playwright checks pass; embedded console rebuilt (index-SsRNufKq.js). Debug log tags restored. Nothing committed.

- 2026-12-07 15:00–: Day 2.
  - Committed Day 1 as 48dc9c0b (investigation) and ec3a8cb8 (fix) on branch s08-relay-upload-reset; pushed.
  - Reverted the 1 MiB chunk to 5 MiB (device-verified) and updated the spec.
  - Added the relay 50 MiB (10×5 MiB) case and the app StreamingUploadReassemblyTest (3 cases).
  - First gate run: check:browser had 2 failures in ui-repair-phase4. A plain 503 was classed phone-unavailable, and the duplicate operation banner appeared on Transfers. Both fixed and the specs pass.
  - Wrote docs/production/MONTH_PLAN_2026-12.md. Top risk: dataSync FGS 6 h/24 h limit at targetSdk 35.
- 2026-12-07 15:25: Deployed. main = 2689985f (merge of Day 2 on top of PR #3, a5006879), pushed. Render auto-deployed; the live relay serves index-CyoyIT9Y.js with the typed upload error copy; /health 200. Gates before push: check:ui, check:browser 267, check:gradle (321 app / 63 relay), check:artifacts all pass (after regenerating stale lint and test-APK evidence).
- 2026-12-07 15:30–: Day 3.
  - PR-05: stale bundles app/src/main/assets/{public,webui} (July, `useState("admin")`) removed. StaticAssetPolicy now refuses traversal outside assets/web. Added autocomplete hints and credential-fields.spec.ts (2 tests).
  - R1: specialUse chosen by the owner. Manifest, startNodeForeground() (SPECIAL_USE on API 34+), PermissionAndPrivacyPolicyTest, and S20/S21 docs updated. 324 app unit tests and lint pass.
  - The phone disconnected from adb, so the device check is deferred in the ledger.
- 2026-12-07 (Day 4):
  - npm test (check:ci) passes from a clean tree at 9b820906; build hashes recorded in PROGRESS.
  - Found the canonical CI workflow disabled in GitHub and the instrumentation workflow failing at setup-android (removed 'tools' package). Pinned platform-tools in both workflows.
  - Wrote phone-return-checklist.md (P1–P9).
- 2026-12-07 (Day 5):
  - Instrumentation CI: setup fixed, now failing at emulator boot without KVM. Added a KVM udev step and a boot timeout.
  - Tried an S08 matrix on a local emulator (AVD s08_matrix, android-37.2 arm64): QEMU mprotect permission denied, adb offline. Abandoned the attempt and stopped the emulator.
  - Wrote the S08.6 matrix as M1–M7 in phone-return-checklist.md. Proposed S08 → DEFERRED_TESTS and S09 ACTIVE (needs owner authorization).
- 2026-12-07 (S09):
  - Owner authorized S08 → DEFERRED_TESTS and S09 ACTIVE; status table updated.
  - V2 audit: web is clean. Native fixes: Home status now from TunnelStatus; Shared-screen fake "PROTECTED & SECURE", "0 CONNECTED" and the SecureVault placeholder path replaced.
  - Added TruthfulHostStatusTest (3). Combined npm test gate running.
- 2026-12-09:
  - Recorded the 2026-12-07 device run in the ledger (P1, P2, P8 and S09 status PASS; matrix not started).
  - PR #5 CI: the emulator boots now (KVM), and 8 instrumentation tests run with 4 failing for setup reasons. Fixed in f4e9e381: scroll before click; Assume-skip for SAF-tree tests; grant POST_NOTIFICATIONS.
  - Owner direction: code fixes now, device tests later. S09 → DEFERRED_TESTS, S10 ACTIVE.
  - S10: confirmed that boot recovery was broken on Android 15 with dataSync and is fixed by specialUse. Guarded startForeground in both services. Added BootRecoveryServiceTypeTest (2) and phone checks P10/P11.
- 2026-12-09 (S11):
  - S10 committed (0b99a7fb) and set to DEFERRED_TESTS; S11 claimed.
  - V2 regression fixed: a file tap opened Rename instead of the file. The file now opens via NativeFilesController.open → ACTION_VIEW.
  - Added FilesScreenV2InstrumentedTest (2). Fixed the broken screenshot test; check:gradle now compiles screenshot tests.
  - PR #5 CI instrumentation passes for the first time: 6 passed, 2 skipped, 0 failed.
- 2026-12-09 (S12):
  - PR #6 merged (S10/S11); main is 84388403 and Render serves index-BB8dF8U2.js.
  - S11 → DEFERRED_TESTS; S12 claimed.
  - Fixes: metric labels, the history header, the progress caption with an unknown size, and notification wording shared with Home. TruthfulHostStatusTest now 5.
- 2026-12-09 (S13):
  - S12 → DEFERRED_TESTS (PR #7); S13 claimed.
  - QR: centralized JoinLinkContract.qrPayload; no more `ENABLIT_NODE` dead QR.
  - Public share "Download all (.zip)" wired to download-archive with an EOCD completeness check.
  - Tests: JoinLinkQrPayloadTest (2) plus 2 Playwright tests.
- 2026-12-09 (S14):
  - Owner chose to finish the vault in V2 now.
  - V2 encrypted upload (vaultUpload.ts) and encrypted folders; VaultPathPolicy native guards. crypto.ts unchanged.
  - Tests: S14 spec 8/8, VaultNativeGuardTest 2/2.
  - S14 still needs an external crypto review before DONE.
- 2026-12-09 (S15):
  - S14 deferred (crypto review = release gate); S15 claimed.
  - Closed the OWNER-invite side door (create, API, redeem).
  - Invite creation no longer crashes the app on error. Added OwnerInviteLimitTest (3).
- 2026-12-09 (S16): S15 deferred; S16 audited. The sync engine has no V2 UI. Owner decision: cut sync from v1 (engine and API kept, inert). S16 → DEFERRED_TESTS as a recorded scope cut.
- 2026-12-10 (S17):
  - S16 scope cut committed; S17 claimed.
  - Fixed the dead "connect code": Home shows/copies the console link, and the browser accepts a link or node ID (parseConsoleTarget).
  - Loopback-only exposure confirmed; surfaces declared. console-entry.spec.ts (2).
- 2026-12-10: S17 gate green on rerun. Flaky 5 s waits under full-suite load (owner-bootstrap 12-09, auth-recovery 12-10) both pass 3/3 alone; noted as a test-reliability item.
- 2026-12-10 (S18): S17 deferred; S18 claimed. Constant-time admin token (AdminTokenTest 2). Infra acceptance listed as owner actions.
- 2026-12-10 (device, OnePlus): P1–P3, P5–P8, M2 bytes, M3, M5, M7 pass on the relay path. Defects D1–D6 and P10 recorded; D1, D2, D3 (console), D5 fixed and gated. See device-20261210/summary.md.
- 2026-12-10 (after PR #12): D4 folder actions, D3 Android RemoteNodeClient status polling, D6 abort-not-offline fixed with tests.
- 2026-12-10 (after PR #13): upload chunk timing instrumentation; offline-context polling removed from the 1 s tick; CI emulator switched to API 34 ATD.
- 2026-12-10 afternoon (device): throughput fix verified (10.9 s → ~1 s per 5 MiB chunk); D3/D4 live pass; D5 empty-body and D6 agent-return fixes added.
- 2026-12-10 14:37: P10 PASS on OnePlus with Auto launch on (boot recovery ~2 min after boot, tunnel connected).
- 2026-12-10 14:50: Auto launch guidance card added; shown, Open Settings and It's on verified on OnePlus.
- 2026-12-10 15:00: ICE restart loop after relay fallback fixed (bounded direct retries) with a clock-driven Playwright test.
- 2026-12-10 evening: FINAL_TEST_PLAN.md written; CW1–CW5 code items done (crash capture, a11y roles, RFC 5987 download names, Playwright 10 s expect, two chunks in flight).
