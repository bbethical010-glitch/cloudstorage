# ARCHIVED — Former Four-Week Play Store Launch Plan

> **Superseded on 4 October 2026 at the user's request.** The one-month target and timed sequence below are historical and must not drive current work. Use [PRODUCTION_REPAIR_PLAN.md](PRODUCTION_REPAIR_PLAN.md) and [production/PROGRESS.md](production/PROGRESS.md). Prior scope deferrals are proposals, not permission to silently remove features. Preserve this document as planning history.

**Created:** 4 October 2026

**Target public availability:** 4 November 2026

**Technical baseline:** `18ecc76d`

**Evidence:** [architecture and readiness report](../CODEBASE_REPORT.md)

## Launch decision

The deadline is conditional on closing the security/data-integrity blockers, proving a viable Android 16 hosting lifecycle, and clearing Play Console access/testing requirements. Successful Android bundle, relay, and web builds are already established. Shipping reliable user flows is the remaining critical path.

The highest-leverage first action is to secure and restore **fresh installation → local owner setup → select folder → start node → open browser → upload/download verified bytes**.

### v1 scope to freeze

1. Android host with one selected storage root and explicit serving controls.
2. Authenticated owner browser access and core file operations.
3. Working, accurately reported direct transport and relay fallback.
4. Small, verified read-only guest-sharing flow after owner access is stable.
5. Accurate progress, failure, offline, expired-session, and storage-full states.

Hold automatic backup, encrypted vault, public writable shares, multi-profile/team administration, offline replay, monetization, and desktop/iOS delivery outside this release. Existing higher-privilege roles must still pass server authorization tests wherever enabled.

## Critical calendar constraint

If the Play Console account is personal and was created after 13 November 2023, recruit at least **12 continuous closed-test opt-ins for 14 days**. Internal testing does not satisfy that requirement.

Recommended calendar:

- **4 October:** confirm account type, identity/device verification, app record, production-access status, and testers.
- **By 7 October:** aim for a secure, scoped closed-test build and all opt-ins. Start the 14-day clock only when the build is available and testers are opted in.
- **21 October:** earliest production-access application if all 12 have remained continuously opted in since 7 October.
- **21–28 October:** allow for production-access review while continuing real testing and fixes.
- **By 28 October:** target production submission once eligible and release gates pass.
- **1–4 November:** reserve for review response and controlled release.

Google says production-access review usually takes seven days or less but can take longer. App review is an additional schedule risk. Any delay in obtaining a safe closed-test build or continuous opt-ins consumes the launch buffer. The API-target extension ending 1 November is not a plan for a 4 November launch: target API 36.

## First 48–72 hours: 4–6 October

| Work | Owner role | Done when |
| --- | --- | --- |
| Confirm Play account/test gate and recruit testers | Product/release owner | Account status and tester roster recorded; closed-test publishing prerequisites assigned |
| Freeze canonical Android project and v1 feature surface | Product + engineering | `app/` is the release target; unsupported screens/routes are gated; selected workflow documented |
| Prove modern Android service strategy | Android engineer | API 35/36 proof on device/emulator, timeout handling, stop behavior, and justified FGS declaration; continuous-host limits understood |
| Establish local owner setup and safe reset | Android + security owner | Fresh node cannot be claimed remotely before local setup; reset revokes all old sessions |
| Close relay registration/discovery bypasses | Backend engineer | Synthetic attacker cannot list private nodes, validate an invalid token, or replace another agent |
| Restore online connection controller | Web engineer | Real node readiness drives UI and writes reach the intended node; P2P hook is mounted and relay fallback works |
| Fix stream registration ordering | Backend engineer | Immediate 0-byte/small/burst responses, errors, and disconnects complete correctly with bounded queues |
| Disable unsafe offline replay and false security claims | Web + product | No metadata-only upload replay, simulated vault unlock, fake Connected state, or unsupported encryption claim in release UX |

Role labels describe ownership, not a staffing assumption. If one person owns all roles, the feature freeze is especially important. Do not schedule these as independent full feature builds.

