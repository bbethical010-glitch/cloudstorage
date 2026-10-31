# Production Test Runbook

**For:** human testers using the real Android app, browser, storage and relay
**Updated:** 2026-10-30
**Purpose:** decide whether the exact app build is safe and reliable for real users

This is a manual test list. Follow the steps in order. Use a disposable phone, test account and test files. Do not use private files or a real password.

This runbook works with the detailed engineering documents in [`docs/production/`](.). It does not replace them.

---

## 1. How to record a result

Use one result for every test:

- **PASS** — every expected result happened.
- **FAIL** — something was wrong, unsafe or misleading.
- **NOT TESTED** — the test was not attempted.
- **BLOCKED** — the test could not start because a required device, network or service was missing.

Never call a blocked or untested item PASS.

For every test, record:

```text
Test ID:
Date and time:
Tester:
Phone model / Android version:
Browser and version:
App version / APK or AAB name:
Source or release number, if supplied:
Storage type: internal / USB / other:
Network: same Wi-Fi / different Wi-Fi / mobile data:
Result: PASS / FAIL / NOT TESTED / BLOCKED:
What happened:
Screenshot or redacted error:
```

Do not record passwords, session tokens, full invite links, full share links or private file contents.

### Stop immediately if

- a user can see another user's files;
- a wrong password gives access;
- an old or logged-out session still works;
- a file is silently lost, changed or truncated;
- the app reports success when the action did not finish;
- the app crashes repeatedly or becomes unusable.

Record the failure before doing more tests.

---

## 2. Test materials

Prepare these harmless test files in a disposable folder named `CloudTest`:

1. An empty file: `empty.txt`.
2. A short text file: `note.txt` with recognizable text.
3. A small picture.
4. A small binary file.
5. A file with a Unicode name, for example `测试 🚀.txt`.
6. A nested folder with two levels of files.
7. A sibling folder that must stay private, for example `PrivateSibling`.
8. A file larger than 7 MiB, preferably 7 MiB + 17 bytes.
9. A file at the normal upload limit, up to 25 MiB.
10. A file larger than the allowed limit.
11. One file that has the same name as a file already on the host.

Keep a copy of each original file so the downloaded result can be compared. For important tests, compare the exact file size and SHA-256 hash supplied by the test lead.

Create these disposable test identities:

- Owner account.
- Manager account or invitation.
- Editor account or invitation.
- Viewer account or invitation.
- A second browser profile for a separate person.

---

## 3. Test environments

Run the important tests on more than one environment. Record the environment beside each result.

| Environment | Required check |
| --- | --- |
| Android minimum supported version | Install, setup, files and stop/start |
| Current Android version | Full phone and browser flow |
| Android 15 or newer | Notifications, foreground service and lifecycle |
| 16 KB page-size device or emulator | Install, start, upload and download |
| Two different phone manufacturers | Basic flow and background recovery |
| Chrome | Full browser flow |
| Firefox or Safari | Login, files, shares and downloads |
| Same Wi-Fi | Direct connection test |
| Different networks | Relay/TURN test |
| Mobile data or restricted UDP | Relay fallback test |
| Fresh install | Owner setup and permissions |
| Existing install upgrade | Data and identity preservation |

If an environment is unavailable, mark the case **BLOCKED** and write exactly what was missing.

---

# Test cases

## A. Build and installation

### PR-01 — Verify the test build

1. Get the exact APK, browser files and relay version from the test lead.
2. Check the app version shown by Android.
3. Check that the browser and relay are from the same release.
4. Confirm the test lead recorded the APK and relay hashes.

**Expected:** all three parts are from the same release. Do not test a phone APK against an older relay or browser.

### PR-02 — Fresh install

1. Use a disposable phone or a clean app installation.
2. Install the app.
3. Open it.
4. Allow only permissions that the app clearly needs.

**Expected:** installation completes without a crash. The app asks for local owner setup. It does not claim that the node is already running.

### PR-03 — Upgrade an existing install

