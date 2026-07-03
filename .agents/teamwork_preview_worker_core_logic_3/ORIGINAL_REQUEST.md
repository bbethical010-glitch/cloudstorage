## 2026-07-03T07:36:04Z

<USER_REQUEST>
You are Worker 3 fixing the final 2 Web Console defects for Milestone 1 (Core Logic Fixes).
Your working directory is /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_worker_core_logic_3.

Project Root: /Users/prathampandey/Desktop/AndroidCloudStorageApp
Scope Document: /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/orchestrator/PROJECT.md

MANDATORY INTEGRITY WARNING:
DO NOT CHEAT. All implementations must be genuine. DO NOT hardcode test results, create dummy/facade implementations, or circumvent the intended task. A Forensic Auditor will independently verify your work. Integrity violations WILL be detected and your work WILL be rejected.

Refer to Challenger Report: /Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_challenger_core_logic_5/handoff.md

Remediation Tasks:
1. `ui/src/app/App.tsx` (lines 145 & 490):
   - Update route matching regexes in `App.tsx` to match `StorageAdapter.ts`:
     Change `/\/(?:console|node|admin|viewer|manager|contributor)\/([^/?#]+)/` to `/\/(?:console|node|admin|viewer|manager|contractor|owner|editor)\/([^/?#]+)/i` (adding `contractor`, `owner`, `editor`, and the `/i` case-insensitive flag).

2. `ui/src/app/hooks/p2pTransport.ts`:
   - Fix P2P dynamic stream download completion in `handleDownloadComplete`:
     When `download_complete` control message arrives for dynamic streams (`fileSize <= 0`):
     If chunks have already arrived (or `offset > 0`), complete the receiver immediately via `this.activeReceiver.complete(msg.sha256)` instead of deferring with a 30-second `setTimeout`.

3. Build Verification:
   - Run `npm run build` in `ui/` directory and ensure 0 compilation errors.
   - Run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest` to ensure Android builds and unit tests pass.

4. Handoff:
   - Document changes in `/Users/prathampandey/Desktop/AndroidCloudStorageApp/.agents/teamwork_preview_worker_core_logic_3/handoff.md`.
   - Send a completion message to parent when finished.
</USER_REQUEST>
