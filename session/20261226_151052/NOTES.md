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
