# Manual APK test — phone to laptop

**Start here:** install the app on your phone, select a test folder, start the node, and open its link on your laptop. You can do this with normal Android controls and a browser. USB debugging, ADB, terminal commands and the separate test APK are not needed.

After basic access works, use the [S04 sharing guide](APK_VERIFICATION_S04.md) to test a file/folder link, password protection and revocation. These are instructions; **no phone test result has been recorded yet**. Results belong in the [verification ledger](DEVICE_TEST_LEDGER.md).

## 1. Install the app

1. Transfer **`app-debug.apk`** to your phone, using your usual file-transfer method. The current file on the laptop is `app/build/outputs/apk/debug/app-debug.apk` (about 71.6 MiB).
2. Open the APK from your phone's Files app or downloads. If Android asks, allow installation from that particular file/browser app, then tap **Install** and **Open**. You can turn that installation permission off afterward.
3. If Android says the app cannot be updated, record the message. A different signing certificate may be the cause. **Do not uninstall or clear an existing installation just to get past the error:** that can remove its owner credentials and node identity. Use a disposable installation/device for a fresh-install test.

This guide uses the debug-signed host APK. The `app-debug-androidTest.apk` is for engineering tests; the unsigned release APK is not the file to install here. APKs are local build outputs, not attached to the GitHub source commit.

Build reference for this test: runtime commit `d81496cf`, built 2026-10-07. The debug APK SHA-256 is `68ee595b17c3444d08f24df50bc8501cde7fd187cc189f9cd9577d30d610edd3`. You do not need a terminal to follow this guide; the developer can confirm the supplied file against the [artifact record](../../session/20261004_025831/s04_evidence.md).

## 2. Set up a small test folder and the local owner

1. In the phone's normal file manager, prepare a folder such as **CloudTest**, containing **Common/test-note.txt** and a small sample picture. Give the note recognizable, harmless text so you can compare it after downloading. Avoid valuable/private files for this test.
2. Open **Easy Storage Cloud**. On a fresh install, **Secure this node** asks for a username and a password of at least **12 characters**. You can first try a short/blank password: setup should show an error and stay blocked. Then enter valid test credentials and tap **Establish owner**. On an older installation, **Confirm local owner** may instead ask for its existing credentials. Keep these credentials private.
3. On **Home**, tap **Choose Folder**, select **CloudTest**, and approve Android's folder-access prompt (often **Use this folder** → **Allow**). If a folder is already selected, use **Files** → **Folder** to change it. Changing the folder stops the node; start it again afterward.
4. Leave **Settings** → **Guest access** off for the main test. Ordinary owner access and protected share links do not require enabling it.

Expected: local setup completes, storage is selected, and **Start Node** becomes available. If this is an existing install, report that fact; it does not establish the fresh-install setup check.

## 3. Start the phone node

1. Phone and laptop both need internet access. Initially keep the phone app open and the screen awake, so the first access test is easy to observe.
2. Check **Settings** → **Relay endpoint**. Use the HTTPS relay address supplied for this build; tap **Update relay** only if it needs changing. The relay is the service that connects the phone to the browser.
3. Tap **Home** → **Start Node**. The same large control reads **Node Running** afterward; tapping it again stops the node. Note any connection error.

**The hosted relay and its browser must support this APK's updated protocol.** The Git push updated source, but did not deploy a live service. If the configured service is unavailable or still old, report that prerequisite; the developer must arrange a compatible service. A `localhost` or `127.0.0.1` link cannot connect your laptop to your phone in this normal manual setup.

Treat the start/Connected labels as observations. Successful listing and downloading below are the useful access checks.

## 4. Send the phone's link to the laptop

1. Open the phone's **Shared** tab. Note the **Share code** privately; this is the node's address, not a password.
2. Under **Invite roles**, tap **Viewer**. The app copies an invite link and opens Android's **Share App Invite** chooser. Send the message to yourself through a method you can open on the laptop.
3. Open the full **Invite link** from the message in a fresh private/incognito browser window. Keep the phone node running.

This phone action sends a **role invitation** for console access. A link to only one file/folder is created from the browser in the [S04 guide](APK_VERIFICATION_S04.md).

