# DT3: the computer's key, accounts and settings

Plan: [DESKTOP_PLAN.md](DESKTOP_PLAN.md) §3–4. Branch `feature/desktop-dt3`, 2026-12-23. Merged in PR #50.
**Proven in CI (`7e946434`):** all tests and the installed app's key on macOS and Windows; on Windows a second account got a copy of the key and was refused.
**Not done yet:** the same on a Mac. There the check asked in a window nobody could answer and was cut off, which proves nothing either way. It now asks without a window
(`desktop/ci/keychain_read.c`) and has not run: since 2026-12-23 GitHub starts no jobs for this repository because of a payment or spending limit. The app's screens for all this are DT4.

## How it works

| File (`desktop/.../secrets/`) | What |
|---|---|
| `ComputerData.kt` | Everything Enablit keeps on the computer; one running Enablit per computer account; new address; forget this computer |
| `ComputerKeyVault.kt` | The node's key (EC P-256, as on the phone) behind `NodeKeyVault`, and when a new one may be made |
| `SystemSecrets.kt` | Where the key lies: an item in the macOS login Keychain, or a file encrypted by Windows (DPAPI, current user) |
| `FileStore.kt`, `PrivateFiles.kt` | Accounts and settings as private JSON files, saved whole or not at all |
| `KeyCheck.kt` | The check `Enablit --probe` runs, under names of its own |

Data folder: `~/Library/Application Support/Enablit`, `%LOCALAPPDATA%\Enablit Data` (not `…\Enablit`, where the installer may put the program).

- **A key is only made when the system is certain that there is none.** A locked Keychain, a "Deny", a damaged or missing key are errors
  (`KeyUnavailable`), because a new key is a new address and every link and phone would lose this computer. The address is noted in the settings, so
  a key that disappears is noticed. The way back is the owner's decision: `newAddress()`.
- **The key is read once** and kept in memory. macOS could otherwise ask at every signature.
- **Accounts** use `NodeSecurity` unchanged: the same KDF, parameters and salts as the phone. The two stores have the same names as on the phone.
- **A damaged store stays as it is** and is reported (`StoreDamaged`), never read as "no account yet". `commit()` returns true only when it is on the disk.
- **Forget this computer** stops hosting first, then deletes the key, accounts, sessions, links, settings and unfinished uploads, never files on the
  drive. If a part fails the rest still goes and `ForgetIncomplete` says so.
- **What a crash leaves behind** (`.*.new` files, which may hold accounts) is deleted at the next start and when forgetting. Deleting never goes into a
  link or a Windows junction.

## Decisions

- **The key itself in the Keychain, not a file with a key in the Keychain:** both would bring the same question after an update, so the file adds
  nothing. Until Enablit is signed (DT8), macOS asks once after each update whether Enablit may use its item; "Always Allow" settles it.
- **Direct calls instead of `java-keyring`** (removed): it reports "there is none" and "you may not have it" as the same error.
- **What this does not stop:** a program running as the same user, or an administrator who changes the system. The key is in memory while Enablit
  runs; Android Keystore never hands it out. The accounts file is protected by file permissions and holds no password, only its hash.

## Tests

- `RealRelayTest`: the real relay as a program of its own, this system's real key store, the real tunnel client. The relay reports the node online;
  the same address after closing and opening; another after `newAddress()`. No file in the data folder holds the private key in any form.
- `ComputerDataTest`, `FileStoreTest`: refused, missing, damaged and swapped keys, a crash between two saves, damaged stores, failed saves.
- `desktop.yml`: on both systems the installed app makes a key, and a second computer account gets a copy of it that it may read as a file. The
  owner's account must open it and the second must be refused by the encryption: a missing file, a missing item or a timeout counts as a failure.

## For DT4

- Open `ComputerData` once at the start, off the window's thread, and get the key before going online: macOS may be showing its question.
- Texts for `KeyUnavailable` (three reasons), `StoreDamaged`, `AlreadyRunning`, `ForgetIncomplete`.
- Before forgetting, let the drive storage remove the hidden files of unfinished uploads while the drive is in; the list of them goes with the rest.
- `forget()` and `newAddress()` take the function that stops hosting. Tell the owner that old links stop working.
