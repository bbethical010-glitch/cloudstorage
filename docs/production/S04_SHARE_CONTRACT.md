# S04 public-share authority and browser contract

S04 C1-07 implementation contract; not a claim of S04 completion or Android/SAF verification. Shares and unlock grants are **memory-only**. Process/service reconstruction loses links; S13 owns persistence. Creator logout alone does not revoke a link. Owner-generation replacement/reset or loss of the local owner revokes all links and grants.

## Parent integration — exact Kotlin API

Create one `PublicShareAccess(ownerGeneration = { NodeSecurity.ownerGeneration(authPrefs) })` per host. No static/global share store. All methods serialize their bounded memory state and re-read owner generation. Never cache a positive authorization across requests or storage-root/owner replacement.

```kotlin
val principal = PublicShareAccess.Principal.fromSession(validatedSession)
// Equivalent explicit Principal(generation, sessionHash, role, profileId, expiresAt).
// The record must be freshly validated by NodeSecurity, NOT supplied by client JSON/headers.
val created = shares.create(principal, canonicalPath, isDirectory,
    PublicShareAccess.Permission.READ_ONLY /* or READ_WRITE */,
    expiresInHours = 24, passwordProtected = false, password = null)
val listed = shares.list(principal)
val revoked = shares.revoke(principal, fullToken)
val unlocked = shares.unlock(fullToken, password)
val access = shares.authorize(fullToken, PublicShareAccess.Operation.LIST /* DOWNLOAD / UPLOAD */,
    requestedPath = requestPath /* null defaults to shared root */, accessToken = grant)
val visible = shares.canReadChild(fullToken, childCanonical.relative, grant)
```

`Result.Allowed<T>.value` contains `Share`, `List<Share>`, `Boolean`, `Grant`, or `Access`. `Result.Denied.error.httpStatus` is the response status; JSON is `{error: error.name}`. Rate denial also carries `retryAfterSeconds` for `Retry-After`. Public absent/expired/revoked/reset tokens intentionally all return `410 SHARE_GONE` without an unbounded tombstone map.

`Share` has full `token`, `ownerGeneration`, `creatorSessionHash`, `creatorRole`, `creatorProfileId`, canonical `path`, `isDirectory`, `permission`, `passwordProtected`, `createdAt`, `expiresAt`. Serialize only user-facing fields (path as string); never serialize creator session hashes/generation or verifier internals. Management list returns only matching creator MANAGER links or all links for a current OWNER. Revoke takes the **full 43-character token**, never its preview/prefix. `Grant` has `accessToken` and epoch-millisecond `expiresAt`; `Access` has `share` and canonical `path`.

### Required handler behavior

- Parent resolves existing target through the central storage policy/SAF resolver before `create`; freeze actual file/directory type, canonical scope and validated principal profile. OWNER's cross-profile storage override deliberately does **not** apply to public capabilities: public sharing only exposes the frozen creator's private/workspace namespace. Internal segments and foreign private/workspace descendants are denied, even under a root share.
- Call `authorize` **before every files/download/upload I/O**. Folder shares allow canonical segment descendants; file shares allow the exact file only. No prefix match, double decoding or trusted client-selected directory type.
- Files: authorize requested directory/root, then filter **each** child with `canReadChild` before exposing metadata. A file share returns a one-item list containing that exact file and `isDirectory:false`.
- Download: accept `X-Share-Access` header or `shareAccess` query. Reject conflicting duplicate/header-query grants. No password in any URL. SAF target must be a file; no folder ZIP endpoint is promised here. Recheck owner generation at asynchronous storage-operation boundaries; the manager cannot serialize Android reset and SAF I/O by itself.
- Upload: ordinary binary request body, `path` is destination directory (default share root), `filename` is one validated child segment. Authorize directory with LIST and final canonical child with UPLOAD; require actual directory and READ_WRITE, deny existing-file overwrite, enforce a **25 MiB** ordinary-share-upload maximum before and during reads, and delete a newly created partial file on failure. Do not inherit resumable-upload semantics. Check successful byte write/close before `{success:true}`. S06 owns broader atomic/resumable transfers.
- Add no-store response headers for all share metadata/unlock/error responses. Avoid logging link/grant/password/query strings. Expose `X-Share-Access` in direct-host CORS; relay forwarding must preserve it and route download `nodeId` query without requiring a session.

