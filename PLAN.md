# Remediation Plan for Identified Gaps

This document outlines a plan to address the critical, significant, and moderate gaps identified in the codebase review.

## Critical Gaps

### 1. No TURN Server Support
**Description**: The P2P connection relies solely on STUN for ICE negotiation, failing for users behind symmetric NATs, corporate firewalls, etc. A TURN server is required as a fallback for relaying media/data when direct P2P fails.

**Solution**:
- Deploy a TURN server (e.g., coturn) on a cloud provider (AWS, DigitalOcean, or self-hosted).
- Configure the Android node and web console to use the TURN server as a fallback in ICE configuration.
- Modify WebRTCPeer.kt (Android) and p2pTransport.ts (web) to include TURN servers in the ICE configuration.
- Update configuration to allow setting TURN URLs via `local.properties` (or environment variables).

**Modules Affected**: 
- `app/` (Android node)
- `ui/` (Web console)
- `relay/` (if we decide to host TURN on the same server, but typically separate)

**Estimated Effort**: Medium (requires devops setup and client configuration changes)

### 2. Relay Fallback Buffers Entire Files in Memory
**Description**: When P2P fails, the relay fallback serializes file bytes into Base64 JSON envelopes and buffers them in RAM on the Render server. This can cause OOM on the free tier (512 MB RAM).

**Solution**:
- Implement true byte streaming through the relay using chunked transfer encoding.
- Instead of Base64 string entire file, Base64-encode and send each chunk incrementally using chunked transfer encoding.
- Modify the relay server to accept and forward chunks without assembling the entire file in memory.
- On the Android side, accept chunks and write them incrementally to SAF.
- On the web side, read the file in chunks and send via WebSocket in manageable envelopes.

**Modules Affected**:
- `relay/` (WebSocket handlers)
- `app/` (StorageService or RelayTunnelClient)
- `ui/` (upload/download logic)

**Estimated Effort**: High (requires redesign of relay fallback mechanism)

### 3. Session Tokens Never Expire and Stored in Plain ConcurrentHashMap
**Description**: Active session tokens are stored in an in-memory map with no expiry, rotation, or persistent storage. This poses security risks and usability issues on server restart.

**Solution**:
- Implement token expiry (e.g., 24 hours).
- Add token rotation on refresh.
- Persist token store to a lightweight store (e.g., SQLite on Android, Redis or file-based on relay if we want cross-node persistence, but for single-node, file-based OK).
- On Android, store encrypted tokens in EncryptedSharedPreferences or Security-Experimental.
- On relay, use a file-based store or embedded DB (e.g., H2 or SQLite) with cleanup jobs.

**Modules Affected**:
- `relay/` (session management)
- `app/` (RelayTunnelClient authentication)
- Possibly `ui/` (login flow)

**Estimated Effort**: Medium

### 4. TAR Archive Extraction Has No Integrity Verification
**Description**: When a folder upload completes and the archive is extracted, there is no checksum or byte count verification. A dropped connection could lead to silent corruption.

**Solution**:
- Before extraction, verify the received archive size matches the expected byte count.
- Optionally, compute a checksum (e.g., SHA-256) of the received archive and compare with a checksum sent by the client.
- The client should compute and send the checksum after sending the archive.
- The server verifies before extraction and reports failure if mismatch.

**Modules Affected**:
- `app/` (folder upload handler)
- `relay/` (if relay is involved in forwarding)
- `ui/` (folder upload logic)

**Estimated Effort**: Medium

## Significant Gaps

### 5. No Reconnection State Recovery After Server Restart
**Description**: When the Android server restarts, all WebRTC peer connections are torn down and session tokens invalidated. The web console has no mechanism to detect this and prompt re-authentication.

**Solution**:
- Implement a presence signal from the Android node to the relay (e.g., periodic heartbeat).
- Have the web console monitor the relay's presence endpoint.
- On detecting server restart (presence gone then back), invalidate client-side session and redirect to auth gate.
- Optionally, attempt to restore session if tokens are still valid (if we implement token persistence).

**Modules Affected**:
- `relay/` (presence endpoint)
- `app/` (send heartbeat to relay)
- `ui/` (monitor presence and handle reconnect)

**Estimated Effort**: Medium

### 6. Upload Pipeline Has No Resume Capability
**Description**: If a large folder upload is interrupted, the entire upload starts over from zero. No checkpoint system or byte offset tracking.

**Solution**:
- Implement checkpointing: track which files/chunks have been successfully transferred.
- On resumption, skip already transferred chunks/files.
- Requires metadata storage (e.g., SQLite) on Android to track upload progress.
- The client should report progress and allow pausing/resuming.

**Modules Affected**:
- `app/` (upload service)
- `ui/` (upload UI with pause/resume)
- `relay/` (if involved in chunk transfer)