**Day-3 decision:** the modern Android lifecycle and secure owner file-transfer flow must work. If either remains unresolved, reforecast public availability immediately rather than shortening security or integrity verification.

## Week 1 — Restore a secure vertical slice (4–10 October)

### Engineering work

- Upgrade compile/target SDK to 36 with compatible AGP/Gradle/Kotlin tooling; address resulting runtime changes.
- Implement local credential setup before remote exposure; unify session verification and revocation.
- Replace relay's account-status-as-token-validation logic; restrict discovery to the authenticated user's scope.
- Introduce authenticated node registration/reconnection and protect diagnostics.
- Centralize canonical path/role enforcement across listing, preview, download, ZIP, write, delete, and share access.
- Fix early-frame loss, disconnect propagation, stream errors, and memory bounds.
- Make one frontend auth gate and one connection/request controller authoritative.
- Restore native file listing and real transfer state for the chosen v1 screens; implement join/deep-link handling for exposed actions.
- Configure release signing via protected configuration and choose Play App Signing custody.
- Add CI for actual module tests, release lint, UI build/typecheck, and relay integration checks. Pin reproducible installs.

### Exit evidence

- Fresh Android install can establish local ownership, choose storage, serve, and stop.
- Second browser can log in and perform create/upload/download/rename/delete through the selected transport with matching file hashes.
- Reproduced relay attacks now fail with appropriate denial responses.
- Logout/reset revoke both credential-token and role-session access.
- Secure closed-test build uploaded, if account prerequisites are ready; tester participation recorded.

## Week 2 — Data integrity and real-device resilience (11–17 October)

### Engineering work

- Consolidate duplicate resumable routes, temporary naming, chunk validation, finalization, and cancellation.
- Define supported transfer sizes from measured memory/disk behavior; remove full-file/whole-archive buffering from paths claiming large-file support.
- Test interrupted writes and preserve original files until replacement is verified.
- Correct invite hash parsing and explicit redemption; persist/revoke links consistently if included.
- Test private-folder boundaries, sibling-prefix attacks, role changes, media tokens, and download archives.
- Exercise screen lock, app backgrounding, OS service stop, process death, Wi-Fi/cellular transitions, relay restart, low storage, and revoked SAF grants.
- Configure managed production TURN/relay resources, quotas, redacted logs, availability probes, and rollback.

### Exit evidence

- Byte-for-byte equality for normal, retry, and supported resume transfers.
- No visible incomplete destination files described as successful.
- No cross-user or cross-node replay/access; no expired/revoked token acceptance.
- Hosting behavior matches the documented lifecycle under API 35/36 restrictions.
- Closed testers exercise actual workflows and report feedback; triage is updated daily.

## Week 3 — Release candidate and store materials (18–24 October)

### Engineering and release work

- Finish the remaining v1 defects; freeze new features.
- Run the device/browser matrix and publish a reproducible release-candidate build.
- Verify AAB-derived APK signature, installation, upgrade path, and 16 KB page-size compatibility.
- Update or remove unused AdMob/FCM dependencies and inventory actual data flows before writing disclosures.
- Resolve image/video/audio permissions against SAF-only needs and review battery exemption behavior.
- Publish privacy/support/deletion resources matching the actual product/account model.
- Prepare app icon, store icon, feature graphic, real screenshots, short/full descriptions, content rating, target audience, ads declaration, Data safety, and FGS demonstration video.
- Provide reviewers with a deterministic setup path and a reliable demo host/test credentials where required.
- Apply for production access as soon as eligible; retain tester-feedback evidence.

### Exit evidence

- Zero open P0s; all enabled v1 flows exercised on release builds.
- Store disclosures describe actual relay transit, local storage, SDK behavior, and retention.
- No simulated feature/status/security claims or dead primary actions remain.
- Production-access application submitted if applicable; policy feedback assigned promptly.

## Week 4 — Submission and release control (25–31 October)

