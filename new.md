cat > /home/claude/feature_prompts.md << 'EOF'
# Easy Storage Cloud — Feature Implementation Prompts
# One prompt per feature. Paste each prompt directly into Antigravity or Codex.
# Read the safety rules at the top before using any prompt.

---

## SAFETY RULES — READ BEFORE USING ANY PROMPT

Every prompt below includes a DO NOT TOUCH section. These constraints exist
because the codebase has a fragile integration between three layers. Violating
them will break working functionality that took months to stabilise.

The following are ALWAYS off-limits regardless of which feature you are implementing:

- WebRTC connection logic in useWebRTC.ts
- The abort guard pattern using cancelledRef
- The centralised auth interceptor in ServerService.kt
- The PBKDF2 authentication implementation in NodeSecurity.kt
- The SAF path resolution and traversal prevention logic
- The binary streaming relay in RelayServer.kt (forwardStreamingEnvelope)
- The CORS whitelist in ServerService.kt
- The 127.0.0.1 host binding in ServerService.kt
- The session token storage in sessionStorage (not localStorage)
- The consoleFetch wrapper in apiUtils.ts
- The TURN credentials flow in useWebRTC.ts and RelayServer.kt

If a feature requires changes near these areas, make the minimum possible
change and add a comment explaining what changed and why.

---

## FEATURE 1 — Inline File Previews (Images, PDF, Video, Text)

Implement inline file previews in the web console for the four supported file
types: images, PDF, video, and plain text or code files. The preview system
must use the existing stream token endpoint that issues short-lived single-use
URL tokens for authenticated media access. It must not require any new
authentication mechanism and must not change any existing file operation logic.

DO NOT TOUCH: useWebRTC.ts, consoleFetch, the auth interceptor, SAF path
resolution, RelayServer.kt, the session token system, or any upload logic.

---

Backend changes (ServerService.kt only):

The stream token endpoint already exists. Confirm it is registered at
POST /api/stream-token and returns a short-lived token valid for 60 seconds.
If it does not exist, add it now. The endpoint accepts a JSON body with a
path field containing the file's relative path. It generates a cryptographically
random 16-character hex token, stores it in a ConcurrentHashMap called
streamTokens with the associated file path and an expiry of
System.currentTimeMillis() plus 60000, and returns JSON with the token value.

The GET /api/stream endpoint must accept a token query parameter. It looks up
the token in streamTokens, validates it is not expired, reads the file from
SAF using the associated path, and streams the bytes with the correct
Content-Type header and Accept-Ranges: bytes header. After the first byte is
read, mark the token as consumed so it cannot be reused. Support Range request
headers for video seeking — check for the Range header and respond with
HTTP 206 Partial Content if present.

Add a background coroutine that runs every 30 seconds and removes expired
tokens from the streamTokens map. This prevents memory growth.

---

Frontend changes (web console only):

Create a new file called PreviewPanel.tsx in the components directory. This
component accepts a file object with name, path, size, and mimeType fields.
It renders different preview content based on the file type.

Before rendering any preview content, call POST /api/stream-token with the
file path using consoleFetch. Store the returned token. Construct the stream
URL as /api/stream?token=TOKEN. Use this URL as the src for all media elements.
Never use the file path directly as a src. Never pass the session token as a
URL parameter.

For image files with mimeType starting with image/ or extensions jpg, jpeg,
png, gif, webp, heic: render an img element with the stream URL as src. Add
onLoad and onError handlers. Show a loading skeleton while the image loads.
Show a specific error message if the load fails rather than a broken image icon.
Add CSS for zoom on click using a simple CSS transform scale.

For video files with mimeType starting with video/ or extensions mp4, mov,
avi, mkv, webm, m4v: render a video element with controls, preload set to
metadata, and the stream URL as the src. Do not set preload to auto for
videos larger than 50MB as this would buffer the entire file. The video
element must support seeking via the range request support already in the
stream endpoint.

For PDF files with mimeType application/pdf or extension pdf: render an
iframe with the stream URL as src and a fallback link to download if the
browser cannot display it. Set the iframe height to 80% of the viewport
height.

For text and code files with mimeType starting with text/ or extensions
txt, md, js, ts, py, json, html, css, kt, java, xml, yaml, yml, sh:
fetch the file content as text using the stream URL. Render it in a pre
element with overflow auto and a monospace font. Do not attempt syntax
highlighting in this implementation — plain monospaced text is sufficient.
Limit display to the first 500KB of text content and show a message if
the file is truncated.

For all other file types: show a message saying preview is not available
for this file type with a download button that triggers the existing
download action.

Integrate PreviewPanel into the existing file browser. When a user clicks
a file row, show the preview in the right panel if one exists. If no right
panel exists, show it in a modal overlay. The panel or modal must have a
close button. The panel must clear its content and cancel any in-progress
stream token fetch when it closes.

---

Tests and verification:

Click an image file. The preview panel must show the image within 2 seconds
without any authentication error in the console. The Network tab must show
a POST to /api/stream-token and then a GET to /api/stream?token=... with
no session token visible in the URL.

Click a video file. The video player must appear with playback controls.
Clicking play must start playback. Dragging the seek bar must jump to a
different position without downloading the entire file first.

Click a PDF file. The PDF must render inline in the browser.

Click a text file. The content must appear in a monospace block.

Click an unsupported file type. The not available message must appear with
a download button.

Close the preview panel. The stream token fetch must be cancelled if still
in flight. Opening a second file immediately after closing the first must
not mix content from both files.

---

## FEATURE 2 — Resumable and Background Uploads with Network Recovery

