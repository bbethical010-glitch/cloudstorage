# Easy Storage Cloud
## Functional UI/UX Requirements and Screen Architecture for Stitch

**Document type:** Product UI/UX requirements brief
**Primary use:** Upload this document to Stitch as the functional source of truth for generating Android and browser-console interface concepts.
**Audience:** Stitch, product design, Android/Compose implementation, React web implementation, QA and accessibility review
**Scope:** Android host/client app and browser web console
**Status:** Design specification; this document does not change application code or claim that every described screen is already implemented.

---

## 1. Instructions for Stitch

Generate a coherent, welcoming storage product for nontechnical users. The product lets a person use an Android phone as a private storage node and access that phone from a browser or another phone.

Prioritize the following in this order:

1. Make the next action obvious.
2. Explain what the phone, browser and connection are doing in ordinary language.
3. Show whether the phone is ready, connected, paused or offline.
4. Make file actions predictable: browse, upload, download, create folder, rename, delete and share.
5. Keep security and permissions understandable without making the user read technical documentation.
6. Make every failure recoverable with a specific next action.
7. Keep Android and web terminology consistent.

Do **not** prescribe a color palette, visual theme, artistic style, illustration style, logo treatment, font pairing, gradient, texture, decorative pattern or animation style. Use neutral placeholder styling while exploring layout and interaction. The functional hierarchy is more important than visual decoration.

Do not invent cloud features that are not in the product model. The phone is the storage owner. A relay may help a connection, but it is not a permanent file-storage destination. Never imply that a file is safely backed up to a third-party cloud unless the product has explicitly confirmed that behavior.

Generate states for loading, empty, success, error, offline, expired session, disconnected storage, no permission, expired share and cancelled transfer. These states are part of the product, not optional polish.

---

## 2. Product in One Sentence

**Easy Storage Cloud lets people keep files on their own Android phone and safely reach those files from a browser or another phone.**

## 3. Product Mental Model

Use these terms consistently throughout the experience:

| Term | Plain-language meaning | Where it appears |
|---|---|---|
| **Host phone** | The Android phone that owns the selected storage folder and serves files. | Android Home, web connection status, settings |
| **Storage folder** | The phone folder or attached USB/OTG folder selected by the owner. | Setup, Files, disconnected-storage state |
| **Browser** | The laptop or desktop browser being used to manage the host phone. | Web connection and help text |
| **Remote phone** | A second Android phone connected to another host phone. | Android Remote |
| **Connect Code** | The short code used to find a host phone. | Android Home/Remote, browser connection |
| **Share link** | A limited link to a folder or file with a selected role and expiry. | Android Shared, browser Shared |
| **Role** | What a connected person is allowed to do. | Share creation, profile/access views |
| **Direct connection** | File data travels directly between the browser/phone and the host when possible. | Status indicators and help |
| **Relay connection** | A fallback connection is being used when a direct path is not available. | Status indicators and troubleshooting |
| **Transfer** | One upload or download operation, with progress and result. | Android Transfers, web Transfers |
| **Private Vault** | Client-side encrypted content that requires a passphrase to unlock. | Android/web vault entry points |

Avoid exposing internal terms such as `node`, `SAF`, `WebRTC`, `PBKDF2`, `DataChannel`, `mTLS`, `JWT`, `TURN`, `relay agent` or `canonical storage path` in normal user-facing copy. Technical details may appear in an expandable diagnostics view for advanced users.

## 4. Truthful Product Boundaries

The UI must represent these facts accurately:

- Files remain on the selected Android storage folder.
- The host phone must be running and reachable for browser or remote access.
- A direct P2P connection is preferred when available.
- A relay fallback may be used when direct connectivity fails.
- A connection status is not the same thing as a completed file transfer.
- The Android app runs a foreground service while the host node is active and may need battery or notification permissions.
- Owner credentials protect host management and browser/remote authentication.
- Sessions expire after the product's configured 24-hour absolute session lifetime.
- Roles are permission boundaries, not labels only:
  - **Viewer:** browse and download.
  - **Contributor/Editor:** browse, download, upload and create folders where allowed; cannot delete existing content.
  - **Manager:** browse, download, upload, create folders, rename and delete within the permitted root; cannot change owner settings.
  - **Owner:** full host control.
- The encrypted vault is client-side and must not imply automated recovery if recovery is not implemented.
- If storage is unplugged or its permission is revoked, the UI must pause host file access and explain how to reconnect it.

## 5. Shared Navigation Architecture

### 5.1 Android navigation

Use a persistent bottom navigation bar with these six destinations so the current implementation and the user mental model stay aligned:

1. **Home** — host phone status, connect code, quick actions and health.
2. **Files** — browse and manage the host phone's selected storage.
3. **Transfers** — active transfers and completed history.
4. **Shared** — create and manage scoped access.
5. **Remote** — connect to another host phone and browse it.
6. **Settings** — credentials, guest access, performance and connection settings.

Use **Home** as the user-facing label even if the implementation enum remains `Host`. Do not make users infer that “Host” means their own phone.

Navigation rules:

- The selected destination remains visibly selected.
- Transfers shows a small count or activity indicator when work is active.
- Back from a nested folder returns to the parent folder before leaving Files.
- Back from a modal closes the modal before leaving the screen.
- A destructive action never happens from a single accidental tap.
- QR scanning is a modal/full-screen task that returns the user to Remote after success.
- Setup blocks host operation until the storage folder and owner password requirements are satisfied, but the user can skip the explanatory tutorial.

### 5.2 Browser navigation

Use a persistent desktop sidebar and a compact responsive navigation pattern on narrow screens. The primary web destinations are:

1. **Home** — connection, storage and recent activity summary.
2. **My Files** — the main file browser for the connected phone.
3. **Shared with Me** — links and folders shared to the current browser user.
4. **Transfers** — uploads/downloads, queue, drop zone and history.
5. **Private Vault** — locked/unlocked encrypted content.
6. **Activity** — recent file, sign-in and share events.
7. **Settings** — device, session, security and guest policy.