1. Install the previous approved app version.
2. Set up the test owner and select `CloudTest`.
3. Create one test file and note the node address.
4. Install the new app over it.
5. Open the app and check the file, owner login and node address.

**Expected:** files, owner credentials and identity are preserved. The app does not silently create a new owner or new identity.

### PR-04 — Uninstall and reinstall

1. Use a disposable installation only.
2. Uninstall the app.
3. Install it again.
4. Check the first-run screen.

**Expected:** the app does not pretend that old credentials or storage access still exist. Record whether the selected storage must be selected again.

---

## B. Owner setup and Android permissions

### PR-05 — Owner setup validation

1. On a fresh install, confirm the setup screen shows both **Username** and **Password** fields.
2. Leave the username blank and enter a valid password.
3. Tap **Complete setup**.
4. Enter a username such as `alice` and a valid test password.
5. Finish setup and use the same username in the web console.

**Expected:** the blank username is rejected. The username entered on the phone is the username accepted by the web console. Valid values finish local setup. Browser signup cannot create the owner remotely.

### PR-06 — Storage folder permission

1. Tap **Choose Folder**.
2. Select `CloudTest`.
3. Approve the Android storage prompt.
4. Open the Files screen.
5. Change to another disposable folder.

**Expected:** files come from the selected folder. Changing the root stops or safely resets the node. The app never continues writing to the old root without clear confirmation.

### PR-07 — Notification permission

1. Deny notification permission on a disposable installation.
2. Try to start the node.
3. Allow notification permission.
4. Start the node again.

**Expected:** the app explains why the node cannot start without required notifications. After permission is granted, the node can start and shows a truthful ongoing notification.

---

## C. Node start, stop and phone lifecycle

### PR-08 — Start and stop the node

1. Start the node.
2. Wait for the visible status to settle.
3. Stop the node.
4. Try to open the browser console while it is stopped.
5. Start the node again.

**Expected:** start, connecting, connected and stopped states are truthful. A stopped node does not serve files. Starting again restores access without changing the node identity.

### PR-09 — Background and task-list recovery

1. Start the node.
2. Leave the app.
3. Lock the phone.
4. Swipe the app away from the recent-apps list.
5. Try a file listing from the browser.
6. Reopen the app and stop the node.

**Expected:** behavior matches the product's documented background policy. The app does not show **Running** when the service is dead. Any failure is visible and recoverable.

### PR-10 — Reboot recovery

1. Start the node.
2. Reboot the phone.
3. Unlock the phone and open the app.
4. Check the node status and browser access.

**Expected:** the node restarts only when all owner, storage, identity and notification checks pass. Otherwise it stays stopped and explains what is needed.

### PR-11 — Screen rotation, font scale and Doze

1. Open Files with nested folders.
2. Rotate the phone.
3. Set system font scale to 1.3x and then 2.0x.
4. Start a test transfer.
5. Turn the screen off for several minutes.
6. Restore font scale.

**Expected:** no crash, clipped primary control or lost folder position. The transfer either completes correctly or reports an honest interruption. No silent corruption is allowed.

### PR-12 — Storage removal or permission revocation

1. Use a disposable USB/OTG folder if available.
2. Start a listing or transfer.
3. Remove the drive, or revoke the folder permission.
4. Try to refresh and start a new transfer.
5. Reconnect the drive and select the folder again.

**Expected:** the app shows storage unavailable, does not crash and does not report a false empty folder. Re-selection recovers the flow.

---

## D. Login, logout and sessions

### PR-13 — Owner login

1. Open the full console link in a private browser window.
2. Enter a wrong password.
3. Confirm that no files appear.
4. Enter the correct owner credentials.

**Expected:** wrong credentials are denied. Correct credentials open the OWNER console and show only the selected host files.

### PR-14 — Credentials remain reusable

1. Log in to the console.
2. Log out.
3. Close the browser tab.
4. Open a fresh private window.
5. Log in with the same owner credentials.

**Expected:** the same credentials work again. Logging out revokes the old session, not the password or the whole account.

