# Copilot instructions for Easy Storage Cloud

Purpose: give future Copilot sessions quick, repository-specific guidance for builds, tests, architecture, and repository conventions.

---

## 1) Build, test, and lint (exact commands)

Android (Gradle)
- Build debug APK: `./gradlew :app:assembleDebug` (CI uses this)
- Build release APK: `./gradlew :app:assembleRelease`
- Run unit tests (module-level, JVM tests): `./gradlew :app:testDebugUnitTest`
  - Run a single test class: `./gradlew :app:testDebugUnitTest --tests "com.pratham.cloudstorage.MyTestClass"`
  - Run a single test method: `./gradlew :app:testDebugUnitTest --tests "com.pratham.cloudstorage.MyTestClass.myTestMethod"`
- Instrumentation (device/emulator): `./gradlew :app:connectedAndroidTest` (requires an attached device or emulator)
- Lint: `./gradlew :app:lint` (or `:app:lintDebug` / `:app:lintRelease`)

Web console (ui)
- Dev server: `cd ui && npm run dev`
- Build production static assets: `cd ui && npm run build` or from repo root: `npm run build:ui` (root script builds UI then copies `dist/*` into `app/src/main/assets/web/` for APK bundling)
- Preview built UI: `cd ui && npm run preview`

CI notes
- GitHub Actions uses Java 17 and Node 20; CI steps: `npm install` (root), `cd ui && npm install`, then `npm run build:ui` and `./gradlew assembleDebug`.

---

## 2) High-level architecture (brief)

- Three-layer system:
  1. Android Node (app/) — Foreground service runs an embedded Ktor HTTP server (ServerService.kt) and WebRTC responder. Storage is accessed exclusively through Android SAF / `DocumentFile`.
  2. Relay Server (relay/) — Small Ktor app deployed to Render. Handles signaling, ICE/SDP exchange, and fallback proxying when P2P fails.
  3. Web Console (ui/) — React + Vite SPA used in-browser and bundled into the APK (app/src/main/assets/web).

- Primary happy path: Browser <-> Android device negotiate WebRTC P2P DataChannel; relay is signaling-only and carries zero file bytes when P2P succeeds.
- Fallback path: Relay proxies requests over a persistent WebSocket tunnel to the Android node (current fallback serializes bodies — see Known Limitations).

Code layout pointers
- Android native: `app/src/main/java/com/pratham/cloudstorage/` (ServerService.kt, WebRTCPeer.kt, RelayTunnelClient.kt, TransferRegistry.kt)
- Relay: `relay/src/main/kotlin/.../RelayServer.kt` (signaling, proxy, static assets)
- Web UI: `ui/` (vite + React). `npm run build:ui` copies build into `app/src/main/assets/web/`.
- Docs: `docs/` contains design notes and runbooks used as canonical references.

---

## 3) Key conventions and repo-specific patterns

Ktor / tunneling / streaming
- IMPORTANT: when implementing relay or tunnel proxying, NEVER buffer full file payloads into memory as a single Base64 JSON envelope. Always mark streaming endpoints (e.g., `shouldStream`) and use chunked/binary forwarding (e.g., `forwardStreamingEnvelope`) to avoid OOM and `maxFrameSize` errors. See `.agents/AGENTS.md` for the rule set — follow it exactly for tunnel code.
- Be mindful of the relay fallback memory cap noted in `CLAUDE.md` (buffers in fallback path are limited; prefer streaming).

WebRTC and transport
- The UI uses a unified client-layer: `useWebRTC`, `p2pTransport` / `P2PTransport`. Prefer reusing these hooks/helpers so the console talks to the node via the same request/response patterns whether direct or proxied.
- Hash-based routing is used (createHashRouter) — avoid changing routing mode unless the relay is updated to serve index rewrites.

Assets / build sync
- `npm run build:ui` (root) runs `cd ui && npm run build` then copies `ui/dist/*` into `app/src/main/assets/web/`. CI relies on that script; keep it working when changing UI build outputs.

Tests
- Unit tests live under `app/src/test/java/...` (JUnit4). Use Gradle `--tests` filter to run a single class/method.
- Instrumentation tests require an emulator/device.

Gradle / Kotlin convention
- The project enforces Kotlin stdlib versions via `configurations.all` in `app/build.gradle.kts`. Avoid changing Kotlin versions without coordinating with the root Gradle plugin versions.

Developer tooling
- CI uses JDK 17 + Node 20 (see `.github/workflows/android.yml`). Local reproductions should match these runtimes where possible.

---

## 4) Useful quick references (paths and files)
- Android service + APIs: `app/src/main/java/com/pratham/cloudstorage/ServerService.kt`
- Relay entrypoint: `relay/src/main/kotlin/.../RelayServer.kt`
- Web UI: `ui/src/` (hooks: `useWebRTC.ts`, `p2pTransport.ts`)
- Build-and-copy UI: root `package.json` -> `build:ui` script
- Streaming rules: `.agents/AGENTS.md`
- Known limitations: `CLAUDE.md`

---

If an existing `.github/copilot-instructions.md` is present, prefer adding or trimming sections above rather than replacing the whole file. This file is intentionally concise and focused on repo-specific operational knowledge.

Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>
