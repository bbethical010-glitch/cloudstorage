# The same Wi-Fi test on GitHub (branch `fix/same-wifi-test`)

- `OtherDevicesModelTest.aDeviceOnThisWifiIsMetAndComparedOnce` failed in GitHub's builds since pull request 94, and passed on the Mac.
- **Cause:** on Linux, Robolectric encrypts with Conscrypt 2.5.2, which reads a private part of `java.net.InetAddress`. Java 17 refuses
  that (`InaccessibleObjectException`), so every handshake failed. On a Mac with an Apple chip Robolectric leaves Conscrypt off.
  Phones have their own Conscrypt and don't go this way: the app itself had no fault.
- **Fix:** `--add-opens=java.base/java.net=ALL-UNNAMED` for the app's unit tests, in `app/build.gradle.kts`.
- **Evidence:** a temporary probe on GitHub showed the error (run 52797320409), and with the fix both the handshake and the test passed (run 52798232316).
