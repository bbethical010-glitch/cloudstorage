# Other devices in the app (2026-12-24, branch `feat/other-devices`)

The phone app opens the files of another device with Enablit, a computer or a phone, in its own Files tab. Before, a scanned code led to the web console in the browser (PR #57).
Approved mock-up: device bar over the files, "Choose a device", "Sign in", item menu, "Can't reach Laptop".

## What it does (step 1)

- **Adding:** the bar over the files, or More, then Your other devices. Scan the code the other device shows, or paste its link. Then its own username and password. "Open it in the browser instead" stays on the sign-in page.
- **Files there:** open folders, search in the open folder, look at photos, PDFs, texts, songs and videos, save to this phone, add files from it, new folder, rename, move to another folder, move to that device's Bin.
  Only what the sign-in there may do is offered; the other device checks every request anyway.
- **It works without a drive on this phone** and while this phone's own cloud is off.

## How it works

- Everything goes over the online service, with the same requests as the web console: `node-core/.../OtherCloud.kt`. No new server code, no new permission, no direct connection. The old direct-connection screen is gone;
  `P2PClientService` stays in the code and nothing opens it.
- `OtherDevices.kt`: the list of devices in the app's private files (`other-devices-v1.json`). **The password is never kept.** The sign-in is sealed with a Keystore key of its own, bound to the device and the online address.
- `OtherDevicesModel.kt`: which device is open, one `NativeFilesController` for each, signing in, coming back after it was away. `FilesPlace.kt`: where a preview reads from, the phone's drive or another device.
  `DeviceTransfers.kt`: saving and sending. `ui_v2/devices/DeviceViews.kt`: the screens.
- A change is never sent twice. When its answer gets lost, the folder is read to see how it ended.
- A saved file counts only when whole. Until then it is hidden from other apps, and it is thrown away when it breaks off.
- Photos and PDFs looked at are kept in the cache, 200 MB at most, and leave with the device. Files over 100 MB are saved instead of shown.
- An old sign-in that is refused never ends a newer one.

## Limits

- A sign-in lasts 24 hours, as in the web console. Then the app asks for the password again.
- Pictures in the list: from phones; computers don't make small pictures yet, so their files show icons.
- Scanning a page stays on "This phone"; other devices have "Add files".
- Whole folders can't be saved yet, and there is no selecting of several files.
- Saving goes on when the screen is left. With this phone's own cloud off, Android may end the app and the transfer with it.
- Before Android 10 the person chooses the place for each file; from Android 10 it is Downloads.

## Next, each drawn first

2. Favourites, recent files, Bin and share links of the other device. 3. People and activity, for its owner. 4. Copying straight between devices.

## Tests

- `desktop/.../OtherCloudTest`: the real computer cloud through the real relay. `node-core/.../OtherCloudAnswersTest`: odd answers.
- `app/.../OtherDevicesModelTest`: two devices with the same path, ended sign-ins, going away and coming back, saving whole or not at all, a full phone. `OtherDevicesScreensTest` (with `-PgraphiteShots`): the screens and what they offer.
- On real devices: [ledger](DEVICE_TEST_LEDGER.md).
