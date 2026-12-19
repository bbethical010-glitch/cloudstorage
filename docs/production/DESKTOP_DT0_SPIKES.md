# DT0 spikes: Mac and Windows host app

Plan: [DESKTOP_PLAN.md](DESKTOP_PLAN.md). Code: `desktop/` (`:desktop`), CI: `.github/workflows/desktop.yml`.

## What was built

- A Compose Desktop spike app (Compose Multiplatform 1.6.0, Kotlin 1.9.22, JDK 17) packaged with `jpackage`: `.dmg` on macOS and `.msi` on Windows x64.
- **Drive spike:** lists the volumes a computer could keep online with a **stable identity** (macOS volume UUID from `diskutil info -plist`; Windows volume GUID from `GetVolumeNameForVolumeMountPoint`), file system, bus (USB, Secure Digital, …), size and free space, and whether it is external. Plug-in and eject are noticed by polling every 2 s and comparing identities, so a drive that returns on a new letter or mount point is the same drive. FAT32 volumes are flagged "files under 4 GB only".
- **Key spike:** creates a node key exactly as the phone does (EC P-256; node ID = SHA-256 of the public key, 64 upper-case hex), keeps the private key in the OS secure store (macOS Keychain; Windows Credential Manager, DPAPI-protected per user) through `java-keyring`, reads it back, signs a relay-style challenge, verifies it and deletes the test entry.
- `Enablit --probe` / `--probe-out=<file>`: the same checks run headless on the **installed app's own runtime**, used by CI on both OSes.

## Results

| Check | macOS 27.2 arm64 (this Mac) | Windows x64 (CI) |
|---|---|---|
| Unit tests (`:desktop:test`, 7) | Pass | See CI run |
| Installer | `.dmg` **63 MB** (JDK bundled, jlinked) | See CI run |
| Packaged app launches, window renders | Yes (Graphite dark spike window) | n/a (CI has no viewer) |
| Probe on the packaged runtime | Pass | See CI run |
| Key store round trip | Pass, macOS Keychain, 0.2–2 s | See CI run |
| Drive list | Correct for the internal disk; macOS system volumes (Recovery, Preboot, VM…) filtered out | See CI run |
| External drive (USB pen drive, SD card) | **Not yet tested:** none was plugged in | Not testable on CI |

## Findings for later phases

1. **Packaging needs a Temurin JDK, not Homebrew's** (Compose refuses Homebrew's JDK for `jpackage`). CI uses `actions/setup-java` Temurin; locally set `ENABLIT_PACKAGING_JDK` to a Temurin 17 home.
2. **Installer size is ~63 MB**, below the 80–100 MB estimated. The runtime modules are listed in `desktop/build.gradle.kts`; EC keys need `jdk.crypto.ec`.
3. **Keychain access is tied to code signing (DT3, DT8).** An unsigned app's Keychain items are bound to that exact binary; after an update macOS may ask "Enablit wants to use your confidential information". Signing (DT8) keeps the identity stable across updates. Decide in DT3 whether the beta stores the key in the Keychain or in a DPAPI/Keychain-wrapped file.
4. **External SSDs on Windows report as fixed drives.** `GetDriveType` says REMOVABLE only for pen drives and SD cards; USB SSDs and hard drives say FIXED, so the bus type (from the Storage module) is needed to call them external.
5. **Plain polling is enough to notice plug-in and eject** (2 s). DT2 may switch to OS notifications (DiskArbitration, `WM_DEVICECHANGE`) for instant updates.
6. **This Mac's Java can't download over IPv6** (Gradle and dependency downloads time out while `curl` works). `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true` fixes local builds; CI is unaffected.
7. **The repo folder is on a case-insensitive disk:** an untracked `Desktop/` folder already existed, so the module folder had to be renamed to lowercase `desktop/` before committing (Linux and Windows CI are case-sensitive).

## Still to check before DT0 is DONE

- A USB pen drive and an SD card plugged into this Mac: the list, the identity, FAT32/exFAT names and plug-in/eject events (owner to plug one in).
- Install the CI-built `.msi` on a real Windows PC and run it (no Windows machine here yet).
