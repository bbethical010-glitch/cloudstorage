# The rest of the list for computers

Items 7 to 12, 14 and 15 of the owner's list, on top of pull request 76. How it works: [DESKTOP_FILES](../../docs/production/DESKTOP_FILES.md).

- The server sorts before it cuts a page: the newest file can be the last by name. The window sorts nothing of its own drive itself.
- Favorites pointed at the old place after a rename or a move, on the phone too. They follow now.
- After a new password the owner's own name lost its capital letters in the list of people. It keeps them now, also with "Change my password".
- Item 13, the Public folder, is not built: only a list of names exists on the server, no page shows it, and nobody without a sign-in can open a file from it. The phone's switch has the same gap.
- Item 17, updates that install themselves, is not built: it needs signing.
- A review found that moving several files on another device stopped at the first name that was taken, and could not be tried again, because the first ones had already gone. Now the others go, and what stayed is said. The number in "40 files have finished" left out files too quick to be seen moving.
- PDFBox keeps its list of fonts in the home folder unless told otherwise. The app keeps it with its own data, the tests in their own folder.
- Pull request 76 failed on Windows in a test: it read a file that the running app has locked. The app was right, the test is corrected.

## Checks

- JVM tests: app 599, node-core 79, relay 105, desktop 173 (one runs on Windows only); none failed on the final code. An older test still said that computers make no small pictures; corrected.
- Browser suite 433 of 433. Debug and release APK, bundle, both lints, `check:artifacts`, `tokens:check`, `check_secrets.py`.
- Every new screen drawn in light and dark and looked at.
- On GitHub's Mac two tests of pull request 76 failed for their own reasons: one expected a second link that a fast machine had no time to make, one gave up when macOS first refused to let go of a disk image. Both wait now.
- `HostRoutesContractTest` failed once on GitHub, on a commit that changed no phone code, and passed twelve times here. Its report was not opened. The likely cause: it deletes two files in one request, and the Bin listed the older one first when both fell in the same millisecond. Shown with a clock that stands still, and corrected in `BinStore`: the last one deleted comes first.
- **Open:** on 2ade72ba the desktop tests hung on GitHub's Mac until the job's time was up, without saying where. The same tests passed there on the commit before and the one after, and here, also in one process as GitHub runs them. The cause is not known. Since then each test is named before it begins, and after 32 minutes the build writes down what every thread waits for.
- Not run: a message of the system from an installed app. This macOS (27.2) still has the part of the system that Java uses for them; whether one appears has to be seen (F5).