Put **Recent**, **Favorites** and **Bin/Trash** inside the Files information architecture or show them only when their backend capability is available. They should not compete with the primary file-management path.

Put **People & Access** inside Shared as a sub-view or tab unless there is a real, supported people-management workflow. Do not show a navigation item that has no functional destination.

The browser also needs two entry routes outside the signed-in shell:

- **Connect / Unlock:** enter Connect Code, scan or use a shared invite, then authenticate when required.
- **Public Share Landing:** open a share link, show its scope/expiry/protection, request a share password if needed, then browse or download only what the link permits.

### 5.3 Shared shell elements

Every authenticated screen should have:

- Product name or a recognizable product mark.
- Current host phone name.
- Connection state: direct, relay, connecting or offline.
- A route title and short explanation.
- A way to return to the main navigation.
- A visible role indicator in the browser session.
- A consistent place for alerts and recoverable errors.
- A consistent transfer indicator that can open Transfers without losing the current task.
- A session/logout action that explains what disconnecting does.

Do not hide important state in color alone. Pair status color with text, icon, or a short sentence.

---

## 6. Shared Interaction and State Rules

### 6.1 Action hierarchy

Each screen has one primary action. Examples:

- Setup: **Choose storage folder** or **Complete setup**.
- Home: **Start host** or **Stop host**, depending on state.
- Files: **Upload** or **New folder**, depending on the immediate task.
- Shared: **Create share link**.
- Remote: **Connect**.
- Transfers: **Send files** or **Review queued actions**.
- Vault: **Unlock vault**.
- Settings: Save only the setting currently being edited.

Secondary actions include copy, refresh, scan QR, view details, cancel, close and disconnect. They must not visually compete with the primary action.

### 6.2 Required common states

Every data-backed screen must define these states:

| State | Required UI behavior |
|---|---|
| Loading | Preserve the screen structure with placeholders; state what is loading. Do not show an empty state while data is still loading. |
| Empty | Explain why the list is empty and provide the next useful action. |
| Success | Confirm the completed action near the triggering control; do not rely only on a disappearing toast. |
| Recoverable error | State what failed, avoid blame, provide Retry or the correct repair action, and preserve user input where safe. |
| Offline | Explain what can still be done locally and what is queued. Never imply a remote operation completed while offline. |
| Permission denied | Explain the current role and the missing permission; hide or disable actions that cannot work. |
| Expired session | Stop remote actions, preserve safe local context, and ask the user to sign in again. |
| Disconnected storage | Pause file serving and explain how to reconnect the original folder or choose another one. |
| Expired/revoked share | Explain that access ended and do not show stale file contents. |
| Destructive confirmation | Name the file/folder and explain whether the action is reversible. |

### 6.3 Forms

- Use labels that remain visible after typing.
- Explain requirements before submission, not only after failure.
- Show/hide password controls with accessible labels.
- Use numeric input for Connect Code and duration fields.
- Support paste for Connect Code.
- Move focus predictably after each code digit on web.
- Let keyboard users submit forms with Enter and move through fields with Tab.
- Disable submission while a request is in flight and announce progress.
- Never clear a password field unless security requires it.

### 6.4 File actions

File and folder rows/cards need:

- Name.
- Type or folder indicator.
- Size when known.
- Last modified time when known.
- Selection affordance where bulk actions exist.
- Details/overflow action.
- Download action when permitted.
- Rename action when permitted.
- Delete action when permitted.
- Share action when permitted.

Folder activation opens the folder. File activation opens a details/preview surface when supported; it must not silently rename a file. On Android, long press may open the action menu, but the action menu must also be available through a visible control.

---

## 7. Android App Screen Requirements

The Android app is the host control surface and, optionally, a client for another host. It must feel useful even when no browser is connected. The phone owner should understand the host state within one glance.

### A0. First launch and welcome tutorial

**Purpose:** Explain the product before asking for permissions.

**Entry:** First launch, or “Replay feature tour” from Settings.

**Required elements:**

1. Product name and a short sentence: “Your phone can be your private cloud.”
2. Progress indicator showing the current step and total steps.
3. Three simple ideas, in this order:
   - Choose where files live.
   - Protect the host with an owner password.
   - Connect from a browser or another phone.
4. One simple illustration or placeholder area that explains the idea; do not require a specific art style.
5. **Next** button.
6. **Back** button after the first step.
7. **Skip tutorial** link available on every step.
8. Final action: **Set up my storage**.

**Behavior:**

- Skipping the tutorial must not skip required storage or password setup.
- A completed tutorial should not reappear on every launch.
- The tutorial may point to the real bottom navigation destinations, but it must never block the user with a tour that cannot be dismissed.
- Use plain language instead of internal labels such as “host node.”

### A1. Required setup sheet

**Purpose:** Finish the minimum setup required to start the host.

**Entry:** After the tutorial when no storage folder or owner password exists.

**Required elements:**

1. Title: “Set up your cloud.”
2. Short explanation that files stay in the selected folder on this phone or connected drive.
3. Step 1 card: **Choose storage folder**.
   - Current state: Not selected, selected, permission revoked or unavailable.
   - Folder name/path summary when known.
   - Action opens the Android folder picker.
4. Step 2 card: **Create owner password**.
   - Password field.
   - Confirm password field.
   - Show/hide control.
   - Minimum length guidance.
   - Inline mismatch/length error.
5. A summary of what the owner password protects: browser access, remote access and host settings.
6. Primary button: **Complete setup and start**.
7. No outside-tap dismissal while setup is incomplete.

**Completion rules:**

- Do not enable completion until the storage folder is selected and the password is valid.
- If folder selection fails, keep the password input and explain how to retry.
- If the password is saved but starting the host fails, show the saved setup state and a separate **Try starting again** action.
- Never display the password after submission.

### A2. Home / host dashboard

**Purpose:** Start or stop the host and give the owner the fastest route to sharing or browsing.

**Entry:** Default authenticated Android tab.

**Required elements, in order:**

1. Header:
   - Product name.
   - Host status badge: **Online**, **Starting**, **Offline**, **Paused** or **Needs attention**.
   - Owner/profile button leading to Settings or account details.
