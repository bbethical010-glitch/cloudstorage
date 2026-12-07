# Checklist for the person holding the phone

The agent on the laptop runs the commands. You do the taps and the uploads, and you tell it when each one is finished. You never need to give the agent a password.

## Before you start

- On the phone, turn on Developer options, then USB debugging. To find Developer options: Settings → About phone → tap "Build number" 7 times.
- **Xiaomi, Redmi or POCO phones:** also turn on "Install via USB" and "USB debugging (Security settings)".
- Connect the phone to the laptop with a USB cable that carries data. When the phone asks "Allow USB debugging?", tap Allow.
- Use Wi-Fi, and stay on the same network for the whole test. Tell the agent which you're using.

## Part A: app setup (after the agent installs the app)

1. Open the app (Easy Storage Cloud) and complete first-time setup. Create the owner account with a password only you know.
2. When asked for storage, pick or create an empty test folder, for example `RelayTest`. Do not choose a folder with personal files.
3. Settings → **RELAY GATEWAY ENDPOINT** should be `https://easy-storage-relay.onrender.com`. If it shows something else, change it and tap **SAVE RELAY ENDPOINT**.
4. Make sure the node is running and connected. Keep the phone unlocked with the app open during the tests, and plug it in to charge.

## Part B: web console through Render (check 2)

1. In the app, find the web console link or QR code and open it in the browser on the laptop. It starts with `https://easy-storage-relay.onrender.com`.
2. Sign in.
3. When the agent tells you, upload the file it names from the kit's `work\files` folder. Upload one file at a time.
4. Tell the agent whether the upload succeeded or failed, and read out any error message.

## Part C: local relay (check 4)

1. Wait until the agent says the local relay is running.
2. In the app, go to Settings → **RELAY GATEWAY ENDPOINT** and enter `http://127.0.0.1:8787`. Tap **SAVE RELAY ENDPOINT**.
3. Wait until the app shows connected.
4. Open the console link the app now shows. It starts with `http://127.0.0.1:8787`. Open it in the laptop browser and sign in.
5. Do the same uploads as in Part B, one at a time, when the agent asks.

## Part D: put things back (always do this)

1. In the app, set **RELAY GATEWAY ENDPOINT** back to `https://easy-storage-relay.onrender.com` and save.
2. Zip the kit's `work\results` folder and send it to the app developer. It contains filtered app logs only, with IDs and addresses masked.
3. Optional: turn off USB debugging.
