# Activity on computers

Owner's list items 1, 2, 6, 16, after the two download fixes (PRs 73 and 74).

- `NodeFileRoutes.kt`: a whole file over the relay goes through `sendPart`, which gives it an entry. A failure halfway now drops the connection, as zips already did, instead of ending like a complete file.
- `Pace`: speed over whole seconds, each new second counts a third.
- `AuditLogger` keeps the computer's history in `history/history-v1.jsonl`, in the private folder; it goes with "Remove Enablit's data".
- `Adding.kt`: the total of files added on the computer.
- Rows keep their place; before they were sorted by the last byte and changed places several times a second.

Evidence: suites named in the pull request; screens drawn by `ScreensTest` were looked at. Nothing tried in the installed app yet.