2. Status summary:
   - “Your phone is ready to connect” when active.
   - “Your phone is offline” when stopped.
   - Direct/relay/connecting detail when relevant.
   - A link to diagnostics only when the user needs more detail.
3. Primary host control:
   - Start action when stopped.
   - Stop action when active.
   - Progress/disabled state while starting or stopping.
   - Confirmation before stopping if transfers are active.
4. Connect Code card:
   - Six-digit code, formatted for reading.
   - Copy button.
   - Generate/show QR button.
   - Short explanation: “Use this code on a browser or another phone.”
   - Explicit state when the code is not ready.
5. Quick actions:
   - **Open files**.
   - **View transfers**.
   - **Share a folder**.
   - **Connect to another phone**.
6. Storage summary:
   - Selected folder name.
   - Used/free/total space when available.
   - **Change folder** action.
7. Host health summary:
   - CPU, memory and transfer/network speed when sampled.
   - Do not present missing metrics as zero.
   - Use “Not available” or “Not measured” when appropriate.
8. Recent activity:
   - Upload, download, rename, delete, sign-in and share events.
   - Timestamp or relative time.
   - Empty message when there are no events.

**Important states:**

- **Offline:** The start action is prominent; the Connect Code card explains that remote access is unavailable until the host starts.
- **Starting:** Show progress and disable duplicate start actions.
- **Relay fallback:** Say “Connected through a relay” rather than “direct” or “local” unless verified.
- **No folder:** Replace file-related actions with **Choose storage folder**.
- **Active transfers:** Stopping the host requires a confirmation explaining that transfers may pause or fail.

### A3. Files browser

**Purpose:** Browse and manage the selected phone storage.

**Entry:** Files tab or Home quick action.

**Required elements:**

1. Screen title: **My Files**.
2. Breadcrumb/path row:
   - Root label.
   - Current folder.
   - Back/parent control for nested folders.
   - Truncation that still exposes the full path to screen readers or a details action.
3. Search field scoped to the current directory or clearly labeled as global.
4. Action row:
   - New folder.
   - Upload file.
   - Refresh.
   - Optional sort/view controls if supported.
5. File list:
   - Folder/file icon or type marker.
   - Name.
   - Size/type.
   - Row-level menu.
   - Rename and delete controls based on owner role.
6. Empty state:
   - No storage selected: explain and offer **Choose storage folder**.
   - Empty folder: explain and offer **Upload** or **New folder**.
   - No search matches: offer **Clear search**.
7. Loading state with file-row placeholders.
8. Error state with **Retry** and a storage-permission explanation when relevant.

**File row behavior:**

- Tapping a folder opens it.
- Tapping a file opens a details/preview surface if supported.
- The overflow menu contains only actions allowed for that document and role.
- Delete confirmation names the item and explains whether the operation is permanent.
- Rename validates a non-empty name and reports conflicts.
- Refresh preserves the current folder and search query unless the folder no longer exists.

**Create-folder dialog:** title, folder name field, example, cancel, create, validation and duplicate-name error.

**Rename dialog:** current name, editable new name, cancel, rename, invalid-name and duplicate-name error.

**Delete dialog:** item name, consequence, cancel, delete, progress and failure recovery.

### A4. Transfers and activity

**Purpose:** Show what is moving now and what happened before.

**Required elements:**

1. Title: **Transfers**.
2. Summary text: active count and current connection mode.
3. Active transfers section:
   - Direction: upload or download.
   - Filename.
   - Bytes transferred/total when known.
   - Progress bar with text percentage.
   - Speed when measured.
   - Cancel button.
   - State: starting, transferring, verifying, complete, failed, cancelled or paused.
4. Completed history section:
   - Filename.
   - Direction.
   - Result and time.
   - Clear history action with confirmation.
5. Empty state: explain that live uploads and downloads will appear here.
6. Failure state: explain whether retry is possible and provide **Retry** or **Open files**.

**Behavior:**

- Cancelling an active transfer requires confirmation when the transfer has meaningful progress.
- A completed transfer must not be shown as successful until verification is complete.
- If the host stops, show transfers as paused or failed according to the actual result; never silently remove them.
- Opening a transfer from a notification navigates to this screen and focuses that item.

### A5. Shared and access control

**Purpose:** Create, understand and revoke access without exposing more than intended.

**Required elements:**

1. Title: **Shared**.
2. Current Connect Code card:
   - Code.
   - Copy.
   - Generate QR.
   - Explanation of what the code does and does not grant.
3. Share composer:
   - Target folder/file summary.
   - Folder picker or current-folder action.
   - Role selector with plain explanations:
     - Viewer — view and download.
     - Contributor — view, download and add files.
     - Manager — manage files in the shared area.
   - Expiry selector: one hour, six hours, one day, seven days, thirty days, custom.
   - Optional share password field.
   - Primary action: **Create share link**.
4. Result panel:
   - Share URL.
   - Permission summary.
   - Expiry summary.
   - Password-protected indicator.
   - Copy link and native share actions.
5. Active shares/sessions:
   - Shared path.
   - Role.
   - Expiry.
   - Connected/active indicator when available.
   - Revoke action.
6. Empty state: “No active shares yet. Create one when you are ready to share a folder.”

**Rules:**

- Never present Viewer as if they can upload or edit.
- The selected folder must be visible before link creation.
- Expiry must be visible in the result and list.
- Revocation confirms the path/link being revoked and updates the list only after the server confirms success.
- A generated QR code must have a copyable text fallback.

### A6. Remote access client

**Purpose:** Connect this phone to another host phone.

**Disconnected view elements:**

1. Title: **Remote access**.
2. Short explanation: “Browse files on another phone that you are allowed to access.”
3. **Scan QR** action.
4. **Show my QR** action for the current phone.
5. Connect Code or Device ID field.
6. Username field when required.
7. Password field with show/hide control.
8. **Connect** button.
9. Link to connection help or diagnostics.
10. Inline error that says what to correct: invalid code, authentication failed, expired invite, host offline or relay unavailable.

**Connected view elements:**