### PR-15 — Separate users and passwords

1. On the phone, open **Settings → Manage users → Add user**.
2. Create `alice` as Viewer, `bob` as Contributor and `carol` as Manager. Give each a different test password.
3. Try creating another `ALICE` or `owner`. It must be rejected.
4. Tap **Copy user sign-in link**. Open it in separate browser profiles and sign in with each user's own credentials.
5. Log out as Alice. Bob must still work. Sign Alice in again.
6. On the phone, edit Carol: change her role to Viewer and set a new password. Her old session and old password must fail. The new password must open Viewer access.
7. Remove Alice. Her session and password must stop working. Bob must still work.
8. Restart the phone app and sign in as Bob again.

**Expected:** usernames, passwords and roles persist. Each person gets their assigned access. Changes sign out only the changed user. Removing a user does not delete stored files. User login uses the normal sign-in link, not an invitation link or the owner's password.

### PR-16 — Reload, expiry and revoked session

1. Log in and reload the page.
2. Stop the node and start it again.
3. If a time-controlled test environment is supplied, test a session after 24 hours.
4. Log out or revoke the session.
5. Try a protected request using the old browser tab.

**Expected:** reload and normal restart do not create a fake session. Expired or revoked sessions cannot read files. The browser returns to a login state with a clear message.

### PR-17 — Temporary login failure and retry

1. Open the login page.
2. Interrupt the phone or relay while submitting valid credentials.
3. Observe the error.
4. Restore the connection.
5. Press the visible retry action.

**Expected:** a 500, 502, 503, 504 or network timeout is described as a host/relay problem, not as a wrong password. Retry does not submit a second invitation or duplicate a mutation.

### PR-18 — Owner reset on a disposable install

1. Log in from two browsers.
2. On the phone, start the owner reset flow.
3. Cancel the reset.
4. Confirm that old access still works.
5. On a disposable install, confirm the reset.
6. Set up a replacement owner.
7. Try old sessions, old invites and old credentials.

**Expected:** cancel changes nothing. Confirmed reset revokes old access and requires local replacement setup. Old sessions and invitations fail. Test files remain only if the product contract says they should remain.

---

## E. Invitations and roles

### PR-19 — Viewer invitation

1. On the phone, create a Viewer invitation.
2. Open it in a fresh browser window.
3. Confirm that it asks for the host's configured owner credentials.
4. Enter wrong credentials, then correct credentials.
5. Check the resulting role.

**Expected:** the link does not redeem before credentials are submitted. Wrong credentials fail. Correct credentials create a VIEWER session, not an OWNER session.

Also sign in with a Viewer user created in **Manage users**. The top label must say **Viewer**. Browse and download work; upload, folder creation, rename, move, delete and share management are unavailable.

### PR-20 — Contributor and Manager permissions

1. Sign in using the Contributor and Manager users from PR-15.
2. Check the top label: **Contributor** or **Manager**, never Editor.
3. As Contributor, browse/download, upload a new test file and create a folder. Rename, move, delete and share management must be unavailable.
4. As Manager, repeat those actions, then rename, move and delete disposable files and create/revoke a share link. User administration and host settings must be denied.
5. Repeat using Contributor and Manager invitations with the owner's credentials.
6. While signed in as Contributor, open a new Manager invitation in the same tab. It must ask for credentials and then show Manager. Reload: it must stay Manager without redeeming the invitation again.

**Expected:** the browser matches the host's assigned role. Both roles can add files; only Manager can organize/delete files and manage shares. Neither can administer users or host settings. Editing browser text or cached role values cannot bypass server permissions. Private files of other users remain inaccessible. `EDITOR` is the internal compatibility name for Contributor.

### PR-21 — Used, expired and invalid invitations

1. Use an OWNER or MANAGER invitation once.
2. Open the same link again in a new browser.
3. Use a deliberately expired invitation, if available.
4. Use a changed or malformed invitation link.
5. Choose **Sign in with host credentials** when shown.