Implement a resumable upload system that survives network interruptions,
browser tab switches, and connection drops. The upload must be resumable
from the exact byte offset where it stopped. Completed chunks must never
be retransmitted. This replaces the current all-or-nothing chunk retry logic.

DO NOT TOUCH: useWebRTC.ts, the relay streaming logic, SAF path resolution,
the auth interceptor, NodeSecurity.kt, the CORS whitelist, the host binding,
or the existing /api/upload_chunk endpoint. The new resumable system is
additive — it adds new endpoints and a new upload manager alongside the
existing ones. Do not remove or modify the existing chunked upload path.

---

Backend changes (ServerService.kt):

Add three new endpoints alongside the existing upload endpoints. Do not
modify the existing /api/upload_chunk endpoint.

POST /api/uploads/init — initialise a resumable upload session. Accepts
JSON body with filename, totalSize, totalChunks, chunkSize, and targetPath
fields. Generates a UUID uploadId. Creates an UploadSession data class
containing uploadId, filename, totalSize, totalChunks, chunkSize,
targetPath, a MutableSet of completedChunks, and a createdAt timestamp.
Stores this in a ConcurrentHashMap called resumableUploads keyed by
uploadId. Returns JSON with uploadId and a resumeFrom field of 0.

PUT /api/uploads/{uploadId}/chunk — upload one chunk. Path parameter is
the uploadId. Query parameter chunkIndex is the zero-based chunk number.
Look up the UploadSession. If not found return 404. If chunkIndex is
already in completedChunks return 200 immediately without writing anything
— this handles retransmission of already-completed chunks idempotently.
Write the chunk bytes to the correct byte offset in the target file using
FileChannel with position set to chunkIndex multiplied by chunkSize. Add
chunkIndex to completedChunks. Return 200 with JSON containing chunkIndex
and the updated completedCount.

GET /api/uploads/{uploadId}/status — query upload progress. Returns the
current state of the UploadSession as JSON including completedChunks as
a sorted array, completedCount, totalChunks, and a percentage field.

Add a background coroutine that runs every 5 minutes and removes any
UploadSession older than 24 hours that is not yet complete. For each
removed session, attempt to delete the partial file using SAF to avoid
leaving orphaned files.

---

Frontend changes:

Create a new file called ResumableUploadManager.ts. This replaces the
upload logic for any file larger than 10MB. Files smaller than 10MB
continue using the existing upload path unchanged.

The ResumableUploadManager works as follows. For each upload, call
POST /api/uploads/init to get an uploadId. Store the uploadId in
IndexedDB keyed by a fingerprint of the file — the combination of
filename, size, and last-modified date as a string. This fingerprint
is the resume key.

Before starting any upload, check IndexedDB for an existing uploadId
with the same fingerprint. If found, call GET /api/uploads/uploadId/status
to get the list of completed chunks. Start uploading from the first
chunk not in the completedChunks array. This is the resume logic.

For each chunk, slice the file using file.slice(start, end), call
PUT /api/uploads/uploadId/chunk?chunkIndex=N with the chunk as the body
using consoleFetch, wait for the 200 response, then move to the next
chunk. Do not send multiple chunks in parallel — sequential chunk upload
prevents ordering issues.

If any chunk request fails with a network error, wait 2 seconds and retry
up to 3 times with exponential backoff of 2 seconds, 4 seconds, 8 seconds.
If all retries fail, pause the upload and set its state to paused. Do not
throw or crash. Emit a paused event so the UI can show the upload as paused.

Add a resume method that can be called by the UI to restart a paused upload.
It re-reads the upload status from the server and continues from where it
left off.

Add a cancel method that deletes the IndexedDB entry for the upload fingerprint
and calls DELETE on the server upload session if one exists.

Update the upload progress UI to show three states for each upload: uploading
with percentage, paused with a resume button, and failed with a retry button.
The existing Transfer Center or transfer log must reflect these states.

---

Tests and verification:

Start uploading a file larger than 50MB. While it is at 40%, disable WiFi
for 10 seconds then re-enable it. The upload must automatically resume from
the last completed chunk, not from the beginning. The console must show
network retry attempts during the offline period.

Start uploading a 200MB file. Close the browser tab when it is at 60%.
Open a new tab, navigate to the web console, and select the same file again.
The upload must detect the existing session and offer to resume rather than
starting over. Resuming must continue from 60% not from 0%.

Cancel an in-progress upload. Verify the partial file is removed from the
Android device storage. Verify the IndexedDB entry is cleared.

Upload a file under 10MB. Confirm it uses the existing upload path, not
the resumable path. The /api/uploads/init endpoint must not be called.

---

## FEATURE 3 — Selective Folder Sync with Status Badges

Allow users to mark specific folders on the Android device for automatic
background synchronisation. The sync status of each folder must be visible
as a badge in the file browser on the web console. Sync runs on the Android
device using WorkManager and does not require the web console to be open.

DO NOT TOUCH: the WebRTC transport, relay streaming, auth interceptor,
PBKDF2 implementation, SAF core traversal logic, CORS config, host binding,
or any existing upload endpoint. The sync system is a new background service
that sits alongside existing functionality.

---

Backend changes (ServerService.kt and a new SyncManager.kt):

Create a new file SyncManager.kt. This class manages the list of synced
folders and their state. It uses Room database or SharedPreferences with
a JSON-serialised list — choose whichever is already used in the codebase.
Each sync entry contains: path (string), status (enum: IDLE, SYNCING,
SYNCED, ERROR), lastSyncTimestamp (Long), nextSyncTimestamp (Long), and
errorMessage (String nullable).

Add these endpoints to ServerService.kt:

GET /api/sync/folders — returns the list of all sync folder entries as JSON.

