# Downloading many files

Owner's report, 2026-12-25: of a folder with 61 files (7 to 8 GB) on a computer, 32 arrived in the browser and the rest stopped.

## Why it stopped

1. The web console asked for all files in the same second. The online service lets 32 downloads through per cloud (`STREAM_MAX_DOWNLOADS_PER_PHONE`) and refused the rest with 429 `RELAY_CAPACITY`. Nothing asked for them again, and they were not in the list.
2. Files over 64 MB need a direct connection, and a computer had none. It has since ([DIRECT_FIRST](DIRECT_FIRST.md) step 4), in computer versions from 1.0.2.
3. Found on the way: a connection that was lost for a while "paused" every download, and nothing ever continued them.
4. Found on the way: Chrome drops files that a page saves faster than about ten a second, without telling anybody. Of 61 at once it kept 10.

## How it works now (web console)

- `ui/src/app-v2/lib/downloadQueue.ts`: three downloads at a time for the whole page, single ones included. The others wait in Transfers, where they can be cancelled. Files that need the direct connection come last.
- A busy service or a cloud out of reach is asked again for up to two minutes, counted from the last answer to any download. Other refusals (drive unplugged, no permission) end at once with the reason in the list.
- Finished files are handed to the browser 150 ms apart.
- "Try the failed downloads again" in Transfers asks for those only.

## Not twice

- **Browser** (`downloadedFiles.ts`): remembers what it saved, as fingerprints without names (cloud, person, path, size, time; the last 20,000). Choosing several files of which some are known asks: "Download the other 29", or all again. The file's details say "Downloaded: Yes, in this browser". A single file is downloaded without a question.
- **Phone app**, saving from another device (`SavedFiles` in node-core): remembers where the copy is and looks whether it is still there, whole. If so, it asks before saving a second one.
- **Computer app:** its files are downloaded with this same console. It doesn't open other devices yet; when it does, it uses `SavedFiles` too.

Limits: a file counts as downloaded once the page has handed it to the browser. If the person then refuses the browser's own question about several files at once, or cancels there, the page doesn't hear of it; "Download all again" gets them. A page can't look into the Downloads folder, so a copy that was deleted there still counts as downloaded until "Download all again". Another browser, cleared browser data, or files saved before this version are not known. Folders downloaded as a zip and files without a time are never skipped.

## Tests

`many-downloads.spec.ts` (61 files against the service's limit, twice, changed files, retries, cancel, sign-out, large files), `SavedFilesTest`, `OtherDevicesModelTest.aFileThatIsHereAlreadyIsSavedAgainOnlyAfterAYes`.