1. Connected host name and connection mode.
2. Disconnect action.
3. Remote path/breadcrumb.
4. Refresh action.
5. Remote file list with only permitted actions.
6. Download action where allowed.
7. Empty, loading, error and host-disconnected states.

**QR behavior:**

- The scanner requests camera permission only when needed and explains why.
- Invalid QR content is recoverable without closing the scanner.
- A successful scan fills the connection form and lets the user review before connecting unless the QR is an explicit trusted invite.

### A7. Settings and policy

**Purpose:** Let the owner manage the phone node safely without mixing unrelated controls.

Use sections or a simple tab/accordion structure:

1. **Owner credentials**
   - Reset/change password.
   - Explain what the password protects.
   - Confirm before invalidating existing sessions if that is the actual behavior.
2. **Guest access**
   - Toggle local-Wi-Fi guest access.
   - Explain the difference between guests and invite-only access.
   - Confirm when enabling a less restrictive policy.
3. **Performance**
   - Memory mode: Low, Balanced, Performance.
   - Explain the trade-off in one sentence.
4. **Connection**
   - Relay gateway endpoint only for users who need to edit it.
   - Validate URL and explain that it is used for fallback connectivity.
   - Show current direct/relay status separately from the configured endpoint.
5. **Android permissions**
   - Battery optimization guidance.
   - Notification permission guidance.
   - Button opens the correct Android settings page.
6. **Help and tutorial**
   - Replay feature tour.
   - Explain Connect Code, sharing roles and storage ownership.
7. **Diagnostics**
   - Copy/download diagnostics only after a user asks.
   - Redact passwords, tokens and private file contents.

### A8. Storage disconnected state

**Purpose:** Recover when the selected folder or USB/OTG drive is missing.

**Required elements:**

- Clear title: “Your storage is disconnected.”
- Last known folder/drive label when safe to show.
- Explanation that files were not deleted; the app cannot access them right now.
- **Try again** action.
- **Choose another folder** action.
- Host status: paused/offline.
- Transfer impact: explain which transfers are paused or failed.
- Do not show an empty file list as if the storage were empty.

### A9. Shared Android modal inventory

The generated design must include functional layouts for these overlays:

- QR code viewer with code text, copy and close.
- QR scanner with permission, scanning, invalid-code and success states.
- New-folder dialog.
- Rename dialog.
- Delete confirmation.
- Cancel-transfer confirmation.
- Stop-host confirmation when transfers are active.
- Share-link result.
- Password reset form.
- Toast/snackbar or inline confirmation that is also accessible to screen readers.

---

## 8. Browser Web Console Screen Requirements

The browser is the larger-screen control room for the host phone. The user may arrive from a direct console URL, a Connect Code, an invite link or a public share link. The web experience must make it obvious which phone is connected and which permissions apply to the current session.

### W0. Connect and unlock screen

**Purpose:** Find a host phone and authenticate the browser session.

**Entry:** Root web route, console route without a valid session, or a disconnected session.

**Required elements:**

1. Product name and one-sentence explanation.
2. Host target card:
   - Phone name when known.
   - Connect Code or device identifier.
   - Storage summary when the host reports it.
   - Current connection state.
3. Connection choices:
   - Six-digit Connect Code input that accepts paste.
   - QR scan option when browser camera access is supported.
   - Invite-link option when the user has arrived with an invite.
   - Switch host action for people who use more than one phone.
4. Authentication section:
   - Username when required.
   - Owner/session password.
   - Show/hide password.
   - **Unlock phone** or **Connect** action.
5. Short security explanation:
   - The browser is connecting to the selected phone.
   - The phone remains the file owner.
   - The connection may be direct or use a relay fallback.
6. State and error area:
   - Incomplete code.
   - Invalid code.
   - Authentication failure.
   - Owner setup required on the phone.
   - Host offline.
   - Relay unavailable.
   - Session expired.
7. Help action: “Where do I find the code?” with a concise explanation and optional visual.

**Rules:**

- Do not display the file browser before the connection/authentication state is known.
- Do not use demo files or placeholder storage as if they were real user files.
- If an invite is unlocked with the configured owner credentials, show the resulting role and scope before opening the file view.
- If an invite is invalid or expired, explain that the owner must create a new link.

### W1. Authenticated application shell

**Purpose:** Provide stable navigation and persistent connection context.

**Desktop layout elements:**

1. Left sidebar:
   - Product name.
   - Primary action **New / Upload** only when the role allows uploading.
   - Home.
   - My Files.
   - Shared with Me.
   - Transfers.
   - Private Vault.
   - Activity.
   - Settings.
   - Phone/storage summary near the bottom.
   - Connection mode and status.
   - Disconnect session action.
2. Top bar:
   - Global file search when supported; label its scope.
   - Direct/relay/offline badge with text.
   - Phone name.
   - Battery/free-space information only when supplied by the host.
   - Grid/list toggle within file views.
   - Upload action only when allowed.
   - Current role and account/session menu.
3. Main content:
   - Page title.
   - Short description.
   - Page-level alert region.
   - Main content with a consistent maximum reading width.
4. Transfer dock:
   - Small persistent indicator while transfers are active.
   - Filename/count and aggregate progress.
   - Opens the full Transfers page.
   - Does not interrupt the current file browsing task.

**Responsive rules:**

- On narrow screens, collapse the sidebar into a menu/drawer or bottom navigation.
- Keep the current phone and connection status visible after navigation collapses.
- Never rely on hover to reveal a file action on touch screens.
- Convert multi-column cards to a single readable column.
- Keep upload and search available without requiring horizontal scrolling.

### W2. Home dashboard

**Purpose:** Confirm that the connected phone is ready and surface the most common actions.

**Required elements:**

1. Welcome/header with current phone name and current role.
2. Connection card:
   - Direct, relay, connecting or offline state.
   - Plain-language explanation.
   - Reconnect/retry action when needed.
3. Storage card:
   - Used/free/total values when available.
   - Selected storage location label when safe to show.
   - Warning when storage is nearly full.
4. Quick actions:
   - Open My Files.
   - Upload when permitted.
   - View Transfers.
   - Create share link when permitted.