POST /api/sync/folders — adds a new folder to the sync list. Body contains
path and an optional intervalHours field defaulting to 24. Returns the
created entry.

DELETE /api/sync/folders — removes a folder from the sync list by path query
parameter. Cancels any scheduled WorkManager job for this folder.

GET /api/sync/status — returns the current sync status for all folders
including the last sync time, next scheduled sync time, and any error message.

In SyncManager, implement a triggerSync(path: String) method that uses SAF
to scan the folder, calculates a checksum or modification timestamp for each
file, compares it to the stored snapshot, and determines which files need to
be synced. The actual file transfer uses the existing upload pipeline — this
feature only adds the scheduling and change detection on top of it.

Schedule sync jobs using WorkManager with a PeriodicWorkRequest. Each synced
folder gets its own WorkManager job tagged with the folder path. The job
runs the triggerSync method and updates the sync status in the database.

---

Frontend changes:

In the file browser, add a sync badge to each folder row and card. The badge
appears only for folders that are in the sync list. It shows a coloured dot:
green for SYNCED, blue spinning for SYNCING, grey for IDLE, red for ERROR.
On hover or long press, the badge shows the last sync time as a tooltip.

Add a sync option to the folder context menu or the three-dot action menu
on folder rows. The option text is Enable Sync when the folder is not synced
and Disable Sync when it is. Tapping Enable Sync shows a small configuration
modal with an interval selector showing options of Every hour, Every 6 hours,
Every 24 hours, and Weekly.

Add a Sync Dashboard section to the web console. This shows all synced folders
in a list with their current status, last sync time, next sync time, and a
Sync Now button that immediately triggers a sync for that folder. The list
must refresh every 10 seconds to show current status.

---

Tests and verification:

Mark a folder for sync. Confirm it appears in the sync list from
GET /api/sync/folders. Confirm a WorkManager job is scheduled for it.

Add a new file to the synced folder on the device. Wait for the next sync
interval or tap Sync Now. Confirm the file appears in the web console file
browser after the sync completes.

Delete a file from the synced folder and sync again. Confirm the sync records
the deletion.

Disable sync for the folder. Confirm the WorkManager job is cancelled and
the badge disappears from the folder in the file browser.

Set the sync interval to 1 hour. Confirm the WorkManager job is scheduled
with a 1-hour repeat interval.

---

## FEATURE 4 — Shareable Links with Permissions and Expirations

Implement a shareable link system that allows the owner to generate a link
giving a specific person access to a specific file or folder with defined
permissions and an expiry time. The RBAC invite system already handles
node-level access — this feature adds path-scoped access where a link
grants access to one specific file or folder only.

DO NOT TOUCH: the existing RBAC interceptor, NodeSecurity.kt, the invite
redemption system, the relay streaming, WebRTC logic, the CORS config,
or the host binding. The shareable link system adds new endpoints and
a new token type. It does not modify the existing session token or invite
code mechanisms.

---

Backend changes (ServerService.kt):

Add a new ShareToken data class containing: token (32-byte hex string),
path (the file or folder path this link grants access to), permission
(enum: READ_ONLY or READ_WRITE), expiresAt (Long timestamp), createdAt
(Long timestamp), and accessCount (Int).

Store active share tokens in a new ConcurrentHashMap called shareTokens.

Add these endpoints:

POST /api/shares — create a new share link. Requires valid session token
from an OWNER or MANAGER session. Body contains path, permission (read_only
or read_write), and expiresInHours (integer). Generates a 32-byte random
hex token, creates a ShareToken, stores it, and returns JSON with the token,
the full shareable URL constructed as the relay URL plus hash routing to a
share landing page, expiresAt, and permission.

GET /api/shares — list all active share tokens. Requires OWNER or MANAGER
session. Returns the full list of ShareToken objects without the token value
for security — use a truncated preview of the first 8 characters only.

DELETE /api/shares/{token} — revoke a share token. Requires OWNER or MANAGER
session. Removes the token from shareTokens.

GET /api/share/{token}/files — access files via a share token. Does NOT
require a session token. Validates the share token exists and is not expired.
Returns the file listing for the path associated with the token. Increments
accessCount.

GET /api/share/{token}/download — download a file via a share token. Validates
the token, checks the requested path is within the token's path scope, and
streams the file. Increments accessCount.

POST /api/share/{token}/upload — upload via a share token. Only permitted if
the token has READ_WRITE permission. Validates the token and the path scope.
Proceeds with the upload using the existing chunk write logic.

Add a background coroutine that runs every 5 minutes and removes expired
share tokens from the map.

---

Frontend changes:

In the file browser, add a Share Link option to the file and folder context
menus. Tapping it opens a Share Link creation modal with three controls:
a permission selector with Read Only and Read and Write options, an expiry
selector with options of 1 hour, 24 hours, 7 days, and 30 days, and a
Create Link button.

After creating the link, show the full URL in a copyable text field with a
Copy button and a QR code image. Add a Revoke button that immediately
invalidates the link.

Add a Shared Links management section accessible from the sidebar. This
shows all active share links in a table with columns for path, permission,
created time, expiry time, access count, and a Revoke button. Links that
are within 2 hours of expiry must show a warning colour.

Create a new route for the share landing page at /#/share/TOKEN. This page
does not require the normal session authentication. It calls
GET /api/share/token/files to list the contents. It shows the file listing
and allows download. If the token has READ_WRITE permission, it shows an
upload button. If the token is expired or revoked, it shows a clear expired
message rather than an auth error.

---

Tests and verification:

Create a READ_ONLY share link for a specific folder with a 1-hour expiry.
Copy the URL and open it in an incognito browser with no session. The folder
contents must be visible. Attempting to upload must show an error.

