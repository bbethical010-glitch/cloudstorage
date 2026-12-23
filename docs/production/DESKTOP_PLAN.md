# Enablit for Mac and Windows: plan

Status (2026-12-24): **DT6** built and tried on a Mac against local services: installer, download service, download page, "new version" in the app; nothing published, Windows not built yet ([notes](DESKTOP_DT6_DOWNLOADS.md)). **DT0** done except an SD card, a hand-pulled drive and a real Windows PC ([spike notes](DESKTOP_DT0_SPIKES.md)). **DT1** started by the owner: built in two parts (shared module and ports, then every route and the server itself); merged and run on a phone on 2026-12-20 ([DT1 notes](DESKTOP_DT1_NODE_CORE.md)). **DT3** built and merged; one check is open, a second account on a Mac ([notes](DESKTOP_DT3_IDENTITY.md)). **DT5** built and merged (PR #53): computers check in and the dashboard lists them, tried on a Mac against local services; nothing deployed ([notes](DESKTOP_DT5_NETWORK.md)). **DT4** built and merged: the app is as in the approved mock-up and runs on a Mac against a practice relay; hardware, Windows and packaged checks deferred ([notes](DESKTOP_DT4_APP.md)). **DT2** done: passes on the macOS and Windows CI runners; hardware tests deferred ([DT2 notes](DESKTOP_DT2_DRIVE_STORAGE.md)).

## 0. Core strategy

**Enablit puts people's external drives online.** Pen drives, portable SSDs, hard drives and SD cards become reachable from anywhere in the world; share links are a feature on top. On a computer that means the main host storage is **a drive plugged into the Mac or PC**, not a folder on its internal disk (which still works). Every phase below is judged against that.

## 1. Decisions (owner, 2026-12-19)

| Question | Decision |
|---|---|
| What the desktop app does | **Host, like the phone.** The computer keeps a plugged-in drive (or a folder) online, gets its own Enablit link, and browsers and phones open it through the same relay. Opening a phone's cloud from a computer stays in the browser console. |
| Technology | **Kotlin, sharing the phone's node code.** One pure-JVM `:node-core` module used by `:app` (Android) and a new `:desktop` module (Compose Desktop). Auth, password hashing, sessions, share access, roles and storage rules exist once. |
| Signing | **Unsigned beta, then sign.** Testers click through the macOS and Windows warnings; an Apple Developer ID and a Windows code-signing certificate are bought before the public release. |
| Phone + computer | **Separate clouds.** Each device has its own node ID, link, owner and invitations, as two phones do today. No relay or account changes. |

## 2. Why this fits the existing network

- **The relay already treats a node as "anything that can sign".** A node opens `wss://…/agent/connect`, receives a challenge, and signs it with an EC P-256 key; its node ID is the SHA-256 of the public key (`NodeIdentity.kt`, `RelayServer.kt` `verifyAgentAuth`). A JVM on macOS or Windows does this with standard `java.security`; only where the private key is kept changes. **No relay change is needed.**
- **The node's server is loopback-only and dials out.** Ktor binds to 127.0.0.1 and the tunnel connects outward to the relay, so the desktop app opens no inbound port: no firewall prompt, no router setup.
- **The web console is served by the relay** and talks to whichever node the link names, so it works for a desktop host unchanged, apart from wording (§5, DT5).
- **What is Android-specific today** (measured on `main`):
  - Core files (`NodeAuthorization`, `NodeSecurity`, `NodeAuthRoutes`, `PublicShareAccess`, `Node*Routes`, `BinStore`, `StorageAccessPolicy`, `TransferTracker`) touch Android only through `SharedPreferences`, `Context`, `Uri` and `Log`.
  - `NodeIdentity` uses the Android Keystore.
  - Storage is already behind interfaces (`OfflineStorage`, `ShareStorage`, `BinStorage`) with SAF implementations.
  - **43 routes are still defined inline in `ServerService.kt`** (3,631 lines), next to 47 in the route files. Moving them out is the largest single job (DT1).
  - The backend check-in stores `android_sdk`, manufacturer and model; desktop nodes need a `platform` field (DT5).
  - The console says "your phone" in ~88 places.
- **Not in v1:** the WebRTC direct path (`WebRTCPeer` is Android-bound, and the console doesn't initialise WebRTC yet). Desktop v1 is relay-only, like the phone in practice today.

## 3. Shape

```
:node-core   (pure JVM, no android.* imports: enforced by a test)
  identity: NodeIdentity (EC P-256, challenge signing) over a KeyVault interface
  security: NodeSecurity, NodeAuthorization, VaultRole, PublicShareAccess (same KDF parameters and salts)
  server:   all Node*Routes + the routes moved out of ServerService, StorageAccessPolicy, BinStore, TransferTracker
  tunnel:   RelayTunnelClient (no Context/Uri)
  ports:    KeyValueStore, KeyVault, OfflineStorage/ShareStorage/BinStorage, Logger, Clock
:app         Android: SAF storage, Android Keystore vault, SharedPreferences store, ServerService, Compose UI
:desktop     Compose Desktop: java.nio storage, Keychain/DPAPI vault, file-backed store, tray app, Graphite UI
```

## 4. Phases

Each phase lands as its own PR, with every existing gate (`check:ui`, `check:browser`, `check:gradle`, `check:artifacts`) green. Device-only checks go to DEVICE_TEST_LEDGER.md as DEFERRED_TESTS.

| Phase | What | Acceptance |
|---|---|---|
| **DT0 Spikes** | Compose Desktop spike app built as `.dmg` (macOS) and `.msi` (Windows x64) on GitHub Actions; Keychain and DPAPI key-storage spike; **external drive spike**: list plugged-in drives with a stable identity, filesystem, size and free space, and notice plug-in and eject; JDK 17 bundled via `jpackage`. | Both installers install and launch on a clean machine; the drive list is right for a USB pen drive and an SD card; spike notes recorded in DESKTOP_DT0_SPIKES.md; installer sizes measured. |
| **DT1 Extract `:node-core`** | Move the core files and the 43 inline `ServerService` routes into `:node-core` behind the ports in §3. Android adapters wrap SAF, the Keystore and SharedPreferences. **No behaviour change on the phone.** | All app and relay tests pass unchanged; a guard test fails on any `android.*` import in `:node-core`; owner data (accounts, sessions, invitations, shares) survives an app update; phone smoke test on the vivo: start, sign in, upload, download, share link, Bin. |
| **DT2 Desktop storage and drives** | **Drive-first hosting:** the host storage is a chosen drive, remembered by its volume identity (not its drive letter or mount path, which change); hosting pauses cleanly when the drive is pulled and resumes when the same drive returns; "Eject" stops transfers first so the drive is safe to unplug; filesystem limits shown plainly (FAT32's 4 GB file cap, exFAT/NTFS/APFS case rules). Then `java.nio` implementations of `OfflineStorage`, `ShareStorage`, `BinStorage` that keep the canonical-path policy: no `..`, no symlink or junction escape (real-path check on every access), the reserved `.trash`, vault rules, Windows reserved names (`CON`, `NUL`…), `:` streams and trailing dots, case-insensitive collisions on macOS and Windows, long paths. | One shared storage-policy test suite runs against both the SAF fake and the `java.nio` backend and passes on macOS and Windows CI runners; pulling the drive mid-upload leaves no partial file presented as complete; a re-plugged drive on a new letter or mount point is recognised as the same drive. |
| **DT3 Desktop identity and secrets** | `KeyVault` on macOS Keychain and Windows DPAPI (current user); owner credentials stored with the **same KDF parameters** as the phone. Key rotation and "forget this computer". | A desktop node registers with the real relay (test host) and passes the challenge; the private key is never written in plain form; a second user account on the same computer cannot read it. |
| **DT4 Desktop app** | Compose Desktop UI in the Graphite kit and the Weather element: setup (**pick your drive**, or a folder; create owner), Home with the on/off control, the link and QR, invite, Activity, Bin, settings, logs. Menu-bar / tray icon; optional start at login; keep the computer awake while hosting (opt-in); hosting stops cleanly on quit. | Setup to a working link in under 2 minutes; light and dark themes; keyboard and screen-reader pass (VoiceOver, Narrator); the copy guards pass. |
| **DT5 Network integration** | Backend: D1 migration adding `platform`, `os_name`, `os_version` (`android_sdk` nullable), check-in accepts desktop; dashboard splits phones and computers. Console: host-neutral wording ("your phone" → "your device" or the device's name). Relay: unchanged. | A desktop node appears in the dashboard as a computer; the full Playwright suite passes; the console reads correctly for a phone and a computer host. Backend deploy only with owner approval. |
| **DT6 Packaging and downloads** | CI build matrix: macOS arm64 `.dmg`, Windows x64 `.msi`; SHA-256 checksums; installers on **R2**, download page on the existing `website/`; in-app "new version available" from the backend `config` (minimum and latest version per system; the download address is fixed in the app). | A tester downloads from the site, verifies the checksum, installs, and is told about a newer build. |
| **DT7 Beta** | Unsigned beta with testers. Matrix: macOS 13–15 (Apple silicon and Intel), Windows 10 and 11. Sleep and wake, network change, large files, Unicode names, long paths, antivirus, a full disk. | Ledger entries for each item; no data loss or crash across the matrix. |
| **DT8 Signing and public release** | Apple Developer ID + hardened runtime + notarization (the JVM needs the `allow-jit` and `allow-unsigned-executable-memory` entitlements); Windows Authenticode (OV/EV certificate, or Azure Trusted Signing if eligible, which would use the Azure account); signed auto-update. | No Gatekeeper or SmartScreen warning on a clean machine; updates install themselves. |

## 5. Risks and limits

| Risk | Plan |
|---|---|
| **Relay bandwidth.** Computers host bigger folders than phones; every byte still passes through the Render free relay (limited monthly bandwidth and hours, 1 MiB buffered-request cap). | Measure in DT7. Fallbacks: the WebRTC direct path (later phase), a paid relay plan, or per-node limits. Owner decides before the public release. |
| **Installer size** (~80–100 MB, Java bundled). | Accepted with the Kotlin choice; `jlink` trims the runtime. |
| **The computer sleeps** and the link goes dark. | Opt-in keep-awake while hosting (IOPMAssertion on macOS, `SetThreadExecutionState` on Windows); the console already shows the host as offline plainly. |
| **macOS folder permissions** (Desktop, Documents, Downloads, external drives ask first). | Ask at setup with a plain explanation; never request Full Disk Access. |
| **Drives sleep, get pulled, or come back under a new letter or path.** | Volume identity, not path, names the drive (DT2); a pulled drive shows as "Drive unplugged" in the app and console instead of an error; transfers are marked interrupted, never complete. |
| **FAT32 drives** (many pen drives and SD cards) can't hold files over 4 GB. | Refuse such uploads up front with a plain reason, instead of failing at 4 GB. |
| **Unsigned builds look suspicious** (Gatekeeper, SmartScreen, antivirus). | Beta only, with written install steps for testers; signing before public release (DT8). |
| **Refactor risk to the phone app** (DT1). | No behaviour change, every test unchanged, a phone smoke test before merge, an update-from-previous-version test for stored data. |

## 6. Obligations

- **Privacy policy:** add what a desktop node sends (node ID, OS name and version, app version) and that hosted files never pass through Cloudflare.
- **Encryption export:** the same standard-encryption answers as the phone, for Apple notarization and the Microsoft Store if ever used.
- **Licences:** list the bundled JDK and the Compose, Ktor and JNA licences in the app's About screen.

## 7. Still open (to decide before the phase named)

1. **DT4:** default for start at login and keep-awake (both off by default is suggested).
2. ~~**DT6:** Windows on ARM and Intel Macs?~~ Decided 2026-12-24: Apple silicon and Windows x64 only for now.
3. **DT8:** which Windows signing route (OV, EV, or Azure Trusted Signing).
4. **Later:** desktop as a client too (opening other clouds natively), and one account across devices; both were set aside for v1.