**Expected:** used, expired and invalid links are denied with a clear reason. Ordinary owner login is separate and returns the account's real role. The app never silently upgrades a user.

### PR-22 — Invitation restart and reuse rules

1. Create an invitation with the longest supported test lifetime.
2. Restart the phone and relay if the test environment permits it.
3. Test the invitation again.
4. Repeat for a reusable Editor/Viewer invitation and a single-use Manager/Owner invitation.

**Expected:** behavior matches the written invitation contract. A supported lifetime must not disable owner login. If a link is intentionally temporary, the UI must say so.

---

## F. Native Files screen

### PR-23 — Browse files and folders

1. Open Files on the phone.
2. Open `CloudTest` and its nested folder.
3. Go back to the parent and root.
4. Open an empty folder.
5. Refresh.

**Expected:** names and folders match the phone file manager. Back never leaves the selected root. An empty folder is different from a failed folder read.

### PR-24 — Create, rename and delete

1. Create a new folder.
2. Rename it.
3. Create a test file inside it.
4. Rename the file.
5. Delete the file and folder.
6. Cancel one delete confirmation.

**Expected:** each change is visible only after the host accepts it. Cancel leaves the original item. A failed action leaves the original item unchanged.

### PR-25 — Large directory and unusual names

1. Prepare at least 100 test files and several nested folders.
2. Open the directory.
3. Use names with spaces, Unicode and long names.
4. Scroll, open and return from several folders.

**Expected:** the list remains usable. Names are not changed or merged. The app does not freeze, crash or silently omit files.

---

## G. Uploads, downloads and file integrity

### PR-26 — Small and empty uploads

1. Upload `empty.txt`, `note.txt`, the picture and the Unicode file.
2. Wait for each final result.
3. Refresh the host listing.
4. Download every file.
5. Compare name, size and contents with the originals.

**Expected:** every file is complete. A success message is shown only after the host confirms final publication. Empty files remain zero bytes.

### PR-27 — Large upload and download

1. Upload the 7 MiB + 17 byte file.
2. Watch progress until final completion.
3. Download it through the normal browser flow.
4. Compare exact size and hash.
5. Repeat through the forced relay path if the operator provides it.

**Expected:** the file is not truncated, padded or changed. Progress reaches complete only after the final file is verified.

### PR-28 — Size limits

1. Upload a file at the allowed limit.
2. Upload a file above the limit.
3. Try the same through offline queue if the file is within the offline limit.

**Expected:** allowed files complete. Oversized files are rejected before unsafe work starts. No partial file or false success remains.

### PR-29 — Name collision and overwrite

1. Put a file with a known name on the host.
2. Upload another file with the same name.
3. Try cancel and replace options if shown.
4. Compare the original host file after every attempt.

**Expected:** the app asks clearly before replacement, or rejects the collision. A failed replacement never damages the original.

### PR-30 — Cancel and interrupt a transfer

1. Start a large upload or download.
2. Cancel it from the browser and from the phone if both controls exist.
3. Disconnect the network during another transfer.
4. Reconnect and refresh the listing.

**Expected:** the transfer is marked cancelled, failed, interrupted or needs review. It is never reported as complete without a complete file. Retry must not create a duplicate or overwrite the original unexpectedly.

### PR-31 — Concurrent transfers

1. Start several small files at once.
2. Include two files with similar names.
3. Cancel one transfer.
4. Wait for the others.

**Expected:** each transfer has its own result and bytes. Cancelling one does not cancel or corrupt another. No temporary file is shared between transfers.

---

## H. Public file and folder shares

### PR-32 — Read-only file share

1. In the owner console, share one harmless file.
2. Select **Read Only** and a short expiry.
3. Open the complete server-generated link in a fresh private window.
4. Download the file.
5. Look for upload, delete and rename controls.

**Expected:** the recipient sees only that file and can download it. Write controls are absent. The downloaded file matches the original.

### PR-33 — Folder scope

1. Share `ShareTest` but not `PrivateSibling`.
2. Open the link as a recipient.
3. Open a child folder.
4. Try to go to the parent, sibling or private folder.