**Record invitation behavior separately.** A working Viewer invitation should give VIEWER access without asking for the owner's password. The current browser still has invite parsing/redemption work tracked in S13; it may show **Node Locked**, a sign-in form or an invite error. Report that outcome. Entering the owner's password would test owner login, not successful Viewer redemption.

### Open your own console to continue the file-access test

On your own laptop, make a separate owner-console address from that message: remove the trailing **`?invite=...`** part, leaving **`https://<your-relay>/#/console/<your-share-code>`**. Keep the relay address and the entire share code unchanged. Open that address in a normal browser window.

1. At **Node Locked**, enter your phone's owner username and try one wrong password. Expected: an error and no file access.
2. Enter the correct password and click **Unlock Node Bridge**. If a second **Sign In** form appears, use the same credentials and **Connect to Node**; record that extra prompt.
3. If **Local owner setup required** appears, finish setup on the phone, start its node, and click **Check again**.

Expected: your own console opens with the **OWNER** role. Send only a scoped public link to another recipient; keep owner credentials private.

## 5. Access and download the phone's files

1. In the laptop console, click **Files**, open **Common**, and check that your test files appear.
2. Click the file's **Download** icon (hover to see its label). Open the downloaded note/picture on the laptop.
3. Compare the note's complete text, the picture and the file sizes with the originals in the phone's file manager. Record missing, empty, truncated or unreadable files as failures even if the UI said completed. A visual/size comparison is useful manual evidence; exact byte/hash checks remain engineering verification.

Expected: the laptop sees the selected phone folder and can open the correct downloaded files. Next, test a recipient's scoped link using the [S04 guide](APK_VERIFICATION_S04.md).

## 6. Extra manual checks

Do these after the basic flow, using only the test installation/files.

- **Logout:** in the laptop console use **Settings** → **General** → **Logout**, then reload its console address. It should ask for login again. With a second independent login in another browser/profile, logging out the first should leave the second usable. This checks visible session behavior; server-token and preview revocation still need engineering checks.
- **Stop/start:** note the phone's Share code privately, stop the node with the **Node Running** control, and try a fresh file request. It should fail visibly while stopped. Start again; the Share code should be unchanged and fresh owner access should recover. Previously downloaded local files are unaffected. Old public file links may need regenerating after the listener restarts.
- **Phone restart:** reboot/unlock the phone, reopen the app and start the node if needed. Compare the Share code and repeat listing/download. Report any misleading running label or failure; do not infer service recovery from the label alone. Only record this check if you actually rebooted.
- **Optional local owner reset:** only on a disposable test install, use phone **Settings** → **Reset password**. First choose **Cancel**: existing access should continue. Then, if you intend to replace that test owner, confirm **Reset and revoke access**. The node should stop, local setup should return, and all old owner/role sessions and invites should fail. Set up a replacement owner locally and test new login. Stored files, selected folder and node address are intended to remain. Uninstalling/clearing data is a different, identity-losing operation.

## 7. Tell us what happened

Use **PASS**, **FAIL**, or **NOT TESTED** for each action. Include the phone model/Android version (phone Settings → About phone), laptop browser/version, APK filename/build date, test time, storage location (internal/USB/other), and whether both devices used the same Wi-Fi or different networks.

```text
Phone / Android:
Laptop browser / version:
APK / build date:
Storage location / network / test time:
Owner setup: PASS / FAIL / NOT TESTED (fresh install or existing owner?)
Wrong password denied; correct owner login: ...
Viewer invitation: ... (what screen and actual role appeared?)
Files listed; note/picture downloaded correctly: ...
Logout; second login unaffected: ...
Stop/start; same Share code and access recovered: ...
Phone reboot: ...
Optional owner reset: ...
Exact error or unexpected behavior:
```

Do not include passwords, full invite/share links or session tokens. Crop screenshots to the relevant error and hide addresses/credentials. Append observed results to the [ledger](DEVICE_TEST_LEDGER.md); untested actions stay open.

The full [S02/S03 engineering procedure](APK_ENGINEERING_S02_S03.md) retains Keystore rotation, signed-handshake/adversarial, TLS/logging, migration, expiry, API and race/failure checks. Manual access alone does not close those checks or prove native P2P. **S02/S03 remain DEFERRED_TESTS until every acceptance check is evidenced.**
