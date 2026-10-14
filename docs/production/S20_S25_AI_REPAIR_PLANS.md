# S20–S25 AI-Executable Production Repair Plans

**Status:** planning artifact only. No S20–S25 implementation step is claimed
active, started, complete, or production-approved by this document.

**Created:** 2026-10-14

**Governing records:**

- [AGENTS.md](../../AGENTS.md)
- [PRODUCTION_REPAIR_PLAN.md](../PRODUCTION_REPAIR_PLAN.md)
- [PROGRESS.md](PROGRESS.md)
- [DEVICE_TEST_LEDGER.md](DEVICE_TEST_LEDGER.md)

## How to use this document

This document is designed to be copied into separate AI coding/research sessions.
Use one model/agent per repair step, in order. A model may use the plan for a
future step while an earlier step is still open, but it must not implement a
later step until the master table authorizes that step and the previous step's
acceptance gates are satisfied.

The plan is deliberately evidence-gated. A model must distinguish:

| Evidence label | Meaning | Examples |
| --- | --- | --- |
| `[CODE]` | Production source behavior or a durable regression against production source | Kotlin/Compose, React, relay route, JVM/browser test |
| `[CONFIG]` | Build, manifest, resource, deployment, or workflow configuration | Gradle, manifest, Render, App Links JSON |
| `[DOC]` | Repository documentation or published product copy | README, privacy policy, support guide |
| `[EXTERNAL]` | Account, domain, hosting, provider, Play Console, or reviewer state | DNS, Play eligibility, TURN account |
| `[DEVICE]` | Real Android/emulator, OEM, SAF provider, page-size, lifecycle, or accessibility result | Installed signed APK, TalkBack, provider failure |
| `[BROWSER]` | Real browser/network/deployed relay behavior | Chrome/Firefox/Safari, TURN-required NAT |
| `[RELEASE]` | Exact signed artifact and provenance | AAB/APK hash, certificate, manifest, source digest |

The following are **not sufficient by themselves** for a production claim:

- A successful host build.
- A test of copied or reimplemented logic.
- A screenshot test asserting CSS strings.
- A browser fixture that does not mount the production entry point.
- A debug APK when the acceptance requires release behavior.
- A local relay when the acceptance requires deployed relay/TURN behavior.
- A missing device, missing account, missing domain, or missing secret.
- A skipped test or a zero-test instrumentation invocation.
- A historical hash from a different source tree.

## Current state and deferral boundary

The working tree contains substantial **uncommitted S19 changes**. The user has
requested that those changes be deferred for now while plans are prepared.
Preserve them; do not reset, revert, commit, push, publish, deploy, or silently
discard them in a planning session. Do not treat the local S19 evidence as a
closed S19 result: Docker-capable execution, hosted CI, the residual root npm
advisory decision, and final review remain open in the current records.

The current master plan still owns execution order:

```text
S19 → S20 → S21 → S22 → S23 → S24 → S25
```

S20–S25 are planning targets here, not status changes. S02–S18 retain their
`DEFERRED_TESTS`/open infrastructure/review gates. S25 cannot close while any
required earlier gate, deferred acceptance row, external prerequisite, or
unapproved scope decision remains open.

## Common instructions for every AI model

Before editing anything:

1. Read `AGENTS.md`, the master plan, `PROGRESS.md`, the active session handoff,
   and the relevant device ledger rows.
2. Run `git status --short --branch`, inspect the current diff, and preserve all
   unrelated/uncommitted work. Treat the S19 working tree as user/agent work.
3. Confirm the master table authorizes the requested step. If not authorized,
   perform read-only planning/review only and do not change source.
4. State the exact source/artifact/release baseline being tested.
5. Identify the production entry point and authoritative state owner before
   adding a test.

During implementation:

1. Reproduce the defect or unknown behavior before changing it.
2. Add a failing durable regression against production code where a code change
   is needed.
3. Implement the smallest complete behavior, including denial, failure,
   cancellation, cleanup, restart, migration, and recovery paths.
4. Do not suppress failures, widen permissions, add a fake UI state, skip a
   matrix cell, or replace a missing external check with a mock.
5. Keep secrets, signing keys, user files, raw tokens, live invite URLs and
   private payloads out of source, logs, evidence and prompts.
6. Update the owning step's evidence and the device ledger immediately after
   meaningful checks. Preserve failed attempts.

Before handoff:

1. Run the smallest meaningful focused tests, then the step gate.
2. Run `git diff --check` and inspect the entire diff, not only the latest file.
3. Record exact commands, exit results, test counts, environment, artifact
   identities, browser/device versions, and unexecuted cases.
4. Do not mark a step `DONE` from intent or local implementation alone.
5. Report blockers as `BLOCKED`, `DEVICE-BLOCKED`, `DEFERRED_TESTS`, or `NOT RUN`
   according to the repository workflow.

---

# S20 — Privacy, permissions, SDK behavior and signed artifact readiness

## S20 outcome

Deliver a release candidate whose permissions, SDKs, storage/identity lifecycle,
backup behavior, signing configuration, icons, release manifest and 16 KB
compatibility are truthful and verified. The result must be a signed artifact
with a stable certificate lineage, not merely an unsigned AAB that builds.

## S20 known starting evidence

The next model must verify these claims against current source; they are starting
points, not acceptance:

- `app/src/main/AndroidManifest.xml` declares broad media permissions,
  notification/foreground-service permissions, boot, wake-lock and battery
  optimization-related capabilities.
- The app primarily uses SAF/`DocumentFile`; runtime permission requests and
  actual feature boundaries need reconciliation.
- Firebase/Google Services, Firebase Messaging and AdMob dependencies/resources
  exist, while active canonical runtime use and disclosure behavior are not
  established.
- Backup/data-extraction rules exist but must be compared with NodeSecurity,
  Keystore identity, SAF grants, vault metadata, profiles, sync journals,
  transfer state and diagnostics.
- Release signing is not yet proven as protected/stable; historical evidence
  identifies unsigned release output.
- A canonical Android launcher icon is not yet verified.
- Debug-only manifest surfaces must be proven absent from release.
- 16 KB package/alignment/runtime behavior is not yet accepted on an actual
  target.

## S20 preconditions

- S19 source/build decisions are frozen for the S20 worktree, or the model has
  an explicit owner decision about using the deferred S19 tree.
- S14 vault and S15 profile semantics are treated as current implementation
  contracts, while their device/cryptographic review rows remain open.
- The owner decides whether Capacitor/`android/`/`ios/` shells remain supported;
  do not remove them silently because the canonical Android host is `app/`.
- A protected signing arrangement is available without placing secrets in the
  repository. If it is not available, S20 may prepare the configuration but
  must remain blocked for release acceptance.

