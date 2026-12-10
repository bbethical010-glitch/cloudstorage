# Device run 2026-12-10, second OEM (OnePlus Nord 4, Android 16 / API 36, OxygenOS 16)

APK: debug 1.18/code18, SHA-256 `20bb784b1f6d3accf9b120981930b41b07ad113bc023fd41b1d1add7a57a909e`
(built 00:33 from 5a676694; S18 after it is relay-only). Render serves `index-Br9NiPTt.js`, same as local.

| Check | Result | Evidence |
|---|---|---|
| Instrumented suite | 7 pass, 2 skip (no SAF tree arg), 1 provisioning fail | NativeTransfers: `grantRuntimePermission` refused for shell (OnePlus "permission monitoring"); not an app assertion |
| P1 specialUse FGS | PASS | `ServerService isForeground=true types=0x40000000` |
| P2 no dataSync timeout | PASS | `data_sync_fgs_timeout_duration=60000`, app backgrounded 2 min: HEARTBEAT_SENT #60–#74 every ~5 s, no timeout, still foreground; override deleted |
| P5 fresh setup fields empty | PASS (instrumented) | `ownerSetupSubmitsEnteredUsernameInsteadOfHardcodedOwner` types "alice" and asserts exactly "alice" (append would give a prefix). Manual observation was confounded by the owner doing setup on the phone at the same time |
| P6 console login clean profile | PASS | Fields empty; autocomplete=username / current-password |
| P8 background card | PASS | Not exempt → card shown; after "Unrestricted" (deviceidle whitelist) node ONLINE and card hidden |
| Wake lock without exemption | Observed | `EasyStorage::NodeHostWakeLock` PARTIAL held, not DISABLED (unlike vivo) |
| P10 boot broadcast via adb | Not possible | Android 16: `SecurityException: not allowed to send broadcast BOOT_COMPLETED from uid=2000`; needs a real reboot |
| CI note | Infra | main run 48382706129 failed with "Timeout waiting for emulator to boot", not a test failure |

## Defects found (2026-12-10 10:12–10:18)

### D1 FAIL (S10 lifecycle): native crash when the node stops after an OEM freeze
- 10:12:04 owner opened the battery page from the Home card; 10:12:33 OnePlus "Hans" froze uid and blacklisted its network (`OAppNetControlService Hans update [uid=true]`), wake lock released at the same moment.
- 10:13:23 `ActivityManager: Stopping service due to app idle … ServerService`.
- 10:14:35 relaunch thawed the process: `SERVICE_DESTROY`, `RELAY_CLIENT_STOP_REQUESTED`, `WEBSOCKET_SESSION_END`, then SIGILL in `libjingle_peerconnection_so` `PeerConnectionFactory.nativeFreeFactory` ← `PeerConnectionFactory.dispose` ← `WebRTCPeer.destroy` ← `RelayTunnelClient$start$1$1` (DefaultDispatcher).
- Cause: `RelayTunnelClient.stop()` destroys the PeerManager on the caller thread while `scope.cancel()` makes the session `finally` destroy the same manager on a worker thread. Sequential double dispose is caught (Java null check throws ISE); concurrent dispose double-frees the native factory. A normal stop at 10:18:03 did not crash (race not hit).
- Fix in place: `WebRTCPeer.destroy()` and `PeerManager.destroy()` run once (AtomicBoolean). Normal stops (10:18, 10:57) did not crash; the freeze-thaw race itself was not re-run.

### D2 FAIL (S08/P9, OEM background): OnePlus freezes the node ~30 s after leaving the app when battery use is "Optimised"
- "Allow background usage" ON + "Optimised" is not an exemption (`deviceidle whitelist` 0). The card's copy told users to "Allow background activity", which leads to this state.
- Owner-approved setting changed to "Unrestricted" at 10:19: `deviceidle whitelist` now lists the app.
- Fix: card and RELAY_CONNECTION_DROPPED guidance now name "Unrestricted" and say "Allow background usage" alone is not enough.
- P2 PASS is limited to the dataSync-timeout override; it does not show background survival without the exemption.

### Notes
- Instrumented run: `NativeTransfers` provisioning failure only. Do not re-run `connectedAndroidTest` with a real owner on the phone: it uninstalls the app.
- Home's clickable cards have no content descriptions (accessibility note for S22/S23).

## Second session block (10:20–11:11), APK `e6c8bac7…` then `d4c9d254…` (D1/D2 fixes + embedded D3 bundle)