5. Recent activity list:
   - File changes.
   - Transfers.
   - Sign-ins.
   - Share creation/revocation.
6. Help/connection explanation:
   - Direct connection is preferred.
   - Relay fallback may be used.
   - Neither status means the transfer has completed.

**Empty state:** “Your phone is connected. Start by opening My Files or uploading something.”

### W3. My Files browser

**Purpose:** The primary browser-based file-management workspace.

**Required page anatomy:**

1. Page header:
   - Title **My Files**.
   - Current phone name and connection state.
   - Primary **Upload** action when allowed.
   - **New folder** action when allowed.
2. Breadcrumb row:
   - Root.
   - Current path.
   - Parent navigation.
   - Path overflow menu on narrow screens.
3. Quick-access row:
   - Recent, Favorites and Trash only when real capabilities exist.
   - Storage or shared-folder shortcuts only when available.
4. Search/sort/view toolbar:
   - Search field.
   - Sort control.
   - Grid/list toggle.
   - Refresh.
   - Select-all control in list mode.
5. File content:
   - Grid cards for visual browsing.
   - List table for dense browsing.
   - Folder/file type marker.
   - Name, modified time and size.
   - Selection control.
   - Download action where allowed.
   - Details/inspector action.
6. Selection action bar:
   - Count selected.
   - Download.
   - Move when supported.
   - Share when supported.
   - Delete when allowed.
   - Clear selection.
7. Details inspector:
   - Name.
   - Type.
   - Size.
   - Location.
   - Modified time.
   - Access/share state when applicable.
   - Download, rename, share and delete actions based on role.
8. Dialogs:
   - New folder.
   - Rename.
   - Move.
   - Delete confirmation.
   - Share link.
9. Upload flow:
   - Choose files or folders.
   - Drag-and-drop on desktop.
   - Selected item summary.
   - Destination folder.
   - Start/cancel.
   - Transfer progress opens in the dock.

**Permission behavior:**

- Viewer can browse and download. Upload, new-folder, rename, delete, move and share controls must be hidden or disabled with an explanation according to the product permission contract.
- Contributor/Editor sees upload and folder-creation controls but cannot delete existing items.
- Manager sees file-management controls within the permitted scope but not owner/device settings.
- Owner sees the full control surface.

**File states:**

- Loading: show the same grid/list geometry with placeholders.
- Empty folder: explain and offer upload/new-folder if permitted.
- No match: show the search term and **Clear search**.
- Phone disconnected: preserve the path, stop remote mutations and show **Reconnect**.
- Offline with queued actions: show the queue summary above the file list.
- Stale file: refresh before allowing a destructive action when the source revision changed.

### W4. Shared with Me and Shared by Me

**Purpose:** Help users understand access they received and links they created.

Use two clear sub-views or tabs:

#### Shared with Me

- List folders/files shared to the current session.
- Show owner/phone name when available.
- Show the current role.
- Show available actions: browse, download, upload, rename or delete based on that role.
- Show expiry and revoked/expired state.
- Empty state: explain how to open an invite or ask the owner for one.

#### Shared by Me

- Show the path being shared.
- Role.
- Expiry.
- Password-protected indicator.
- Copy link.
- Open link.
- Revoke.
- Refresh.
- Error/retry state.
- Empty state: **Create a share link**.

### W5. Create share-link dialog

**Purpose:** Create a safe, reviewable share instead of making the user guess what a link grants.

**Required elements:**

1. Selected file/folder path.
2. Permission selector:
   - Read/download only.
   - Add files where supported.
   - Manage files where supported.
3. Expiration selector with a visible resulting date/time or duration.
4. Optional password-protection toggle.
5. Password field and requirements when enabled.
6. Review summary before submission.
7. **Generate link** and **Cancel**.
8. Result state with link, copy, native share, expiry, permission and password status.

Do not show role choices that the current browser role cannot grant. If the backend supports only a smaller permission vocabulary for a particular endpoint, show that vocabulary and explain it simply.

### W6. Transfers and activity page

**Purpose:** Give users confidence that file movement is progressing and explain failures.

**Required elements:**

1. Page title and current host/connection summary.
2. Send/upload action when permitted.
3. Desktop drag-and-drop zone when permitted.
4. Transfer summary cards:
   - Active speed when measured.
   - Active count.
   - Completed count.
   - Destination phone/folder when known.
   - Connection mode.
5. Live queue:
   - Direction.
   - Filename.
   - Bytes and percentage.
   - Speed.
   - Current state.
   - Cancel.
6. Completed history:
   - Result.
   - Timestamp.
   - Direction.
   - Clear history.
7. Failed/cancelled section when items need action.
8. Offline action queue:
   - Pending count.
   - Why it is queued.
   - Review source/revision for sensitive destructive actions.
   - Replay/recover.
   - Cancel/discard with confirmation.

**Copy guidance:** Prefer “Sending to your phone” and “Waiting for the connection” over internal transport language. Show technical transport details as secondary information.

### W7. Private Vault

**Purpose:** Protect confidential content with a client-side passphrase.

**Locked state:**

- Title: **Private Vault**.
- Short explanation that the vault is encrypted in the browser/client.
- Passphrase field.
- Show/hide control.
- **Unlock vault**.
- Failed-passphrase message that does not reveal whether a file exists.
- Warning that an automated recovery export is unavailable if that remains true.
- Link to help explaining that the user must keep the passphrase safe.

**Unlocked state:**

- Vault status and lock action.
- File list with the same permission and transfer rules as My Files.
- Add/import action only when supported.
- Lock automatically on logout and session expiration.
- Clear confirmation before leaving the vault unlocked on a shared computer if appropriate.

**Limit disclosure:** If the 64 MiB container ceiling is a real current restriction, state it before upload and in validation. Do not label the vault “unlimited.”

### W8. Activity page

**Purpose:** Provide a trustworthy record of important actions without exposing secrets.

**Required elements:**

- Filter by event type: files, transfers, sign-in, shares, settings.
- Event text in plain language.
- Actor/session/role when available.
- Time.
- Result: completed, failed, revoked or denied.
- Empty state.
- Loading and retry.
- Copy/download diagnostics only if the user explicitly requests it.

