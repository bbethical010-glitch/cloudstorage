# Desktop DT4: the app (2026-12-23, branch `feature/desktop-dt4`)

The cloud behind the screens is built and tested. The screens are drawn and **wait for the owner's approval**; none is written in Compose yet.

- Mock-up: `docs/design/redesign/v2/desktop.html` (launch config `design-mockups`), shared privately as https://claude.ai/artifact/QpAxH6oJVDdpkdSij3Noao
- **The owner's answer (2026-12-23): changes to the overall look, with more detail and a different layout.** Three versions of Home to choose from:
  `docs/design/redesign/v2/desktop-versions.html`, https://claude.ai/artifact/ERgG6C5vzxTfaAbREy7NV9. A: panels on a board. B: the plugged-in drives lead. C: one table of everything.
  The other screens are drawn again in the chosen version and approved before any are built.
- **The owner's answer to those: too much information, intimidating for a new person (2026-12-23). The app is for a general audience and must be very simple to use, setup included.**
  Redrawn whole, clickable: `docs/design/redesign/v2/desktop-simple.html`, https://claude.ai/artifact/2r7HkzGHiPpi7Y5KodPnSR. Waits for approval. Its rules:
  - one thing and one main button per screen; Home says only whether the drive is online, with "Open on my phone" and "Share with someone";
  - setup is three steps: plug in, name and password, scan with the phone;
  - three menu items (Home, People, More). Activity, Bin, settings and the log are behind More;
  - everyday words: "Safely remove", "Deleted files", "What happened"; no format, speed, ping or role names. A limit shows only where it matters (files under 4 GB);
  - an error is the same screen with what happened, one thing to do and "Report this problem".
  - Not drawn, same pattern: a lost key, damaged settings, opened twice, quitting while a file moves, changing the password.
- Asked with it: opening at sign-in and staying awake are both **off** until the person switches them on.

## The running cloud (`desktop/.../host/ComputerNode.kt`)

- **The same server and tunnel as the phone's**, over the chosen drive. `ComputerNode` starts, stops, changes the drive and forgets, one after another. `NodeEngine.kt` moved to
  `:node-core` for that, unchanged.
- **A pulled drive doesn't turn it off.** It stays online, answers `DRIVE_UNPLUGGED`, and goes on with the same sign-ins and links when the drive is back.
- **Its own port.** The phone's port 8080 is often taken on a computer, and the tunnel used to send everything there: with another program on it, sign-ins and files would have gone to that
  program. `RelayTunnelHost.localPort` says where to (default 8080, so the phone is unchanged). The computer takes a free port, only on 127.0.0.1, and the same one next time if it can.
- **Nothing starts without an owner** and a chosen drive (`SetupUnfinished`). `NodeState.failure` holds why it didn't start, for the screen and its report.
- **"Not allowed" is not "unplugged":** where the system keeps a drive's content back (on a Mac, "Don't Allow"), the state is `DriveState.NOT_ALLOWED`. The app's `Info.plist` has the texts macOS shows when it asks.
- **Changing the drive ends its share links for good**, also after coming back to it (the phone has the same rule: links belong to one storage). The app asks first.
- **Nothing trusts port 8080 on a computer:** `NodeHost.localPages` is empty there, so pages of another program get no answer.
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

## After the approval

- Screens from the phone's kit: compile the files that hold it into `:desktop`, with a list in Gradle. Wording stays separate: the phone's says "tap", "Wi-Fi" and "phone".
- **Every error can be reported there** (owner's rule, [PROBLEM_REPORTS.md](PROBLEM_REPORTS.md)). Check first what the backend takes from a computer.
- A new password signs everyone out and ends invite links, and a new link needs a new key: both stop the cloud first and start it again after. They need methods on `ComputerNode` that
  wait their turn like the others; the screens must not call `data.newAddress()` themselves.
- **`ComputerNode` uses the live relay unless told otherwise.** Before `Main.kt` uses it, running from the source needs a local relay, a data folder and a key of its own.
- Damaged settings can already fail in the constructor (`DriveChoice.load`), before there is a `NodeState`: open both in one place that shows the problem screen.
- An ejected drive comes back only after it was taken out, so there is no "use it again". On Windows `EjectResult.RELEASED` must not say "safe".
- Closing the window keeps the drive online only where there is a menu bar or tray icon. Quit, Cmd+Q and logging out stop it cleanly.
- Staying awake on Windows belongs to the thread that asked, so it gets one of its own.
- See what Compose 1.6 gives Narrator before promising that part of the acceptance.
- Render the screens off-screen for review, in both themes.

## Limits

- The operator's remote-access switch and the dashboard don't know computers yet (DT5). The console still says "your phone" in places (DT5).
- The drive is offline while the computer sleeps, unless staying awake is on.
- The check on the reduced runtime makes no TLS connection, as nothing answers it. The module for it is in the list; the first packaged app has to prove it.
- "Not allowed" is tested by taking a folder's read permission away, not with macOS's own question (ledger).
