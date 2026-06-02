I’ll read the attached prompt and the project shape first, then I’ll wire the requested changes into the existing app rather than guessing at its structure.

The prompt is broad: Android share flow, local Kotlin API, and the React console all need to agree on the same role model. I’m going to map the existing auth/share code now so the implementation lands in the right places.

A helpful detail emerged: the server is the Android-hosted Ktor service, and the web console already has a role-ish UI using viewer/contributor/manager/admin. I’ll convert that to the requested VIEWER/EDITOR/MANAGER/OWNER model and keep backward compatibility where it matters.

I’ve found an older peer-role system in the service (viewer/contributor/manager/admin). I’m going to fold it into the new permission-based roles instead of layering a second permission system on top; that keeps backend enforcement straightforward.

There’s no existing native QR/share sheet component to extend; share is triggered from the embedded web dashboard via Android.shareInvite(). I’ll make that call open a Compose role sheet and generate a role-coded invite URL through the local server state.

The web console already has most of the places we need to gate, so I’ll add a small permissions hook and then swap the conditionals from raw role strings to capability checks. That should make the UI line up with the backend’s permission enum.

Before I edit, I’m also checking the generated static assets path. The source is under ui/, but the Android server serves built assets from resources, so verification may need a UI build step to copy changes into the packaged web console.

I’m about to make the scoped edits: add the role model, teach Ktor to issue/redeem invite-backed session records, then patch the React console to store and render permissions. After that I’ll build both Android/Kotlin and UI to catch the obvious breaks.

Created 1 file
The new Android/Kotlin role model is in place. Next I’m replacing the old hierarchy check with permission membership so route handlers can ask for UPLOAD, DELETE, and so on directly.

Edited 1 file
There’s one behavioral tradeoff here: /api/status was previously public, but the prompt explicitly requires BROWSE. I’m making the protected API endpoint follow that, while leaving /api/auth/status public so the login screen can still decide whether to show signup or login.

Edited 1 file
Invite and session records are now held in the service’s in-memory maps, with single-use limits for manager/owner and time-based expiry for everything. I’m wiring those records into the auth helpers next.

Edited 1 file
The auth helpers now resolve a session record and emit X-Vault-Role on authenticated responses. I’m adding the actual invite endpoints and making password login issue OWNER sessions.

Edited 1 file
One nuance: used and expired invites need different error codes, so I’m keeping consumed invite records around long enough for a second redemption attempt to report INVITE_ALREADY_USED instead of collapsing into “not found.”


Edited 1 file
The invite endpoints now distinguish not found, expired, and already used. I’m also exposing the role response header through CORS so the browser can read it when it wants to.

Edited 1 file
I’ve got the route list. Some extra endpoints exist under older names (/api/folder rather than /api/mkdir, archive helpers, bulk actions), so I’m applying equivalent permissions to those aliases too.


Edited 1 file
The core protected routes now call permission checks. I found two upload-adjacent endpoints (folder_complete, upload_complete) left over from the older chunk flow, and I’m gating those with UPLOAD as well.


Edited 1 file
The Android-hosted API has the role/invite path now. I’m adding the native role picker that Android.shareInvite() opens, so the dashboard’s share button no longer emits an owner-style plain invite.

Edited 1 file
The URL builder now produces the requested hash-route invite URL with only the opaque invite code in the query string. Next is the sheet UI itself.

Tiny import mismatch, easy enough. I’m patching against the exact file layout now.


Edited 1 file
The native state is ready; I’m turning shareInvite() from “send plain share code immediately” into “open role selection, then generate and share.”

Edited 1 file
The share action now creates a server-side invite record and copies/shares the invite URL after a role is chosen. I’m adding the visible bottom sheet cards and chips next.


Edited 2 files
Android side is patched. I’m shifting to the React console now: persistent role storage, invite redemption screen, role badge, capability checks, and clearer permission-denied toasts.


Created 1 file, edited 1 file
The React store now uses the requested uppercase role names. I’m adding the hook into the console and then I’ll replace the old viewer/admin checks with permission booleans.

Edited 1 file
The console can now detect ?invite= from either the hash route or normal query. I’m wiring the auth flow so invite links show a join screen instead of the password gate.

Edited 1 file
Role persistence is centralized now, so password auth and invite auth will both write the same node_vault_role key.


Edited 1 file
The relay fallback won’t try password reauth for invite redemption anymore. I’m updating the initial auth check so an invite link lands on the join form first.


Edited 1 file
Direct login now stores OWNER. I’m adding the invite submission handler and the role preview card text.

Edited 1 file
Invite redemption now writes the token and role just like password auth. I’m inserting the invite screen into the load phases next.

Edited 1 file
The console will now choose invite as its own phase. I’m adding the actual invite landing markup with permission chips and the two specific invite error messages.

Edited 1 file
The invite screen is in. Now I’m replacing raw role-string checks in the console shell with capability checks, and passing the normalized role down to child components.

Edited 1 file
Drag and drop now refuses view-only users with the requested toast instead of entering upload mode. I’m sweeping the remaining child components for lowercase role checks.

The remaining old checks live mostly in reusable table/sidebar/preview components. I’m patching those to understand uppercase VIEWER/EDITOR/MANAGER/OWNER.


Edited 3 files
One table variant still had a direct trash icon outside the menu. I’m hiding that for non-delete roles too, matching the “absent, not disabled” requirement.

Edited 1 file
Next is the file detail/preview panel, where rename/move/delete need the same absent-actions behavior.

Edited 1 file

Edited 12 files
+800
-142
Undo
Review

app/src/main/java/com/pratham/cloudstorage/VaultRole.kt
+56
-1

app/src/main/java/com/pratham/cloudstorage/PeerManager.kt
+9
-6

app/src/main/java/com/pratham/cloudstorage/ServerService.kt
+339
-86

app/src/main/java/com/pratham/cloudstorage/ServerUtils.kt
+5
-0

app/src/main/java/com/pratham/cloudstorage/MainActivity.kt
+151
-1

ui/src/app/hooks/useVaultPermissions.ts
+30
-0

ui/src/app/stores/useAuthStore.ts
+3
-2

ui/src/app/components/web/WebConsole.tsx
+167
-17

ui/src/app/components/web/layout/SideNav.tsx
+1
-1

ui/src/app/components/shared/FileTable.tsx
+17
-12

ui/src/app/components/web/console/FileTable.tsx
+16
-12

ui/src/app/components/web/PreviewModal.tsx
+6
-4

Collapse files