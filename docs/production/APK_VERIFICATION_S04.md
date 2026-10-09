# Manual S04 test — shared files, passwords and revocation

**Goal:** open a link on the laptop and access only the file/folder shared by the phone's running node. Use normal browser controls; no ADB, terminal, DevTools or instrumentation APK is needed.

First follow the [phone-to-laptop guide](APK_VERIFICATION_S02_S03.md) through owner login and a successful file download. Keep that owner-console window open. Use a separate private/incognito window for recipient tests. This document is a procedure, **not a recorded phone-test pass**; record outcomes in the [ledger](DEVICE_TEST_LEDGER.md).

## 1. Make a link to one file or folder

The phone's **Shared** tab sends role invitations. For a file/folder-only link, use the laptop's owner console:

1. Click **Files** and find your harmless test file in **Common**. Hover over its share icon; its label is **Share link**. Click it.
2. In **Share Access**, keep **Read Only**, choose **1 hour** for **Expiration**, and leave **Password Protection** off for this first test.
3. Click **Generate Link**. Only continue if **Link Ready** appears with a **Share URL**. Click **Copy Link**, then **Done**.
4. Paste that complete URL into the private/incognito window. Keep the full link, including its `nodeId` part; do not shorten it or replace it with the phone's Share code.
5. Download the file there and open it. Compare its complete contents and size with the phone original.

Expected: **Easy Storage Share** opens with **Shared file**, without the owner's username/password. Only that file should be listed. A fresh public link without password protection permits anyone holding it to read its shared scope.

Repeat with a small folder using its **Share link** icon. Put a harmless file in a similarly named neighboring folder, such as **Common/ShareTestSibling**, and share only **Common/ShareTest**. The recipient should see only the shared folder's contents. Use **Open** for its subfolders and **Back to shared root** to return; the sibling folder should not appear. This is a visible scope check; crafted-path/API boundary checks remain engineering work.

## 2. Test password protection

1. Create a new **Read Only** file/folder link. Turn **Password Protection** on.
2. Leave **Share password** blank and try **Generate Link**. Expected: a password-validation error, with no Link Ready result.
3. Enter a separate test share password of at least **8 characters** (not just spaces), then generate/copy the link. This password is separate from your owner password; send it to a recipient separately from the link.
4. Open the new link in a fresh private window. Expected: **Password required**, with no usable file listing/download until unlocked.
5. Try one wrong share password. Expected: **Incorrect password** and still no access. Enter the correct one and click **Unlock share**. Expected: the scoped files now appear and download correctly.
6. Optional throttle check: on a separate fresh protected test link, make five wrong-password submissions, then another attempt. Expected: a wait/too-many-attempts message, including for the correct password during the block. Wait at least one minute, then confirm the correct password works. Record timing and any different result.

Use a new private window when testing a locked link; a window already unlocked has temporary access. Access lasts at most **15 minutes**, then should ask for the share password again. A page reload also loses this in-memory access, so another password prompt is expected.

## 3. Test removal of access

1. Leave a working test link open in the recipient window.
2. In the owner console click **Shared**. Under **Share Management**, find the correct test link/path, click **Revoke**, and confirm. Ensure there is no revoke-error alert.
3. In the recipient window click **Refresh**, then try a fresh download/open the link again. Expected: it no longer provides files; **Link unavailable** or an expired/revoked message should appear. Previously downloaded laptop files are not removed.
4. Create a fresh link, record the displayed expiry time, and test it after that time. Expected: fresh access is denied. If you have not waited for expiry, report **NOT TESTED**. Keep the phone/node running throughout; a service restart losing the link is not expiry evidence.

**Current lifetime:** links and password unlocks are held in memory. Stopping/restarting the listener, app process loss or reboot can lose them; generate new links after recovery. Owner reset/replacement and folder-root loss/change also invalidate them. Logging the creator out alone does **not** revoke a public link. Persistent links/restart recovery are still S13 work.

## 4. Optional upload and permission checks

For basic sharing, read/download is enough to start. To exercise the current public upload path:

1. Create a **folder** link using **Read & Write** (optionally protected). Open/unlock it as the recipient; it should offer **Upload file**.
2. Select one small harmless file with a **new filename**, under **25 MiB**. Check for **Upload complete**, then confirm the actual file/content in both the phone's file manager and a fresh recipient download. A success label alone is not enough.
3. Try an already existing filename. Expected: failure without changing the original. Try a file larger than 25 MiB. Expected: a size-limit error, no completed upload and no new destination file.
4. A **Read Only** folder link and any **file-only** link should not offer Upload file. Record the visible behavior; direct unauthorized-upload API attempts remain engineering checks.

Shared-folder downloads currently work **file by file**. Folder ZIP/Download All and resumable public uploads are not available in this flow; their completion remains in the production plan.

## If the link does not work

| What you see | What to check or report |
| --- | --- |
| Host unavailable / could not connect | Keep the phone node running, check both internet connections and the configured HTTPS relay. Its deployed app/browser/relay versions must be compatible; source publication did not deploy them. |
| Link missing node ID | Copy the full server-generated Share URL again, including everything after `#`. |
| Owner sign-in instead of Easy Storage Share | Confirm this is the file/folder Share URL, not the phone's role invite/console URL. Report it if a current public link still asks for owner login. |
| Password prompt after reload or 15 minutes | Expected for a protected share; enter the share password again while the link remains valid. |
| Expired/revoked/no longer exists | Check expiry, explicit revoke and whether the node/listener/root was restarted or changed. Create a fresh link if the old one was lost. |
| No Share link button | Check the console's actual role: OWNER/MANAGER can create links; VIEWER/EDITOR cannot. Record missing controls for a valid owner rather than assuming creation succeeded. |
| Download is empty, incomplete or cannot open | Record a failure with filename/size/error. A download-completed or Connected label does not establish correct file contents. |

## Record the results

Use the device/build/browser details from the [first guide](APK_VERIFICATION_S02_S03.md), then add:

```text
Unprotected file link / folder link: PASS / FAIL / NOT TESTED
Only intended files visible; neighboring folder absent: ...
Downloaded file contents and size match: ...
Protected blank password rejected: ...
No access before unlock; wrong denied; correct accepted: ...
Optional repeated-password throttle / recovery: ...
15-minute unlock expiry / actual link expiry: ...
Revoke prevents fresh access: ...
Optional new-file upload / overwrite denial / oversized denial: ...
Exact error or unexpected behavior:
```

Record only what you actually tested, without passwords, full capability URLs or private data. After testing, revoke remaining test links and stop the phone node if finished.

Full route/role, traversal, private/internal, ZIP/TAR, provider failure, mid-transfer revocation and forced native-P2P checks are retained in the [S04 engineering procedure](APK_ENGINEERING_S04.md), [authorization matrix](S04_AUTHORIZATION_MATRIX.md) and [share contract](S04_SHARE_CONTRACT.md). Your manual results contribute the observed subcases; they do not close the full SAF/security/transport matrix. **S04 remains DEFERRED_TESTS until its complete acceptance is evidenced.**
