# Files in the computer app: finding, sorting, looking, and what the system says (2026-12-26, branch `feat/computer-files-and-more`)

The owner's list for computers, items 7 to 15 without 13. The screens follow the phone app and the web console.

## What the person sees

- **Files** has five views: All, Recent, Favorites, Photos, Documents. All of them can be searched. Recent is the newest files of the whole drive, Favorites the last added first.
- **Order:** by name, the newest or the largest first. It is kept, and counts for other devices too. Recent and Favorites have an order of their own.
- **Rows or pictures.** Photos show themselves, small, in both. Also on other devices, when they make small pictures.
- **Choosing several** with the button or a click with Ctrl or Command held: move, move to the Bin; from another device also save, without what is in Downloads already.
- **Looking in the window:** photos with HEIC (wheel or double click to come closer), PDFs, videos and songs with play, pause and a bar to jump in, the beginning of texts, and the words of Word, Excel, PowerPoint and OpenDocument files. The arrows go on to the next file. Everything else opens in the usual program.
- **Messages of the system** while the window isn't in front: files that took over ten seconds have finished, something didn't finish, the cloud can't be reached (a lost connection only after a minute) or is back. One switch in More.
- **"I forgot the one I have now"** under Change my password: a new password without the old one, once the computer has confirmed that it's the owner.

## How it works

- **The server** (`node-core`): `GET /api/files` and `/api/search` take `sort=name|newest|largest` and sort before a page is cut (`ListOrder`). `keepFavorites` lets favorites follow a rename or a move, for every person; on the phone too.
- **Small pictures** (`drives/Pictures.kt`): made on the computer when asked for and kept in memory only, never written to the drive. Two at a time, at most 80 MB and 250 megapixels. So browsers and phones show them for a computer's files as well.
- **Looking** (`app/Shown.kt`, `Viewer.kt`): the file is read through the drive's own storage, or fetched from the other device into memory, up to 40 MB; over 4 MB it takes the direct way between the devices. PDFs are drawn by Apache PDFBox, one page at a time. Its list of fonts is kept with Enablit's own data.
- **HEIC and videos** (`drives/Media.kt`, 2026-12-27): FFmpeg comes with the app as a program of its own and runs as a separate process per file, with a time limit, only for the kinds of files on a list, and never with a network address.
  On a Mac, photos go through the system's `sips`, because the FFmpeg that still runs on macOS 11 can't join the tiles of a HEIC photo. Safely remove ends every such process on the drive first. FFmpeg's licence is under "Licences".
- **Videos** (`app/Player.kt`): the sound sets the pace, pictures follow. **Office files** (`app/OfficeText.kt`): the words only, read without running or loading anything from the file.
- **Messages** (`app/Tells.kt`): decided from the same steady state the window shows, sent through the small cloud in the menu bar. The log says only that there was one, never its words.
- **A forgotten password** (`ComputerNode.newPassword`): only the window leads there, nothing on the network does. First the system asks who it is, in its own window (`secrets/OwnerCheck.kt`): Touch ID, Apple Watch or the Mac's password; Windows Hello or the Windows password, and it has to be of the account Enablit runs as. Only a clear yes counts. The cloud stays on meanwhile, and closing the question makes a late yes worthless. Everyone is signed out; people, link and files stay. `NodeSecurity` is unchanged.

## Decisions

- **An unlocked computer is not enough to set a new password** (owner's decision, 2026-12-26). The computer's own check is used because Enablit has no email address or phone number of the owner to ask. A computer account without a password proves nothing, so the app refuses and says to set one first. Inviting someone and seeing the files in the window ask for nothing more, as before.
- **No switch for the Public folder (item 13).** `GET /api/guest/files` lists names, but neither the web console nor the relay has a page for it, and nothing lets a visitor open a file. The phone's switch promises more than there is. A real one needs a page, and downloads for people who aren't signed in: a question of access that is the owner's to decide.
- **No updates that install themselves (item 17).** Without signing, macOS and Windows stop an app that replaces itself. "Get it" stays.

## Limits

- AVIF, SVG and raw photos keep their icon and open in the usual program. HDR videos look paler than in the usual program.
- Of Office files only the words are shown, not the layout, pictures or charts. The old formats (.doc, .xls, .ppt) open in the usual program.
- Videos and songs of another device are fetched whole first, so only up to 40 MB; larger ones are saved.
- A file changed in Finder or Explorer shows in Recent and search after the drive was read again, as before.
- A scanned PDF whose pages are JPEG 2000 pictures shows white pages; the usual program opens it. JBIG2, the common one, is read.
- The first PDF after installing takes a few seconds: the list of fonts is made then.

## Tests

`AppModelTest` (finding, sorting, moving, choosing, looking, messages, the password, with the real relay program), `OtherDevicesTest` (several at once, looking), `PicturesTest`, `NodeServerOnAComputerTest`, `ScreensTest` (every new screen, light and dark, and with a screen reader), and `Enablit --probe`, which makes a small picture and draws a PDF with the installed app's own Java. For the password: `OwnerCheckTest` and `--probe` make the system's real calls without a person, which has to end in a no; the yes of a person is F9 and F10 in the [ledger](DEVICE_TEST_LEDGER.md).