Create a READ_WRITE share link. In an incognito browser, upload a file using
the share link. Confirm the file appears in the main file browser when viewed
with the owner session.

Wait for a share link to expire (create one with 1-hour expiry and wait, or
manually set the expiry in the past for testing). Open the share URL. The
page must show an expired message, not a generic error.

Revoke a share link using the Shared Links management panel. Open the share
URL immediately after revoking. The page must show a revoked message.

Attempt to use a share link to access a path outside its scope by manipulating
the path parameter. The server must return 403 for any path not within the
token's associated path.

---

## FEATURE 5 — Client-Side End-to-End Encryption Toggle

Add an optional client-side encryption feature that encrypts file content
before it leaves the browser and decrypts it after it arrives. The relay
and Android node treat encrypted content as opaque binary — they have no
knowledge of the encryption key and cannot decrypt the content. This is
an opt-in feature. Unencrypted files and folders remain the default.

DO NOT TOUCH: the WebRTC transport, relay streaming, auth interceptor,
SAF file operations, CORS config, host binding, NodeSecurity.kt, or any
existing upload or download logic. Encryption and decryption happen
entirely in the browser. The Android node stores encrypted blobs without
knowledge of the key.

WARNING: This feature involves cryptography. Use only the Web Crypto API
which is built into all modern browsers. Do not introduce any third-party
cryptography library. Do not implement custom cryptographic algorithms.
Use AES-GCM with 256-bit keys exclusively.

---

No backend changes required.

The Android node stores whatever bytes it receives. Encrypted files appear
as unreadable binary blobs when viewed through the Android file browser.
Add one metadata convention: encrypted files must be stored with a .enc
extension appended to their original filename. A file called photo.jpg
becomes photo.jpg.enc when encrypted. This allows the web console to
identify encrypted files and offer decryption automatically.

---

Frontend changes:

Create a new file called EncryptionManager.ts. This module handles all
key management and cryptographic operations using the Web Crypto API only.

Implement these functions in EncryptionManager.ts:

generateKey() — calls window.crypto.subtle.generateKey with algorithm
AES-GCM, length 256, and extractable true. Returns a CryptoKey.

exportKey(key: CryptoKey) — calls window.crypto.subtle.exportKey with
format raw. Returns a Uint8Array of the raw key bytes.

importKey(rawKey: Uint8Array) — calls window.crypto.subtle.importKey with
format raw, algorithm AES-GCM, and extractable true. Returns a CryptoKey.

encryptFile(file: File, key: CryptoKey): Promise<Blob> — generates a random
12-byte IV using window.crypto.getRandomValues. Reads the file as an
ArrayBuffer. Calls window.crypto.subtle.encrypt with algorithm AES-GCM and
the generated IV. Prepends the IV to the ciphertext bytes so the IV is
stored with the encrypted data. Returns the combined bytes as a Blob with
type application/octet-stream.

decryptFile(encryptedBlob: Blob, key: CryptoKey, originalFilename: string):
Promise<File> — reads the blob as an ArrayBuffer. Extracts the first 12 bytes
as the IV. Passes the remaining bytes to window.crypto.subtle.decrypt with
algorithm AES-GCM. Returns the decrypted bytes as a File with the original
filename and appropriate MIME type inferred from the filename.

serializeKey(key: CryptoKey): Promise<string> — exports the key and encodes
it as a base64 string for display and backup purposes.

deserializeKey(base64: string): Promise<CryptoKey> — decodes the base64 string
and imports it as a CryptoKey.

Add an Encryption section to the web console settings panel. It contains:
a toggle labelled Enable E2EE for uploads, a field showing the current
encryption key as a base64 string with a Copy Key button, a Generate New Key
button that creates a new key and warns the user that files encrypted with
the old key will become inaccessible, an Import Key button that accepts a
base64 key string, and a Download Key Backup button that saves the key as
a .key file.

Store the active encryption key in sessionStorage only, never in localStorage
or the server. If no key is set and the user enables E2EE, automatically
generate a new key and show a prominent warning that the key must be backed up
or files will be permanently lost.

When E2EE is enabled, modify the upload flow as follows. Before calling
the upload manager, call encryptFile(file, activeKey). Use the returned
encrypted Blob as the upload content instead of the original file. Append
.enc to the filename before sending to the server. Show an encrypted badge
on the upload progress row.

When the file browser shows a file with a .enc extension, show a lock icon
and an encrypted badge on the file row. When the user clicks download on
an encrypted file, download the encrypted blob, call decryptFile, and
offer the decrypted file for download. If no key is set when the user tries
to decrypt, show a prompt asking them to enter or import their key.

Show a prominent warning banner at the top of the file browser when E2EE
mode is active: Encryption is enabled — files uploaded in this session are
encrypted with your key. Keep your key backed up or you will lose access
to encrypted files permanently.

---

Tests and verification:

Enable E2EE and upload a file. Using the Android device file browser,
navigate to the uploaded file. Open it. The content must be unreadable
binary — the Android device must not be able to read the plaintext.

Download the encrypted file using the same browser session with the same key.
The downloaded file must be identical to the original file before encryption.
Compare file sizes and a hash if possible.

Generate a new key after uploading an encrypted file. Try to download the
previously encrypted file. The decryption must fail with a clear error
message saying the file was encrypted with a different key.

Export the key, open a new incognito browser tab, import the exported key,
and try to download an encrypted file. The decryption must succeed in the
new tab using the imported key.

Disable E2EE mode and upload a file. The file must be stored as plaintext
on the Android device and be downloadable without any key.

---

## FEATURE 6 — File Version History and One-Click Restore