**Expected:** only the selected folder and descendants are visible. The sibling, parent private area and unrelated files remain inaccessible.

### PR-34 — Protected share password

1. Create a protected file or folder link.
2. Try to create one with a blank share password.
3. Open the valid link in a new private window.
4. Try a wrong password.
5. Enter the correct share password.

**Expected:** blank passwords are rejected. No files appear before unlock. Wrong passwords do not grant access. The correct password unlocks only the shared scope.

### PR-35 — Share unlock expiry

1. Unlock a protected share.
2. Reload the page or wait for the documented unlock lifetime.
3. Try to download again.

**Expected:** the share asks for its password again after the documented timeout or reload. It does not reuse a stale grant forever.

### PR-36 — Revoke and link expiry

1. Leave a working share open in the recipient window.
2. Revoke it from the owner console.
3. Refresh the recipient page and try a new download.
4. Test a link after its real expiry time, if the test schedule allows it.

**Expected:** new access fails after revoke or expiry. A file already downloaded to the recipient is not deleted. Record untested time-based expiry as NOT TESTED.

### PR-37 — Read/write share

1. Create a Read & Write folder link.
2. Upload a new harmless file under the allowed size.
3. Check it on the phone and download it from a fresh recipient window.
4. Try an existing filename and an oversized file.

**Expected:** the new file is confirmed on the host. Collision and oversized uploads fail without changing the original. Read-only and file-only links do not offer upload.

---

## I. Offline browser work

### PR-38 — Queue an upload offline

1. Log in and open the Files page.
2. Disconnect the laptop network.
3. Queue a small file and a nested folder.
4. Reload the same browser tab.
5. Reconnect the network and replay the queue.

**Expected:** the queue shows saved work only after local storage confirms it. Reload preserves the names and destination. Replay sends the original bytes once and reports final host confirmation.

### PR-39 — Offline rename/delete review

1. Disconnect the network.
2. Queue a rename or delete on disposable data.
3. Reconnect.
4. Change the source or destination on the host before replay.
5. Review the action.

**Expected:** destructive work requires review. A changed source or occupied destination creates a conflict. The app does not silently delete or overwrite a changed file.

### PR-40 — Offline cancel, reorder and partial failure

1. Queue several files.
2. Move one item up or down.
3. Cancel one before replay.
4. Make a later file fail during replay.
5. Reload and inspect the queue.

**Expected:** order and cancellation are preserved. Earlier confirmed files remain confirmed. Later uncertain files stop for review instead of being blindly resent.

### PR-41 — Offline identity isolation

1. Queue work for node A and owner/session A.
2. Sign out or switch to node B.
3. Inspect the queue and try replay.
4. Return to node A with the original session.

**Expected:** node B cannot see or replay node A's work. Old work becomes a clear conflict when its root, session or destination changes.

---

## J. Direct, relay and failure recovery

### PR-42 — Same-network direct connection

1. Put the phone and laptop on the same Wi-Fi.
2. Start the node and open the owner console.
3. List, upload and download files.
4. Note the actual connection state shown by the app.

**Expected:** direct access works if supported. The UI must not say Direct unless the transport actually reports it. Files and hashes must be correct.

### PR-43 — Different-network relay/TURN connection

1. Put the phone on mobile data and the laptop on another network.
2. Start the node.
3. Log in and perform listing, upload and download.
4. Record whether the connection is direct, TURN or relay-assisted.

**Expected:** the authenticated relay connects the correct phone. No other node appears. Transfer contents remain correct.

### PR-44 — Restricted UDP fallback

1. Use a network where UDP/WebRTC is blocked, or ask the operator to force the fallback.
2. Open the console.
3. Download a large test file.
4. Upload a small test file.

**Expected:** the browser uses authenticated HTTPS fallback when supported. It does not show a fake completed file or retry a mutation twice.

### PR-45 — Network interruption during login and file work

