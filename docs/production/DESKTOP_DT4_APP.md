# Desktop DT4: the app (2026-12-23, branch `feature/desktop-dt4`)

The owner approved the final mock-up on 2026-12-23 ("Yes, build it"). The app is built like it and has run on a Mac against a relay on the same computer. Not yet: a packaged app, Windows, a real drive in it.

- Mock-up: `docs/design/redesign/v2/desktop.html` (launch config `design-mockups`), shared privately as https://claude.ai/artifact/QpAxH6oJVDdpkdSij3Noao
- **The owner's answer (2026-12-23): changes to the overall look, with more detail and a different layout.** Three versions of Home to choose from:
  `docs/design/redesign/v2/desktop-versions.html`, https://claude.ai/artifact/ERgG6C5vzxTfaAbREy7NV9. A: panels on a board. B: the plugged-in drives lead. C: one table of everything.
  The other screens are drawn again in the chosen version and approved before any are built.
- **The owner's answer to those: too much information, intimidating for a new person (2026-12-23). The app is for a general audience and must be very simple to use, setup included.**
  First redrawn very sparsely: `docs/design/redesign/v2/desktop-simple.html`.
- **The owner's answer to that: now too empty. The balance to aim for is the web console's, as inspiration and not a copy (2026-12-23).**
  Redrawn whole, clickable: `docs/design/redesign/v2/desktop-balanced.html`, https://claude.ai/artifact/MewKx3DTaHfGyofq7r7YnY. "Better", with three changes, below.
  Its rules, where the final one doesn't change them:
  - a sidebar with five pages (Home, People, Activity, Bin, Settings; the same words as the console) and whether the drive is online;
  - Home has three parts: the drive with its space, "Open it on your phone" (code always visible) beside "Share it", and the drive's folders. Files that are moving take the folders' place.
    An empty drive on day one shows where to drop files; Home never relies on activity or people to look right;
  - the other pages: a title, one sentence, then full-width rows. Pages fill the window with familiar things (files, folders, people), not with facts about the system;
  - setup is three steps, listed on the left, with the one thing to do on the right;
  - everyday words; no format, speed, ping, charts or role names. A limit shows only where it matters (files under 4 GB);
  - a problem turns the top of Home into one large message: what happened, the one thing to do, "Report this problem".
  - **Sharing gives each person their own name and password** (`NodeSecurity.createProfile`, already there). An invite link asks the guest for the *owner's* name and password (`redeemInvite`), so the computer app doesn't offer it.
  - Needs small work in the node first: number of files per folder from the search index, and whether a person has signed in yet.
  - Not drawn, same pattern: damaged settings, opened twice.
- **The owner's answer to that: no code on screen all the time, the essentials always at hand, and the same theory as the Android app (2026-12-23).**
  **Final mock-up**, clickable: `docs/design/redesign/v2/desktop-final.html`, https://claude.ai/artifact/TQqkJi25niCgjfT7a4vmrR. **Approved.** What it changes:
  - the phone's five places and words: Home, Files, Activity, Sharing, More; "Your cloud is on", "Your cloud is resting". The Bin opens from Files and More;
  - the weather card is the on/off switch, as on the phone; a problem shows in the same card and nothing else moves;
  - the QR code opens only from "Show code" (and "Show me" in Getting started);
  - on/off, Copy link and Safely remove are in the corner of every page;
  - Home: weather, drive, your link (Copy link, Show code, Invite someone), your files, recent activity. "Getting started" takes the lower part on day one;
    recent activity is kept in memory only, so with none yet (after a restart) the files take the full width;
  - the switch shows what the person chose, so it stays on while the drive is unplugged. Files says it can't open the drive, never that it is empty;
  - setup as on the phone: welcome, drive, name and password, turn it on, "Waking up…", your link.
  - The start (owner, 2026-12-23: "until the cloud isn't started, there should be no element visible on the screen"):
    - **since 2026-12-27 there is a way past it** (owner): "Look around first", or "Open the app anyway" when something is wrong. The whole app opens with the cloud off (`View.looking`, `Face.OFF`, `LookAround.kt`): other devices, people, settings and history work; Files, the Bin and
      shared files say that the cloud is off, with "Turn on my cloud" and the drive in Finder. Turning on from there stays on the page; turning off brings the start screen back, unless a file of another device is open or on its way. The Settings link is an icon now;
    - while the cloud is off, the window holds only the start screen: the weather, one sentence, "Turn on my cloud" and the drive. No menu, link or files (only one small Settings link, see below);
    - turning on goes night, dawn (three real steps), day. The weather then moves to its card and the menu, drive, link, files, activity and corner controls arrive in turn, in about two seconds;
    - turning off plays it back in under a second. If a file is moving, it asks first;
    - a problem before the start uses the same screen, with one action and "Report this problem". A problem after the start keeps Home;
    - turning off while the drive is unplugged ends on "Your drive isn't plugged in", never on a working start button;
    - the relay can take 10 to 30 seconds to wake, so a slow start says so and has a Stop button;
    - one small Settings link sits in the corner whenever the cloud is off (owner, 2026-12-23), but not during setup or while it wakes up. It opens one page
      with More's items: Safely remove, Use another drive, start with the computer, keep awake, password, light or dark, help and Advanced. Files, the Bin and
      Sharing wait until the cloud is on. Choosing another drive there never turns the cloud on by itself;
    - Safely remove is also in the menu bar menu;
    - with "reduce motion" on, it is a short fade. In the app, each step must follow what really happened, never a timer;
  - Left out of the phone's More page until the owner says otherwise: Connect another phone, guests seeing the Public folder ([why](DESKTOP_FILES.md#decisions)), phone performance.
  - More work than the version before: a Files page in the app itself (folders, search, add, rename, share, Bin), Getting started, and stopping a file that is moving.
