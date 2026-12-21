# S14 — Production encrypted-vault contract and local implementation

Checkpoint: `2026-10-12T07:15:00+0530`, session `20261004_025831`, omnirush main agent. Issue **C2-07**. Status **DEFERRED_TESTS**: local implementation is complete for the declared v1 scope; device/provider behavior and cryptographic review remain open.

## Scope of this checkpoint

This checkpoint defines and implements the browser/native v1 cryptographic contract, Android SAF metadata persistence, unlock UI and bounded encrypted file operations. It does **not** migrate existing `SecureVault` contents or claim that ordinary storage operations are encrypted. Existing data is never adopted as encrypted by path name or by inference.

## Proposed v1 format

### Vault metadata

The unlock metadata is a non-secret record:

```json
{
  "format": "easy-storage-vault",
  "version": 1,
  "kdf": {
    "version": 1,
    "algorithm": "PBKDF2-HMAC-SHA-256",
    "iterations": 600000,
    "salt": "<16-byte base64url salt>"
  },
  "verifier": "<authenticated v1 verifier envelope>"
}
```

- The salt is random per vault and is not secret.
- The password/passkey is never persisted or sent to the relay by this module.
- The v1 browser baseline uses Web Crypto PBKDF2-HMAC-SHA-256 with a minimum of 600,000 iterations and a 16-byte salt. This KDF choice remains subject to the required cryptographic review before migration or production approval; changing it requires a new format version.
- The verifier is an AES-GCM authenticated envelope containing only the fixed marker `easy-storage-vault-verifier-v1`. Wrong passkeys and tampered metadata fail through the same unlock-denied boundary.

### Authenticated payload envelope

Every encrypted payload has this binary layout:

```text
magic[4] = ASCII "ESCV"
version[1] = 1
kind[1] = chunk (1), filename (2), or verifier (3)
nonce[12] = random AES-GCM nonce
ciphertext[n] = AES-256-GCM ciphertext plus 16-byte authentication tag
```

The six-byte header is AES-GCM additional authenticated data. The fixed encrypted overhead is **34 bytes** (`6 + 12 + 16`). Unknown versions/kinds, truncated values, wrong headers, and authentication failures are rejected.

### Key lifetime and recovery

- Derived `CryptoKey` material exists only in the module's memory.
- `lockVault()` clears the active key and non-secret key identity; no raw key is written to `sessionStorage`.
- Auth logout clears the vault key. Legacy `vault_raw_key` storage is deleted whenever the crypto module checks or clears state.
- There is no silent recovery path. Losing the passkey loses access unless a future, explicitly designed encrypted recovery export is available. A recovery export is not implemented in this slice.
- Browser/page lifecycle and provider/process behavior still require later integration tests.

### Encrypted names and lookup

- New encrypted names use random AES-GCM nonces and the `.vault1` suffix.
- The stored encrypted name/ID must be retained by list results and passed unchanged to delete/rename/move operations. A caller must never encrypt a displayed plaintext name again to locate a randomly named stored object.
- Filename decrypt rejects non-v1 names in a SecureVault context; it does not fall back to displaying a possible plaintext name.
- The transformation identity includes the non-secret vault salt identity, not exported key bytes. Derived keys are non-extractable.

### Host metadata and migration gate

- Android persists the validated metadata as root-level `.VaultCryptoSettings` through `VaultMetadataRoutes`, using a bounded read and a staged hidden file renamed into place only after the write closes.
- `GET /api/vault/metadata` returns `UNCONFIGURED`, `CONFIGURED`, `LEGACY_DATA_PRESENT` or a sanitized `CORRUPT` response. `PUT /api/vault/metadata` is owner-only, rejects replacement and refuses setup when an existing SecureVault contains data without metadata.
- The route is included in the central node authorization table: metadata reads require browse permission and creation requires OWNER. The metadata file remains outside ordinary storage listings through the reserved-path policy.

### Integrated storage behavior

- The browser Vault screen creates or unlocks the metadata contract and keeps the key in memory. Logout/session expiry/pagehide/explicit lock clear it.
- SecureVault listings decrypt only `.vault1` names; malformed names fail the listing instead of falling back to plaintext. The encrypted stored name remains the mutation identity for rename/delete.
- Browser and Android uploads support one authenticated v1 file container up to 64 MiB. Folder/archive uploads and cross-reload resumable vault uploads are explicitly rejected with an honest message until a framed encrypted-resume contract exists.
- SecureVault downloads and text/media previews use the authenticated relay HTTP path and decrypt the bounded container before exposing bytes. They do not fall back to plaintext or legacy P2P bytes.

## Known vector

For password `correct horse battery staple`, salt bytes `00 01 … 0f`, 600,000 PBKDF2 iterations, verifier IV bytes `10 11 … 1b`, and the v1 verifier marker, the expected metadata fields are:

```text
salt:     AAECAwQFBgcICQoLDA0ODw
verifier: RVNDVgEDEBESExQVFhcYGRobaXMOvD2M3Bi52_6t4YUVj31Mt5LjFb_NqlVpx76IlD75ANzoXiNqPRJBxui3vg
```

The browser regression unlocks this fixed record, then separately exercises wrong-password and tamper denial.

## 2026-12-09 — V2 console integration (owner decision: finish the vault in V2 now)

`crypto.ts`, the KDF, the parameters and the v1 format are **unchanged**; this is integration only.

