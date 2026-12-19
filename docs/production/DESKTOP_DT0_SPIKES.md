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
| Unit tests (`:desktop:test`) | Pass (9) | Pass (7, run 50442063747) |
| Installer | `.dmg` **63 MB** (JDK bundled, jlinked) | `.msi` builds; size not measured yet (the run stopped at the probe step) |
| Packaged app launches, window renders | Yes (Graphite dark spike window) | n/a (CI has no viewer) |
| Probe on the packaged runtime | Pass | **Not run yet:** the CI step looked for an unpacked app that `packageMsi` doesn't leave. The step now installs the `.msi` and probes the installed app |
| Key store round trip | Pass, macOS Keychain, 0.2–2 s | Not run yet (same step) |
| Drive list | Correct for the internal disk; macOS system volumes (Recovery, Preboot, VM…) and opened disk images filtered out | Not run yet (same step) |
| External drive: USB pen drive | Pass, see below | Not testable on CI |
| External drive: SD card | **Not yet tested** | Not testable on CI |

## Pen drive test (macOS, 2026-12-19)

A 32 GB SanDisk Cruzer Blade, FAT32, no label (macOS calls it "NO NAME"), with the packaged app running.

| Check | Result |
|---|---|
| Listed as external, USB, FAT32, 31.0 of 32.0 GB free, "files under 4 GB only" | Pass |
| Unmount and remount | Both noticed within about 3 s; same identity afterwards |
| Back on another path: a second volume called "NO NAME" was mounted first, so the pen drive came back at `/Volumes/NO NAME 1` | Same identity; the two same-named volumes are told apart |
| exFAT name | Reported as "ExFAT", no 4 GB limit (a small exFAT test image, not a real drive) |
| Opened disk image (`.dmg`) | **Bug found and fixed:** it was listed as an external drive. Now left out |

The drive was unmounted by command, not pulled out by hand. Nothing was written to it.

## Findings for later phases

1. **Packaging needs a Temurin JDK, not Homebrew's** (Compose refuses Homebrew's JDK for `jpackage`). CI uses `actions/setup-java` Temurin; locally set `ENABLIT_PACKAGING_JDK` to a Temurin 17 home.
2. **Installer size is ~63 MB**, below the 80–100 MB estimated. The runtime modules are listed in `desktop/build.gradle.kts`; EC keys need `jdk.crypto.ec`.
3. **Keychain access is tied to code signing (DT3, DT8).** An unsigned app's Keychain items are bound to that exact binary; after an update macOS may ask "Enablit wants to use your confidential information". Signing (DT8) keeps the identity stable across updates. Decide in DT3 whether the beta stores the key in the Keychain or in a DPAPI/Keychain-wrapped file.
4. **External SSDs on Windows report as fixed drives.** `GetDriveType` says REMOVABLE only for pen drives and SD cards; USB SSDs and hard drives say FIXED, so the bus type (from the Storage module) is needed to call them external.
5. **Plain polling is enough to notice plug-in and eject** (2 s). DT2 may switch to OS notifications (DiskArbitration, `WM_DEVICECHANGE`) for instant updates.
6. **This Mac's Java can't download over IPv6** (Gradle and dependency downloads time out while `curl` works). `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true` fixes local builds; CI is unaffected.
7. **The repo folder is on a case-insensitive disk:** an untracked `Desktop/` folder already existed, so the module folder had to be renamed to lowercase `desktop/` before committing (Linux and Windows CI are case-sensitive).
8. **Drive names aren't unique.** Unlabelled FAT drives are all "NO NAME", so DT2 must show size or bus next to the name and never key anything on the name or path.

## Still to check before DT0 is DONE

- An SD card in this Mac, and pulling the pen drive out by hand while the app is open.
- A green Windows CI run: install the `.msi`, probe the installed app, record its size.
- Install the CI-built `.msi` on a real Windows PC and run it (no Windows machine here yet).
