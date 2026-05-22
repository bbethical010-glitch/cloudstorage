Remote Vault Architecture & Plan of Action (POA)
1. Executive Summary & Application
The Remote Vault function is designed to allow an Android device (the Client) to act as a native WebRTC Peer-to-Peer (P2P) client to securely connect to another Android device's local vault (the Host Node).

Application & Benefits:

Native Experience: It bypasses the need to use a mobile web browser, offering a seamless, native Jetpack Compose file explorer.
Direct P2P Transfer: Leverages WebRTC DataChannels to stream files directly between two mobile devices without intermediate cloud servers, maximizing privacy and speed.
Background Persistence: Runs file downloads in an Android Foreground Service with WakeLocks, ensuring massive file transfers don't fail when the app is minimized or the screen turns off.
2. Current Status
The Remote Vault is structurally complete in the Kotlin codebase but functionally stalled at the final connection stage.

What is Built & Working:

Signaling & Connection: RemoteNodeClient.kt successfully connects to the relay server, exchanges ICE candidates, and establishes a WebRTC connection using a ShareCode.
DataChannel Setup: A WebRTC DataChannel named "files" is successfully opened between the two devices.
UI Infrastructure: RemoteVaultScreen.kt provides the file list view, breadcrumbs, and download progress tracking.
Service Infrastructure: P2PClientService.kt is fully implemented to manage background downloading and system notifications.
3. The Current Issue: "No Files Found"
Despite a successful WebRTC connection, the remote directory always shows as "No files found" due to an Authentication Architecture Mismatch.

The Technical Breakdown:
The Request: The Client sends a JSON request over the WebRTC DataChannel for /api/files?path=/.
The Missing Link: The Client's UI only asks for the ShareCode. It never asks for the Host Node's Password. As a result, the request is sent completely unauthenticated.
The Rejection: The Host Node routes the DataChannel request through its local Ktor server. The server's call.hasValidAuth() check fails because there is no Authorization header. It responds with HTTP 401 Unauthorized and a raw text body: "Unauthorized".
The Silent Crash: The Client's JSON parser (Gson) expects a JSON array of files. It attempts to parse the word "Unauthorized", throws a silent JsonSyntaxException, and drops the response entirely.
Result: The Client state remains empty, resulting in the "No files found" UI.
4. Parts Left for Implementation
To make the Remote Vault fully operational, the following pieces must be built:

Password Authentication UI: The RemoteVaultScreen must collect the Vault Password alongside the ShareCode.
Header Injection: RemoteNodeClient.kt must inject the Authorization: Bearer <password> header into all JSON requests sent over the DataChannel.
Graceful Error Handling: The Client must gracefully handle HTTP status codes (401 Unauthorized, 404 Not Found, 500 Server Error) received over the DataChannel and emit readable error messages to the UI.
Upload Support (Optional but recommended): Currently, P2PClientService only implements a DownloadListener. Upload capabilities from the Remote Vault back to the Host Node need to be integrated.
5. Best Architecture Recommendations
While patching the current code by injecting the password into every request will technically work, it is not the most secure or robust architecture.

Recommended Architectural Shift: Token-Based Session over P2P
Instead of storing and sending the raw password in every DataChannel packet, the Android P2P Client should mimic the exact security lifecycle of the Web Console.

The Ideal Flow:

Signaling: Client and Host connect via ShareCode (establishing the WebRTC link).
Auth Handshake (NEW): Client sends a POST /api/auth request over the DataChannel with the raw password.
Token Issuance: The Host Node validates the password and returns a secure, ephemeral Session Token.
Data Exchange: The Client securely stores this Session Token in memory and attaches it as a Bearer token for all subsequent /api/files or /api/download requests.
Why this is the Best Architecture:

Consistency: It unifies the security model so that the Ktor backend treats Web Console clients and Native P2P clients exactly the same.
Security: The raw password can be immediately discarded from memory after the initial handshake. If the DataChannel is somehow compromised, only an ephemeral session token is exposed.
Extensibility: If you ever add features like "Revoke Session" or "Session Expiry", the Native P2P clients will automatically respect those rules without requiring codebase changes.
6. Required POA (Plan of Action)
Phase 1: UI & Credential Capture

Modify RemoteVaultScreen.kt to include a secure OutlinedTextField for the password.
Update RemoteVaultViewModel.kt to pass both shareCode and password to the background service.
Phase 2: Authentication Handshake

Update RemoteNodeClient.kt to perform a /api/auth check immediately upon DataChannel opening.
Store the resulting session token.
Only transition _connectionStatus to CONNECTED after the auth handshake succeeds.
Phase 3: Robust Error Routing

Update RemoteNodeClient.handleTextResponse to parse the status field.
If status != 200, bubble the error up to the ViewModel to display an error dialog (e.g., "Incorrect Password" or "Folder not found").