Keep previous versions of files whenever they are overwritten by an upload
or a move operation. Allow users to browse version history, preview any
previous version, and restore a previous version as the current file.

DO NOT TOUCH: the WebRTC transport, auth interceptor, PBKDF2 implementation,
CORS config, host binding, relay streaming, or any existing SAF path traversal
logic. Version history is implemented as a separate storage layer alongside
existing file storage.

---

Backend changes (ServerService.kt and a new VersionManager.kt):

Create a new file VersionManager.kt. This class manages the version store.
Versions are stored in a dedicated .versions directory inside the storage
root. The structure is .versions/{encoded-path}/{timestamp}-{filename}
where encoded-path is the relative path with slashes replaced by underscores.

Implement these methods in VersionManager.kt:

createVersion(filePath: String, currentFileDoc: DocumentFile) — called before
any write operation overwrites an existing file. Copies the current file bytes
to the versions directory as a new version entry. Records the version in a
JSON metadata file stored alongside each version containing originalPath,
timestamp, size, and versionNumber.

listVersions(filePath: String): List<VersionInfo> — returns all stored versions
for a given path sorted by timestamp descending. Each VersionInfo contains
versionId, timestamp, size, and versionNumber.

restoreVersion(filePath: String, versionId: String) — copies the version bytes
back to the original path, creating a new version of the current file before
overwriting it so the restore itself is reversible.

deleteVersion(filePath: String, versionId: String) — removes a specific version.

enforceRetentionPolicy(filePath: String, maxVersions: Int) — removes the
oldest versions beyond maxVersions. Default maxVersions is 10.

Call createVersion at the start of the upload_chunk handler when chunkIndex
is 0 and the target file already exists. This ensures a version is created
before any bytes are overwritten.

Add these endpoints to ServerService.kt:

GET /api/files/{encodedPath}/versions — returns version list for a file.
Requires BROWSE permission.

GET /api/files/{encodedPath}/versions/{versionId} — streams a specific
version's bytes. Requires DOWNLOAD permission.

POST /api/files/{encodedPath}/versions/{versionId}/restore — restores a
specific version. Requires UPLOAD permission.

DELETE /api/files/{encodedPath}/versions/{versionId} — deletes a specific
version. Requires MANAGER permission.

Add a GET /api/admin/version-storage endpoint that returns total bytes used
by the version store. Requires OWNER permission.

---

Frontend changes:

In the file browser, add a Version History option to the file context menu
and file detail panel. This option only appears for files, not folders.

Tapping Version History opens a Version History modal. The modal shows:
the filename at the top, a scrollable list of versions each showing version
number, timestamp as a human-readable relative time, file size, and three
action buttons: Preview, Download, and Restore.

The Preview button fetches the version and shows it in the same preview
panel used by Feature 1. The Download button downloads the version bytes
directly. The Restore button shows a confirmation dialog saying Restore
this version? The current file will be saved as a new version before
restoring. Confirming calls the restore endpoint and refreshes the file listing.

Add a version indicator to file rows. Files that have stored versions show
a small clock icon with the version count. Hovering or long-pressing shows
the timestamp of the most recent version.

Add a Version Storage section to the settings panel showing how many GB
the version store is using with a Clear Oldest Versions button that calls
the retention policy enforcement.

---

Tests and verification:

Upload a file, then upload a different file with the same name to the same
location. Go to Version History. Two versions must appear — the original
and the one before the second upload.

Upload the same file five times. Confirm only 10 versions are kept when
the default retention policy runs. The oldest versions must be removed first.

Restore version 1 of a file. Confirm the current file now has the content
of version 1. Confirm a new version was created from the file that existed
before the restore.

Download a specific version. Confirm the downloaded content matches what was
uploaded at that version number.

Preview an image version. The preview must show the image from that version
not the current file.

---

## FEATURE 7 — Advanced Search with Filters

Implement a rich search system that searches across all files on the Android
device by name, type, size range, and modification date. Search results must
be paginated. Search must be fast enough to return results within 2 seconds
for directories with up to 10,000 files.

DO NOT TOUCH: the WebRTC transport, auth interceptor, relay streaming,
CORS config, host binding, or any existing SAF traversal logic.

---

Backend changes (ServerService.kt and a new SearchIndexManager.kt):

Create SearchIndexManager.kt. This class maintains an in-memory search index
of all indexed files. The index is a list of IndexEntry data classes each
containing: name, path, mimeType, size (Long), modifiedAt (Long), and
extension.

Implement a buildIndex() method that recursively walks the storage root using
DocumentFile.listFiles() and populates the index list. This runs once on
server start and whenever the file listing is refreshed. Run it in a
Dispatchers.IO coroutine to avoid blocking the main thread.

Implement a search(query: SearchQuery): List<IndexEntry> method. SearchQuery
contains: nameContains (String nullable), extensions (List<String> nullable),
minSize (Long nullable), maxSize (Long nullable), modifiedAfter (Long nullable),
modifiedBefore (Long nullable), offset (Int), and limit (Int defaulting to 50).

Apply filters in this order: name filter first, then extension filter, then
size range, then date range. Apply offset and limit last. Return the filtered
and paginated results.

Add a background coroutine that rebuilds the index every 5 minutes to pick
up file changes made directly on the device.

Add this endpoint to ServerService.kt:

GET /api/search — accepts query parameters: q (name search), ext (comma-separated
extensions), minSize, maxSize, modifiedAfter (Unix timestamp), modifiedBefore
(Unix timestamp), offset, limit. Requires BROWSE permission. Calls
SearchIndexManager.search() and returns results as JSON with items array,
total count, and hasMore boolean.

