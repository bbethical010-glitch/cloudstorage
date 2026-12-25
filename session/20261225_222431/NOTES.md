# The fixes of PR #69 on a phone (branch `fix/new-folder-keyboard`)

Tested on the vivo I2221 (Android 16). Results: [ledger](../../docs/production/DEVICE_TEST_LEDGER.md), section "New layout of the phone app".

- Changed: `GTextField` asks for the keyboard once its window is in front. New folder opened without it.
- A blind tap of a test script turned the owner's cloud off for about two minutes; it was turned on again. Tap only what was found by name.
- CI of PR #69: `RelayStreamingTest` "sequence failure aborts the stream instead of silently completing" failed once with a `CancellationException`; the same test passed on `main` after the merge and on the Mac. Not looked into.
- A download that changes its route is one entry now: tried with the live relay. Found on the way and fixed: Activity showed "file-content" as the name of direct downloads, and Stop on the phone didn't stop them (`TransferTracker.wasStopped`, `DOWNLOAD_STOPPED`; the console changed too).
