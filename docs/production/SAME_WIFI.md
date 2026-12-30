# Same Wi-Fi (2026-12-28, branch `feature/same-wifi-and-tabs`)

Owner request: two people on the same Wi-Fi connect their devices, on the phone and on computers. Drawn first
([mockup](../design/redesign/v2/same-wifi-sharing.html)), approved, then built. It works without internet and without the relay.

## What people see

- **Phone:** Sharing → Same Wi-Fi; also on Home under Other devices, and in Your other devices. **Computer:** the same list in Other devices.
- "Others can find this phone" is **off at first**. On, the page shows this phone's code and who else is there.
- A new device leads to its sign-in page with its code. The person compares it with the code on the other screen, then signs in
  with a name and password of that cloud, as anywhere else. A device that is signed in already opens with one tap.

## How it works (all in `:node-core`, for both apps)

| Part | What it does |
|---|---|
| `SameWifi` | One for each app. Opens the door only while the owner allows it **and** the cloud is on; looks for others on its own |
| `WifiRadio` | Finding each other, by the system: `PhoneRadio` (Android's NSD), `ComputerRadio` (the library JmDNS). DNS-SD, `_enablit._tcp` |
| `WifiNotice` | What is said aloud: the device's id and whether it is a phone or a computer. Never its name or its owner's |
| `WifiDoor` | A small TLS entrance on a free port. It passes to the app's own server what the relay may pass (`LocalForwardingPolicy`), nothing else |
| `WifiIdentity` | How the other end is recognised, and the code people compare |
| `Neighbours`, `NearCall`, `NearWay` | Who is there now, and requests and files that go there instead of the relay |

- **Knowing each other.** An id is the fingerprint of a device's public key. The door makes a TLS key at every start and signs it with the
  device's key; the certificate carries that proof. Whoever expects an id checks it alone. The text that is signed has a purpose of its own
  (`NodeSigner.signWifiKey`), so it can't be used for the relay or the control service.
- **The code** is 60 bits of the id. It protects the first sign-in: anybody on a Wi-Fi can announce a device, but not one with this code.
- **Who may do what** is decided where it always is: `NodeAuthorization`, with a sign-in. Nothing is open because it is near.
- **Only the same network.** The door refuses callers from another subnet, so not over mobile data. Wrong passwords count against the caller's address.
- **It is a route, not another device.** `OtherCloud` asks the device itself when it is near, and the online service when it isn't. A file goes on
  over the other way when the Wi-Fi goes. A change that may have arrived is never sent twice.
- The phone ties these connections to the Wi-Fi's network: on a Wi-Fi without internet, Android would send them over mobile data.
- The bytes count as direct in Activity's totals (`DataRoute.DIRECT`).

## Without internet

- The cloud **stays on** when the online service can't be reached. The computer used to turn it off again after 90 seconds, and the Wi-Fi
  door went with it. Now it waits 15 seconds (`AppModel.aloneMs`), goes on to Home and keeps trying. Only a computer without any network waits.
- Home says what still works: "Only on your Wi-Fi" when others may find this device, and otherwise that they could, with the way to the switch.
  On the phone the same is in the notice about the connection (`problemNearby`).

## Looking at a file

- A file that is only looked at is asked for with `looking=true` on `/api/file-content`. The device it is on lists it in its history as opened, and not
  among its transfers, whichever way it goes. An older app there ignores the mark and still lists it.
- Small pictures: `OtherCloud.picture` asks the device itself, once for each connection, whether it makes any. An older app would send the whole file.
- A computer makes them of photos, films, PDFs (`PdfCover`: the first page, up to 40 MB) and songs (the cover inside), as the phone does.

## Limits

- A browser can't use it: it would not trust the certificate. It is for the apps.
- Some public and guest Wi-Fi keeps devices apart. The page says so.
- Playing a video or song from another device without saving it first still goes through the online service (`FilesPlace.media`), so without
  internet it has to be saved first.
- Invitations are links, so a new person still needs internet once, or the name and password told in person.
- Windows can ask whether Enablit may use the network, and macOS whether it may find devices on it. Without a yes nobody is found.

## Tests

`SameWifiTest` (node-core: the proof, forged ids, smuggled requests, a device that leaves in the middle, the switch), `OtherDevicesTest` (computer),
`OtherDevicesModelTest` (phone), `ComputerRadioTest` with `ENABLIT_TEST_WIFI=1` on a real network. Two real devices: X1 to X6 in the [ledger](DEVICE_TEST_LEDGER.md).