---

Frontend changes:

Replace the existing simple search input with an expandable advanced search
panel. The panel has two modes: Simple and Advanced.

Simple mode shows a single text input that searches by filename. Results
appear in a filtered file list below replacing the normal directory listing.
Pressing Escape or clicking Clear returns to the normal listing.

Advanced mode expands the panel to show additional filter controls: a file
type filter as a row of toggle chips for Images, Videos, Documents, Audio,
and Archives, a size range filter with two number inputs for minimum and
maximum MB, and a date range filter with two date pickers for modified
after and modified before.

Search results show in a flat list regardless of directory depth with the
full path displayed below each filename. Each result has the same action
buttons as normal file rows: preview, download, rename, delete.

Show a result count above the list. When there are more results, show a
Load More button at the bottom that fetches the next page. Do not implement
infinite scroll — use explicit pagination.

When the search field is empty and no filters are active, show the normal
directory listing. Show a visual indicator when advanced filters are active
even if the search field is empty so the user knows results are filtered.

---

Tests and verification:

Index a directory with at least 100 files of mixed types.

Search for a filename that exists. Results must appear within 2 seconds.
Only files whose names contain the search term must appear.

Filter by Images. Only image file extensions must appear in results.

Filter by size greater than 1MB. Only files larger than 1MB must appear.

Filter by modified after a specific date. Only files modified after that
date must appear.

Combine a name search with a type filter and a size filter. Results must
satisfy all three constraints simultaneously.

Search for a term that matches nothing. An empty state message must appear
saying No files match your search with a Clear Filters button.

---

## FEATURE 8 — Transfer Scheduling and Bandwidth Caps

Allow users to schedule file transfers to run at a specific time and limit
the upload or download bandwidth used by transfers to avoid saturating the
network connection.

DO NOT TOUCH: the WebRTC transport, the relay streaming, auth interceptor,
CORS config, host binding, SAF traversal, or existing upload chunk logic.
Bandwidth throttling is applied at the application layer in the upload loop
and does not modify the underlying network stack.

---

Backend changes (ServerService.kt):

Add a GET /api/schedules endpoint that returns scheduled transfer tasks
as JSON. Each task contains id, type (upload or download), sourcePath,
destinationPath, scheduledAt (ISO timestamp), status (PENDING, RUNNING,
COMPLETED, FAILED), and bandwidthLimitKBps (integer nullable). Requires
OWNER permission.

Add a POST /api/schedules endpoint that creates a new scheduled task. Body
contains the same fields. Store scheduled tasks in a ConcurrentHashMap.
Use WorkManager on the Android side to schedule execution.

Add a DELETE /api/schedules/{id} endpoint that cancels a pending task and
removes its WorkManager job.

---

Frontend changes:

Add a Schedule Transfer option to the file context menu. Tapping it opens
a Schedule Transfer modal containing: a date and time picker for when to
run the transfer, a bandwidth limit control as a slider from unlimited to
10KB/s, 100KB/s, 500KB/s, 1MB/s, 5MB/s, and 10MB/s, and a Schedule button.

Add a Scheduled Transfers section to the web console sidebar or settings
showing all pending and recent scheduled tasks. Each task shows the file
path, scheduled time, status, and a Cancel button for pending tasks.

For bandwidth limiting in immediate (non-scheduled) transfers, add a global
bandwidth setting in the settings panel. When a limit is set, the upload
chunk loop must sleep between chunks to enforce the rate. The sleep duration
in milliseconds between chunks is calculated as chunkSize in bytes divided
by limitBytesPerSecond multiplied by 1000. This simple token bucket approach
is sufficient for this implementation.

---

Tests and verification:

Schedule a file upload for 2 minutes in the future. Wait 2 minutes. Confirm
the upload runs automatically and the file appears in the destination.

Set a bandwidth limit of 100KB/s. Upload a 5MB file. Confirm the upload
takes approximately 50 seconds rather than completing immediately.

Cancel a pending scheduled transfer. Confirm the WorkManager job is cancelled
and the task disappears from the scheduled transfers list.

---

## FEATURE 9 — Device Discovery and Remote Wake Controls

Show a list of all registered nodes in the web console with their online
status, last seen time, and storage metrics. Allow waking a sleeping node
via push notification and toggling its public relay access from the web
console.

DO NOT TOUCH: the WebRTC peer connection logic, relay streaming, auth
interceptor, CORS config, host binding, or NodeSecurity.kt.

---

Backend changes (RelayServer.kt and ServerService.kt):

In RelayServer.kt, the node registration map already tracks active nodes.
Extend the NodeRegistration data class to include: lastSeen (Long timestamp
updated on every heartbeat), storageUsedBytes (Long), storageTotalBytes (Long),
and isPublic (Boolean defaulting to true). Update the heartbeat handler to
accept and store these additional fields from the Android node.

Add these endpoints to RelayServer.kt:

GET /nodes — returns all registered nodes with their metadata. Requires a
valid relay-level auth token passed as X-Admin-Token header. For now the
admin token is a hardcoded value from an environment variable called
ADMIN_TOKEN. Returns each node's id, lastSeen, storageUsedBytes,
storageTotalBytes, isPublic, and isOnline (true if last heartbeat was within
30 seconds).

POST /nodes/{nodeId}/wake — sends a wake signal to the specified node via
its registered WebSocket connection. The signal is a JSON message with type
wake and a timestamp. The Android node receives this and ensures the foreground
service is running.

In ServerService.kt, add a heartbeat sender that runs every 15 seconds and
sends current storage stats to the relay. This is an extension of the existing
WebSocket keepalive ping.

