# Other devices in the app (2026-12-24, branch `feat/other-devices`)

The phone app opens the files of another device with Enablit, a computer or a phone, in its own Files tab. Before, a scanned code led to the web console in the browser (PR #57).
Approved mock-up: device bar over the files, "Choose a device", "Sign in", item menu, "Can't reach Laptop".

## Connecting starts on Home (2026-12-27, branch `feat/connect-and-previews`)

Owner report: connecting to someone else's device was too hard to find and took too many steps. Now, on the phone and on the computer:

- **Home** has "Other devices": the devices with their state, one tap from their files, and "Connect to a device". The places in Files and More stay.
- **Inviting** makes one message with the link, the person's name and what to do. The password is never in it; the owner sees it once and tells it separately. The phone now makes a sign-in for the person, as the computer did.
  Before, the phone sent a link that only the owner could use, with a choice of how long it lasts; that choice is gone. People stay until they are removed under Sharing.
- **Connecting:** paste the whole message. The app finds the link and the name in it and asks only for the password. A link alone works too, in every form Enablit shows one.
- `node-core/.../Invitation.kt` writes and reads the message, one copy for both apps; `EasyPassword.kt` makes the password.

## Names, and staying connected (2026-12-27, branch `feat/look-around-and-names`)

Owner request: people name their devices, and a connection doesn't end because one's own cloud is off.

- **A name for the own device:** on the phone under More ("This phone's name") and on Your other devices; on the computer under More and Settings ("Name of this computer"). At most 40 characters. `node-core/.../DeviceName.kt` keeps it with the accounts.
- **Nothing is sent until the owner sets it**, because a system's own device name often holds the person's full name. Only someone who signed in learns it: `deviceName` in `GET /api/storage`. It is not in the public status, the log or a report. The web console shows it in the bar at the top and, on a phone-sized window, with the drive under Transfers.
- **Which name wins:** the one the person here gave the device. Without one, the owner's name for it, and a new name arrives when Home looks who is online (at most every five minutes) or its files are opened. Renaming a device here changes nothing on it.
- **The own cloud may be off**, on the phone and now on the computer too: browse, save, send, rename and so on. The other device's cloud must be on. On the computer, turning off asks only about files of the own cloud; copies to and from other devices go on, and quitting asks about those.

## What it does (step 1)

- **Adding:** Home, the bar over the files, or More, then Your other devices. Scan the code the other device shows, or paste its link. Then its own username and password. "Open it in the browser instead" stays on the sign-in page.
- **Files there:** open folders, search in the open folder, look at photos, PDFs, texts, songs and videos, save to this phone, add files from it, new folder, rename, move to another folder, move to that device's Bin.
  Only what the sign-in there may do is offered; the other device checks every request anyway.
- **It works without a drive on this phone** and while this phone's own cloud is off.

## How it works

- Everything goes over the online service, with the same requests as the web console: `node-core/.../OtherCloud.kt`. No new server code, no new permission, no direct connection yet. The old direct-connection screen is gone;
  `P2PClientService` was removed on 2026-12-29, with its `dataSync` permission: nothing opened it.
- `node-core/.../OtherDeviceStore.kt` (`app/.../OtherDevices.kt` brings the Keystore): the list of devices in the app's private files (`other-devices-v1.json`). **The password is never kept.** The sign-in is sealed with a Keystore key of its own, bound to the device and the online address.
- `OtherDevicesModel.kt`: which device is open, one `NativeFilesController` for each, signing in, coming back after it was away. `FilesPlace.kt`: where a preview reads from, the phone's drive or another device.
  `node-core/.../DeviceTransfers.kt`: saving and sending (`app/.../PhoneSavedFiles.kt`: where to on the phone). `ui_v2/devices/DeviceViews.kt`: the screens.
- A change is never sent twice. When its answer gets lost, the folder is read to see how it ended.
- A saved file counts only when whole. Until then it is hidden from other apps, and it is thrown away when it breaks off.
- Photos and PDFs looked at are kept in the cache, 200 MB at most, and leave with the device. Files over 100 MB are saved instead of shown.
- An old sign-in that is refused never ends a newer one.

## On a computer (2026-12-26, branch `feat/computer-other-devices`)

Approved mock-up: a row "This computer, Laptop, Dad's phone, Connect to a device" at the top of Files, and a blue head over the files of another device.

- **Where it is:** Home and Files. Before the first device, Files has one button, "Open another device". Paste the link that "Copy link" gives on the other device, then its own name and password. A link looks the same for a phone and a computer, so the person names the device.
- **Files there:** open folders, search in the open folder, save to Downloads, send files and whole folders (button or drop), new folder, rename, move, move to that device's Bin. Only what the sign-in there may do is offered.
- `desktop/.../app/OtherDevices.kt`: what happens. `DevicePage.kt`, `DeviceDialogs.kt`: the screens. `host/InDownloads.kt`: a file is hidden (`.enablit-….part`) until it is whole, never replaces another one, and its name is made safe for this computer.
  `secrets/SlotTokenSeal.kt`: the sign-ins are sealed with a key of their own in Keychain or behind DPAPI, made at the first device. A key the system keeps back is an error and is never replaced.
- **Saved twice:** a file that is still in Downloads, same size, and unchanged there is marked "Saved here" and asked about.
- **Activity** shows saving and sending with speed and time left, "From Laptop" or "To Laptop"; files that wait are one row. The history says "You saved X from Laptop". While something moves, the computer stays awake; quitting asks, then stops it and removes what is half there.
- **It works while this computer's own drive is unplugged**, and since 2026-12-27 while its cloud is off.
- **Files go straight between the two devices**, and over the online service when that doesn't work: [DIRECT_FIRST](DIRECT_FIRST.md), step 5. Folder lists and changes always use the online service. Files over 64 MB need the direct connection to start.
- **Not yet:** saving a whole folder, opening a file without saving it, selecting several.

## Asking who is online ends (2026-12-28)

Without internet, or with the online service away, the list stayed on "Looking…" for good. Now asking ends after 8 seconds (15 while a device is being found), and a device that nobody could
say anything about reads "Couldn't check", with Try again and a report. It never reads "Not online" then: that isn't known. Devices on the same Wi-Fi are asked there: [SAME_WIFI](SAME_WIFI.md).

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
- `desktop/.../app/OtherDevicesTest`: this app, the real relay and a second computer's whole cloud: adding, saving, sending folders, the own drive unplugged, the other one off or without its drive, an ended sign-in, turning off halfway, removing the data. `InDownloadsTest`, `SlotTokenSealTest`, `ScreensTest` (`far-*`). `DirectWayTest`: the direct connection.
- On real devices: [ledger](DEVICE_TEST_LEDGER.md).
