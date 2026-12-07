# Handoff: S08 Day 1

Status: the Day 1 plan is complete. The reproduction attempt is done, and no fix has been made. Nothing is committed.

Established:
- RELAY_TRANSPORT_RESET is an app-side log in RelayTunnelClient.kt:584 (handleRelayConnectionFailure). It is written when the tunnel WebSocket fails with a recoverable transport exception, meaning the whole tunnel drops.
- The relay sends upload data to the agent in 64 KiB binary packets (forwardStreamingEnvelope, RelayServer.kt 818–862), with no flow control.
- The new relay/src/test/.../RelayUploadResetReproTest.kt (untracked, 5 cases) and RelayStreamingTest pass. The relay JVM code does not reproduce the reset.
- The uncommitted 1 MiB UI chunk change (uploadContract.ts) is containment only.

Check 1 (2026-12-06): RelayTunnelFloodTest (app JVM, untracked) shows one frame-loop stall of 20 s or more drops the tunnel with SocketException (the device's class) while heartbeats keep flowing; 14 s or less, and steady 150 ms/packet, survive. Normal per-packet work (cache-file write + SHA-256) is far below that, so the device must show what pauses the loop (GC, lock, slow storage) or rule it out. Phone procedure: phone-checks.md.

Device run (2026-12-07): reproduced on vivo V2544 / Android 16 with the screen off only. The app goes silent (CPU suspended, no wake locks held, process not frozen), then the tunnel resets with SocketException and the upload gets 502. With the screen on, 1/3/7 MiB all pass. Root-cause candidate: ServerService/RelayTunnelClient hold no PARTIAL_WAKE_LOCK (only WebRTCPeer/P2PClientService do). Proposed fix (needs approval): hold a partial wake lock in the host while the relay tunnel is connected, or at least while a relay stream or request is in flight, then re-test with the screen off. Evidence: device-20261207/.

Fix (2026-12-07, uncommitted, verified on vivo while charging): NodeWakeLock.kt (partial wake lock: charging+tunnel, or work plus 30 s grace on battery) and BackgroundAccessCardV2 (prompt to exempt from battery optimization; the vendor freezer disables wake locks otherwise). Typed error screens are in the console (uploadErrors.ts, requestState, ErrorStateV2, WebConsoleV2) and native (AndroidErrorCatalog, RelayIssueCardV2, OperationErrorCardV2). Open items: a real unplugged screen-off run, a second OEM device, a Render deploy (needs approval) so the console error screens and new bundle are live, and the commit decision. Consider whether to request REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (Play-restricted; owner decision).

Day 2 (2026-12-07): done, pending the final gate run.
- Chunks are back to 5 MiB.
- Added the relay 50 MiB test and the app StreamingUploadReassemblyTest.
- Fixed the console regressions the gate found.
- Plan: docs/production/MONTH_PLAN_2026-12.md.

Next is Day 3:
- the `admin` prefill check (S03);
- the owner decision on the foreground-service type (R1: dataSync is capped at 6 h/day on Android 15+).

Next (exact):
1. Device: run the DEFERRED_TESTS logcat capture recorded in docs/production/DEVICE_TEST_LEDGER.md (2026-12-05 entry). This is manual, on a separate device.
2. App: check whether StreamingUploadProxySession.handlePacket (SAF write and SHA-256) runs on the OkHttp WebSocket reader thread. If it does, design a bounded off-thread pipe and add an app unit test that shows pings and heartbeats are not starved.
3. Relay: assess flow control or backpressure for forwardStreamingEnvelope (for example, a bounded outgoing queue or agent acks) against the Render proxy behavior.
4. Keep the commit decision with the user. Untracked items to hand off: the repro test and this session folder. Never commit relay/relay-data/.