**Estimated Effort**: High

### 7. SAF Performance Degrades Severely on Large Directories
**Description**: `DocumentFile.listFiles()` on Android SAF is slow for directories with many files, blocking the server thread.

**Solution**:
- Implement pagination on the file listing endpoint (e.g., `list?path=&limit=&offset=`).
- Implement lazy loading in the file browser (web console) to request pages as needed.
- Cache results temporarily to reduce SAF calls.

**Modules Affected**:
- `app/` (File storage service)
- `ui/` (file browser component)

**Estimated Effort**: Medium

### 8. No Backpressure on the Activity Feed
**Description**: The activity feed pushes every event to every connected WebSocket client, which can saturate the connection during bulk operations (e.g., 10,000 file upload).

**Solution**:
- Implement server-side batching with a debounce window (e.g., 500ms).
- Cap the event queue size (e.g., 100 events) and drop older events if the queue is full, or send a summary.
- Alternatively, send summary events (e.g., "100 files uploaded") instead of individual events for bulk operations.

**Modules Affected**:
- `relay/` (WebSocket broadcast logic)
- `app/` (activity event generation)
- `ui/` (activity feed display)

**Estimated Effort**: Medium

## Moderate Gaps

### 9. No Structured Logging or Error Reporting
**Description**: Errors are logged to Android logcat and browser console only, with no persistent export or structured format for aggregation.

**Solution**:
- Implement structured logging (JSON logs) to a file on Android and to stdout/stderr on relay.
- Add log rotation and size limits.
- Provide a mechanism to export logs (e.g., via email or download from the web console).
- Consider integrating with a remote logging service for production (optional).

**Modules Affected**:
- `app/` (logging utility)
- `relay/` (logging)
- `ui/` (console logging and export feature)

**Estimated Effort**: Low to Medium

### 10. RBAC Permission Checks Are Not Tested
**Description**: The role system (VIEWER, EDITOR, MANAGER) is implemented but lacks tests verifying that each role cannot perform unauthorized actions.

**Solution**:
- Write unit and integration tests for each protected endpoint, attempting access with each role and asserting the correct HTTP response (e.g., 403 for forbidden).
- Use a testing framework like JUnit for Android/Kotor and Jest for Node/TypeScript.

**Modules Affected**:
- `relay/` (API endpoint tests)
- `app/` (if any Android endpoints are role-protected)
- `ui/` (if any UI routes are role-protected)

**Estimated Effort**: Low

### 11. Invite Codes Have No Rate Limiting
**Description**: The invite redemption endpoint has no rate limiting, allowing unlimited redemption attempts for multi-use codes.

**Solution**:
- Add a per-IP rate limiter (e.g., 10 attempts per minute) on the invite redemption endpoint.
- Use a caching layer (e.g., Caffeine for Kotlin, or Redis if distributed) to track attempts.

**Modules Affected**:
- `relay/` (invite endpoint)

**Estimated Effort**: Low

### 12. Health Polling Interval Is Not Adaptive
**Description**: The Android app polls health metrics at a fixed interval regardless of whether anyone is connected, wasting battery and CPU.

**Solution**:
- Make the polling interval adaptive:
  - Fast polling (2 seconds) when connections are active.
  - Slow polling (30 seconds) when no sessions are open.
  - No polling when the server is stopped.
- Track connection count via the WebSocket tunnel or internal session count.

**Modules Affected**:
- `app/` (health polling service)
- `relay/` (connection tracking if needed)

**Estimated Effort**: Low

## Implementation Plan

We recommend tackling the critical gaps first, as they affect reliability and security. Then proceed to significant gaps, and finally moderate gaps.

### Phase 1: Critical Issues (High Priority)
1. Implement TURN server support.
2. Fix relay fallback buffering (implement streaming).
3. Add session token expiration and persistence.
4. Add integrity verification for TAR extraction.

### Phase 2: Significant Issues (Medium Priority)
5. Implement reconnection state recovery.
6. Add upload resume capability.
7. Improve SAF performance with pagination.
8. Add backpressure to activity feed.

### Phase 3: Moderate Issues (Lower Priority)
9. Implement structured logging and error reporting.
10. Write RBAC permission tests.
11. Add rate limiting to invite redemption.
12. Implement adaptive health polling.

Each phase can be broken down into individual tasks that can be tracked in a project management tool or simply as a TODO list.

We will now create a detailed task list in the PLAN.md file above. However, we have already written a high-level plan. Let's also create a more detailed task list in a separate file or as part of this plan.

We'll update the PLAN.md to include a task list with estimated effort and responsible modules.

But for now, we have created the PLAN.md with the high-level plan.

Let's verify the file was created correctly<tool_call>
<function=Read>
<parameter=file_path>
/Users/prathampandey/Desktop/AndroidCloudStorageApp/PLAN.md