Never show passwords, access tokens, share passwords or raw authentication payloads.

### W9. Web settings

Use sections rather than one undifferentiated form:

1. **Connected phone** — name, online state, selected storage summary.
2. **Session** — current role, session expiry guidance, disconnect.
3. **Security** — encryption/transport facts, owner-password reset request where supported.
4. **Guest access** — show and edit only for roles permitted to change it.
5. **Connection** — direct/relay status and retry/help.
6. **Accessibility and interface preferences** — reduced motion, density or view preference when implemented.
7. **Diagnostics** — user-triggered export with redaction notice.

Do not make browser settings look like they can change Android-only hardware settings unless the action explicitly opens a phone-side flow.

### W10. Public share landing page

**Purpose:** Let a recipient use a share link without needing the full console.

**Required elements:**

- Shared item/folder name.
- Owner/phone label only when safe and intended.
- Permission summary.
- Expiry or “expires at” information.
- Password field when protected.
- **Open files** or **Download** actions limited to the share.
- Breadcrumb within the shared scope only.
- Connection/loading/error state.
- Expired/revoked state with request-a-new-link guidance.
- Do not expose owner settings, other folders or full-node navigation.

---

## 9. Shared Component Inventory

Stitch should describe these as reusable functional components. The same component may have different platform layouts, but it should keep the same meaning and labels.

### 9.1 Status and connection components

- **Host status badge:** Online, Starting, Offline, Paused or Needs attention.
- **Connection mode badge:** Direct, Relay, Connecting or Offline.
- **Status detail panel:** one-sentence explanation plus next action.
- **Storage meter:** used/free/total, with an accessible text alternative.
- **Transfer badge:** active count and, where useful, aggregate speed.
- **Session role badge:** Viewer, Contributor, Manager or Owner.

### 9.2 File components

- Breadcrumb/path navigation.
- Search field.
- Sort menu.
- Grid/list switcher.
- File card.
- File row.
- Folder card/row.
- Selection checkbox.
- File details inspector.
- Overflow menu.
- New-folder dialog.
- Rename dialog.
- Move dialog when supported.
- Delete confirmation.
- Empty-state panel.
- Loading skeleton.
- Storage-disconnected panel.

### 9.3 Sharing components

- Connect Code card.
- QR viewer.
- QR scanner.
- Role selector with permission explanation.
- Expiry selector.
- Share password field.
- Share-link result panel.
- Active share card.
- Revoke confirmation.
- Public share landing shell.

### 9.4 Transfer components

- Transfer dock.
- Transfer summary card.
- Active transfer row/card.
- Progress indicator with text percentage.
- Cancel confirmation.
- Completed transfer row.
- Failed transfer row with recovery action.
- Offline action queue.
- Review-source dialog for stale or sensitive queued operations.

### 9.5 Form and feedback components

- Labeled text field.
- Password field with accessible visibility toggle.
- Six-digit code input.
- Toggle with on/off text.
- Radio-card selector.
- Segmented selector.
- Inline validation message.
- Alert region.
- Inline success confirmation.
- Retry action.
- Non-blocking toast/snackbar for secondary confirmation.
- Blocking confirmation dialog only for irreversible or disruptive actions.

---

## 10. Permission Matrix for the UI

The visual design must follow the effective permissions returned by the session. Hiding an action is preferable to showing an action that will always fail, but the user should still be able to discover why an action is unavailable through a details/help affordance.

| Capability | Viewer | Contributor/Editor | Manager | Owner |
|---|---:|---:|---:|---:|
| Browse permitted files | Yes | Yes | Yes | Yes |
| Download permitted files | Yes | Yes | Yes | Yes |
| Upload new files | No | Yes | Yes | Yes |
| Create folders | No unless backend explicitly grants it | Yes where permitted | Yes | Yes |
| Rename existing items | No | Only if the backend explicitly grants it | Yes within scope | Yes |
| Delete items | No | No | Yes within scope | Yes |
| Create share links | No unless explicitly granted | Only when explicitly granted | Yes within scope | Yes |
| Revoke own/managed shares | No | Only when explicitly granted | Yes within scope | Yes |
| Change owner credentials | No | No | No | Yes |
| Change guest policy | No | No | No unless explicitly granted | Yes |
| Change device/relay settings | No | No | No | Yes |

If the API's actual permission vocabulary differs from this table, the UI must use the server response as authority and the product documentation must be reconciled before implementation. Do not let the visual design imply broader access than the backend enforces.

---

## 11. State Matrix

### 11.1 Host state

| Host state | User-facing summary | Primary action | Secondary behavior |
|---|---|---|---|
| Not configured | “Choose a storage folder and create an owner password to begin.” | Complete setup | Explain storage ownership |
| Starting | “Starting your private cloud.” | None while busy | Show progress; prevent duplicate starts |
| Online/direct | “Your phone is ready to connect.” | Copy code/share/open files | Show direct status only when verified |
| Online/relay | “Your phone is reachable through a relay.” | Continue | Explain relay is a connection path, not file storage |
| Stopping | “Finishing current shutdown.” | None while busy | Warn about active transfers |
| Offline | “Your phone is not serving files right now.” | Start host | Keep local settings available |
| Storage disconnected | “Your storage is disconnected.” | Reconnect/choose folder | Pause file actions and explain transfer impact |
| Host error | “The phone needs attention.” | View diagnostics/retry | Provide safe next step, not raw stack trace |

### 11.2 Session state

| Session state | Required behavior |
|---|---|
| Connecting | Disable duplicate connect actions and show target phone. |
| Authenticated | Show role and session context. |
| Viewer | Remove or explain write controls. |
| Expiring soon | Warn before expiry without interrupting active work. |
| Expired | Stop remote mutations, preserve safe UI context and request sign-in. |
| Logged out | Clear private vault state and return to Connect/Unlock. |

### 11.3 Transfer state

