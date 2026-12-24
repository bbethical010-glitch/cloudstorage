# Android 16 as the target (API 36)

Google Play takes no new app and no update below target API 36 since 31 August 2026
([Google's page](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en)). The app keeps running on Android 8 and later (`minSdk 26`).

## What changed

| | Before | Now |
|---|---|---|
| `compileSdk`, `targetSdk` | 35 | 36 |
| Android Gradle Plugin | 8.6.1 | 8.9.1, the oldest that supports API 36 |
| Gradle wrapper, shared with `:relay`, `:node-core`, `:desktop` and the relay's Docker image | 8.7 | 8.11.1, the oldest that plugin takes |
| `android:enableOnBackInvokedCallback` | not set | `false` |
| SDK platform on GitHub's machines | 35 | 36 (the emulator there stays on Android 14) |

Kotlin, Compose and all other libraries are the same as before.

## Back: the one thing that would have broken

For apps that target API 36, Android 16 no longer sends the Back key. Screens and dialogs here use `BackHandler`, which knows the new way. Menus
(`GMenu`, `DropdownMenu`) and bottom sheets (`GBottomSheet`) come from Compose UI 1.5.3 and Material 3 1.1.2, whose windows listen for the key only.
Back on an open menu would have gone past it.

`enableOnBackInvokedCallback="false"` keeps the key, and with it everything as it was. Google calls this switch temporary. **Remove it only together with a
Compose version whose menus and sheets take the new callback**, and try both on Android 16. `PermissionAndPrivacyPolicyTest` guards it until then.
What people miss meanwhile: the preview of the previous screen while swiping back.

## Google's other changes, checked against the code

| Change | Here |
|---|---|
| Edge to edge can't be switched off | Was never switched off; already in force with target 35 |
| Fixed orientation and size are ignored on tablets | Only the QR scanner fixes its orientation; it can now turn on a tablet. To be looked at |
| `scheduleAtFixedRate` runs only one missed turn | Not used |
| Body sensors, Bluetooth bonds, `MediaStore.getVersion` | Not used |
| Safer intents, local network permission | Not in force for target 36. **Android 17 as the target** will need the local network permission for the phone's own Wi-Fi page: a manifest permission, so the owner decides |
| Time limits for background jobs beside a foreground service | In force on Android 16 whatever the target, so nothing new; folder sync runs as such a job |
| 16 KB pages, themed icon | Already done |

Service types, `BootReceiver` and permissions are unchanged.

## Not tried yet

Nothing on a computer or on GitHub runs the app on Android 16. The phone checks are in the [ledger](DEVICE_TEST_LEDGER.md), "2026-12-24, Android 16 as the target".
