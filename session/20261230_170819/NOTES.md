# Uploads from the browser go straight to the device (2026-12-30)

Step 3 of [DIRECT_FIRST](../../docs/production/DIRECT_FIRST.md), at the owner's request: save the relay's traffic. Branch `fix/wifi-offline-and-previews`.

- **Only the web console changed what it does.** (`DirectPeers.kt` got a corrected comment, `DirectCheck.kt` a helper for a test.) Phone and computer apps from 1.0.4 on already take parts over a direct link. It works for them once the relay serves this console.
- **Found on the way:** the page's greeting to the app was never sent, because it waited for an "open" that had already happened. It is sent now, without a piece size, so downloads keep theirs.
- **New limit:** a file over 64 MB must start on the direct link; before, the page sent it through Render.

## Evidence

- `direct-uploads.spec.ts` (12 cases): direct alone, small and empty files, a break in the middle of a part while the relay is away too, a silent link, a slow drive, refusals, cancel, waiting for the link, an older app, a large file that ends over the relay, one break with three files on their way, a large file chosen while the link is gone for a moment.
- `DirectDownloadTest.aBrowserSendsAFileWithoutTheRelay`: the page's frames into a real computer's cloud through the real relay.
- The built page in Chrome, signed in, with a real computer's cloud on the same Mac: 80 MB and 3 KB sent, hashes equal, 80,005,655 bytes direct and 12,631 over the relay.
- Suites: node-core 118, computer 226 (3 skipped), relay 109, phone app 672, browser 465; none failed.

## Not known

- A phone as the receiver, two networks, TURN, Safari and Firefox: V1 to V6 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
- Files chosen while offline still use the relay.