## HTTP/browser contract

- `POST /api/shares` (authenticated OWNER/MANAGER): JSON `{path,permission,expiresInHours,passwordProtected,password?}`. Permission is `READ_ONLY` / `READ_WRITE` (handler may retain lowercase compatibility). Hours 1–720. Enabled passwords require 8–1024 characters, non-whitespace. Disabled requests must omit password. Success `{token,shareUrl,permission,passwordProtected,expiresAt}`; permission/protection must match the actual created record.
- Link: trusted browser origin + `/#/share/<fullToken>?nodeId=<explicitNodeId>`. Never interpolate an unevaluated template or guess node ID from share code. Browser accepts nodeId in hash-router search or ordinary URL search. Server must build/validate the browser origin; frontend accepts a valid HTTP(S) link only with matching full token and explicit selected node ID.
- `GET /api/share/{token}/files?path=<optional canonical storage path>`: `{path,permission,isDirectory,items:[{name,path,isDirectory,size,lastModified}]}`. Locked share: `401 {error:'SHARE_PASSWORD_REQUIRED'}`. Gone: 410. Scope denied: 403. Rate: 429.
- `POST /api/share/{token}/unlock`: JSON `{password}`. Correct password returns `{accessToken,expiresAt}`. Grants are random 256-bit bearer capabilities, valid **at most 15 minutes**, bounded by share expiry, scoped to that share and owner generation. Wrong/missing password: `401 SHARE_PASSWORD_INVALID`; repeated failures: `429 SHARE_RATE_LIMITED` + Retry-After. Global/per-share windows recover after one minute.
- `GET /api/share/{token}/download?path=...&nodeId=...&shareAccess=...`: file only. Grant query is for browser download anchors (headers are not possible on an anchor). It is a short-lived opaque capability, not a password; suppress URL/query logs and referrer leakage.
- `POST /api/share/{token}/upload?path=...&filename=...`: binary `File` body, `X-Node-Id` and optional `X-Share-Access`, no session or Authorization header. 25 MiB client and server bound. Success strictly requires `{success:true}`. The relay streams exactly this path, up to the same 25 MiB (since 2026-12-28; before, 1 MiB in one piece).

Browser public requests use native `fetch`, `credentials:'omit'`, `cache:'no-store'`, `referrerPolicy:'no-referrer'`, never `consoleFetch`. Unlock grant stays in component memory only, clears on identity change, lock/gone or expiry. No password persistence, logging or URL interpolation. Folder navigation uses server-issued canonical paths; folder archives/Download All are explicitly unavailable. READ_WRITE directory links offer ordinary bounded uploads; READ_ONLY and file links do not.

The previous Download All control had no corresponding functioning backend and implied successful behavior. Its removal is temporary truthful containment; completing public shared-folder archive downloads remains S13 and dependent transfer guarantees remain S06–S08. No permanent feature decommission is approved by S04.

## Bounded authority defaults

1,024 shares, 4,096 total grants, 16 grants/share. Active entries are **not evicted** to admit new entries; capacity rejects with 429. Expiry/revoke/generation cleanup reclaims capacity. Grant map stores SHA-256 hashes of bearer tokens; share verifiers use independent random 32-byte salts, PBKDF2-HMAC-SHA256 (120,000 iterations, 256-bit), constant-time comparison and cleared derived password character arrays. No plaintext password is retained in any record. Five failed unlock attempts/share or 50 globally in a 60-second window throttle further attempts, including correct passwords until recovery. Unknown-token unlock failures count globally without allocating per-token buckets.

## Verification history and final integration

Durable JVM suite: `./gradlew :app:testDebugUnitTest --tests '*PublicShareAccessTest' --console=plain`.
Actual component browser suite (new isolated fixtures, existing config): `cd ui && PLAYWRIGHT_CHANNEL=chrome npx playwright test --config playwright.relay-auth.config.ts public-share.spec.ts`.

### Executed delegated-scope checks — 2026-10-07, macOS arm64

Environment: OpenJDK 17.0.15; Node 22.23.2/npm 10.9.8; Playwright 1.63.0 with installed Google Chrome 155.0.8059.39 (`PLAYWRIGHT_CHANNEL=chrome`). Local synthetic boundaries only; no live infrastructure/account operation.