## S20 work packages

### S20.1 — Build a data, permission and SDK inventory `[CODE][CONFIG][DOC]`

Inspect and map:

- `app/src/main/AndroidManifest.xml`
- `app/src/debug/AndroidManifest.xml`
- `app/build.gradle.kts`, root Gradle files and merged manifests
- `MainActivity.kt`, `ServerService.kt`, `P2PClientService.kt`, `BootReceiver.kt`
- `NodeSecurity.kt`, `NodeIdentity.kt`, `ProfileManager.kt`
- vault, share, sync, transfer, diagnostics and download/storage classes
- `ui/src/app/lib/StorageAdapter.ts`, `crypto.ts`, `apiUtils.ts`, auth/session
  stores and IndexedDB/local/session storage paths
- relay registry, metrics, TURN and logging code

Produce a table for each data/capability with: source, trigger, storage
location, transmission destination, retention, deletion control, backup rule,
permission/SDK dependency, user-visible explanation, and test evidence.

Inventory at least:

- SAF tree grants and provider metadata.
- Local owner/profile/session/invite state.
- Keystore key and node identity metadata.
- Vault metadata and memory-only unlock key.
- Share grants, expiry/revoke state and public URLs.
- Sync snapshots/journals and transfer/recovery metadata.
- Download/staging/trash/temporary files.
- Browser tokens, IndexedDB bytes and offline queue metadata.
- Relay registry/metrics/signaling metadata and proxied file bytes.
- TURN provider requests and credentials handling.
- Diagnostics/exported reports.
- Firebase, AdMob, crash, analytics and messaging behavior.

**Output:** `S20_PRIVACY_ARTIFACTS.md` or an equivalent evidence record, plus
durable tests for any newly discovered contract.

### S20.2 — Remove or justify permissions `[CODE][CONFIG]`

For every dangerous/special permission:

1. Locate every runtime request and every actual call site.
2. Decide whether SAF/picker behavior makes it unnecessary.
3. If unnecessary, remove the manifest entry, runtime request, explanatory copy,
   and stale test assumptions.
4. If necessary, request it only at the feature boundary that needs it.
5. Test denial, later grant, revocation, provider loss and recovery.
6. Ensure denial never produces false storage-ready, node-running, connected or
   transfer-complete state.

Review specifically:

- `READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`.
- `POST_NOTIFICATIONS` and foreground-service notification recovery.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and whether an automatic prompt is
  justified after the S10 wake-lock changes.
- `FOREGROUND_SERVICE`/`FOREGROUND_SERVICE_DATA_SYNC` declarations.
- `RECEIVE_BOOT_COMPLETED` and actual boot recovery gates.
- Camera/scanner permissions separately from storage/media permissions.

Do not broaden permissions to make a failing provider test pass.

### S20.3 — Decide Firebase/AdMob/Google Services retention `[CODE][CONFIG][DOC]`

Use the dependency graph, merged manifest, generated providers/services and
runtime source to determine whether each SDK is reachable. For each retained
SDK, document initialization, collection/transmission, consent, denial behavior,
reset/deletion behavior and Play declaration. For each unused SDK, remove the
plugin/dependency/resource/manifest entry and add a regression proving the
release artifact no longer packages it.

Do not copy project identifiers, API keys, ad IDs or provider secrets into the
plan/evidence. If a protected build input is required, document its name and
secret location only.

### S20.4 — Align reset, deletion, backup and transfer semantics `[CODE][CONFIG]`

Verify and, if needed, repair:

- Local-owner reset revokes sessions, invites, profiles, grants and temporary
  credentials according to the S03/S15 contracts.
- Profile deletion revokes sessions immediately and does not delete unrelated
  user files.
- Share revoke blocks future access and clears grants safely.
- Vault lock/logout clears memory-only keys.
- Diagnostics clear removes the documented capture state.
- Keystore loss/rotation cannot silently claim identity continuity.
- Backup/device transfer does not restore credentials, stale SAF grants, old
  identity, or unverifiable security state.
- Uninstall/reinstall is distinguished from in-app reset.
- Any account/data deletion path is real, or its non-applicability is reviewed
  against the actual product model.

### S20.5 — Configure protected signing `[CONFIG][RELEASE]`

Use a protected CI secret or excluded local properties mechanism. Release must:

- fail clearly when signing inputs are absent;
- never use debug signing for release;
- preserve application ID and certificate lineage for upgrades;
- record certificate fingerprint and artifact hashes only;
- keep passwords, aliases, keystore files and upload credentials out of Git.

Play App Signing with a protected upload key is the default recommendation,
unless the owner makes an explicit alternative decision. Key rotation is an
external controlled operation, not an ordinary code change.

### S20.6 — Add and verify the Android icon `[CONFIG][RELEASE]`

Provide adaptive foreground/background and legacy density resources; set
`android:icon` and `android:roundIcon`; verify rendering on approved targets;
ensure browser favicons are not mistaken for Android launcher resources.

### S20.7 — Extend release artifact verification `[CODE][TEST][RELEASE]`

The release verifier must fail closed on missing evidence and inspect:

- AAB signer/certificate and derived APK signer/certificate.
- Application ID, version name and version code.
- Merged release manifest, permission list and FGS declarations.
- Debug activity/receiver absence.
- Icon resources.
- Embedded UI asset parity.
- Source and pipeline provenance.
- AAB-derived APK package identity.
- 16 KB ELF/package/alignment evidence.

## S20 verification plan

### Durable repository checks

Add production-oriented tests for:

- permission decisions by Android version/feature;
- reset/logout/profile deletion/share revoke/vault lock/diagnostics clear;
- backup/device-transfer exclusion policy;
- release manifest and debug-surface absence;
- icon presence;
- signing-input failure behavior;
- signer/package/version/certificate inspection;
- 16 KB inspection output parsing.

Tests must inspect real build outputs or production classes, not copied expected
values.

### Device/release checks

Using an exact signed AAB-derived APK and matching test APK:

1. Fresh install on a disposable API 35/36 target.
2. Local owner setup, SAF selection, node start/stop.
3. Notification denial/regrant and storage/provider denial/recovery.
4. Profile/share/session reset and diagnostics clear/export.
5. Upgrade from the previous compatible signed build.
6. Process death/re-entry and Keystore continuity.
7. 16 KB package/runtime verification.
8. Compare files/configuration and security state before/after upgrade.

Record device/OS/OEM/page-size, APK/AAB hashes, signer fingerprint, executed
test counts, provider, expected/actual state and cleanup. Missing device is a
ledger blocker, never a pass.

## S20 acceptance gates

S20 may become `DONE` only when:

1. Every permission and SDK has measured purpose and disclosure behavior.
2. Unjustified permissions/SDKs are removed or retained behavior is complete.
3. Denial/recovery behavior is correct.
4. Reset/deletion/backup/device-transfer matches the identity model.
5. Release signing is protected and stable.
6. Icon and release manifest are valid; debug surfaces are absent.
7. Signed AAB and derived APKs pass identity/provenance checks.
8. Upgrade preserves intended data and performs migrations.
9. Actual 16 KB packaging/runtime checks pass.
10. Relevant device tests execute with nonzero, non-skipped counts.
11. Evidence and rollback are recorded.

## S20 stop/rollback rules

Stop if signing lineage, SDK behavior, permissions, migration, install, 16 KB
runtime or file preservation is unknown or fails. Hold the candidate; rebuild
from the last verified signed source; never roll back by deleting user data or
silently downgrading a data schema.

## S20 handoff

Return status, source/artifact digest, inventory, reset/backup decisions,
certificate fingerprint, AAB/APK hashes, manifest/icon/debug-surface results,
16 KB result, install/upgrade/reset results, open ledger rows, rollback path and
the exact next S21 action.

---

# S21 — Store, reviewer, domain and account prerequisites

## S21 outcome

Make external distribution prerequisites truthful and executable without
publishing a production release. Privacy/support/deletion resources, App Links,
Play declarations, reviewer access and test-track eligibility must agree with
the measured S20 artifact and declared S22 limits.

## S21 starting evidence and risks

- `UIs/privacy.html` is not automatically a production privacy policy.
- `github-pages/.well-known/assetlinks.json` has historically used a debug
  certificate and must be replaced only with the final release fingerprint.
- `docs/app-links-setup.md` and `github-pages/README.md` are instructions, not
  proof of live DNS/TLS/domain ownership.
- Play Console account, package ownership, testing eligibility, declarations and
  reviewer access have not been verified in the current state.
- README/marketing/product copy contains claims such as “unlimited,” “absolute
  privacy,” “zero configuration,” “data never leaves your hardware,” and
  “secure encrypted WebRTC” that cannot be copied into store disclosures until
  S20/S22 evidence confirms their scoped meaning.

## S21 work packages

### S21.1 — Final distribution fact sheet `[DOC]`

Create one fact sheet from S20 and measured S22 limits covering package/version,
supported Android/browser ranges, canonical surfaces, SAF behavior, node-online
requirement, relay/TURN fallback, file/transfer limits, sessions/profiles,
reset/deletion, privacy/data flows, support path and known limitations.

### S21.2 — Publish real privacy/support/deletion resources `[DOC][EXTERNAL]`

Prepare and publish HTTPS resources for privacy, support/contact, data/account
deletion or a reviewed non-applicability determination, terms/acceptable use if
required, incident/security contact and App Link/invite support. The privacy
resource must describe local SAF/identity/profile/vault state, relay metadata,
proxied bytes, signaling/TURN provider behavior, browser storage, diagnostics,
SDKs and retention/deletion controls. Do not store secrets or live test data in
the repository.

### S21.3 — Complete App Links `[CONFIG][DOC][EXTERNAL][DEVICE]`

Inspect `AndroidManifest.xml`, `app/build.gradle.kts`, `ServerUtils.kt`,
`JoinLinkContract.kt`, `MainActivity.kt`, `github-pages/.well-known/assetlinks.json`
and `github-pages/join/index.html`. With the final S20 release certificate:

1. Configure final host/DNS/TLS and publish `/join` and `assetlinks.json`.
2. Verify status, content type, redirects, package, relation and fingerprint.
3. Rebuild the signed artifact with `APP_LINK_HOST`.
4. Verify cold/backgrounded/rotated/recreated/already-running delivery.
5. Verify malformed, wrong-host, wrong-version, duplicate, fragment and invalid
   node input fails safely.

### S21.4 — Prepare store declarations/materials `[EXTERNAL][DOC]`

Using the exact signed artifact, prepare title/descriptions, icon/screenshots,
content rating, audience, Ads/Data Safety, permissions/FGS declarations,
app-access instructions, privacy/support/deletion URLs, license/open-source
material, regions and test-track notes. Do not use historical claims until
reconciled.

### S21.5 — Deterministic reviewer access `[EXTERNAL]`

Define a clean-review path using disposable owner/SAF/test data. Explain
onboarding, node start, relay cold start/reconnect, browser access, core file
operations, expired/revoked links and storage denial. Keep reviewer credentials
only in approved Play Console fields or secure channels.

### S21.6 — Verify account/testing eligibility `[EXTERNAL]`

Use live Play Console state and current authoritative Google documentation to
verify developer identity, package ownership, account age/testing obligations,
tester count/duration/opt-in, production access, policy warnings, declarations,
regions and review state. Record redacted counts/dates/statuses only.

### S21.7 — Durable resource checks `[CODE][TEST]`

Add checks for local docs/link consistency, App Link host configuration,
assetlinks JSON schema/package/relation/fingerprint, join input validation,
absence of debug certificate in production fixtures and no credentials in public
resources. A local check must not claim an external URL is live unless the live
URL was fetched during acceptance.

## S21 acceptance gates

S21 may become `DONE` only when live privacy/support/deletion resources are
correct, the release certificate/domain association works on a real target,
store materials match measured behavior, reviewer access works cleanly, actual
Play eligibility/declarations are satisfied, and no domain/account/credential
dependency remains open. Publication remains separately authorized.

## S21 stop/rollback rules

Stop if privacy facts, domain ownership/TLS, certificate association, Play
access, tester eligibility, reviewer setup or declarations are unresolved.
Do not publish; preserve the last verified assetlinks association; revoke
disposable reviewer nodes/shares/credentials; never expose a production node or
test password in public docs.

## S21 handoff

Return status, final artifact/certificate dependency, all live URLs, domain/TLS
and assetlinks results, store checklist/console state, reviewer dry-run,
remaining access needs, publication authorization and exact S22 action.

---

# S22 — Full Android, SAF, browser, network, file, lifecycle and accessibility acceptance

## S22 outcome

Execute the complete product acceptance matrix against the exact signed
artifact, final relay/browser deployment, final App Links resources, real
Android targets/providers, real browsers and real network conditions. S22 is an
execution and triage step: it does not excuse defects. Every failure must go to
its owning step and be repaired/revalidated before S22 closes.

## S22 starting evidence and boundaries

The current ledger leaves real SAF providers, Android lifecycle/OEM behavior,
WebRTC/TURN/relay behavior, full-file/range integrity, accessibility,
font-scaling, narrow layouts, hardware Back, and multiple network conditions
unexecuted. Existing host JVM, Chrome fixture and screenshot checks are useful
regressions but are not proof of these rows.

