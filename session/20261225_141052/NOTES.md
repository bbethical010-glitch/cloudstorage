# Two unreliable desktop tests (branch `fix/desktop-unreliable-tests`)

Asked for: find why `ComputerNodeTest.anotherFolderGoesOnlineInItsPlace` once waited for ever and why `AppModelTest` "the record can be deleted…" sometimes fails, and fix both. No commit without the owner's word.

## The check-in test: solved
`CheckIns.startAgain()` removed the "deleted" mark outside the lock that lets one check-in through at a time. A regular check-in that was due came in between, and then "turned on again" was sent as well.
Harmless (the same record, twice), but pointless. It is one locked step now. `CheckInsTest` fails on the old code in its first round. `AppModelTest` now looks for the messages it needs; "nothing is sent while the record is deleted" is still an exact count.
The later count of five failed only because of that extra message: after "new link" the regular check-in and the one for the new address can come in either order, and whichever is second is skipped as too soon.

## Found while repeating: another program on the test relay's port. Solved
Once in the repeats, `AppModelTest` waited 30 s for a relay whose log said that it was running. Another program was listening on the same port, on 127.0.0.1 only. The relay listens on every address; a Mac allows both and gives requests for 127.0.0.1 to the other program (tried with two listeners).
`LocalRelay` (test code) now notices exactly this and takes another port; tried by taking two of its ports on purpose. A relay that doesn't answer for any other reason still fails the test.
The app is not concerned: it listens on 127.0.0.1 itself, and a second listener there is refused. This is not the hang below either: there, one process held both ends of the connection (60284 and 60288), so the request did reach the node.

## The hang: cause NOT found
What the thread dump of the process that hung (2026-12-25 00:40) shows:
- The thread of the hung sign-in had used 19 ms of processor time. A sign-in that works uses at least 125 ms there, for the password check. So it stopped before that, and the only place to wait before it is reading the request's small body.
  That is Ktor 2.2.4 under `node-core`, which **the phone uses too**. It is not the sign-in logic, and nothing points at the change of folder itself; but the only sighting was right after one, so that isn't ruled out.
- No thread was blocked and the workers were idle: something waited for a wake-up that never came.
- The process was odd from its first seconds: about ten of its relay tunnels connected only at the second try, 31 s later, and each left an OkHttp thread parked in `OkHttpWebsocketSession.onMessage`. Healthy processes show neither.
  Both could be one lost wake-up in a kotlinx coroutines channel. That is a guess.

Tried without seeing it again: the same steps about 160 times, 30 of them in a new process each; about 1.8 million small POST requests, also with one to three processors and without the compiler; `AppModelTest`, `OtherCloudTest` and `ScreensTest` before the test that hung, but not the exact order of that run (`AppModelTest`, `LicencesTest`, `ScreensTest`, `DrivesTest`, `ComputerNodeTest`);
81 tunnels in 27 new processes; the opening app tests before it, in 8 new processes. Ruled out on the way: leftover buffers and lost processor permits.
Runs at background priority on a very busy Mac were slow and failed for that; they say nothing either way.

So it isn't shown to be a test-only matter. If it happens to a person, at least that request gets no answer until the browser gives up; whether later ones do is unknown.
**On the phone** the same server code reads requests, so the same could happen there. It has not been seen there.

Changed: requests in these tests have a limit of 60 s, and `ComputerNodeTest` then reports whether the same request is answered the second time, the log and every thread.

## Checks
On the final code (2026-12-25): `:desktop:test --rerun` 130 tests, 1 skipped (`FileStoreTest`, not for this system), 0 failed. In four processes side by side: `AppModelTest` 4 times, `ComputerNodeTest` 10 times,
the record test alone 24 times, `anotherFolderGoesOnlineInItsPlace` alone 24 times, `CheckInsTest` (150 rounds each) 6 times: 0 failed. The hang was rare, so this doesn't prove it gone.

## Open
- The cause of the hang. When a test reports it, the report tells whether one request was lost or the server stopped answering. It may still not show where the coroutine waits: a thread dump can't.
- Ktor 2.2.4 is old. The change log of 2.2.5–2.3.13 names no such hang, so an update is not known to help; it would touch phone and computer alike.
