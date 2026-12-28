# Five faults from the state-machine scan

Branch `fix/state-machines-first-five`, from `main` (`fe337fc0f`). Owner request, 2026-12-28: "Fix the first five". That also was the yes for the two ask-first areas they touch:
the phone's drive access and the check behind shared links. Tunnel, relay, foreground service, manifest and accounts are unchanged.

| Fault | Now | Where |
|---|---|---|
| A deleted file could be in no folder and on no list | It is written down before it moves, and the list is on the disk before it replaces the old one. A move whose answer got lost no longer erases the file. A full Bin says so and deletes nothing (`BIN_FULL`) | `BinStore`, `SafBinStorage` |
| The phone didn't notice the drive being pulled out or put back | One state for server, notification and screens. "Gone" only when Android doesn't list the drive as mounted **and** its files don't answer. The cloud stays on, says `DRIVE_UNPLUGGED`, and goes on by itself; links answer 503 instead of "ended" | `PhoneDrive`, `SafHostStorage`, `ServerService`, `MainActivity` |
| Uploads left halfway were never removed | Removed with their parts once nothing arrived for 24 hours, which is as long as a sign-in lasts, so nobody could go on with them. At the start, every 6 hours, and when the list is full. Ones that need a look stay | `VerifiedUploadStore.forgetAbandoned` |
| The console's direct connection didn't come back after its signalling socket was lost | The socket is opened again: 1 s, then longer up to 30 s, 5 minutes for a page in the background after that; at once when the network is back or the page is looked at. A direct link that works is never touched | `useWebRTC.ts` |
| A link with a password cut downloads after 15 minutes | A download that was let in may finish. Unlocking still lasts 15 minutes for everything new. A stopped or ended link, a new owner or another drive still cut it | `PublicShareAccess.mayGoOn`, `NodeShareRoutes`, `ShareLandingPageV2` |

## Good to know

- `public-share.spec.ts` tests the old share page, not the live one. The test here has its own fixture (`share-page-fixture.tsx`). Another branch (`claude/exciting-kapitsa-ab06d0`) moves the old tests over
  and adds uploading to the same page: expect a small conflict in `ShareLandingPageV2.tsx`.
- The Bin of an unplugged drive is not cleaned up until the drive is back.
- If the drive is pulled out in the very moment of a delete, the Bin can list a file that is still in its folder. "Put back" then fails; erasing the entry removes only the entry, never the file.

## Not tried

A real phone with a real pen drive, a laptop that really sleeps, a download longer than 15 minutes: Y1 to Y6 in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).

## Checks

On a Mac, 2026-12-28, on the final code:

- App 671, node-core 114, relay 105: all pass. Desktop 219, 3 of them skipped as they don't apply on this machine.
- Browser suite: 448 pass. Both typechecks, lint, debug and release builds, artifact check: pass.
- In one run with all modules testing at the same time, `OtherDevicesModelTest` failed once with `BindException`: its fake server picks a free port, lets go of it and opens it again, and
  another suite can take it in between. The whole app suite passed when run alone.
- The new test for the share page fails with the old page.
