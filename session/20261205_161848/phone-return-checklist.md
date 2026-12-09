# Phone checklist: run when the vivo is back on USB

Done 2026-12-07: P1, P2, P8 PASS; M2 partial (1/3/7 MiB hashes match). All remaining rows are DEFERRED_TESTS in `docs/production/DEVICE_TEST_LEDGER.md`. Use the SDK adb
(`~/Library/Android/sdk/platform-tools/adb`); Homebrew's adb 35 does not see this phone. Before
starting, set `log.tag.RelayDebug` to D, because vivo hides `Log.d`. Clear it again at the end.

| # | Check | How | Pass |
|---|---|---|---|
| P1 | specialUse node service (R1) | Install the current debug APK and start the node. Run `dumpsys activity services com.pratham.cloudstorage`. | `ServerService` is foreground with types=0x40000000 |
| P2 | No 6-hour stop | `device_config put activity_manager data_sync_fgs_timeout_duration 60000`; app in background for 2 min; then `device_config delete …` | Heartbeats continue, no `SERVICE_TIMEOUT`, node still connected |
| P3 | Screen-off upload, charging | Exempt in battery settings; screen off for 30 s; upload a new 7 MiB file through Render | Passes with 0 `RELAY_TRANSPORT_RESET` |
| P4 | Screen-off upload, really unplugged | Same as P3 with the cable out. Record the result afterwards from the app's View logs | Upload passes; at worst, a short reconnect before the first request |
| P5 | PR-05 fresh setup | Only with the owner's OK: clear app data (`pm clear`), then run setup again | Username and Password start empty |
| P6 | Console login on a clean browser | Fresh browser profile and the live console | Fields are empty, with autocomplete=username/current-password |
| P7 | Typed errors on device | Upload the same file twice | The browser shows "Already on the phone", not a bare HTTP 409 |
| P8 | Background-activity card | Revoke the exemption in settings, then open Home | The card shows; it disappears after the exemption is set again |
| P10 | Boot recovery (S10) | With the node running, use `adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.pratham.cloudstorage` after stopping the app, then do a real reboot | The node restarts without `ForegroundServiceStartNotAllowedException` and shows ONLINE only once connected |
| P11 | Refused foreground start (S10) | Revoke notifications, or start from the background if reproducible | The node shows ERROR; no crash (`FOREGROUND_START` in View logs) |
| P9 | Second OEM | Use the phone-kit for a friend's device with the current APK; rebuild the kit first | P3 passes on that phone |

## S08.6: browser-to-Android acceptance matrix (closes S08)

Run each row on the **direct** path (same Wi-Fi, WebRTC/P2P is shown as the connection) and on the **forced relay** path (phone on mobile data, or WebRTC blocked in the browser).

| # | Operation | Pass |
|---|---|---|
| M1 | Owner login, list, create folder, rename, delete | Every action is reflected on the phone; the UI shows the active transport |
| M2 | Upload 1, 7 and 50 MiB | The file's SHA-256 on the phone equals the source |
| M3 | Download the same files | The downloaded SHA-256 equals the source |
| M4 | Viewer and Contributor accounts try owner-only actions | Denied with the same result on both paths; nothing is written on the phone |
| M5 | Interrupt mid-upload (toggle the phone's network or stop the node) | The UI shows the failure or needs-review state, with no silent success; retrying does not create a duplicate file |
| M6 | Expire or revoke the session (log out on the phone) | The console goes to "Session expired"; no further writes |
| M7 | Phone screen off for 5 min, then use the console | Reconnects; the first request either succeeds or shows "phone offline" (typed error), never a bare HTTP code |

Record results in the ledger with redacted log excerpts: no serials, node IDs, hostnames or paths.
