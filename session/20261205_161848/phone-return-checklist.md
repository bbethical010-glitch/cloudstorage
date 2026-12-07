# Phone checklist: run when the vivo is back on USB

All of these are DEFERRED_TESTS in `docs/production/DEVICE_TEST_LEDGER.md`. Use the SDK adb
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
| P9 | Second OEM | Use the phone-kit for a friend's device with the current APK; rebuild the kit first | P3 passes on that phone |

Record results in the ledger with redacted log excerpts: no serials, node IDs, hostnames or paths.