| Transfer state | Required display |
|---|---|
| Queued | Waiting reason and destination. |
| Starting | Connection/setup progress. |
| Active | Progress, bytes, speed, direction and cancel. |
| Verifying | “Checking the completed file.” Do not claim success yet. |
| Completed | Success, time and destination. |
| Failed | Reason, retry if supported and source/destination context. |
| Cancelled | Explicit cancelled result and option to retry. |
| Paused | Why paused and resume/reconnect action. |

### 11.4 Share state

| Share state | Required display |
|---|---|
| Draft | Selected path, role and expiry are editable. |
| Created | Link, role, expiry and password protection are visible. |
| Active | Copy/open/revoke actions. |
| Expiring | Exact expiry or relative time. |
| Expired | No file access; explain how to request a new link. |
| Revoked | No file access; do not show stale content. |
| Failed | Keep the form values and explain what needs correction. |

---

## 12. Content and Language Rules

Use calm, direct language. The product should feel welcoming even when something fails.

### Prefer

- “Choose where your files live.”
- “Your phone is ready to connect.”
- “Waiting for the connection.”
- “This link lets people view and download files.”
- “Your storage is disconnected. Your files were not deleted.”
- “Try again.”
- “Connect another phone.”
- “Private Vault.”

### Avoid

- “Initialize node.”
- “Provision storage substrate.”
- “Handshake failure.”
- “NAT traversal error” in the primary error message.
- “Cloud sync complete” when the phone has not verified it.
- “Unlimited” unless the relevant capability is truly unlimited.
- “Zero-knowledge” as a marketing claim unless the implementation and scope support it.
- All-caps copy for long explanations.

Every error should answer three questions:

1. What happened?
2. Is my file or access safe?
3. What can I do next?

### Required copy patterns

**Connection failure:**

> We could not reach this phone. Check that the phone is online, the code is correct, and try again.

**Authentication failure:**

> We could not verify those details. Check the password and try again.

**Offline queued action:**

> You are offline. This action is waiting and will not run until the phone and browser reconnect.

**Permission denial:**

> Your current access is Viewer. You can browse and download, but you cannot change files.

**Expired link:**

> This share link has expired. Ask the owner for a new link.

**Disconnected storage:**

> The selected folder is not available. Reconnect the drive or choose another folder. Your files were not deleted by this message.

---

## 13. Accessibility Requirements

These are functional requirements for the generated design and implementation:

- Every icon-only control has an accessible name.
- Never communicate status through color alone.
- Focus moves to the title or first actionable control when a page or modal opens.
- Focus is trapped within blocking dialogs and returns to the trigger when they close.
- Keyboard users can reach every action, including row menus and modal controls.
- Touch targets are large enough for reliable use; do not make essential actions tiny because a layout is dense.
- Text remains understandable when enlarged.
- Long filenames wrap or truncate with a way to inspect the full name.
- Progress indicators include text values and, where possible, an accessible live update that does not announce every tiny percentage change.
- Error messages are associated with their fields and announced to assistive technology.
- Reduced-motion users receive the same state information without requiring animation.
- QR codes always have a text/code fallback.
- Password fields do not expose characters by default.
- Confirmation dialogs identify the object and action in their accessible title.
- Browser focus order follows the visual task order.
- Android back behavior and browser Escape behavior are consistent for modals.

---

## 14. Responsive and Layout Requirements

### Android phone

- Use a single-column flow with vertical scrolling for content-heavy screens.
- Keep the primary action reachable without scrolling when possible.
- Keep bottom navigation visible and avoid placing critical controls behind the system gesture area.
- Use a bottom sheet or full-screen modal for forms that need more space.
- Use short labels in navigation and full explanations inside the screen.
- Never require horizontal scrolling for files, roles or settings.

### Browser desktop

- Use a fixed or sticky navigation region and a scrollable main content region.
- Keep the main reading width comfortable; do not stretch forms across the full viewport.
- Use grid/list modes for files.
- Keep selection actions near the selected files.
- Use the transfer dock so progress remains visible during navigation.

### Browser tablet and narrow window

- Collapse the sidebar to a drawer or compact navigation.
- Keep a visible menu button, page title, connection state and primary action.
- Convert tables to stacked rows with labels.
- Move inspector panels below the file list or into a modal.
- Avoid hover-only controls.

---

## 15. Implementation Mapping

The design should be mapped to the current project rather than treated as a greenfield product with invented backend contracts.

### Android references

- `app/src/main/java/com/pratham/cloudstorage/MainActivity.kt` — host state and callback wiring.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/MainAppContainerV2.kt` — six-tab shell and setup/tutorial overlays.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/HomeScreenV2.kt` — Home/host dashboard.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/FilesScreenV2.kt` — local file browser.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/TransfersScreenV2.kt` — transfer queue/history.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/SharedAccessControlScreenV2.kt` — share roles, expiry and sessions.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/RemoteScreenV2.kt` — remote connection and remote file browsing.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/SettingsScreenV2.kt` — owner, guest, memory and relay settings.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/OnboardingScreenV2.kt` — welcome/setup concepts.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/InitialStorageSetupSheetV2.kt` — required post-tutorial setup.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/AppWalkthroughOverlayV2.kt` — feature tour.
- `app/src/main/java/com/pratham/cloudstorage/ui_v2/screens/StorageDisconnectedScreenV2.kt` — disconnected-storage recovery state.
- `app/src/main/java/com/pratham/cloudstorage/P2PClientService.kt` — remote-client lifecycle context.

### Browser references