1. Start a login, listing, upload and download one at a time.
2. Turn off Wi-Fi or mobile data during each action.
3. Restore the network.
4. Use the visible retry or recovery action.

**Expected:** errors are clear. Reads may retry when safe. Mutations do not automatically repeat after an uncertain result. Recovery works after the connection returns.

### PR-46 — Relay restart and unavailable relay

1. Ask the operator to restart the relay or make it unavailable.
2. Try a new login and file request during the outage.
3. Restore the relay.
4. Reconnect the phone and browser.

**Expected:** the app shows offline or unavailable, not fake connected state. After recovery, the authenticated phone reconnects. Pending requests do not stay hung forever.

---

## K. Vault, profiles and sync

Run these cases if the feature is included in the release build. If the screen says the feature is unavailable, record that result and do not claim the feature works.

### PR-47 — Encrypted vault

1. Create or open the SecureVault area.
2. Set a test passkey.
3. Try a wrong passkey.
4. Unlock with the correct passkey.
5. Add a small file and download it.
6. Lock the vault, reload the browser and log out.

**Expected:** wrong passkeys fail. Plaintext is not exposed before unlock. Correct files decrypt correctly. Lock and logout remove access until the passkey is entered again.

### PR-48 — Vault limits and recovery

1. Try an empty file and a normal small file.
2. Try a file above the documented vault limit.
3. Interrupt an encryption or download operation.
4. Reload and inspect the vault.

**Expected:** unsupported size or folder operations fail clearly. Interrupted work is not presented as complete. Existing vault files remain readable.

### PR-49 — Profiles and workspace isolation

1. As owner, create a test profile.
2. Give it the intended role and password.
3. Log in as that profile.
4. Create or inspect files in its allowed workspace.
5. Try to open the owner's private workspace.
6. Try profile management as Manager, Editor and Viewer.

**Expected:** each profile sees only its allowed workspace. Only allowed roles can manage profiles. Display names cannot be used to gain another profile's access.

### PR-50 — Sync and conflict handling

1. Select an explicit source and destination.
2. Make one harmless change on each side.
3. Start sync.
4. Create a conflicting change and repeat.
5. Stop the node during sync and restart it.

**Expected:** sync reports actual copied, skipped, failed and conflicting files. A conflict requires a clear choice. The app never says sync succeeded when it only scanned files.

---

## L. Links, QR and public entry

### PR-51 — Invitation link in browser

1. Copy a complete invitation link from the phone.
2. Open it in Chrome, Firefox and Safari where available.
3. Open it in a fresh private window.
4. Confirm the requested role after login.

**Expected:** the link opens the console for the correct node. It does not use a previous browser session or guess a node from a token.

### PR-52 — QR scan and Android join link

1. Display a test invitation QR code.
2. Scan it with the supported app flow.
3. Scan an invalid or altered QR code.
4. Open the HTTPS join link from a messaging app.

**Expected:** a valid code opens the documented invite flow. Invalid data is rejected clearly. The app does not merely show a toast while doing nothing.

### PR-53 — Link privacy

1. Copy an invitation and a public share link.
2. Inspect the visible URL without saving it in a report.
3. Check that passwords and session tokens are not in the URL.
4. Share only a test link with the second browser.

**Expected:** links contain only the intended capability or node information. Owner passwords, bearer tokens and file contents are never put in URLs.

---

## M. Security and privacy checks

### PR-54 — Cross-node and cross-user isolation

1. Start two disposable nodes.
2. Log in to node A.
3. Try node B's URL, invitation and share link from the same browser.
4. Switch back and repeat with a second browser.

**Expected:** a token from node A cannot access node B. A Viewer cannot become Owner by changing storage, role or node text in the browser.

### PR-55 — Wrong input and abuse limits

1. Try blank, malformed and very long usernames, passwords, paths and link codes.
2. Submit wrong owner passwords repeatedly.
3. Submit wrong public-share passwords repeatedly.
4. Try paths containing `..`, sibling names and encoded separators.