- **Upload into SecureVault (V2):** `prepareVaultUpload()` (`ui/src/app-v2/lib/vaultUpload.ts`) checks the 64 MiB v1 single-container limit for every file first. It then encrypts each name with `encryptFilename` (fresh random nonce, `.vault1`), refuses any stored name over 255 bytes, and encrypts the content with `encryptVaultFile`. Only the encrypted `File` is passed to the normal verified upload contract. The transfer list shows the plaintext name locally.
  - A locked vault refuses the upload ("Unlock the encrypted vault in Settings…").
  - So does an offline browser: vault uploads are never queued, because offline queuing would keep vault data outside this path.
- **Folders:** creating a folder in SecureVault uses the adapter's existing encrypted folder name. The V2 guard that refused it is removed.
- **Rename and delete:** these already use the stored encrypted path for lookup, with only the new name freshly encrypted. A locked vault maps to a plain "unlock first" message.
- **Unchanged:** listing decrypts `.vault1` names and fails rather than showing plaintext. Download decrypts the authenticated container. Move into or out of SecureVault stays refused.
- **Native app (`VaultPathPolicy`):** the key exists only in the browser. So native create, rename and scan-upload inside SecureVault are refused, and opening a `.vault1` file or any vault item is refused, so ciphertext is never handed to a viewer. Native delete is still allowed.
- **Tests:**
  - Browser: `s14-vault-crypto.spec.ts` now has 8 tests. New: a prepared upload is ESCV/v1 whose name and content round-trip, the stored name and bytes contain no plaintext, and nonces are fresh per name; oversized uploads are refused before encryption; the locked-vault message.
  - JVM: `VaultNativeGuardTest` (2).
- **Still required before S14 can be DONE (unchanged):**
  - The documented **cryptographic review**. This needs an outside reviewer; without it S14 is BLOCKED.
  - Device and provider round trips, and interrupted writes.
  - An explicit migration and recovery decision. There is still no recovery export: losing the passphrase loses the vault data, and the UI must keep saying so.

## Remaining S14 acceptance boundary

The remaining gates are device/SAF/provider round trips, interrupted provider writes, wrong-root/node behavior, cryptographic review, explicit migration/recovery decision evidence, and acceptance of the declared upload/preview/resume limits. No S14 completion or production approval claim is made until those gates pass.

## Local implementation checkpoint

Environment: macOS arm64, OpenJDK 17, Gradle 8.7, installed Chrome channel for Playwright. The default Playwright headless shell remains unavailable; installed Chrome was used.

```text
PLAYWRIGHT_CHANNEL=chrome npx playwright test tests/relay-auth/s14-vault-crypto.spec.ts --config playwright.relay-auth.config.ts --workers=1
  5/5 PASS
PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
  94/94 PASS
npm run typecheck:offline
  PASS
npx tsc --noEmit --target ES2022 --lib ES2022,DOM,DOM.Iterable --module ESNext --moduleResolution Bundler --strict --skipLibCheck src/app/lib/crypto.ts
  PASS
npm run build:embedded
  PASS; current Vite assets packaged into app and relay
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:bundleRelease :relay:test :relay:build --console=plain
  PASS; app 243 tests/36 suites and relay 30 tests/4 suites
python3 session/20261004_025831/verify_s04_artifacts.py
  PASS; 5 byte-identical assets, 34 workflow/evidence documents, 146 links, status invariants
git diff --check
  PASS
```

The implementation was authorized for APK/Git publication by the user and was published in commit `2a4e52c29dad858cf3d93297d7b92c6e85c88b97` (`feat: implement encrypted vault v1`). `HEAD` matched `origin/main` after the push. APKs/build outputs and private `__agent__/` content were not staged. Device/provider and cryptographic review evidence remain deferred and do not become production approval through local build success.

## APK 1.18 local artifact

```text
version: 1.18 / code18
debug APK: app/build/outputs/apk/debug/app-debug.apk
debug SHA-256: c7f133a536887d456c69073923167b63b46d46bab9b57829cc6f91e4668b65f5
test APK SHA-256: 0a2aeafdce11170cd773aecc4623563587960f5da313c0fa8493359c2f9c5963
release unsigned APK SHA-256: 217a2426053e1e08d018cf8ec248f279649b3e110449c1918c847382436b4461
relay JAR SHA-256: 5a8fd9c4fd1584e5850ca2ef925e4e8c83fc4f385f54c6b3486c7cf1cdf8e059
debug APK signature: v2 verified
```

No device instrumentation executed: `adb devices -l` remains empty and S14-D01 is DEVICE-BLOCKED.

## 2026-12-22 — Turned off for now (owner decision)

The owner removed SecureVault from the product until it is built properly later. Nothing is deleted from anyone's drive,
and the v1 crypto, format and host routes are unchanged, kept dormant for that work.

- **Phone app:** no longer creates a `SecureVault` folder on the drive (`MainActivity`). A folder an older app made is not
  listed at the top of the Files screen (`NativeFileRepository.list`); its files stay as they are, and `VaultPathPolicy`
  still refuses plaintext writes and opening ciphertext if it is reached directly.
- **Web console:** the Settings vault section (set up / unlock) is removed, and a top-level `SecureVault` folder is not
  listed (`listConsoleFiles`). The console's vault guards (encrypted upload, decrypting download and preview, refused moves)
  remain and fail closed if a vault path is reached some other way.
- **Not changed:** `ui/src/app/lib/crypto.ts`, `vaultUpload.ts`, `VaultMetadataRoutes`, `/api/vault/metadata`, and the
  `s14-vault-crypto` tests. Recent already left the vault out (`ScopedSearchIndex`).
- **Status:** S14 stays DEFERRED_TESTS and out of the release. Turning it back on means restoring the folder, the Settings
  section (with a way to reach Settings from the console's sidebar, which it never had), then the open S14 gates above.
