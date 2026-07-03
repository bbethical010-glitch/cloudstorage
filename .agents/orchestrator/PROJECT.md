# Project: Easy Storage Cloud Refactoring & Fixes

## Architecture & Scope
Easy Storage Cloud consists of:
1. Android Application (Jetpack Compose, Kotlin, Gradle build target `./gradlew assembleDebug`)
2. React Web Console (React, TypeScript/JavaScript, npm build target `npm run build`)
3. Vault Connection, Synchronization, and File Transfer logic shared across/within client applications.

## Code Layout
- Android: `app/src/main/java/...` or `android/`
- Web Console: `ui/src/...`
- Build configs: `build.gradle.kts`, `ui/package.json`, `settings.gradle.kts`

## Milestones
| # | Name | Scope | Dependencies | Status |
|---|------|-------|-------------|--------|
| 1 | Core Logic Fixes | Fix file transfer, synchronization, and vault connection logic | None | DONE |
| 2 | Screen & Workflow Consolidation | Streamline Android Compose screens and Web Console routes, reducing total screen count while retaining access to all required actions | M1 | IN_PROGRESS |
| 3 | UI Polish & Cream Paper Redesign | Fix layout bugs, overlapping elements, floating controls, Cream Paper theme styling; ensure build verification passes | M1, M2 | PLANNED |

## Interface Contracts
### Client ↔ Vault Connection
- Vault Connection API: credentials, handshake, active session state, error handling.
### File Transfer & Synchronization Engine
- Chunking, upload/download progression, sync queue management, background sync logic.
### Consolidated Navigation Routes
- Android Jetpack Compose NavHost routes.
- Web Console React Router / view state routes.