Add a toggle endpoint in ServerService.kt at POST /api/node/public that
accepts a body with an isPublic boolean and updates the node's public status.
When isPublic is false, the relay must not respond to connection requests
for this node from unauthenticated browsers.

---

Frontend changes:

Add a Nodes section to the web console sidebar below the existing navigation.
This section shows all registered nodes from GET /nodes as a list. Each
node shows: node ID truncated to 8 characters, an online indicator (green
dot if online, grey if offline with last seen time), storage usage as a
percentage bar, and two action buttons: Wake (disabled when node is online)
and Toggle Public Access.

Tapping Wake sends a POST /nodes/nodeId/wake request and shows a toast
saying Wake signal sent. The node indicator will update when the device
comes online.

Tapping Toggle Public Access shows a confirmation dialog and then calls
POST /api/node/public on the node's own Ktor server via the relay proxy.

The nodes list must refresh every 10 seconds automatically.

---

Tests and verification:

With the Android node running, confirm it appears in the Nodes list with
a green online indicator and correct storage stats.

Stop the Android node server. Within 30 seconds the node must show as
offline in the Nodes list with the last seen time displayed.

Tap Wake with the node offline. Confirm the wake signal is sent and the
node comes back online within 30 seconds (requires the Android device screen
to be on for testing purposes).

Toggle public access to off. Try connecting from a new browser tab with no
session. The connection must be refused.

---

## FEATURE 10 — Activity and Audit Logs with Analytics Dashboard

Provide a comprehensive audit trail of all file operations and a usage
analytics dashboard showing transfer statistics, storage trends, and
user activity. All telemetry is stored on the Android device only. Nothing
is sent to any external server without explicit opt-in.

DO NOT TOUCH: the WebRTC transport, relay streaming, auth interceptor,
CORS config, host binding, NodeSecurity.kt, or any existing file operation
logic. Event emission is additive — events are emitted alongside existing
operations, not replacing them.

---

Backend changes (ServerService.kt and a new AuditLogger.kt):

Create AuditLogger.kt. This class maintains an in-memory ring buffer of
audit events with a maximum size of 1000 events. When the buffer is full,
the oldest event is discarded. Each AuditEvent contains: id (UUID), timestamp
(Long), actor (session ID truncated to 8 characters or system), action
(enum: FILE_UPLOAD, FILE_DOWNLOAD, FILE_DELETE, FILE_RENAME, FOLDER_CREATE,
FOLDER_DELETE, LOGIN_SUCCESS, LOGIN_FAILURE, SHARE_CREATED, SHARE_REVOKED),
path (String), sizeBytes (Long nullable), durationMs (Long nullable), and
status (enum: SUCCESS, FAILURE).

Implement emit(event: AuditEvent) that appends to the ring buffer.
Implement query(from: Long, to: Long, action: String nullable, limit: Int):
List<AuditEvent> that filters the buffer by time range and optional action type.
Implement exportCsv(): String that serialises the entire buffer as CSV.

Emit events from these existing handlers by adding a single emit() call
at the end of each handler after the response is sent:
upload_chunk on last chunk success, file delete success, file rename success,
folder create success, login success, login failure, share create, share revoke.
Do not add any try-catch or logic — just emit.

Add these endpoints:

GET /api/audit — returns events with optional query parameters from, to,
action, and limit. Requires OWNER permission. Returns the event list as JSON.

GET /api/audit/export — returns the full event log as a CSV file download.
Requires OWNER permission. Sets Content-Disposition: attachment; filename=
audit-log-{date}.csv

GET /api/analytics/summary — returns aggregate statistics: total uploads
count and bytes, total downloads count and bytes, most uploaded file type,
storage used and free, average session duration, and events in the last
24 hours. Requires OWNER permission.

---

Frontend changes:

Add an Activity section to the web console accessible from the sidebar.
The Activity section has two tabs: Log and Analytics.

The Log tab shows a filterable, paginated table of audit events. Columns
are: time (relative), actor (truncated session ID), action (with a coloured
icon), file path, size, and status. Add filter controls at the top: a
time range picker, an action type multi-select, and a text search for path.
Add an Export CSV button that downloads the full log.

The Analytics tab shows six metric cards in a two-by-three grid:
Total Uploads Today, Total Downloads Today, Storage Used with a percentage
bar, Active Sessions, Most Active File Type as the extension with the most
uploads, and Events Last 24 Hours. Below the cards show a simple bar chart
of upload and download activity by hour using only CSS — do not import any
charting library. The bars represent relative activity using percentage
heights.

The activity section must refresh every 30 seconds automatically.

---

Tests and verification:

Upload a file. The upload event must appear in the Activity Log within 30
seconds with the correct filename, size, actor, and SUCCESS status.

Delete a file. The delete event must appear.

Attempt a login with wrong credentials. A LOGIN_FAILURE event must appear.

Export the audit log as CSV. The CSV must contain all events with the correct
columns and values.

Check the Analytics tab. Total Uploads Today must reflect the uploads performed
during the test session. Storage Used must match the actual device storage
statistics.

---

## FEATURE 11 — Offline Action Queue with Automatic Replay

Queue file operations that are attempted while the connection is unavailable
and automatically replay them when connectivity is restored. Show the queued
actions in the UI so the user can review, reorder, or cancel them before
replay.

DO NOT TOUCH: the WebRTC transport, relay streaming, auth interceptor,
CORS config, host binding, or NodeSecurity.kt. The action queue is
implemented entirely in the web console frontend. The server receives
replayed actions as normal requests and does not need to know about
the queue.

---

Backend changes: None required.

All existing server endpoints must already be idempotent or the queue
implementation must handle duplicates. For upload operations, use the
resumable upload system from Feature 2 as the replay mechanism so partial
uploads are not restarted from zero.