- `./gradlew :app:testDebugUnitTest --tests '*PublicShareAccessTest' --console=plain` **PASS**, final XML confirms **19 tests, zero failures/errors/skips**. Tests exercise the actual production authority: roles/current principal, password flag/missing/wrong/correct, all operations, canonical siblings/traversal/private/internal descendants, exact-file scope, READ_ONLY upload denial, grant expiry/revoke/cross-share/reset, per-share/global failure recovery, share/grant bounds, concurrent creation, defensive canonical metadata copies, and real NodeSecurity logout/password replacement through the existing preference double.
- `cd ui && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1 && npm run build` **PASS**, **28 browser tests**, including **16 new public-share component tests**, followed by the Vite production build. New coverage includes a real anchor download with byte equality through an isolated loopback HTTP boundary, explicit hash/ordinary-query node identity, no global console-session injection, folder navigation, file-only listing, unlock/wrong password/rate recovery, opaque download grants, grant expiry/identity change/revoke, scope failure, bounded binary upload bytes/grant headers, oversized-upload preflight denial, password creation validation, close cleanup, and malformed/mismatched/denied creation responses.
- Targeted tracked diff and all seven new files' whitespace checks **PASS**. No new raw password/token/grant/content logging. Test fixtures contain synthetic payloads only; the loopback download boundary closes in `finally` and the configured Vite test server stops after the suite.
- Existing Vite mixed-import and large-bundle warnings remain. Build is not a repository-wide TypeScript check: this project has no installed TypeScript compiler/current typecheck command, so **full typecheck NOT RUN**; no dependency/config change was made for it.

Failure/recovery history is retained here rather than hidden: the eight initial public-share component contract tests failed on the previous UI. The first post-change run passed 7/8; its root-navigation fixture incorrectly returned an empty directory for an explicit root path, and was corrected without weakening assertions. The resulting 13-test suite passed. Extending to a byte-level download exposed installed Chrome download navigation bypassing both page/context Playwright request interception; a dedicated real loopback HTTP fixture fixed the test boundary and the actual anchor download passed. A default three-worker combined browser run passed all 16 share cases but hit two existing owner-bootstrap `page.goto` load timeouts; the unchanged full suite then passed with one worker. A focused JVM rerun briefly failed compilation while the parent's concurrent `ServerService.kt` integration referenced `SafShareStorage`/`trustedShareOrigin` before those helpers existed; after the parent supplied them the final focused command above passed all 19 tests. No unrelated production/test/config files were edited to suppress these failures.

### Delegated checkpoint's remaining work — now integrated locally

Parent integrated real `NodeShareRoutes`/`SafShareStorage`, share→NodeSecurity management transactions, relay/CORS header-query grant parity, staged upload bounds/failure/revocation cleanup, and server-issued links in `ShareManager`. These now have actual production HTTP/proxy/relay and browser regressions in the [final evidence](../../session/20261004_025831/s04_evidence.md). Browser boundary tests still do not establish Android provider I/O or a live native P2P round trip. Those remain S04-D01/D02 with exact [engineering APK procedures](APK_ENGINEERING_S04.md); the [manual guide](APK_VERIFICATION_S04.md) supplies normal user sharing steps. Persistence/restart recovery remains explicitly S13; folder ZIP and resumable/large public upload are not promised by this flow. S04 is DEFERRED_TESTS, not DONE or production-approved; delegated counts/fingerprints below are historical checkpoints.

Tested owned-source SHA-256 (final runtime/test state):

```text
415e42963bd125c239d9c4b6e3d7d86095bcb535da0a1a060356a20631848fe8  app/.../PublicShareAccess.kt
f5b9d8372f92e5507bd4b7e1ab7b0806dbabd83ad14684a9912e98edb0b81bbf  app/src/test/.../PublicShareAccessTest.kt
e0881be6f8f410860146c84d92f9e77f198aa010f46879451e85ffab24774d35  ui/src/app/pages/ShareLandingPage.tsx
6ef1fd19624832de9d4604f4507dce0a49b5da169971c6de560d83fa32ebcfe5  ui/src/app/components/web/components/ShareModal.tsx
344e9372a13083eba2419d5694110d2f0476d00fc64a5452cf2bd612830c0c30  ui/tests/relay-auth/public-share.spec.ts
```