- `ui/src/AppV2.tsx` — current V2 browser routes for console and public share.
- `ui/src/app-v2/pages/WebConsoleV2.tsx` — current V2 browser shell, auth, file, transfer and queue state.
- `ui/src/app-v2/components/auth/ConnectScreenV2.tsx` — Connect Code/password connection screen.
- `ui/src/app-v2/components/layout/SideNavV2.tsx` — current V2 navigation vocabulary.
- `ui/src/app-v2/components/layout/TopBarV2.tsx` — search, connection telemetry and upload controls.
- `ui/src/app-v2/components/file-browser/FileListV2.tsx` — grid/list file display and selection.
- `ui/src/app-v2/components/file-browser/FolderGridV2.tsx` — folder browsing.
- `ui/src/app-v2/components/file-browser/FileDetailsInspectorV2.tsx` — file details surface.
- `ui/src/app-v2/components/file-browser/FloatingActionBarV2.tsx` — selection actions.
- `ui/src/app-v2/components/transfers/TransfersActivityPageV2.tsx` — transfers page and drop zone.
- `ui/src/app-v2/components/transfers/FloatingTransferDockV2.tsx` — persistent transfer status.
- `ui/src/app-v2/components/settings/SettingsViewV2.tsx` — web settings and security.
- `ui/src/app-v2/components/shared/ShareModalV2.tsx` — V2 share-link creation.
- `ui/src/app-v2/pages/ShareLandingPageV2.tsx` — public share route.
- `ui/src/app/components/web/WebConsole.tsx` — legacy/alternate web-console behavior that must not silently diverge from the V2 design.
- `ui/src/app/components/web/components/ShareManager.tsx` — active-share management.
- `ui/src/app/components/web/components/ShareModal.tsx` — alternate share-link flow.
- `ui/src/app/components/web/components/SyncDashboard.tsx` — sync status surface; expose only if the backend capability is production-supported.
- `ui/src/app/hooks/useVaultPermissions.ts` — current role-to-capability mapping.
- `ui/src/app/lib/StorageAdapter.ts` — browser file operations and vault-lock behavior.
- `ui/src/app/lib/offline/` — offline context, queue and replay behavior.

### Product documentation references

- `docs/PRODUCT_OVERVIEW.md` — product concept and truthful limits.
- `README.md` — repository-level product and setup context.
- `docs/REMOTE_VAULT.md` — vault behavior.
- `docs/relay-architecture.md` — relay and transport context.

If source behavior and this document disagree, do not silently invent a third behavior. Record the mismatch, resolve the product decision, then update the document and implementation together.

---

## 16. Stitch Generation Prompt

Use this prompt with the document as context:

> Design a complete, functional interface for Easy Storage Cloud, a product where an Android phone stores the user's files and acts as a private storage host. Create two coordinated experiences: an Android app and a responsive browser web console. The product must be welcoming to nontechnical users and must explain host status, connection mode, file ownership, permissions and recovery actions in plain language. The phone is the storage owner; direct P2P is preferred and relay is a fallback connection path. Do not imply third-party cloud storage.
>
> For Android, create: first-launch tutorial, required storage/password setup, Home host dashboard, Files browser, Transfers, Shared/access control, Remote phone connection, Settings/policy, QR viewer/scanner, create-folder/rename/delete/cancel confirmations, and disconnected-storage recovery. Use six simple destinations: Home, Files, Transfers, Shared, Remote and Settings.
>
> For web, create: Connect/Unlock, authenticated shell, Home dashboard, My Files browser with grid/list views and inspector, Shared with Me/Shared by Me, create share-link dialog, Transfers with drag/drop and queue, Private Vault locked/unlocked, Activity, Settings and public share landing page. Use a responsive sidebar on desktop and compact navigation on narrow screens.
>
> For every screen, show the elements, actions, loading state, empty state, error state, offline state, permission differences, destructive confirmation and success feedback. Use role-aware controls: Viewer can browse/download, Contributor can add, Manager can manage files in scope, Owner controls the host. Do not show upload, delete, share or settings actions when the current role cannot perform them. Keep Connect Code, QR, expiry, password protection and connection status understandable.
>
> Do not specify colors, fonts, decorative art, gradients, illustration style or a visual brand direction. Use neutral placeholders and prioritize information hierarchy, interaction clarity, accessibility, responsive behavior and truthful product states. Produce a screen map, reusable component inventory and implementation-ready annotations rather than a purely decorative mockup.

---

## 17. Design Review Checklist

Before accepting a Stitch concept, verify:

- [ ] The user can tell which phone is connected.
- [ ] The user can tell whether the connection is direct, relay, connecting or offline.
- [ ] The user can find the Connect Code and understands where to enter it.
- [ ] Setup makes storage ownership and owner-password purpose clear.
- [ ] Home has one obvious next action for each host state.
- [ ] Files clearly separates folders from files and does not make file taps trigger rename.
- [ ] Upload/download progress remains visible without blocking navigation.
- [ ] Viewer controls do not imply write access.
- [ ] Share links show scope, role, expiry and password protection before and after creation.
- [ ] Revocation is explicit and confirmed.
- [ ] Vault lock/unlock behavior is clear and does not promise unsupported recovery.
- [ ] Storage-disconnected state is not confused with an empty folder.
- [ ] Offline queued work is visible and reviewable.
- [ ] Expired sessions and shares never show stale private content.
- [ ] Every empty state offers a useful next step.
- [ ] Every error offers recovery guidance.
- [ ] Every important status is communicated with text, not color alone.
- [ ] Keyboard, screen-reader, touch and reduced-motion behavior are represented.
- [ ] Mobile layouts do not require horizontal scrolling.
- [ ] No screen claims a backend capability that is not verified in the repository.

## 18. Suggested Implementation Sequence After Design Approval

1. Resolve the final information architecture and user-facing terminology.
2. Align Android and web status vocabulary.
3. Implement or refine the shared component states first: loading, empty, error, offline, permission and confirmation.
4. Implement Android setup and Home because they determine whether the host can be used.
5. Implement Android Files, Transfers, Shared and Remote in that order.
6. Implement browser Connect/Unlock and the authenticated shell.
7. Implement browser My Files and transfer dock.
8. Implement Shared, Vault, Activity and Settings.
9. Add public share states and expiry/revocation behavior.
10. Run accessibility, responsive and real transport/device checks against the product's production acceptance plan.

This sequence is a product/UI order only. It does not replace the repository's production repair plan or its evidence gates.

---

## 19. Upload Location

Upload this file to Stitch:

`docs/UI_UX_REQUIREMENTS_FOR_STITCH.md`

Workspace-relative path:

`/Users/prathampandey/Desktop/AndroidCloudStorageApp/docs/UI_UX_REQUIREMENTS_FOR_STITCH.md`