The matrix must preserve S02–S18 ownership. Examples:

- An Android signed-handshake failure belongs to S02, not a “S22 environment
  issue.”
- A SAF/provider byte-loss failure belongs to S05/S06/S07/S11/S14/S16 as
  appropriate.
- A crypto-review finding belongs to S14.
- A relay restart/TURN/capacity failure belongs to S18.
- A visual/layout failure discovered during functional use belongs to S22 if it
  blocks operation; benign visual polish belongs to S23.

## S22 required matrix format

Create a durable matrix, for example `docs/production/S22_ACCEPTANCE_MATRIX.md`
plus linked machine-readable results. Every row must contain:

```text
Case ID / issue / owner:
Source commit/tree digest:
Signed artifact/AAB/APK/test APK and certificate:
Device, API, OEM, page size, locale, font scale:
Browser/version:
SAF provider/storage location:
Network topology and relay/TURN identity:
Preconditions and test files:
Expected result:
Actual result/status/error:
Exact byte/hash/length evidence when applicable:
Accessibility/visual observations:
Cleanup and recovery result:
PASS / FAIL / DEVICE-BLOCKED / NOT RUN:
Follow-up and owning step:
```

Define supported limits before testing, then replace assumptions with measured
limits. Reconcile the old README 5 MB application-chunk claim, current v1 upload
and 64 KiB transport frames, offline 25 MiB action limits, relay body/inline
ceilings, stream limits and browser buffering. Do not publish a limit until the
matrix demonstrates it with bytes, memory/backpressure and failure evidence.

## S22 work packages

### S22.1 — Exact artifact and deployment preparation `[RELEASE][CONFIG]`

1. Use the S20 signed AAB-derived APK and matching test APK.
2. Verify certificate/package/version/hash before each install.
3. Deploy the matching relay/browser assets and record relay/JAR/image/source
   identities.
4. Confirm app embedded UI and relay static UI are byte-identical to the tested
   UI build.
5. Never mix an old relay with a new Android client or stale generated assets.
6. Preserve disposable test data and independent hash outputs.

### S22.2 — Android lifecycle/OEM matrix `[DEVICE]`

Use at least the minimum retained API, API 35 and the current API 36 or other
required target. Use a physical device plus emulator where possible, and record
OEM/battery policy differences. Execute:

- fresh install and first-run owner setup;
- permission denial, later grant, revocation and recovery;
- SAF root selection, persisted grant, changed root and revoked provider;
- notification denial/regrant and FGS start/stop;
- system user-stop, FGS timeout, process kill, reboot, Doze/idle and OEM
  background restrictions;
- node start/stop/restart, relay restart and network transition;
- activity rotation/recreation, cold start, background/foreground and
  `onNewIntent`/App Link delivery;
- hardware Back from every primary native screen and modal/picker state;
- reset/logout/profile deletion/share revoke/vault lock/sync recovery;
- diagnostics copy/export/clear and picker cancellation;
- native file list, create/rename/delete/open/download/upload and transfer
  notification/recovery behavior.

No custom Canvas/pointer control may be accepted from a screenshot alone; inspect
its accessibility node, focus, touch target and keyboard/back behavior.

### S22.3 — SAF/provider and storage matrix `[DEVICE]`

Against every supported provider/location combination, execute:

- empty file, tiny file, binary file, Unicode/space names;
- nested and empty folders;
- duplicate/occupied names and overwrite denial;
- create/rename/delete/open and partial-failure cleanup;
- staged/final bytes, readback hashes and exact lengths;
- provider denial, revoked grant, missing root, full disk and I/O error;
- process death during staging/publication/verification;
- concurrent operations and cancellation;
- media/range preview where supported;
- S05/S06/S07 upload/resume/stream limits and ambiguous completion.

Never test destructive reset or deletion against user data. Use a disposable
root and test-owned cleanup proof.

### S22.4 — Browser and transport matrix `[BROWSER][DEVICE][EXTERNAL]`

Run final deployed flows with Android Chrome and the repository-approved desktop
browser set, adding Firefox/Safari where the product claims support. Cover:

- owner/editor/manager/viewer role boundaries;
- login, invite, session expiry/logout/reset and node switching;
- file listing/search/sort/grid/list/preview/download/upload/rename/delete;
- exact bytes for empty/tiny/Unicode/boundary/large supported files;
- public file/folder links, password blank/wrong/correct, grant expiry/revoke,
  sibling/traversal/private scope and wrong-node denial;
- offline queue persistence/reload/replay/review/conflict/cancel/reselection;
- vault create/unlock/lock/list/upload/download/rename/delete/preview and
  unsupported folder/archive/resumable refusal;
- profiles, sync, native Remote flows and diagnostics entry points;
- direct WebRTC, forced TURN, HTTP relay fallback, node/relay restart,
  browser reload, tab concurrency, connection replacement and DataChannel close.

For each mutation, test success, denial, provider/network failure, ambiguous
response, cancellation, retry and cleanup. Compare exact bytes/hashes, not only
file names or UI messages.

### S22.5 — Network/NAT/relay matrix `[BROWSER][EXTERNAL][DEVICE]`

At minimum test:

- same LAN;
- different ordinary networks;
- cellular-to-Wi-Fi and Wi-Fi-to-cellular transition;
- restrictive NAT requiring TURN;
- relay cold start and warm start;
- node stop/start and relay restart;
- DNS/TLS/certificate failure;
- slow, interrupted and high-latency links;
- simultaneous clients up to declared limits;
- request/body/stream size ceilings and slow consumer behavior.

Record transport actually used, timing, status, bytes, memory/pressure signal,
cleanup and recovery. “Connected” without a real file operation is not a pass.

### S22.6 — Accessibility/responsiveness matrix `[DEVICE][BROWSER]`

Inspect TalkBack/screen reader labels and announcements, keyboard/focus order,
visible focus, Enter/Space activation, dialogs and errors, large font scales,
landscape/narrow screens, touch target sizes, hardware Back, reduced-motion
behavior and zoom. Review `ui/index.html` for viewport scaling constraints and
custom native controls in `TouchFirstDashboard.kt`/Compose screens. Do not use
unit tests that only assert CSS strings; use actual accessibility tree/manual
inspection and durable behavior tests where possible.

### S22.7 — Triage and repair loop `[CODE][DOC]`

For every failed row:

1. Capture the exact failure and artifact/environment.
2. Assign the existing C1/C2/C3 issue or create a stable issue ID.
3. Move implementation work to the owning step, not the matrix document.
4. Add a regression before repairing code.
5. Re-run the affected matrix cells and all dependent gates.
6. Preserve the first failure and later pass as separate evidence.

