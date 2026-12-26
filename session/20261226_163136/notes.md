# A crash on switching off, and links that stayed away (2026-12-26, branch `fix/direct-close-crash`)

**Asked:** "Fix both first", after GitHub's Mac check failed twice on PR 79 (tests of the relay only).

**What was wrong**
1. **The app could end by itself.** `DirectPeers.destroy()` closed the WebRTC library while another thread was still making a connection; the next call used freed memory (SIGSEGV). Brought about here within 31 tries. GitHub's own crash was in the same library; its exact call is not known, because the report stayed on that machine.
2. **A dead link was handed out again.** A link stops taking data a moment before it says that it is closed. All three attempts went to it within a millisecond, the only request for a new link got the old one back, and the relay sent all the rest (52 of 60 MB in the test). The same happened when the one attempt for a new link failed.
3. **The test waited 10 seconds for every piece**, so with fault 2 it seemed to hang. GitHub's hang fits this; it was not caught in the act (0 of 5 runs here with the original code).

**First thought, and wrong:** that sending while closing is the crash (1777 rounds without one), and that the hanging test was only the test's fault.

**Decided**
- `Gate` instead of a plain lock: a plain lock would make the library's own thread wait for a thread that waits for it.
- The order in which `DirectPeers` stops downloads and closes stays as it was; the gate makes it safe, and changing it could turn "stopped" into "failed" in Activity.
- CI prints the report of a native crash, so the next one says where it was.

**Each test fails without its part of the change**
- `DirectClosingTest`: on the old engine each of the two ends the process with SIGSEGV, run alone.
- `DirectPeersClosingTest`: the library is closed before the connection that is being made.
- `DirectWayTest`, "a link that takes no more…": 6 of 6 runs fail; "a new link that fails…": fails.

**Checked on a Mac**
- App 600, node-core 80, relay 105, desktop 180 tests, none failed, 2 skipped (Windows only); debug and release APK and bundle, both lints, `check:artifacts`, `tokens:check`, `check_secrets.py`.
- On a busy computer: about 6,800 times switched off while connecting and 200 times while sending, no crash and nothing stuck.
- The three link tests side by side: 15, 27 and 27 runs, none failed. One of them had a race of its own at first (it let links through again before the refused one was refused); shown with a slower offer, then corrected.

**Not checked:** two real computers, a phone with the shared part of the change.