**Expected:** inputs are rejected safely. Rate limits show a clear wait message. No crash, file read, partial write or private data leak occurs.

### PR-56 — Logs and screenshots

1. During login, invite, upload, logout and failure tests, ask the operator to review app and relay logs.
2. Review screenshots and exported diagnostics.
3. Search for passwords, bearer tokens, full invite/share URLs and file contents.

**Expected:** logs and diagnostics contain only redacted identifiers and safe error details. Test-only log-copy controls are not present in normal production use.

### PR-57 — Android backup and permissions

1. Review the permissions shown by Android for the release app.
2. Back up or transfer the disposable app if the test environment supports it.
3. Install on another disposable phone.
4. Check owner credentials, node identity and storage grant.

**Expected:** the app requests only required permissions. Credentials, keys and storage grants are not restored to a different phone as if they were valid there.

---

## N. Accessibility and visual use

### PR-58 — TalkBack

1. Turn on TalkBack.
2. Navigate setup, Home, Files, Settings, dialogs and the browser console.
3. Activate Start, Stop, Choose Folder, Upload, Download, Delete, Back and Retry.

**Expected:** every control has a useful spoken name. Focus order is logical. Errors and status changes are announced. No action requires sight or a precise gesture alone.

### PR-59 — Keyboard and browser zoom

1. Use the browser with keyboard only.
2. Use Tab, Shift+Tab, Enter, Space and Escape.
3. Open and close every dialog.
4. Zoom the browser to 200% or more.

**Expected:** focus is always visible. Dialog focus stays inside the dialog. Escape closes cancellable dialogs. No important control or text is hidden.

### PR-60 — Small screens and large text

1. Test a narrow phone browser width.
2. Test portrait and landscape.
3. Set Android font scale to 1.3x and 2.0x.
4. Open the login, Files, upload, share and error screens.

**Expected:** no horizontal scrolling is needed for normal actions. Text and buttons do not overlap or disappear.

### PR-61 — Reduced motion and visual clarity

1. Enable reduced-motion settings where available.
2. Check loading, connecting, upload and error states.
3. Check light/dark or supported themes.

**Expected:** movement is reduced. Loading is distinguishable from success and empty states. Text and controls have readable contrast.

---

## O. Performance and limits

### PR-62 — Large file and many-file use

1. List a directory with at least 100 files.
2. Upload and download the 7 MiB + 17 byte file.
3. Repeat with several simultaneous small files.
4. Watch the phone for a crash, ANR, overheating or extreme memory use.

**Expected:** the app remains usable. Memory use is bounded. Files complete with correct size and hash. Any enforced limit is shown before data is lost.

### PR-63 — Offline queue limit

1. Disconnect the browser.
2. Queue files below the documented 25 MiB limit.
3. Try a selection above the limit.
4. Reconnect and replay.

**Expected:** valid work is saved once. Oversized work is rejected before queue success. Replay does not duplicate files.

### PR-64 — Relay capacity and backpressure

1. Ask the operator to open the relay capacity test with several browsers and nodes.
2. Start concurrent listings, uploads and downloads.
3. Keep one connection slow or temporarily paused.

**Expected:** the relay stays responsive within its documented limits. At capacity it rejects new work clearly, rather than crashing or silently dropping data. Metrics show rejection and timeout counts without secrets.

---

## P. Relay and operations checks

These tests need the deployment operator.

### PR-65 — Health and readiness

1. Open the relay live-health URL.
2. Open the readiness URL.
3. Check the authenticated relay status page if supplied.
4. Check metrics access rules.

**Expected:** live health reports process liveness. Readiness reports missing storage or TURN configuration as unhealthy. Status and metrics contain no tokens, passwords, file paths or payloads.

### PR-66 — Relay restart and rollback

1. Record the current relay version.
2. Restart the relay during an idle connection and during a test transfer.
3. Restore the previous approved relay version.
4. Reconnect the phone and browser.

**Expected:** clients show the outage and reconnect. Safe reads can be retried. Uncertain writes are not repeated automatically. The documented rollback version works with the matching APK.

