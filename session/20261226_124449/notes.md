# A forgotten password needs a proof (2026-12-26, branch `feat/password-proof`)

**Asked:** the owner chose "Ask for more proof" for setting a new Enablit password without the old one.

**Decided**
- The system asks, not Enablit: Touch ID, Apple Watch or the Mac's password; Windows Hello or the Windows password. There is no email address or phone number of the owner that a code could go to.
- A computer account without a password is refused. Counting it as a yes would bring the old behaviour back.
- The question comes after the new password was typed and before anything changes, so the cloud stays on while the system waits.
- Not changed: inviting someone in the window asks for nothing more. Told to the owner.
- Computer app 1.0.6; the phone app stays 1.0.5, nothing in it changed.

**Checked on a Mac**
- App 600, node-core 79, relay 105, desktop 176 tests, none failed, 2 skipped (Windows only). After one more change of words: the tests of the password, the owner check and the screens again.
- The real call to macOS, with asking not allowed: it answered -1004 ("not interactive"), so the way to the system and back works.
- `ask-new-password` drawn in light and dark.

**Not checked:** a yes given by a person, on either system (F9, F10). In CI, Windows signs in a test account through the same calls and has to see that it isn't the owner.

**What GitHub's Windows machine found (first run)**
- `GetTokenInformation` was given the size of the structure instead of the room behind it, so Windows never said whose sign-in it was. On a real PC the check would always have failed, with a report. Corrected.
- The test's right password was refused (1326) because the account's name came without the computer's. The test now gives both.