## S22 acceptance gates

S22 may become `DONE` only when all declared supported cases pass on the exact
signed artifact; no crash, ANR, corrupt transfer, unauthorized access,
unrecoverable failure or inaccessible primary control remains; all required
device/browser/network rows have nonzero evidence; limits are measured; and
remaining unsupported behavior is explicit, safely refused and approved.

## S22 stop/rollback rules

Stop on any data corruption, privilege/access failure, crash/ANR, false success,
unauthorized mutation, unrecoverable provider/network state or accessibility
blocker. Quarantine the failing artifact/deployment, do not publish, preserve
logs/hashes/screenshots, and roll back to the last accepted signed/source state
only through a reviewed migration-safe path.

## S22 handoff

Return matrix status, exact artifact/deployment/device/browser identities,
measured limits, byte/hash results, accessibility findings, all failed/deferred
rows with owners, repairs/retests, cleanup evidence, rollback path and the exact
S23 action. S23 must not begin while a functional/security issue is misclassified
as visual polish.

---

# S23 — Ornamental finish without semantic regression

## S23 outcome

Apply a coherent visual system to retained native, browser, relay and public
share surfaces only after functional/security behavior is accepted. Improve
visual consistency, motion, spacing, typography, iconography and benign resource
warnings without changing authorization, transfer, identity, storage, error or
transport semantics.

## S23 boundaries

S23 owns presentation only. Return the following to earlier owners:

- fake security/encryption/connection states → S09;
- inaccessible primary controls or broken narrow/font-scaled layouts → S22;
- broken sharing/invite behavior → S13;
- incorrect transfer/progress/failure behavior → S06/S07/S12;
- privacy/permission/store metadata → S20/S21;
- stale product claims/screenshots/docs → S24.

Never hide a functional control, remove a feature, or change a security message
to make a screenshot look better.

## S23 work packages

### S23.1 — Visual inventory and token decision `[DOC][CODE]`

Inventory actual retained surfaces:

- `app/src/main/java/.../ui/theme/{Color,Type,Theme,VaultTheme,ESCTheme}.kt`
- `TouchFirstDashboard.kt`, `NativeFilesScreen.kt`, `NativeTransfersScreen.kt`,
  diagnostics/settings/onboarding/share/remote screens;
- `ui/src/styles/index.css`, `tokens.css` and global styles;
- `WebConsole.tsx`, `FileList.tsx`, public share pages, panels/modals/layouts;
- shared Radix/UI primitives and relay-served/embedded assets;
- icons, fonts, empty/error/loading states and motion styles.

Define one approved palette, typography scale, spacing/radius/shadow system,
icon policy, status colors, focus/disabled/error states, dark/light behavior and
reduced-motion rule. Record which existing surfaces are intentionally retained
or excluded; do not rewrite obsolete wrappers without a supported-surface
decision.

### S23.2 — Apply tokens and component consistency `[CODE]`

Refactor repeated presentation values into existing theme/token boundaries. Align
navigation, cards, tables, dialogs, upload/transfer states, share flows, errors,
loading skeletons, empty states and native/browser branding. Preserve all props,
roles, routes, labels, test IDs, action handlers, error statuses and focus
behavior unless S22 identifies an explicit accessibility fix.

### S23.3 — Motion and interaction treatment `[CODE]`

Review hover/pressed/focus/loading/enter/exit transitions, folder animation,
progress changes and relay/connection transitions. Add reduced-motion handling,
avoid indefinite or misleading animation, and keep browser/native rendering
deterministic. Do not animate a state into “success” before production proof.

### S23.4 — Benign lint/resource cleanup `[CONFIG][CODE]`

Classify each lint/resource warning touched by presentation work. Fix unused
resources, formatting, stale visual assets and benign accessibility metadata.
Return permissions, security, networking, storage and correctness warnings to
their owning steps. Do not suppress warnings globally.

## S23 verification

Use rendered evidence, not CSS-string assertions:

- host screenshots at approved desktop/mobile/narrow/font-scale sizes;
- Android Compose screenshot tests for retained states;
- manual/device inspection on at least one approved Android target and browser;
- dark/light or approved theme variants;
- large text, keyboard focus, TalkBack/accessibility tree, reduced motion and
  hardware Back recheck;
- targeted UI/browser/native tests and relevant lint/build checks;
- visual before/after comparison with artifact/source identity.

Use screenshot tests for stable rendered states, but pair them with behavior and
accessibility checks. A screenshot that merely proves a CSS string exists is not
evidence.

## S23 acceptance gates

S23 may become `DONE` only when retained screens use the approved visual system,
actual-device/browser review passes across approved sizes/themes, accessibility
and functionality remain intact, motion respects reduced-motion behavior, and
all touched benign warnings are resolved or explicitly classified. No
security/functional issue may be hidden under S23.

## S23 stop/rollback rules and handoff

Stop if visual work changes route/auth/storage/transfer semantics, removes a
needed control, creates a contrast/focus/touch-target failure, or introduces a
crash/lint regression. Revert the focused presentation change without rolling
back unrelated data/security fixes. Handoff must include token decisions,
before/after screenshots, device/browser sizes, accessibility results, lint/test
counts, touched paths, known visual debt and the exact S24 documentation task.

---

# S24 — Documentation, branding, metadata and actual-product screenshots

## S24 outcome

Create one accurate public story for the shipped product. README, product,
technical, marketing, privacy/support wording, package metadata, license data,
screenshots and setup instructions must agree with the exact accepted artifact,
relay topology, measured limits and supported surfaces.

Historical plans and audit evidence remain useful history, but must be clearly
dated and must not be presented as current setup or readiness instructions.

## S24 source-of-truth hierarchy

When documents disagree, use this order:

1. Verified current production source and release artifact.
2. Accepted S20/S21/S22 evidence and current operational configuration.
3. Approved S23 visual/surface decisions.
4. Current master plan and progress/handoff.
5. Historical reports, archived launch plans and design explorations.

Never “fix” a conflict by changing source behavior to match stale marketing
copy without an explicit owner decision and a step assignment.

## S24 work packages

### S24.1 — Product and architecture reconciliation `[DOC]`

Review and reconcile:

- `README.md`
- `docs/PRODUCT_OVERVIEW.md`
- `Marketing-and-Monetisation.md`
- `docs/relay-architecture.md`
- `docs/relay-runbook.md`
- `docs/public-deployment-render.md`
- `docs/REMOTE_VAULT.md`
- `docs/feature-implementation-plans.md`
- `docs/app-links-setup.md`
- `docs/production/S10_ANDROID_LIFECYCLE.md`
- `docs/production/S14_ENCRYPTED_VAULT.md`
- `docs/production/S15_PROFILES_WORKSPACES.md`
- `docs/production/S17_SUPPORTED_SURFACES.md`
- `docs/production/S18_RELAY_OPERATIONS.md`
- `docs/production/S19_ENGINEERING_CHECKS.md`
- `docs/PLAY_STORE_LAUNCH_PLAN.md` as explicitly historical