### PR-67 — TURN-required network

1. Use a network with symmetric NAT or blocked direct UDP.
2. Start the phone and open the browser console.
3. List, upload and download test files.
4. Record direct, TURN or relay-assisted status.

**Expected:** TURN credentials are issued only through the authenticated route. The connection works on the supported TURN network, or the app clearly reports that TURN is unavailable.

### PR-68 — Deployment data and restart policy

1. Create a disposable node registration or session.
2. Restart the relay instance.
3. Check whether the documented registry/session behavior occurs.
4. Confirm the data directory and backup policy with the operator.

**Expected:** behavior matches the deployment contract. Do not claim node registrations survive restart unless the deployment uses verified durable storage.

---

## Q. Release, store and support checks

### PR-69 — Signed release installation

1. Install the exact signed release APK or Play build on a clean supported phone.
2. Confirm the package name, version and signature supplied by the release owner.
3. Run PR-05 through PR-13.

**Expected:** the signed release behaves like the tested candidate. Do not approve an unsigned or different artifact.

### PR-70 — App links and website

1. Open the official join link from a browser and messaging app.
2. Check the privacy, support, deletion and terms pages.
3. Open the link on Android and on desktop.

**Expected:** the correct app or browser page opens. HTTPS works. Website text matches the actual product and does not promise unsupported features.

### PR-71 — Update and rollback

1. Install the previous approved release with test data.
2. Update to the candidate release.
3. Run login, files, upload, download and share tests.
4. If rollback is supported, return to the previous release.

**Expected:** update does not lose files, credentials or identity. Rollback behavior is documented and does not silently corrupt data.

### PR-72 — Support and recovery instructions

1. Follow the published setup instructions on a clean phone.
2. Follow the password-reset instructions on a disposable install.
3. Follow the “host unavailable”, storage and relay recovery instructions.

**Expected:** a tester can complete the steps without developer knowledge. Every error message points to a real recovery action.

---

## 4. Final release decision

The test lead may recommend release only when all of these are true:

- Every critical security and data test is PASS.
- No FAIL remains without an approved fix and retest.
- Device, browser, storage-provider and network coverage is complete for the supported product.
- The exact signed app, browser assets and relay version were tested together.
- No required test is hidden as NOT TESTED or BLOCKED.
- No crash, ANR, silent data loss, wrong-role access or false success remains.
- Release, rollback, privacy, support and incident procedures are usable.

If any required case is missing, the result is **NOT READY**. A local automated test pass does not replace a missing real-device or live-network test.

### Final summary

```text
Candidate version / source / APK hash:
Relay version / browser asset version:
Test period:
Devices and Android versions:
Browsers and versions:
Storage providers tested:
Networks tested:
Critical cases PASS:
Critical cases FAIL:
Critical cases NOT TESTED or BLOCKED:
Known issues:
Retest required:
Release recommendation: READY / NOT READY
Tester lead:
Date:
```

After testing, stop disposable nodes, revoke test invitations and shares, delete test files, and remove test credentials.

---

## Related documents

- [Device Test Ledger](DEVICE_TEST_LEDGER.md) — durable results and deferred checks.
- [Manual phone-to-laptop test](APK_VERIFICATION_S02_S03.md) — basic setup and owner access.
- [Manual sharing test](APK_VERIFICATION_S04.md) — public links, passwords and revoke.
- [Manual offline test](APK_VERIFICATION_S05.md) — offline queue and recovery.
- [S22 acceptance matrix](S22_ACCEPTANCE_MATRIX.md) — detailed acceptance coverage.
- [S02/S03 engineering procedure](APK_ENGINEERING_S02_S03.md) — identity and session checks needing engineering support.
- [S04 engineering procedure](APK_ENGINEERING_S04.md) — full authorization and sharing checks.
- [S06 upload procedure](APK_ENGINEERING_S06.md) — verified upload checks.
- [S07 stream procedure](APK_ENGINEERING_S07.md) — streaming and memory checks.
