# Fixes for what the phone test of the new layout found (branch `fix/phone-test-findings`)

Asked for: "Fix them" (the findings of the phone test of 2026-12-24), then "commit and open PR when the tests pass".

## Changed
- A download that changes its route is one entry in Activity and once in the history (`TransferTracker`, `FilePart`, `X-Enablit-Direct`). Why and how: [DIRECT_FIRST](../../docs/production/DIRECT_FIRST.md).
- "Didn't finish" shows three entries and "Show all".
- The newest files are there right after a start, from the last list of the same folder (`SavedIndex`), once the drive has answered.
- Rename and New folder open ready to type. Emptying the Bin is in the history (`BIN_EMPTY`).

## Checks
On the final code: see the pull request. `host-routes-contract.txt` was recorded again; the only difference is the new Bin event and the counts that go with it.

## Seen on the way
- Once, `ComputerNodeTest.anotherFolderGoesOnlineInItsPlace` waited for ever: the sign-in request right after a change of folder got no answer, no thread was blocked, both ends of the connection were open.
  Six further runs of the class passed. The cause is not known. This branch does not change signing in or the change of folder. The test's requests have no time limit, so it hangs instead of failing.
- Once, `AppModelTest` "the record can be deleted…" failed: it waits for exactly three messages to the service, but a regular check-in can come just before the one it waits for (the log shows both), and then there are four. Two further runs passed. Neither test nor the code behind it is changed here.

## Open
- Nothing of this has been tried on a phone; the checks are in the [ledger](../../docs/production/DEVICE_TEST_LEDGER.md).
- Stop on the phone ends only the direct request; the browser then takes the rest over the relay (read in the code, not tried). Needs a change in the console.
