# DT2: an external drive as the computer's host storage

Plan: [DESKTOP_PLAN.md](DESKTOP_PLAN.md) §3–4. Branch `feature/desktop-dt2`, 2026-12-23. The acceptance is met: the same tests pass on the macOS and
Windows CI runners (PR #47). Real hardware is deferred (see the ledger). The app's screens for all this are DT4.

## How it works

| File (`desktop/.../drives/`) | What |
|---|---|
| `Drives.kt` | Which drives are plugged in, each with its own identity; drives that did not answer are listed apart, never counted as gone |
| `HostedDrive.kt` | The owner's choice (`DriveChoice`: drive identity and folder), whether that drive is here, and the only way to its files (`place()`) |
| `DriveStorage.kt` | `HostStorage`, `OfflineStorage` (with `ShareStorage`) and `BinStorage` for a drive |
| `DriveHosting.kt` | Ties them together: watches for the drive, tidies up and indexes when it returns, ejects |
| `DriveEjector.kt` | macOS `diskutil eject`; Windows lock, dismount and eject |
| `DriveNames.kt`, `FileTypes.kt`, `DriveSearch.kt` | Names each system can hold, file types, search |

- **The same drive** is the one with the same volume identity: the volume UUID on macOS, the volume's serial number and format on Windows. The
  letter or path does not matter. A drive with no identity can't be chosen, and between two drives with one identity (a drive and its exact copy)
  Enablit never guesses.
- **Every access is checked.** Before a file is touched, the folder must still be on the volume that was checked (device and folder number on
  macOS, volume serial number on Windows), so a leftover folder or another drive under the same letter is never served or written to.
- **A pulled drive is an error, never an empty folder:** `503 DRIVE_UNPLUGGED`. Share links, uploads and the Bin belong to the drive's identity and
  go on when it returns. A half-written upload is a hidden file that is removed on the drive's return; the upload itself can be finished.
- **Eject** refuses new requests, lets the running change end (20 s at most), closes open files, then asks the system. If a program holds the
  drive it stays online. After an eject it stays offline until it has been taken out and put back.
- **Paths:** the real path of every file is compared with the asked one, so links, junctions, 8.3 names and other spellings lead nowhere. The
  computer's own folders (`System Volume Information`, `.Trashes`…) are never online. Erasing a folder never goes into a link.
- **Refused before anything is sent** (`StorageRefusal`, in node-core): `FILE_TOO_BIG_FOR_DRIVE` (FAT32, 4 GB), `DRIVE_FULL`,
  `NAME_NOT_ALLOWED_ON_DRIVE`, `NAME_DIFFERS_ONLY_IN_CASE`. The console explains each, and an unplugged drive (`ui/src/app/lib/driveProblems.ts`).

**On the phone** nothing changes: the new hooks have defaults that keep its answers, and `HostRoutesContractTest` passes without being recorded again.
One shared fix applies to both: an item put back from the Bin no longer stays listed there if the drive goes away while its empty folder is removed.

## Tests

- `StoragePolicyContract` (node-core test fixtures): one suite, 13 tests, run over SAF (`SafStoragePolicyTest`) and over a drive (`DriveStoragePolicyTest`).
- `RealVolumeTest`: the whole server on a real FAT32, exFAT and APFS volume (disk images) that is torn out while a file is being written and comes back at
  another path. On Windows the same with virtual disks and other letters; it needs administrator rights, so it runs only with `ENABLIT_VHD_TEST=1` (CI).
- `HostedDriveTest`, `DriveStorageTest`, `DrivesTest`: states, eject, swapped and copied drives, links and junctions, names, search.
- With the volume check or the real-path check switched off, these tests fail.

## Limits

- An upload is first kept whole on the computer's own disk, then written to the drive. A computer with little free space can't take a large file.
- On Windows, ejecting a USB SSD or hard disk ends with "released"; the owner still uses Safely Remove Hardware.
- Folders with more than 100,000 items can't be deleted or moved in one go (shared with the phone). Search covers 300,000 files.
- A name with a colon made by another Mac program on an APFS drive isn't listed (path rules, as on the phone).
- No small pictures on computers yet, and no folder sync (`NoFolderCopies`).
- The console still says "your phone" in its general messages (DT5).