- Asked with it: opening at sign-in and staying awake are both **off** until the person switches them on.
- **The loading screen (owner, 2026-12-24):** the same as the phone's and the web console's, "enablit" drawing itself in, then a short fade. One copy: `EnablitLoader.kt` in `:app`, through `sharedLook`.
  It goes on for as long as Enablit is really opening (the Mac may be asking about the key), a click ends it early, and with "reduce motion" the word stands still. Started with the computer, without
  its window, it is left out. What went wrong while opening can still be reported on top of it.

## The running cloud (`desktop/.../host/ComputerNode.kt`)

- **The same server and tunnel as the phone's**, over the chosen drive. `ComputerNode` starts, stops, changes the drive and forgets, one after another. `NodeEngine.kt` moved to
  `:node-core` for that, unchanged.
- **A pulled drive doesn't turn it off.** It stays online, answers `DRIVE_UNPLUGGED`, and goes on with the same sign-ins and links when the drive is back.
- **Its own port.** The phone's port 8080 is often taken on a computer, and the tunnel used to send everything there: with another program on it, sign-ins and files would have gone to that
  program. `RelayTunnelHost.localPort` says where to (default 8080, so the phone is unchanged). The computer takes a free port, only on 127.0.0.1, and the same one next time if it can.
- **Nothing starts without an owner** and a chosen drive (`SetupUnfinished`). `NodeState.failure` holds why it didn't start, for the screen and its report.
- **"Not allowed" is not "unplugged":** where the system keeps a drive's content back (on a Mac, "Don't Allow"), the state is `DriveState.NOT_ALLOWED`. The app's `Info.plist` has the texts macOS shows when it asks.
- **Changing the drive ends its share links for good**, also after coming back to it (the phone has the same rule: links belong to one storage). The app asks first.
- **Nothing trusts port 8080 on a computer:** `NodeHost.localPages` is empty there, so pages of another program get no answer. Only with a practice relay on this computer does it hold that relay's own pages.
- **Notes about each drive** (the Bin's index, unfinished files) lie in a folder of their own per drive. Forgetting removes them after tidying up the drive.
- **The web console** is built in from the phone's copy (`app/src/main/assets/web`); there is no third one to keep in step.

## Tests

- `ComputerNodeTest`, with the real relay as a program of its own and a folder standing in for the drive:
  - from "far away": sign in, upload, list, download, a share link; pull the drive and put it back; off and on again with the same address, sign-in and link;
  - another program on port 8080 gets nothing;
  - the console on this computer without internet, refused for pages from elsewhere and for the network;
  - a share link never opens the folder of that name on another drive;
  - unfinished setup, a refused key, many clicks at once, another folder, forgetting.
- Broken on purpose, each caught: the tunnel sent to 8080; a denied drive taken for an unplugged one.
- **The installed app's runtime** has fewer Java modules than the tests. `Enablit --probe` now also turns a throwaway cloud on, opens the console and signs in (`NodeCheck`). It passes on a
  runtime built with the module list in `desktop/build.gradle.kts`. CI runs it on the installed app on both systems.
- No test reaches the live relay or uses the owner's key.

## The app (`desktop/.../app/`)

| File | What |
|---|---|
| `Main.kt`, `Window.kt` | Start; the window, the menu bar or tray menu, quitting, picking files, and what nothing else caught (`LastCatch`) |
| `AppMode.kt` | Installed: this person's data, the live relay, real drives. Anything else is **practice** (below) |
| `AppModel.kt`, `View.kt` | Everything a click does, and everything the screens show. The screens only read `View` and call `Acts` |
| `CloudView.kt` | One place that turns the state of drive, relay and network into what is said about it |
| `LocalCloud.kt` | Files, the Bin and sharing go through the cloud's own web address, with the owner's session kept in memory. The app has no second way to the files |
| `EnablitApp.kt`, `StartScreen.kt`, `SetupScreen.kt`, `HomePage.kt`, `FilesPage.kt`, `OtherPages.kt`, `Dialogs.kt`, `Frame.kt`, `Journey.kt`, `Kit.kt`, `Look.kt` | The screens. Colours, type, icons and weather are the phone's own files, compiled in (`sharedLook` in Gradle); the wording is the computer's |
| `Reports.kt` | "Report this problem": written down first, sent, kept up to a week without internet. Paths of a computer are taken out (`DiagnosticRedactor`) |

- **Practice:** started from the source, the app never touches the live relay, the owner's key, real drives or the reports service. `./gradlew :desktop:practiceRelay`, then `./gradlew :desktop:run`;
  folders in `desktop/build/practice/drives/` stand in for drives. Move one away to "pull" it.
- **A new password or link** restarts the cloud, through `ComputerNode.changePassword` and `changeLink`, which wait their turn like the rest.
- **Something nothing caught** makes a new window with "Something went wrong" and the report link; when that fails too, a plain box offers "Report and quit". Compose's own answer blocked the window.
- **Closing the window** leaves the cloud on only where there is a menu bar or tray; elsewhere it quits. Quit, Cmd+Q and logging out stop it cleanly.

### Tests

- `AppModelTest`: what a person does, with the real relay: setup, on, sign in from its page, files, search, the Bin, a link, inviting and removing someone, pulling the drive, Safely remove, off and on;
  no internet, a relay that never answers, a refused key, a drive in use, Windows' "one more step", password, link, closing, forgetting, damaged settings, a report.
- `ScreensTest` draws every screen in light and dark, and the way in and out, into `desktop/build/screens/`. It also reads each as a screen reader does and wants a name on every button.
- `ErrorsCanBeReportedTest`, `ReportsTest`, `CloudViewTest`, and `PlainWordsTest`: the phone's rule about everyday words.
- **Run for real on 2026-12-23** (macOS, practice): setup, the start and leaving animations, every page, light and dark with the title bar, a sign-in from a browser that the app noticed, the drive away
  and back, Safely remove, a report, closing the window, quit. Not reached: the menu bar menu, and files added or dropped by hand (`AppModelTest` adds them). Found and fixed there:
  a screen reader stopped the app at any open question; a double-click on "Let's go" also chose the drive; the title bar stayed light in dark mode; after Safely remove, Files spoke of a problem.
- **Forced crashes** (temporary code, not kept): one gives a new window with the report link, and its report holds the place and nothing private; a lasting one ends in "Report and quit", which does both.
- An error above an open question lay under it, where nobody could click its report link. `ScreensTest` now clicks it there.
- **Seen once, not explained:** three sign-in calls through the relay got `LOCAL_NODE_TIMEOUT` (20 s each), then all was well. Not seen again in 74,000 paired requests to the server, 465 through the relay
  and a repeat of the same steps from a fresh start. It wasn't logged then; now it is, so a report will show it.

## Limits

- VoiceOver and Narrator themselves have not read the app (ledger). Using it with the keyboard only has not been walked through either.
- The drive is offline while the computer sleeps, unless staying awake is on.
- The check on the reduced runtime makes no TLS connection, as nothing answers it. The module for it is in the list; the first packaged app has to prove it.
- "Not allowed" is tested by taking a folder's read permission away, not with macOS's own question (ledger).
