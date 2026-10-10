# S08 — Browser Transport and Protocol/Auth Parity

This document records the S08 browser implementation boundary and local evidence. It does not replace the direct/TURN/relay browser-to-Android acceptance matrix; those target/network checks remain open until the deferred tests are resumed.

## Controller contract

`ui/src/app/lib/p2p/TransportController.ts` is the single browser routing authority used by `consoleFetch` and the production WebConsole.

- Same-origin authenticated `/api/*` control requests use the P2P control DataChannel when both channels are ready.
- P2P requests preserve the caller's `Authorization`, `X-Session-Token`, `X-Node-Id` and content headers. The relay-only `nodeId` query selector is removed from the P2P path because the authenticated Android peer already owns the node context.
- Idempotent reads may fall back to the authenticated relay HTTP route when the P2P channel closes or returns a transport-level 502/503/504. A real 401/403 response is returned unchanged and is never masked by fallback.
- Mutations are not retried after a P2P send failure. `AmbiguousMutationError` tells the caller that the operation may have reached the node and prevents duplicate delete/mkdir/rename/public-state writes.
- Large file-content/download paths are excluded from the small control protocol. They use `P2PTransport.downloadFile` and fall back to bounded relay HTTP streaming when the chunked P2P transfer fails.
- Versioned uploads and offline PUTs remain on their existing bounded S06 HTTP contracts; they are not buffered into a control request.
- The production console now mounts `useWebRTC` and displays `P2P`, `Relay fallback` or `Connecting` instead of a fabricated permanent Connected/WebRTC state. Offline queue selection requires browser offline state or unavailable transport.

## Local verification — 2026-10-11

Environment: Darwin arm64, repository UI dependencies, Playwright Chrome channel, repository Gradle wrapper, Android compile/build tools 34. No Android target, TURN path or live browser-to-phone scenario was executed.

- `npm run typecheck:offline` in `ui/` — PASS.
- `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1 --grep "authoritative browser transport controller"` — PASS, 6/6.
- `PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1` — PASS, 79/79.
- `npm run build:embedded` in `ui/` — PASS; current Vite assets packaged into both Android and relay resource trees.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:validateDebugScreenshotTest :relay:test :relay:build --console=plain` — PASS; 186 app tests/25 suites, 30 relay tests/4 suites, screenshot validation 1/1, debug/release lint 104/103 warnings with no errors, APKs and relay built.
- `python3 session/20261004_025831/verify_s04_artifacts.py` — PASS; five-way UI/app/relay/APK/JAR embedded asset parity, 28 workflow/evidence documents, 135 links and status invariants.
- `git diff --check` — PASS.
- Debug APK v2 signature verification — PASS.

Artifacts from the current local build:

| Artifact | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `dce64441f62cfdb12c0eb8f946ce0728870172019687e8302706e392a281d13f` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `85251368ba9d4e847c2cbd0dded7896842c6a4d88aa2903652848d8ff17b007f` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `e324a8c63d0a2ec6c4f442421cf924dd5e5f165292a9e9527843cc217eda5572` |
| `relay/build/libs/relay.jar` | `321f18ba09e7e41c4067e97b76eed248ed5b26569967f63a28a5f63a9dae6dec` |

Current runtime/resource/test/build source-set digest: `d018d1675d80856c2cb1fbb093a3f8c2a728eae568563130bafeb70f71157b09` over 282 files.

## Remaining S08 acceptance

S08 remains **ACTIVE**. The remaining proof is a real browser-to-Android matrix covering direct P2P, forced TURN/relay fallback, authenticated role denial parity, interruption/reconnect, exact control/download/upload hashes, and no duplicate mutation after an actual transport interruption. These target/network checks are separate from the local controller regressions above and are currently deferred under the repository's standing user exception.