| Check | Result | Evidence |
|---|---|---|
| P3 screen-off upload, charging, exempt | PASS | Screen Dozing 30 s+ throughout; new 7 MiB SHA-256 `6c52a8af…` equal on phone; 0 `RELAY_TRANSPORT_RESET` |
| P7 typed duplicate error | PASS | Heading "ALREADY ON THE PHONE" + explanation; code only as detail (`HTTP 409 · UPLOAD_CONFLICT`); no duplicate written |
| M1 (relay path) | PARTIAL | Login, list, create folder, delete file PASS; rename FAIL (D5); folder rename/delete has no UI (D4) |
| M2 1/7/50 MiB upload | PASS (bytes) | SHA-256 equal on phone (`72666320…`, `c07c7d35…`, `cbf7d93d…`); 50 MiB took ~205 s, screen off. UI false failure on 50 MiB (D3) |
| M3 download | PASS | Downloads through the console's verifying path: 1/7/50 MiB hashes equal; 50 MiB in <54 s |
| M5 interrupt mid-upload | PASS | Node stopped after 2 chunks: no crash, no partial file, console "Your phone went offline while sending part 4… (HTTP 504 · NODE_UNREACHABLE)", transfer FAILED. Retry: exactly one file, SHA-256 `59117a95…` equal. Retry hit D3 again |
| M7 screen off 5 min | PASS | Dozing 5 min, FGS kept; first `/api/files` 200 in 618 ms |
| NativeTransfers instrumented | PASS | After test fix (grant only if missing): OK (1 test) |
| P10 real reboot | FAIL | Node running + `node_was_running=true` before reboot; after boot+unlock no ServerService, BootReceiver never logged, no app process start. Suspected cause (not shown): OnePlus "Auto launch" restriction; re-test with it enabled. App shows "DEVICE OFFLINE • TAP TO START" (truthful) |
| Direct path (WebRTC) | Not tested | Console does attempt WebRTC; ICE FAILED and it fell back to the relay. Mac and phone were on different subnets, so this is not a same-LAN result. CLAUDE.md note "console does not initialize its WebRTC hook" is stale |
| Not run | — | P4 (unplugged, needs wireless adb), P11, M4 (needs viewer/contributor accounts), M6 (session revoke) |

### D3 FAIL (S06/S08): large upload reported as timed out while the phone saves it correctly
- `/complete` goes over the tunnel control path with a 20 s deadline (`RelayControlRequests.timeoutMillis`). Publishing 50 MiB on this phone takes longer, so the browser gets `HTTP 504 · LOCAL_NODE_TIMEOUT` while the node finishes and the file hash is correct. Reproduced twice (M2, M5 retry).
- Phone write throughput ~0.3 MB/s (each 5 MiB chunk ~15 s in "extraction"): performance follow-up.
- Node evidence: both 50 MiB upload records in `files/upload-journal-v1` are `COMPLETED`, error null, so polling `/status` after the 504 would have returned the proof.
- Fix (console `UploadManager`): on 504 from `/complete`, poll `/status` (same lock, idempotent) for up to 10 min; accept only COMPLETED with matching proof. 3 new Playwright cases. Needs a Render deploy to verify live.
- Still affected, not fixed: `ResumableUploadManager.ts` and Android `RemoteNodeClient` (`upload_complete`) use the same 20 s path.
- Open: after the first 504 the transfer dock stayed at "57% REPORTED, Active"; not explained.

### D4 FAIL (S11/S17): folders cannot be renamed, deleted, moved or shared from the web console
- `FolderGridV2` supports `onOpenOptions`, but `WebConsoleV2` never passes it; folders are not selectable. Not fixed yet.

### D5 FAIL (S11): console rename always fails on a real node
- Console sent `path=<file path>` and `id=<SAF content URI>`; node expects `path=<parent folder>`, `id/oldName=<entry name>` → `400 INVALID_AUTHORIZATION_INPUT`. The UI-repair mock encoded the same wrong contract.
- Fix: `handleRenameItem` derives parent and stored name from `item.path`; mock now mirrors `ServerService /rename`. Needs deploy to verify live.

### D6 FAIL (S09 truthful UI, M1 "shows the active transport")
- While relay uploads/downloads worked, the console sidebar said "CONNECTING TO HOST · Waiting for the host connection to become usable." and "Host name unavailable"; the inspector said "Transport not reported" / "Direct Channel: Not reported". Open.

### Other notes
- Console polls `/api/offline/context` once per second through the relay (load/battery follow-up).
