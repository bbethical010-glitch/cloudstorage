# Phone checks 2 and 4: RELAY_TRANSPORT_RESET on 3 MiB and 7 MiB uploads

Run these on the separate Android device with USB debugging on, from the repo root on the Mac.
Use synthetic test files only. Do not paste logs that contain share codes, tokens or file names
into tickets; the event lines below are already redacted by DebugEventLogger.

Test files (once):

```bash
mkdir -p /tmp/relay-check && head -c 3145745 /dev/urandom > /tmp/relay-check/check-3mib.bin && head -c 7340049 /dev/urandom > /tmp/relay-check/check-7mib.bin
```

## Check 2: logcat during uploads through Render

1. Connect the phone and confirm it is listed:
   ```bash
   adb devices
   ```
2. On the phone: open the app, make sure Settings → RELAY GATEWAY ENDPOINT is
   `https://easy-storage-relay.onrender.com`, and that the node shows Connected.
3. Clear the log and start capturing (leave this running):
   ```bash
   adb logcat -c && adb logcat -v threadtime > /tmp/relay-check/render.log
   ```
4. In a desktop browser, open the web console through Render, sign in, and upload
   `check-3mib.bin`. Wait for it to finish or fail. Then upload `check-7mib.bin`.
   Note the wall-clock time of each start and each failure.
5. Stop the capture with Ctrl+C, then extract the relevant lines:
   ```bash
   grep -E "RelayDebug|RelayTunnelClient|StreamingUploadProxy|okhttp|SocketTimeout|pong|EOFException|Connection reset|Broken pipe|OutOfMemory|art *: .*GC" /tmp/relay-check/render.log > /tmp/relay-check/render-filtered.log
   ```

How to read it (look at the lines just before `RELAY_TRANSPORT_RESET` or `WEBSOCKET_SESSION_END`):

| You see | Means |
|---|---|
| `SocketTimeoutException`, `RELAY_SOCKET_TIMEOUT`, "sent ping but didn't receive pong", or a ~45 s silence before the reset | (a) the app side stopped reading the socket |
| `SocketException: Connection reset`, `EOFException`, `Broken pipe`, close code 1006, reset with no gap | (b) the Render proxy or network dropped the connection |
| `OutOfMemoryError`, long `art` GC pauses (hundreds of ms or more), or the process restarting | (c) device memory pressure |

Also note: the gap between `HEARTBEAT_SENT` lines just before the reset (normal is 5 s), and the
`WEBSOCKET_CLOSE code=` value.

## Check 4: same uploads through a local relay (removes Render from the path)

1. Start a local relay on the Mac with Render-like limits and throwaway data
   (leave it running in its own terminal):
   ```bash
   PORT=8787 RELAY_DATA_DIR=/tmp/relay-check/relay-data RELAY_MAX_BUFFERED_REQUEST_BYTES=1048576 ./gradlew --console=plain :relay:run
   ```
2. Forward the phone's port 8787 to the Mac over USB:
   ```bash
   adb reverse tcp:8787 tcp:8787
   ```
3. On the phone: Settings → RELAY GATEWAY ENDPOINT → `http://127.0.0.1:8787` → SAVE RELAY ENDPOINT.
   Wait until the node shows Connected. (The app allows cleartext only to 127.0.0.1/localhost.)
4. Capture logs as in check 2, into a different file:
   ```bash
   adb logcat -c && adb logcat -v threadtime > /tmp/relay-check/local.log
   ```
5. On the Mac, open the console link the app shows (it now starts with `http://127.0.0.1:8787`),
   sign in, and upload `check-3mib.bin`, then `check-7mib.bin`.
6. Stop the capture and filter it the same way into `local-filtered.log`.
7. Restore the phone afterwards: set RELAY GATEWAY ENDPOINT back to
   `https://easy-storage-relay.onrender.com`, then run:
   ```bash
   adb reverse --remove tcp:8787
   ```

How to read it:

| Local relay | Render | Means |
|---|---|---|
| passes | fails | the Render proxy/network path is the cause (b) |
| fails the same way | fails | the app or device is the cause (a or c); use check 2's classification |
| passes | passes | not reproduced today; repeat check 2 a few times and on mobile data |

## What to send back

- Pass or fail for each of the 4 uploads (3 MiB and 7 MiB, Render and local).
- `render-filtered.log` and `local-filtered.log`, or the 30 lines before each
  `RELAY_TRANSPORT_RESET`.
- Device model, Android version, and whether the phone was on Wi-Fi or mobile data.