Correct architecture, canonical modules, supported surfaces, Android/API
requirements, browser/relay behavior, SAF model, node-online dependency,
WebRTC/relay/TURN fallback, profiles, vault, sync, offline limits, file-size
limits, reset/recovery and known unsupported paths.

### S24.2 — Remove or qualify unsupported claims `[DOC]`

Audit claims such as:

- “unlimited storage”;
- “absolute privacy”;
- “data never leaves your hardware”;
- “zero configuration”;
- “secure/encrypted WebRTC transfers”;
- “works from anywhere”;
- “always-on/background service”;
- “no corporate server”;
- old 5 MB chunk, unlimited relay, team/multi-tenancy, automatic backup,
  version-history, Supabase, iOS/desktop and monetization claims.

Replace with scoped, measured wording. For example, distinguish direct P2P
file bytes from signaling, TURN and HTTP relay fallback; distinguish hardware-
bounded storage from hosted unlimited storage; distinguish “supported” from
“implemented locally but not accepted on device.” Do not turn a known limit into
marketing copy merely because it has a friendly phrase.

### S24.3 — Metadata, version, license and branding `[CONFIG][DOC]`

Reconcile:

- Android version name/code and package ID;
- root/UI/relay package metadata;
- Gradle/AGP/JDK/Node/npm requirements;
- app label, icon, browser/relay branding and screenshots;
- license files and third-party notices;
- repository URLs, support URL, issue URL and contact path;
- generated assets and canonical app/relay surfaces;
- release notes and known limitations.

Do not change the production package/signing identity casually. Any version or
metadata change must be reflected in the exact release evidence and S25 gate.

### S24.4 — Actual-product screenshots and examples `[DOC][RELEASE]`

Capture screenshots from the exact accepted signed artifact and deployed/current
browser surface, not design mockups or obsolete generated screens. Label the
artifact/build/device/browser when evidence requires it. Remove or mark old
screenshots and mockups as historical. Ensure screenshots do not expose:

- tokens/passwords/invite codes;
- personal file names or user data;
- internal URLs/credentials;
- debug overlays or fake status.

### S24.5 — Clean-machine documentation walkthrough `[DOC][CONFIG][EXTERNAL]`

Have an independent operator follow the setup from a clean environment:

1. Read prerequisites.
2. Install toolchains from documented versions.
3. Build the canonical app and relay.
4. Build/package UI assets.
5. Configure local relay with placeholders only.
6. Follow Android install/owner/SAF/node start steps.
7. Follow browser access and recovery steps.
8. Follow reset/support/deletion and troubleshooting instructions.

Record every divergence, missing credential, broken link and stale command.
Documentation must explain what cannot be verified without a device, domain,
Play account, TURN provider or Docker host.

### S24.6 — Link and consistency review `[CODE][DOC]`

Run repository link checks, inspect local/remote URLs, compare tables/statuses,
and search for stale versions, unsupported claims, obsolete paths and secrets.
Use current source/evidence to update text; do not fabricate external link
availability. Preserve archived evidence under explicit historical labels.

## S24 acceptance gates

S24 may become `DONE` only when one accurate architecture/setup/operations story
exists; product/security/privacy/limit claims match verified behavior; actual
release screenshots and branding are used; relevant links work; metadata/license
data agree; stale plans are clearly historical; and a clean-machine walkthrough
completes with all external prerequisites honestly documented.

## S24 stop/rollback rules and handoff

Stop if a claim cannot be supported, a screenshot exposes private data, a link or
setup command is broken, metadata conflicts with the signed artifact, or a doc
edit would conceal an open defect. Roll back the documentation file only; never
roll back source/security behavior to preserve copy. Handoff must include the
source/evidence basis for each public claim, link results, screenshot identities,
walkthrough transcript, remaining historical docs and the exact S25 final-gate
inputs.

---

# S25 — Final production readiness gate

## S25 outcome

Produce the final, independently auditable decision on whether the exact signed
artifact and intended endpoints are ready for production. S25 is the only step
that may record `READY FOR PRODUCTION`, and only if S00–S24 are `DONE` with no
open in-scope defect, skipped required matrix cell, missing required secret/access
dependency or unapproved scope cut.

S25 is not another implementation phase. It is an integration, revalidation,
operational-readiness and handoff gate.

## S25 preconditions

- Master table shows S00–S24 `DONE`; earlier deferred steps have passed their
  required device/infrastructure/cryptographic/reviewer gates.
- Exact signed AAB/APK, matching test APK, relay image/JAR, browser assets,
  certificate, source digest and pipeline digest are frozen.
- S20 permission/privacy/signing/16 KB evidence is accepted.
- S21 live resources/App Links/Play/reviewer/account evidence is accepted.
- S22 full Android/browser/network/accessibility matrix is accepted.
- S23 visual review/lint/resource cleanup is accepted.
- S24 docs/branding/metadata/screenshots/clean walkthrough is accepted.
- Live relay/TURN/Render/restart/load/rollback evidence is complete where
  required by S18 and S22.
- No production credential is copied into the final report.

## S25 work packages

### S25.1 — Freeze and identify the exact production candidate `[RELEASE]`

Record, without secrets:

- source commit and complete source-set digest;
- CI/container contract digest;
- root/UI lockfile hashes and toolchain versions;
- signed AAB/APK/test APK hashes;
- package ID, version name/code and certificate fingerprint;
- embedded UI/app/relay asset hashes;
- relay image/JAR/deployment identity;
- domains/endpoints and configuration version;
- build/test/lint/browser/device matrix identifiers.

Any artifact or endpoint change after this freeze invalidates the gate and
requires a new candidate identity.

### S25.2 — Re-run integrated engineering gates `[CODE][RELEASE]`

Run the final repository commands appropriate to the accepted S19 contract,
including clean installs, strict UI/test typechecks, browser suite, app/relay
tests/build/lint, artifact/provenance verification, dependency audit and
container smoke. Use the repository's actual current scripts; do not copy a
historical command if the scripts or scope changed.

Require nonzero, non-skipped JUnit evidence and inspect failures/skips/errors.
Require exact embedded asset parity and signed artifact checks.

### S25.3 — Re-run critical security/data gates `[CODE][DEVICE][BROWSER]`

Revalidate the highest-risk flows after all later edits:

