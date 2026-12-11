# 2026-12-11 evening device run (vivo V2544, Android 16 / API 36)

- APK: debug 1.18/code18 from HEAD 126f0957, SHA-256 `fd06ca80e94e39ea9a3c44e7faf13364b372186cefabdb324ac215b5c038e8e8`
- Test APK (installed, not run): SHA-256 `de0bfa655771fca2bf41665c57d293edaff5fc8f1844cb2b45124fced583a208`
- Install: `adb install -r` over the 12-07 build (owner data kept). USB-powered, mobile data (5G/LTE).
- Phone owner already set up; battery exemption already on (deviceidle whitelist).
- `app-events-redacted.txt`: the app's own event log (RelayDebug) with IDs, hashes and the relay host replaced.
  The full logcat was kept off the repo (it holds device identifiers).
- The owner used the phone during the run (opened notification settings, started the node, started a
  33 MiB transfer), so not every screen change was the test's doing.

## Results

| Row | Result | Evidence |
|---|---|---|
| A4 notifications denied | PASS | `pm revoke` killed the app; on reopen Android asked "Allow Enablit to send you notifications?"; after "Don't allow", tapping start logged `UI_NODE_START_BLOCKED notifications_disabled` and opened Enablit's notification settings; no crash. Re-granted, user-fixed flag cleared (original flags restored) |
| A5 16 KB | PARTIAL | `libjingle_peerconnection_so.so` stored uncompressed at a 16 KiB-aligned offset, `extractNativeLibs=false`, `pageSizeCompat=0`. Device page size is 4 KiB, and the library had not loaded yet (no peer), so a 16 KiB runtime load is not shown |
| A6 backup | PARTIAL | `bmgr backupnow` → "Backup is not allowed"; package flags have no ALLOW_BACKUP. Device-to-device transfer not tested (needs a second phone); its rules exclude all domains |
| A7 upgrade | PASS | `install -r` over the 12-07 build; owner prefs kept; node started; same console link |
| A8 diagnostics | FAIL (D7) | `DiagnosticsScreen` is not reachable from any V2 screen (no caller), and the error copy tells users to "Open View logs", which does not exist |
| B1 specialUse | PASS | `isForeground=true types=0x40000000` |
| B2 dataSync limit | PASS | 60 s override, 125 s in the background, 25 heartbeats, still foreground, no timeout; override deleted |
| B6 Auto launch card (vivo) | PASS | Card shown after the battery exemption with vivo copy ("Autostart"); OPEN SETTINGS opens the Settings home; Back returns to the app. "IT'S ON" not pressed (owner's choice) |
| B9 refused start | PASS (permission path) | Same as A4: start is refused before the service starts, with guidance. Start-from-background not tested |
| B12 kill / recents | PARTIAL | `am kill` with the node running: same PID, still foreground. Recents swipe: node kept running (same PID, 8 heartbeats in 30 s), but the card was still in recents afterwards, so the swipe may not have removed the task. Stop from the notification not tested (the owner had a transfer running) |
| S09 truthful status (phone) | PASS | Phone lost DNS twice (20:21–20:23, 20:32–20:34, network switch). Home showed "CONNECTION TO THE RELAY DROPPED" / "RUNNING • CONNECTING TO RELAY…" / RECONNECTING, then ONLINE only after `TUNNEL_STATUS Connected` at 20:34:05 |
| P8 check-in | PASS | `CONTROL_CHECKIN reason=push_token status=200` 20:06:42 and `reason=periodic status=200` 20:06:44; D1 `nodes` row for this phone, code 18, SDK 36, notifications 1; node start at 20:07:28 sent no check-in (10 min throttle). A later start during the DNS outage logged `reason=node_start status=none error=unreachable` without blocking the start |
| P11 push | PARTIAL | Token stored (D1 `push_tokens`, 20:06:42). Phones → Send test not run (owner skipped) |
| P13 notifications off | NOT RUN | With notifications off the node cannot start, so only the 6 h periodic check-in reports it; `cmd jobscheduler run -f` did not make WorkManager run it early (it counted as a failed run and re-enqueued at 20:31:57). Notifications were re-granted afterwards, so the next periodic run (about 02:32) does not test P13. Gap: after notifications are turned off, the dashboard shows Push: On for up to 6 h |
| P14 control room | PARTIAL | Send to Everyone: campaign `spHQX8-cnP4d` created 20:11:39, `sent=1`; the phone posted it at 20:11:42.65 (tag `announcement-spHQX8-cnP4d`); audit `notification.send`. The "[Test]" single-phone send was not run |
| P15 channels | PARTIAL | Announcement → channel `announcements` (importance 3), shown by Android with the app in the background. Service alert `CivmAxv_Jl2P` (cloud_status, high) sent 20:22:51, received in the foreground at 20:23:03 (`PUSH_RECEIVED`), routed by its `channel=cloud_status` data to "Cloud status" (importance 4). The owner cleared it before it was inspected, so the posted channel is from the code path, not `dumpsys` |
| P16 scheduled | NOT RUN | Owner skipped |
| D8 (new) | FAIL | The app re-posts all old upload notifications from the 12-07 runs ("Upload: Completed" ×4, "Upload: Interrupted — check source" ×1) when the transfer list changes: at launch (20:06:18) and again at 20:35:25 after the owner had cleared them |
| (observed) | UNEXPLAINED | 20:35:25: a 33 MiB upload record "Waiting for sender", 0 B, no upload/chunk/stream event in the node log; the owner was using the phone |

## Not run in this session and why

- Need a fresh install (wipes the owner): A1, A3. Need identity rotation (changes the console link): C3 rotation.
- Instrumented tests: `am instrument` restarts the app process, which would have stopped the owner's running node and transfer.
- Need the owner at the browser or phone: C, D, E, F, G, I, J, K, L rows; P10 (global config; also reaches the other phone).
- Need infrastructure or hardware not available: P8b and P12 (relay link not live: PR #17 + Render secret), H1–H3 (same-Wi-Fi / TURN), M1–M2 (OTG/SD), B14 (minimum-SDK device), F9/L4 (second node), C4 (Render redeploy), C6 (signed release build), N1 (TalkBack listening), O1–O4 (multi-hour soak), B4 (unplugged), B7/B8/B10/B11 (reboot, freeze, 30 min idle).

## Follow-up fixes (21:20), not yet on the phone

- D7: Settings → "Logs & diagnostics" → VIEW LOGS opens the Diagnostics screen; error copy says "Open Settings → View logs".
- D8: `TransferNotificationPolicy` treats saved history as a baseline on first render (only active transfers and outcomes from the last 15 min are posted) and does not replay outcomes that happened while notifications were off.
- App unit tests 378/378, lint and both APKs pass. Debug APK SHA-256 `4333c8c4056058359d59…`. The phone disconnected before install; re-check A8 and L5.