- Run final acceptance using the exact signed artifact and production-configured endpoints.
- Verify relay deployment rollback and backward compatibility with the submitted client.
- Submit for production as soon as eligible and gates are green, targeting 28 October or earlier.
- Keep the review/demo node online and test credentials valid during review.
- Handle Play pre-launch reports and review feedback immediately.
- Prepare controlled country availability for the first production release; use supported rollout controls for subsequent updates.
- Track crash/ANR reports, auth failures, connection failures, transfer integrity failures, relay memory, and bandwidth. Do not log credentials or file bodies.

**1–4 November:** review-response and launch buffer. Public announcement follows actual Play availability.

## Ranked engineering backlog

| Priority | Item | Release acceptance |
| --- | --- | --- |
| P0 | API 36 + service lifecycle | Correct start/stop/timeout/recovery on current Android; permitted declared use case |
| P0 | Local owner establishment | Unconfigured node cannot accept a remote owner claimant |
| P0 | Authenticated relay registration | Knowledge of node ID cannot replace a registered agent |
| P0 | Real session verification + private discovery | Invalid token denied; user A cannot enumerate private user B |
| P0 | Browser connection/request wiring | Online writes execute; status reflects measured state; tested P2P/fallback |
| P0 | Relay stream race + backpressure | Immediate and delayed streams return identical bytes; failure terminates clearly |
| P0 | Shared authorization and token revocation | Every operation respects role/path; logout/reset revoke access |
| P0 | Upload correctness | Unique staging, checked boundaries, integrity verification, safe commit/cancel |
| P0 | Release-visible mock/unsafe features | Unsupported capabilities gated; all exposed primary buttons work |
| P0 | Signing/store prerequisites | Signed API-36 AAB; correct permissions, disclosures, reviewer access |
| P1 | Included invite/share flow | Fresh-session link opens correct node, redeems correctly, expires/revokes |
| P1 | Native state and transfer presentation | Real files/jobs visible; no stale preference-only running state |
| P1 | Resource/capacity controls | Measured memory limits, managed TURN, rate limits, monitoring, rollback |
| P1 | Dependency and build provenance | Router advisory triaged/patched; deterministic builds; CI gates active |
| P2 | Advanced sync/vault/team/monetization | Separate post-launch milestones with explicit security/data contracts |

## Required acceptance matrix

| Dimension | Minimum coverage |
| --- | --- |
| Android | API 26 minimum if retained; 33/34 permissions; 35/36 lifecycle; at least one 16 KB environment; at least two physical OEM devices including a memory-constrained host |
| Storage | Internal SAF tree; SD/USB only if advertised; grant revoked; root changed; full disk; read-only/provider errors |
| Browsers | Chrome/Edge desktop, Firefox, Safari desktop/iOS, Android Chrome |
| Connectivity | Same Wi-Fi, separate networks, cellular/CGNAT, TURN-required path, HTTP relay fallback, node/relay disconnect/restart |
| Files | Empty file, tiny file, 5 MB boundary ±1 byte, large file at the declared limit, Unicode/spaces, duplicate names, nested/empty folders, cancellation/overwrite |
| Access | Owner and every enabled guest role; invalid/expired/revoked token; guessed node ID; shared-path sibling; concurrent users |
| Integrity | SHA-256 comparison on upload and download, including forced fallback/retry; deterministic cleanup after failure |
| Lifecycle | Lock screen, background, rotation/recreation, OS kill, reboot, FGS timeout, user stop, re-entry into app |

Suggested release thresholds: 100% success in the defined deterministic integrity/security cases; no crash/ANR in acceptance runs; every failed transfer visibly marked failed; measured connection/transfer results reported by transport. Product and engineering should agree performance limits after the device baseline rather than inventing throughput promises.

## Information needed from the project owner today

1. Play Console account type, creation date, verification status, and whether production access is already granted.
2. Availability of 12+ reliable closed testers if required, plus test-device access.
3. Available engineering time/team and monthly budget for an always-available relay and managed TURN.
4. Confirmation of the v1 scope and whether continuous unattended hosting is essential to the launch promise.
5. Ownership/access for production domains, Render, TURN provider, signing credentials, and support/privacy publishing.

These are external schedule dependencies. Code remediation can proceed while they are resolved.