- anonymous/random/wrong/revoked sessions denied;
- node identity and signed handshake boundaries;
- local owner setup and reset/revocation;
- canonical path/role/private/public-share authorization;
- upload finalization and exact bytes;
- streaming registration/order/length/error/disconnect limits;
- browser transport fallback and no duplicate mutation;
- truthful vault/profile/sync/transfer states;
- relay public TURN redaction and authenticated TURN behavior;
- restart/cold-start/readiness and capacity limits;
- privacy/permission denial/recovery and signed release behavior.

Use production entry points and real configured endpoints. Re-run a focused
subset only if the full accepted matrix is already represented by current exact
evidence; otherwise the full matrix remains required.

### S25.4 — Operational readiness and rollback `[EXTERNAL][DOC]`

Verify:

- relay health/readiness/metrics/alerts;
- registry persistence/retention and restart semantics;
- TURN provider/degraded behavior;
- capacity/body/stream pressure limits;
- deployment secrets and access controls;
- incident response and log-redaction procedures;
- signed artifact rollback and data migration rollback;
- support/privacy/deletion response ownership;
- Play track/reviewer/operator handoff;
- cost/capacity and maintenance owner.

Exercise incident, restart, rollback and recovery procedures where acceptance
requires it. A written procedure that has never been exercised is not an
operational pass.

### S25.5 — Independent review and issue reconciliation `[DOC][EXTERNAL]`

Have an independent reviewer inspect:

- issue-to-step mapping;
- open/deferred ledger rows;
- exact artifact/provenance evidence;
- security/data/privacy/crypto review results;
- device/browser/network matrix;
- store/domain/reviewer state;
- documentation claims and rollback procedure.

The reviewer must be able to reproduce the decision from repository artifacts
without private payloads or chat history. Record findings and repair/reopen any
affected prior step.

### S25.6 — Final decision and handoff `[DOC]`

Use exactly one decision:

- `READY FOR PRODUCTION` — every S00–S24 gate passed and publication is only a
  separate authorized operation;
- `NOT READY — BLOCKED` — a required code/access/account/infrastructure/review
  prerequisite is missing or failed;
- `NOT READY — DEFERRED_TESTS` — only the explicit device/infrastructure
  exception applies and the ledger contains exact completion steps;
- `NOT READY — FAILED` — an observed defect remains.

Do not report “almost ready,” “build passed,” or a percentage as a readiness
decision.

## S25 final evidence package

Create a final handoff, for example
`docs/production/S25_FINAL_PRODUCTION_READINESS.md`, containing:

- decision and timestamp;
- exact source/artifact/deployment identities;
- S00–S24 status/evidence table;
- signed artifact and certificate facts;
- CI/build/test/lint/browser/device/network results;
- privacy/store/domain/reviewer state;
- operational/rollback/recovery exercise results;
- open issues and owners;
- all deferred/blocked cells with exact completion instructions;
- publication authorization status;
- support/on-call and incident contacts without secrets.

Keep raw logs, screenshots and CI links in durable artifacts; keep the report
redacted and concise enough for an independent reviewer.

## S25 stop/rollback rules

Stop immediately if any S00–S24 status is not actually `DONE`, an artifact hash
does not match, a signed APK differs from the tested AAB-derived artifact, an
external URL/account/domain is unavailable, a required matrix cell is skipped,
an unresolved security/data/privacy/crypto issue exists, or rollback has not
been exercised where required.

Rollback means hold publication, restore the last accepted signed/source and
deployment state, preserve user data and migrations, revoke disposable test
access, and reopen the owning step. Never claim readiness to avoid a deadline or
silently decommission an unresolved feature.

---

# Copy/paste prompts for separate AI models

The following prompts are intentionally independent. Feed only the prompt for
the authorized step, together with this document and the repository's required
records. Do not run them concurrently against the same working tree.

## Prompt — S20 implementer/reviewer

```text
You are the S20 production-repair agent for AndroidCloudStorageApp.

Read AGENTS.md, docs/PRODUCTION_REPAIR_PLAN.md, docs/production/PROGRESS.md,
docs/production/DEVICE_TEST_LEDGER.md and docs/production/S20_S25_AI_REPAIR_PLANS.md.
The current worktree may contain uncommitted S19 work. Preserve it; do not reset,
revert, commit, push, publish or deploy unless separately authorized. Confirm that
the master table authorizes S20 before editing. If it does not, perform read-only
planning only.

Scope: permissions/privacy/SDK behavior, reset/backup/deletion semantics,
protected release signing, launcher icon, release manifest and 16 KB artifact
readiness. Do not start S21–S25 implementation. Do not silently remove the
Capacitor shell or any unfamiliar surface.

Work in this order: inventory and reproduce; add production regressions; implement
the smallest complete repair; build/verify exact release outputs; execute available
device/provider checks; record unavailable checks in DEVICE_TEST_LEDGER.md; review
the full diff; hand off. Inspect the exact files listed in the S20 plan.

Never store signing keys, passwords, SDK secrets, tokens, user files or raw
authentication payloads. Never claim an unsigned artifact, host mock, missing
device or skipped test as a pass. If signing/device/16 KB/account prerequisites
are missing, stop with the exact blocker and completion procedure.

Return: root cause, changed paths, permission/SDK/data-flow inventory, reset and
backup decisions, tests and commands with real results, exact signed artifact and
certificate evidence if available, 16 KB result, ledger updates, rollback, open
risks and the exact next S21 action. Do not mark S20 DONE unless every gate passes.
```

## Prompt — S21 distribution agent

```text
You are the S21 distribution-prerequisites agent for AndroidCloudStorageApp.

Read the required repository records and S20_S25_AI_REPAIR_PLANS.md. Preserve all
uncommitted work. Do not edit code or publish anything unless S21 is authorized
and the owner explicitly authorizes the specific external operation.

Scope: actual privacy/support/deletion resources, App Links/domain association,
store listing/declarations, reviewer access and current Play account/testing
eligibility. Use the exact accepted S20 signed artifact and certificate. Inspect
JoinLinkContract/MainActivity/ServerUtils/manifest, github-pages resources,
README/product/marketing claims, render/relay configuration and S20 inventory.

Use live authoritative domain/Play state where required. Do not rely on the
archived launch plan. Never put Play credentials, tester emails, reviewer
passwords, signing keys, live invite URLs or tokens in Git or evidence. Record
only redacted status/count/date/fingerprint facts.

Test cold/backgrounded/recreated/already-running App Links and malformed input.
Prepare privacy/support/deletion wording from measured behavior, including relay,
TURN, browser storage, local identity, diagnostics and SDK behavior. Stop as
BLOCKED if domain ownership, TLS, certificate association, account access or
tester eligibility is missing.

Return: live URLs and fetch evidence, final assetlinks/certificate result,
store/declaration checklist, reviewer dry-run, account/testing status, changed
docs/config, redacted blockers, rollback and exact next S22 action. Do not mark
S21 DONE without actual external/account/device evidence.
```

