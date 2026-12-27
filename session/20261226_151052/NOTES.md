# Stop and file names on the phone, and what that test found

- Tried on the vivo I2221 with `main` `ec197f50`: Stop ends a download over the direct link and over the relay; Activity shows the file's own name (ledger, 2026-12-26).
- Fixed on `fix/activity-stop-in-sight`: a new transfer appears in sight in Activity; downloads over the relay know their size, so a Stop is told as one and a break can be repaired.
- Lesson: in Compose the list's place has to be read before the list is composed; in an effect it has already moved. The first version of the fix failed its test for that reason.
- The TURN server answered 401 to every sign-in; the owner set `TURN_SHARED_SECRET` on Render again and it works. Open: its speed on a good line, and coming back after an outage.

## Time left (same day, evening)
- Asked for by the owner: the console had none. Now in the corner box, under Speed and in each row; the computer app also says it for all files together.
- The phone had it but hid it: a file reports after the screen last looked at the clock. Uploads lost their speed after each 5 MB part. Both fixed in `TransferManager`.
- The transfer notification says it too, and now changes once a second also while a file moves fast.
- Full run 17:12-17:24: app 603, screens 128, node-core 80, relay 105, desktop 177 (2 skipped), browser 435, builds, lint, artifacts, wording, secrets: all pass.
- On the I2221 downloads were right, uploads had no time left: parts land together, seconds apart. `Trend` (last 20 s, waits included) is what the time left goes by now; `Pace` stays for the speed.
- The notification lagged because a history of more than five counted as news at every step. `TransferNotificationPolicy.hasEnded` looks only at what is shown.
- Full run 17:44-18:05: app 607, screens 128, node-core 80, relay 105, browser 435, desktop 177 (2 skipped), builds, lint, artifacts, wording, secrets: all pass. The desktop tests needed a second
  run: the first broke off with a crash in `setRemoteDescription` of the WebRTC library, the one PR 81 is about.

## The V2025, and the live page (same day, night)
- From now on tests run on the vivo V2025 (Android 13), over Wi-Fi.
- Time left, Stop of downloads, Activity and a broken relay download pass there with the live page. Two faults with uploads and jumping words of the time left were found and fixed the same night (ledger, 22:22-22:40), not yet tried on the phone.
- Uncommitted: `ActivityRingBuffer.getAll` puts the later of two entries of the same millisecond on top. `HostRoutesContractTest` failed on `main` for that reason (24 of 32 repeated runs; 33 of 33 pass with it).
  Full run 22:17-22:31 on `d3eeb02e`: every test passed; the artifact check passed after lint and `relay.jar` were made again (their files were older than the sources).
- Lesson: `upload-correctness.spec.ts` tests the upload manager alone; what the console wraps around it was untested, and Cancel had never reached the phone from there.
- Full run on the final code (23:13-23:27): screens 128, app 608, node-core 84, relay 105, browser 441, desktop 181 (2 skipped), no failures. Builds, lint, wording and secrets check pass; artifacts pass
  after both lint reports and `relay.jar` were made anew. The run before it failed on two browser tests that still expected the old words and an error box in place of the transfers list; both were adjusted.
- Merged as #83 and tried on the V2025 the same night (ledger, 23:43-00:01): all pass. Before that: the page's part (Cancel, wording, time left) goes live with a merge; `UPLOAD_STOPPED` and the steadier time left in the app need a new APK.
- 2026-12-27, branch `fix/cancelled-download-and-stalled-notice`: the two leftovers of that phone test. (1) The page tells the phone when a person cancels a download (`cancelled=true` on `/api/file-content`), so it is "Stopped" there and not
  "Interrupted". Nothing is stopped for it, because the same file may be under way twice. (2) `standingStill` renders the notifications once more when nothing moves, so an old time left goes away. Also: a folder's zip over the direct link is listed once.
- Full run 00:19-00:35: screens 128, app 614, node-core 85, relay 105, browser 441, desktop 181 (2 skipped), no failures. Builds, lint, wording and secrets check pass; artifacts pass after both lint reports and `relay.jar` were made anew.
- Lesson: Ktor's in-memory test client never hangs up. A test of a cancelled download needs `nodeEngine` on a real port. After an odd ClassCastException in an enum, compile node-core with `--rerun` first: the build cache was wrong.
- To do on the V2025 with a new APK: see the ledger, "Found, and fixed on `fix/cancelled-download-and-stalled-notice`".
- Merged as #84 and tried on the V2025 with 1.0.6 (ledger, 2026-12-27, 02:34-02:48): all pass. The same run showed that vivo's battery control force-stopped the app once, 33 minutes after it was last on screen, and two
  small faults with folder downloads ("99% done" at once, "of unknown size"). The stop is answered in `session/20261227_030809/`; the two folder faults are not changed yet.
