# The build on `main` after PR 80 and PR 81

- PR 80 and PR 81 were merged six minutes apart (`124e543b`). Everything on `main` passed except `build`: `HostRoutesContractTest.everyAnswerMatchesTheRecording`, 1 of 607 app tests.
- Cause: a download is written into the history after its last byte has gone out. The test asked for the next thing at once, so two entries could swap. Not a fault in the app, and neither pull request changed it.
- Shown with a temporary `delay(100)` before the entry is written for share downloads: the old test failed 2 of 2, the new one passed 2 of 2. Without the delay the old test passed 7 of 7 here, five of them on a busy computer.
- GitHub's log doesn't print the difference, so that its failure was this one is likely, not seen.
- Fix: after each request the test waits until the node has finished it (`NodeActivity.tracker`). No app code changed. The class passes 4 of 4.
- Two worktrees can't run this test at the same time: both need port 8080. Then it is skipped, or says "The node did not start".
- The "Zeabur" check has failed on `main` since at least PR 67. Nothing in the repository mentions it.
