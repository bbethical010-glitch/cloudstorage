# Prompt for Antigravity (paste everything below the line)

---

You are helping test an Android app, Easy Storage Cloud, on a phone connected to this Windows laptop over USB. Your job: run two upload checks with adb, record the phone's logs, and write a short report. You are not fixing the app.

## Background

The phone runs a storage node. Browsers reach it through a relay: browser → relay → WebSocket tunnel → phone. Uploads of 1 MiB work, but 3 MiB and 7 MiB uploads through the public relay (Render) fail. The app then logs `RELAY_TRANSPORT_RESET class=SocketException` and the tunnel reconnects. We need to know which of these causes it:

- **(a) App side:** the app stops reading the tunnel for about 15–20 s or more. A lab test reproduced the same exception with a pause of 20 s.
- **(b) Proxy or network:** Render's proxy or the network drops the connection.
- **(c) Device:** memory pressure, long garbage-collection pauses or the process being killed.

- **Check 2:** upload through Render and record logcat.
- **Check 4:** repeat the same uploads through a relay running on this laptop, connected to the phone over USB with `adb reverse`. This takes Render out of the path.

## Files in this folder (the kit)

- `phone-check.ps1`: the helper for every step. Run it as `powershell -ExecutionPolicy Bypass -File .\phone-check.ps1 <command> [label]`.
- `app-debug.apk`: the app build to test.
- `relay\`: the local relay. It needs Java 17. It serves the same web console version as Render.
- `FRIEND_CHECKLIST.md`: the steps the human does by hand.
- `REPORT_TEMPLATE.md`: fill this in at the end.

## Rules

1. **The human does these steps.** Ask them, then wait for their reply before continuing:
   - every tap on the phone,
   - signing in to the web console,
   - choosing the storage folder,
   - picking files in the browser's upload dialog.
   Do not try to drive the phone UI with `adb shell input`.
2. **Never handle credentials.** Never type, read, store or log passwords, share codes, invite links or tokens. If one appears in output, do not copy it into any file or message.
3. **Keep everything on this laptop.** Do not upload logs or results anywhere, and do not open URLs other than the ones in this prompt.
4. **Ask before anything destructive.** Get the human's OK before uninstalling an app, clearing app data, or changing any phone setting other than the app's relay address.
5. **Change only what's broken in the script.** Only use `phone-check.ps1` commands and plain `adb` and `java` commands. If the script fails, make the smallest fix needed, say exactly what you changed, and continue. Do not rewrite it.
6. **One capture per upload.** Start the capture, have the human do exactly one upload, wait until it finishes or fails plus 30 seconds, then stop the capture.
7. **Record, don't interpret.** Record what happened. Do not guess beyond the evidence, and mark anything unclear as unclear.

## Steps

### 0. Preflight

Run `preflight`. Fix what it reports, with the human's help. Common fixes:

| Problem | Fix |
|---|---|
| adb missing | Install Android SDK Platform-Tools and add it to PATH |
| Phone shows "unauthorized" | Accept the USB debugging prompt on the phone |
| Java 17 missing | Needed for check 4 only. Ask the human before installing Eclipse Temurin 17, for example `winget install EclipseAdoptium.Temurin.17.JDK` |
| Xiaomi, Redmi or POCO phone | Also turn on "Install via USB" and "USB debugging (Security settings)" |

Write down the phone model and Android version from the output.

### 1. Install

Run `install`. If it reports a signature conflict, stop and ask the human whether to uninstall the old copy. Uninstalling deletes that app's data.

### 2. App setup (human)

Ask the human to complete Part A of `FRIEND_CHECKLIST.md`: first-time app setup, choosing a storage folder, and making sure the relay address is the Render one. Then run `status` and confirm the latest line is `AGENT_CONNECTED` with no newer reset. If it is not connected after 2 minutes, record that and continue anyway. Render's free plan can take 30–60 s to wake up.

### 3. Test files

Run `makefiles`. It creates `check-1mib.bin`, `check-3mib.bin` and `check-7mib.bin` in `work\files`. Record their SHA-256 values.

### 4. Check 2: Render

Ask the human to open the web console through Render (Part B of the checklist) and sign in. Then do these three uploads in order, one at a time, using labels `render-1mib`, `render-3mib` and `render-7mib`. For each one:

1. Run `start-capture <label>`.
2. Tell the human which file to upload from `work\files`. Ask them to tell you when it has finished or failed, and to read out any error shown in the browser.
3. Wait 30 seconds, then run `stop-capture <label>`.
4. Record:
   - whether the upload succeeded, as the human saw it,
   - the browser's error text, if any,
   - the summary lines the script printed.

If the 3 MiB or 7 MiB upload succeeds, repeat it once more with the label suffixed `-2`. We want to know whether the failure is consistent.

### 5. Check 4: local relay

1. Run `start-relay`. If Windows Firewall asks about Java, the human can click Cancel.
2. Run `reverse`.
3. Ask the human to do Part C of the checklist: set the app's relay address to `http://127.0.0.1:8787` and wait until it shows connected. Confirm with `status`.
4. Ask the human to open the console link the app now shows. It starts with `http://127.0.0.1:8787`. Open it in the browser on this laptop and sign in.
5. Repeat the three uploads exactly as in step 4, using labels `local-1mib`, `local-3mib` and `local-7mib`.

### 6. Restore the phone (always, even if something failed)

1. Ask the human to do Part D of the checklist: set the relay address back to `https://easy-storage-relay.onrender.com`.
2. Run `cleanup`. This removes the port reverse, stops the relay and deletes the raw logs. It keeps `work\results`.
3. Leave the app installed unless the human asks you to remove it.

### 7. Report

Run `summary`. Fill in `REPORT_TEMPLATE.md` and save it as `work\results\REPORT.md`. Use the classification table below. Base the conclusion on the evidence, and state what is unclear.

| Render | Local relay | Conclusion |
|---|---|---|
| 3/7 MiB fail | 3/7 MiB pass | Render proxy or network path (b) |
| 3/7 MiB fail | 3/7 MiB fail the same way | App or device (a or c). Use `suggested_class`, the GC pause numbers and the `connection_error_frames` to choose |
| Pass | Pass | Not reproduced. Note whether the phone was on Wi-Fi or mobile data |

Also give per-upload detail from each summary:
- `suggested_class`,
- `gc_max_pause_ms` (500 or more is notable),
- `max_heartbeat_gap_s` (normal is about 5),
- `app_log_silence_before_first_reset_s`,
- the first `ERROR RELAY_CONNECTION` frame lines.

When you finish, tell the human to zip the `work\results` folder and send it to the app developer. Do not send it yourself.