## Prompt — S22 acceptance agent

```text
You are the S22 full-functional-acceptance agent for AndroidCloudStorageApp.

Read all governing records, the device ledger and S20_S25_AI_REPAIR_PLANS.md.
Use the exact signed artifact, matching test APK, deployed relay/browser assets,
final domain resources and certificate/source identities. Do not substitute host
fixtures for device/provider/network/accessibility evidence.

Create and execute the durable S22 matrix. Cover Android API/OEM/lifecycle/Doze,
SAF providers and failures, exact file bytes and limits, upload/resume/stream,
profiles/vault/sync/offline/share/auth, direct WebRTC/TURN/HTTP fallback,
relay/node restart and cold start, multiple browsers/networks, TalkBack,
keyboard/focus, font scaling, narrow screens, hardware Back, touch targets and
reduced motion. Exercise success, denial, failure, cancellation, ambiguity,
recovery and cleanup.

Every failure gets an owning C1/C2/C3 step; repair there with a regression and
retest. A missing target/account/network is recorded in the ledger, not passed.
Preserve failed attempts and never mix artifact identities.

Return: matrix file/results, exact device/browser/network/provider/artifact
identities, measured supported limits, hashes/lengths/statuses, accessibility
findings, failed/deferred rows and owners, repair/retest evidence, cleanup and
rollback. Do not mark S22 DONE while any required cell is skipped or failed.
```

## Prompt — S23 visual/accessibility polish agent

```text
You are the S23 presentation-polish agent for AndroidCloudStorageApp.

Read the governing records and S20_S25_AI_REPAIR_PLANS.md. Confirm S22 functional
acceptance is complete before editing. Preserve uncommitted work and do not touch
authorization, storage, transfer, crypto, identity, relay or protocol semantics.

Inventory native Compose, browser console, public share and relay-served surfaces.
Define one visual token system, then apply it to retained screens, icons, states,
spacing, typography, focus/disabled/error/loading treatment and reduced-motion
behavior. Classify lint/resource warnings; return functional/security warnings
to earlier steps. Do not use CSS-string unit tests or hide controls to improve a
screenshot.

Verify with actual rendered before/after states across approved devices, browser
sizes/themes/font scales and accessibility modes. Run affected behavior tests,
screenshots, lint/build and hardware/back/focus/TalkBack/reduced-motion checks.

Return: visual inventory/token decision, changed paths, screenshots and exact
environment, accessibility results, tests/lint, semantic-diff review, remaining
benign debt, rollback and exact S24 action. Do not mark S23 DONE if a functional
or accessibility defect remains.
```

## Prompt — S24 documentation/branding agent

```text
You are the S24 documentation and branding agent for AndroidCloudStorageApp.

Read all governing records and S20_S25_AI_REPAIR_PLANS.md. Use accepted S20–S23
evidence as the source of truth; preserve historical documents as dated history.
Do not change application behavior to satisfy stale prose. Do not publish external
resources without explicit authorization.

Reconcile README, product, marketing, technical, deployment, privacy/support,
version/license/branding metadata, screenshots and setup commands. Remove or
qualify unsupported claims about unlimited storage, privacy, encryption, relay,
TURN, always-on service, zero configuration, file limits, unsupported platforms
and roadmap items. Capture actual release screenshots without secrets/user data.
Run a clean-machine walkthrough and link/consistency review.

Return: claim-to-evidence table, changed docs/assets, screenshot identities,
clean walkthrough results, link results, historical-doc decisions, remaining
unsupported claims, rollback and exact S25 inputs. Do not mark S24 DONE while a
public claim lacks evidence or setup instructions are misleading.
```

## Prompt — S25 final gate agent

```text
You are the S25 final production-readiness gate agent for AndroidCloudStorageApp.

Read AGENTS.md, the master plan, PROGRESS, DEVICE_TEST_LEDGER, all S20–S24
evidence and S20_S25_AI_REPAIR_PLANS.md. Do not implement unrelated features.
Do not publish, push, deploy or declare readiness unless the owner separately
authorizes those operations.

Freeze the exact signed artifact/source/deployment identity. Re-run integrated
CI/build/test/lint/browser/artifact/audit/container gates and inspect nonzero
JUnit evidence, signer/package/version/asset/provenance hashes and all required
device/browser/network/accessibility/security/crypto/store/domain/operations
evidence. Re-run critical security/data gates after later changes. Exercise
restart, rollback, migration, recovery and support/incident procedures where
required. Have an independent reviewer reconcile every S00–S24 row and every
ledger cell.

Choose exactly one decision: READY FOR PRODUCTION, NOT READY — BLOCKED, NOT
READY — DEFERRED_TESTS, or NOT READY — FAILED. READY is allowed only when S00–S24
are DONE, no required evidence/access/secret dependency is open, no unapproved
scope cut exists and the exact signed artifact is the one tested. Never convert
a missing device/account/domain/CI result into a pass.

Return the final redacted handoff with decision, timestamp, exact identities,
issue-to-evidence table, all open rows/owners, rollback/recovery results,
publication authorization state and next operation. No production approval claim
outside the exact final evidence.
```

## Per-step handoff template

Every model should finish with this structure:

```markdown
# S<NN> handoff — <status>

## Scope and authorization
- Acting session/agent:
- Authorization and master-table status:
- Source baseline/tree digest:
- Previous-step evidence dependency:

## Root cause / objective
- What was reproduced or measured:
- Expected production behavior:

## Changes
- [CODE] path — behavior:
- [CONFIG] path — behavior:
- [DOC] path — claim/evidence:
- Generated/release files:

## Verification
- Exact command / environment / result:
- Tests executed / failures / skips:
- Artifact/device/browser/network identities:
- External/account evidence:

## Open work and blockers
- Failed rows and owning step:
- DEVICE-BLOCKED/NOT RUN rows and completion steps:
- Missing credentials/access, without secrets:

## Safety and rollback
- Data/user-file impact:
- Migration/rollback procedure:
- Cleanup performed:

## Decision and next action
- DONE / DEFERRED_TESTS / BLOCKED / FAILED / PENDING:
- Exact next file/command/test:
```

## Final warning to future agents

These are plans, not permission to skip the master execution order. The product
is not production-ready until the master plan and evidence records say so. Keep
all current uncommitted S19 work intact, do not publish private state, and never
trade away security, data integrity, user-file preservation, external evidence
or honest failure reporting to make a later step appear complete.