---

Frontend changes:

Create a new file called ActionQueue.ts. This module manages a persistent
queue of pending actions stored in IndexedDB. Each QueuedAction contains:
id (UUID), type (upload, delete, rename, mkdir), payload (type-specific
parameters), queuedAt (timestamp), status (PENDING, REPLAYING, COMPLETED,
FAILED), and attempts (Int).

Implement enqueue(action: QueuedAction) that adds an action to IndexedDB.
Implement replayAll() that iterates all PENDING actions in queue order and
executes each one using the existing API functions. On success, mark the
action COMPLETED. On failure, mark it FAILED and increment attempts. If
attempts exceeds 3, mark it as permanently FAILED and stop retrying.
Implement cancel(actionId: String) that removes the action from IndexedDB.
Implement clear() that removes all COMPLETED and FAILED actions.

In the WebRTC connection hook, add a listener for the connection-restored
event. When connectivity returns, call ActionQueue.replayAll(). Do not
call replayAll more than once every 5 seconds to prevent hammering the
server on unstable connections.

When the user performs any file operation while the connection is unavailable
or degraded (connection state is not connected), instead of showing an error,
enqueue the action and show a toast saying Action queued — will run when
reconnected.

Add an Action Queue section to the web console. This section is visible only
when there are queued, replaying, or recently failed actions. It shows a list
of queued actions with: the action type icon, a description of what will happen
such as Upload photo.jpg to Documents, the time it was queued, the current
status, and Cancel and Move Up buttons.

When replay begins, show a banner at the top of the file browser saying
Replaying N queued actions with a spinner. When replay completes, show a
success toast and refresh the file listing.

---

Tests and verification:

Disconnect from the relay while the web console is open. Attempt to upload
a file. Instead of an error, a queued action must appear in the queue panel.

Reconnect. The queued upload must automatically execute within 5 seconds of
reconnection. The file must appear in the file browser.

Queue three actions while disconnected. Reconnect. All three must replay
in the order they were queued.

Queue an action and then cancel it before reconnecting. After reconnecting,
the cancelled action must not be executed.

Attempt a replay action that fails on the server due to insufficient storage.
The action must be marked FAILED with an explanation. After 3 failures it
must stop retrying automatically.

---

## FEATURE 12 — Multi-User Profiles and Team Spaces

Extend the existing RBAC system to support multiple named user profiles.
Each profile has its own credentials, role, and optionally a personal storage
space that other profiles cannot access. Admins can invite profiles, change
their roles, and revoke access.

DO NOT TOUCH: the existing PBKDF2 implementation in NodeSecurity.kt,
the relay streaming, WebRTC transport, CORS config, or host binding.
This feature extends the existing auth system. It does not replace it.

WARNING: This feature touches authentication directly. Implement carefully.
Add new endpoints alongside existing ones. Do not modify the existing
/api/auth/verify endpoint — it continues to authenticate the OWNER profile.
Test extensively before considering this complete.

---

Backend changes (ServerService.kt and a new ProfileManager.kt):

Create ProfileManager.kt. A UserProfile data class contains: profileId (UUID),
displayName (String), role (VaultRole), passwordHash (String generated by
the existing PBKDF2 function in NodeSecurity.kt), salt (String), createdAt
(Long), and isOwner (Boolean — only one profile can be owner).

Store profiles in a JSON file in the storage root called .profiles.json.
Load on server start. Write after every mutation.

Implement these methods: createProfile, updateProfile, deleteProfile,
authenticate(username, password): UserProfile nullable, listProfiles.

Add these endpoints to ServerService.kt:

POST /api/profiles — create a new user profile. Requires OWNER session.
Body contains displayName, role, and password. Uses NodeSecurity to hash
the password with a new random salt.

GET /api/profiles — list all profiles without password hashes. Requires
OWNER session.

PUT /api/profiles/{profileId} — update a profile's displayName or role.
Requires OWNER session. Cannot change the OWNER profile's role.

DELETE /api/profiles/{profileId} — delete a profile. Requires OWNER session.
Cannot delete the OWNER profile.

POST /api/auth/profile — authenticate as a named profile. Same structure
as /api/auth/verify but includes a profileId field. Uses ProfileManager
to validate credentials. Issues a session token with the profile's role.

---

Frontend changes:

In the Android app settings, add a User Profiles section. It shows the
list of profiles from GET /api/profiles. Each profile shows the display
name, role badge, and an Edit button. At the bottom is an Add Profile button.

Tapping Add Profile opens a modal with fields for display name, role
selector, and password fields. Tapping Edit opens the same modal populated
with existing values (no password shown — entering a new password changes it).

In the web console, update the login screen to show a dropdown or list of
available profiles fetched from GET /api/profiles (names only, no hashes).
The user selects a profile and enters that profile's password. The login
request goes to POST /api/auth/profile.

Add a current user indicator to the web console topbar showing the logged-in
profile's display name and role badge.

---

Tests and verification:

Create a Viewer profile from the owner account. Log in as the viewer profile
in a separate browser. Confirm only browse and download actions are available.

Create an Editor profile. Log in as the editor. Confirm upload and folder
creation work. Confirm delete does not work.

Delete a profile from the owner account. Try to log in as the deleted profile.
Login must fail with an appropriate error.

Attempt to delete the owner profile. The server must refuse with a 403 and
an error explaining that the owner profile cannot be deleted.

Log in as the owner profile using the original /api/auth/verify endpoint.
It must continue to work exactly as before this feature was added.

EOF

echo "Feature prompts file created"
wc -l /home/claude/feature_prompts.md