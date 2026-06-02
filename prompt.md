Implement a complete role-based access control system for the Easy Storage Cloud app. The feature currently exists in the UI as a visible but non-functional stub. Replace the entire stub with a working implementation that enforces distinct permissions per role at every layer — from link generation on the Android app through token validation on the Kotlin backend through UI enforcement in the React web console. The implementation must be self-contained, requiring no external auth service, and must work within the existing session token architecture.

Part 1 — Define the Role Model
Create a sealed class VaultRole in the Android app that defines every permission a role grants. Each role is a named bundle of boolean capabilities:
VIEWER  — can browse files and folders, can download files, cannot upload, cannot delete, cannot create folders, cannot rename
EDITOR  — all VIEWER permissions plus can upload files, can create folders, can rename files and folders
MANAGER — all EDITOR permissions plus can delete files and folders
OWNER   — full access, all permissions including future capabilities
Store this as a sealed class with a permissions property that is a set of enum values. The permission enum must contain: BROWSE, DOWNLOAD, UPLOAD, CREATE_FOLDER, RENAME, DELETE. Each role constructor defines exactly which permissions it includes. This makes permission checks a single set membership test throughout the codebase rather than a series of if-else chains.

Part 2 — Role Selection Bottom Sheet on Android
When the user taps Share or Copy Link in the Android app, instead of immediately generating a link, intercept the tap and show a ModalBottomSheet called ShareWithRoleSheet.
The sheet has a title "Set access permissions" and a subtitle "Choose what this person can do with your vault". Below the header, render four RoleOptionCard composables — one per role — stacked vertically with 8.dp spacing. Each card shows:

The role name in 16.sp bold white
A one-sentence description of what the role can do in 13.sp muted text
A list of permission chips below the description — each chip is a small rounded pill showing one permission word in 11.sp. Permissions the role has use AccentBlue background. Permissions the role does not have are shown in a crossed-out or muted style to visually communicate the difference
A radio button or selection indicator on the right edge

The four role descriptions should be:

Viewer — "Can browse and download files. Cannot modify anything."
Editor — "Can upload and organise files. Cannot delete."
Manager — "Full access except account settings. Can delete files."
Owner — "Complete access. Reserved for trusted devices."

The default selected role should be VIEWER. Tapping any card selects it and deselects the others with a smooth animated border highlight.
Below the role cards, render two buttons: "Generate Link" as a filled AccentBlue button and "Cancel" as a ghost button. Tapping Generate Link calls the ViewModel's generateRoleLink(role: VaultRole) function and dismisses the sheet. The generated link is then shown in the existing share UI — QR code, copy button, and share sheet — exactly as before, but the link now encodes the role.

Part 3 — Role-Encoded Link Generation on Android
In the ViewModel and backend, a role-specific link is created by issuing a session token that has the role baked into it at creation time rather than as a URL parameter. URL parameters are easily tampered with. The role must live inside the server-side token record, not in the URL.
The flow is:

User selects a role and taps Generate Link
The Android app calls a new local Ktor endpoint POST /api/auth/create-invite with a JSON body containing the selected role name as a string and an optional expiry in hours defaulting to 24
The Ktor backend generates a cryptographically random 16-character alphanumeric invite code, stores it in a ConcurrentHashMap<String, InviteRecord> where InviteRecord contains the role, creation timestamp, expiry timestamp, whether it has been redeemed, and optionally a redemption count limit
The endpoint returns the invite code
The Android app constructs the final URL as https://relay-domain/#/console/NODE_ID?invite=INVITE_CODE
This URL is displayed in the QR code and copy button

The invite code is single-use by default for OWNER and MANAGER roles, and multi-use for VIEWER and EDITOR roles. The InviteRecord tracks redemption count. Multi-use invites expire based on the time limit. Single-use invites expire after first redemption regardless of time.

Part 4 — Invite Redemption and Role Token Issuance on Kotlin Backend
Add a new endpoint POST /api/auth/redeem-invite that the web console calls when it detects an invite parameter in the URL. The request body contains the invite code and the user's chosen display name. The endpoint:

Looks up the invite code in the InviteRecord map
Validates it exists, has not expired, and has not exceeded its redemption limit
If valid, issues a standard session token as currently implemented but with an additional role field stored in the session record alongside the token
Increments the redemption count on the invite record
Returns the session token and the role name to the client
If invalid or expired, returns 401 with a specific error code: INVITE_EXPIRED, INVITE_ALREADY_USED, or INVITE_NOT_FOUND

The existing POST /api/auth/verify endpoint that validates username and password must continue to issue OWNER role tokens since direct password authentication implies full ownership access.
The session record in the ConcurrentHashMap that currently stores only the token string must be expanded to a SessionRecord data class containing the token, role, creation timestamp, and expiry. Every request validation that currently checks activeSessionTokens.contains(token) must be updated to look up the SessionRecord and return both a validity boolean and the associated role. The role must be included in every authenticated response as an X-Vault-Role response header so the client always knows its current role.

Part 5 — Role Enforcement Middleware on Kotlin Backend
Add a permission check function that takes a VaultRole and a required Permission and returns whether the action is allowed. Apply this check inside every API route handler before executing the action:

GET /api/files — requires BROWSE
GET /api/file-content — requires DOWNLOAD
GET /api/stream — requires DOWNLOAD
POST /api/upload_chunk — requires UPLOAD
POST /api/upload/archive — requires UPLOAD
POST /api/mkdir — requires CREATE_FOLDER
POST /api/rename — requires RENAME
DELETE /api/delete — requires DELETE
GET /api/storage — requires BROWSE
GET /api/status — requires BROWSE

When a request arrives at a protected endpoint, the middleware extracts the session token, looks up the SessionRecord, extracts the role, and checks whether the role's permission set contains the required permission. If not, respond with 403 Forbidden and a JSON body containing { "error": "PERMISSION_DENIED", "requiredPermission": "DELETE", "yourRole": "VIEWER" }. This specific error body is important because the web console uses it to show a contextual error message rather than a generic failure.

Part 6 — Role-Aware Web Console UI
When the web console authenticates — either via password or invite redemption — it must store the role received from the server in sessionStorage alongside the session token. Use the key node_vault_role.
Create a useVaultPermissions hook that reads the role from sessionStorage and returns a permissions object:
typescriptfunction useVaultPermissions() {
    const role = sessionStorage.getItem('node_vault_role') || 'VIEWER'
    return {
        canBrowse:       true, // Always true if authenticated
        canDownload:     ['VIEWER','EDITOR','MANAGER','OWNER'].includes(role),
        canUpload:       ['EDITOR','MANAGER','OWNER'].includes(role),
        canCreateFolder: ['EDITOR','MANAGER','OWNER'].includes(role),
        canRename:       ['EDITOR','MANAGER','OWNER'].includes(role),
        canDelete:       ['MANAGER','OWNER'].includes(role),
        role,
    }
}
Apply this hook throughout the web console to conditionally render UI elements:
Upload File button — hidden entirely for VIEWER. Visible for EDITOR and above.
Upload Folder button — hidden entirely for VIEWER. Visible for EDITOR and above.
New Folder button — hidden for VIEWER. Visible for EDITOR and above.
File row three-dot menu — for VIEWER, the menu only contains Download and Preview. The Rename, Move, Delete options are absent from the menu entirely, not grayed out. Grayed out actions teach users to expect functionality that is blocked — absent actions communicate that the feature simply does not exist for them.
Delete button in FileDetailSheet — hidden for VIEWER and EDITOR. Visible for MANAGER and OWNER.
Bulk action bar — the Download button is always visible when files are selected. The Delete button in the bulk bar is hidden for VIEWER and EDITOR.
Drag and drop — the drag-and-drop upload zone must be disabled for VIEWER. When a VIEWER drags a file over the console, show a toast: "You have view-only access. Uploads are not permitted." Do not trigger any upload flow.
Role indicator in topbar — add a small badge next to the NODE ONLINE indicator showing the current role. Use distinct colors: VIEWER in gray, EDITOR in blue, MANAGER in amber, OWNER in green. The badge text is the role name in uppercase. This makes it immediately visible to the user what their access level is.
When any API call returns 403 PERMISSION_DENIED, show a toast with the specific message: "Your role (VIEWER) does not have permission to delete files." — not a generic error.

Part 7 — Invite Landing Page in Web Console
When the web console URL contains an ?invite=CODE parameter, the load sequence must change. Instead of showing the normal username and password gate, show a simplified invite redemption screen:

The app logo and "You've been invited to a vault" heading
A single input field for a display name with placeholder "Your name"
A role preview card showing what the invite grants — "This invitation grants you Editor access" with the permission chips as described in Part 2
A "Join Vault" primary button

On submit, call POST /api/auth/redeem-invite with the invite code and display name. On success, store the session token and role, then proceed to the main console. On error, show the specific error message based on the error code: "This invitation link has already been used." for INVITE_ALREADY_USED, "This invitation link has expired." for INVITE_EXPIRED.
If no ?invite= parameter is present, show the normal password gate as currently implemented.

Part 8 — Invite Management Screen on Android
In the Android app Settings or in the Share & Connect sheet, add an "Active Invitations" section. This calls a new endpoint GET /api/auth/invites which returns the list of active invite records with their role, creation time, expiry, and redemption count. Each invite is shown as a card with:

The role name and its color
"Created N minutes ago · Expires in X hours"
"Used N times" for multi-use invites or "Used" / "Available" for single-use
A "Revoke" button that calls DELETE /api/auth/invites/:code and removes the invite from the server map

This gives the vault owner full visibility and control over who has been granted access and the ability to revoke access at any time by invalidating the invite before it is used.

Verification
The implementation is complete when all of the following are true.
Tapping Share in the Android app shows the role selection sheet before generating any link. Each role card accurately lists which permissions are included and excluded.
Scanning the QR code from a VIEWER invite on a second device shows the invite landing page with "This invitation grants you Viewer access". Joining takes the user to the console where Upload File, Upload Folder, New Folder buttons are absent. Attempting to drag a file onto the console shows the permission toast.
Scanning the QR code from an EDITOR invite shows Upload and New Folder buttons but no Delete button in the file row menu or the bulk action bar.
A MANAGER invite shows all buttons including Delete but the role badge in the topbar shows amber MANAGER.
The role badge is visible in the topbar on every role including OWNER after direct password login.
Revoking an invite from the Android Invitations screen causes the invite code to return INVITE_NOT_FOUND if a new browser attempts to redeem it after revocation.
A single-use MANAGER invite cannot be redeemed twice — the second attempt shows "This invitation link has already been used." in the web console.