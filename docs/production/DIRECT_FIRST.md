# Direct first

**Owner's direction, 2026-12-24:** about 99% of the data goes straight between the devices and never touches Render. TURN is the
second way, Render the last. A change of route must not be noticeable.

The target is not reached yet. Steps 1 and 2 are built and passed on one phone, on Wi-Fi and on mobile data (H1 and H2 in the
[ledger](DEVICE_TEST_LEDGER.md)). TURN carried its first file on 2026-12-26; its speed on a good line is not measured. Don't advertise "direct" before it has worked on several networks.

## Steps

| Step | What | State |
|---|---|---|
| 1 | Count the data by route | Built |
| 2 | Web console: downloads and previews go direct first | Built |
| 3 | Web console: uploads | Built; not tried with a phone or between two networks. Files queued while offline still use the relay |
| 4 | Computers as hosts | Built; not tried between two networks |
| 5 | The computer app opening another device | Built; not tried between two real computers |
| 5b | The phone app opening another device | Not started; its way is ready (`DirectWay`), only its WebRTC library must learn to begin a connection |
| 6 | Share links | Not started |

Until 5b and 6 are done, 99% is out of reach: all of those still use Render.

## How a download travels

1. `TransportController.fetch` recognises a whole file (`/api/file-content`) or folder (`/api/download-folder`) and hands it to
   `openFileDownload` (`ui/src/app/lib/p2p/fileDownload.ts`). The caller gets one ordinary `Response`.
2. The direct link is used if it is up, for files of any size. While it is still being set up (about a second after sign-in), a file
   waits for it for up to 4 s. Then the relay is used. WebRTC itself chooses between a truly direct path and TURN.
3. If it breaks, or nothing arrives over it for 8 s (the longest pause a switch should cause; a file that only waits for its turn
   among others gets up to 30 s), the relay is asked for the rest: `Range: bytes=<next>-`. The two parts are joined only if
   the total size and `X-File-Version` (size and time of the last change) are the same.
4. While the relay helps, the direct link is asked in the background for a part 2 MiB ahead, and takes over when the relay gets
   there. If it doesn't answer, the relay goes on, and it is asked again later (after 2 s, then longer, at most 60 s). After three
   breaks a download stays on the relay; 8 MiB of good direct data clears that count.
5. With neither route it keeps trying for up to two minutes at each break.

Every direct reply ends with a SHA-256 that is checked. A file with a known hash is also checked as a whole, on any route.

**The phone waits for the reader.** Bytes are acknowledged when they are read, so at most about 1 MB is on its way (`DirectStream`).

**Large files.** Up to 64 MiB stays in memory. More goes to a file in the browser's private storage (`diskSpool.ts`), is checked, and is
then saved like any other download. It needs free space for the file twice for a moment.

**Protecting Render.** A file over 64 MiB must *start* on the direct link; otherwise the person is told. After a break it may *finish*
over the relay. So one bad connection can still send a large rest through Render; watch the relay's share in the dashboard.

## How an upload travels (step 3)

Only the parts of a verified upload take the direct link. Its beginning (`context`, `init`), end (`complete`, `status`) and cancelling stay on the relay: small, and they keep the rules they had.

1. When the direct link is up, the page greets the app (`handshake` with `"answer": true`, and no piece size, which would change how downloads are sent). An app from 1.0.4 on answers that it takes parts. Nothing had to change in the apps.
2. Each part (5 MiB, two at a time) goes over the link as in "The computer app opening another device": `P2PTransport.putPart` is the page's `DirectWay.put`.
3. If the link breaks, or nothing is heard over it for 8 s, the relay takes the same part. The device keeps a part only once, so sending it twice does no harm. The next part tries the link again; after three breaks in a row the parts leave it alone for a minute, and a link that went quiet until something is heard from it.
4. An upload that sent something directly keeps trying for up to two minutes when the relay doesn't know the cloud either, because the device closes its links when its tunnel drops.
5. What the device itself refuses (stopped there, not allowed, drive full) is final and isn't sent again over the relay.
6. Files sent together wait for a link that is being set up once, at most 4 s.

**A file over 64 MiB must start on the link**, as everywhere else; before, the page sent it through Render. This is said before the file is read. If the link was there before, the file waits up to 15 s for it to come back. After a break the rest may go over the relay.

**Still over the relay:** files chosen while the browser was offline (`OfflineReplay`), which have their own way of being sent.

## Computers (step 4)

The protocol is the phone's own, moved to node-core as `DirectPeers`; each app only brings its WebRTC library behind `DirectEngine`. On a computer that is
`webrtc-java` (Apache 2.0, with Google's WebRTC inside), one library file for each system in the installer, about 9 MB.

- **No question about the microphone:** the library is made for calls, so it gets a silent sound device.
- **UDP only.** Waiting for TCP connections would make a firewall ask about Enablit. Windows may still ask once; the way out works without a yes, and TURN after that.
- **macOS asks once** whether Enablit may find devices on the local network, when a browser on the same network connects. "Don't allow" costs speed there, nothing else.
- **If the library doesn't load,** the cloud goes on over the relay, and it is in the log (`DIRECT_ENGINE`). `Enablit --probe` connects the installed app to itself, in CI on both systems.
- **A VPN on the computer** can block its own network. Seen on 2026-12-26 on the owner's Mac: with an IPsec VPN as the default route the Mac could not even reach its own addresses. Then only TURN is left for a direct link, and that is not tried yet; without it, files over 64 MB don't arrive.
- **The self-check hung in two Windows builds out of four:** each end called the other from its own WebRTC thread and waited for it. The two ends now pass messages through a queue (`DirectCheck`). `DirectPeers` was never affected: it sends without waiting, and the browser is another program.
- **Closing ended the whole app (found in CI on 2026-12-26, computer apps 1.0.2 to 1.0.6, corrected in 1.0.7).** The library frees memory that a call on another thread may still use, and then the process is gone (SIGSEGV). It happened when a cloud was switched off while a device was just connecting. Now every call to the library passes a `Gate` (`ComputerDirectEngine`): closing refuses new calls, waits for the running ones, and closes what is still open before the library itself. Calls never wait there, because many come on the library's own thread. Closing must never come from that thread. `DirectPeers` makes and closes connections one after the other, on the phone too. The phone's own library calls have no such gate; no crash of that kind is known there.
- **`X-Forwarded-For` is taken out** of what comes over a direct link, on the phone too: a page could name a new address with each try and so escape the limit on sign-ins per address.

## The computer app opening another device (step 5)

`DirectDevice` (node-core) is the calling end: it does what the web console does in a browser. `DirectPeers` on the other device is the answering end, on a phone too.

- **Link:** made when a device is opened, closed after three minutes without use, one for all files. After it failed it is tried again after 1, 2 and 4 minutes; a file over 64 MiB asks at once. While the relay sends the rest of a file, the link is asked for again and again within these pauses. A link that takes nothing more counts as over at once. Before 1.0.7 the app could be handed the dead link three times within a millisecond and then sent all the rest over the relay. Before 1.0.8 the relay's first word could come too early on a busy device: the offer was lost and the link hung until its 15 seconds were over.
- **Saving:** as in "How a download travels", with the same limits. One difference: when the link is back, the relay stops at once and the link sends the rest, without the part asked for ahead.
- **Sending:** the verified upload as before, 5 MiB a part, each with its SHA-256. A part goes over the link; if the link breaks, the same part goes over the relay. The other device keeps a part only once, so nothing is lost or doubled.
- **Asking first:** the caller says `"answer": true` in its handshake, and only an app that takes parts answers `handshake_ack` with `"parts": true`. The web console asks too since step 3. An app older than 1.0.4 gets small files over the relay; for large ones the person is told to update it.
- **What the other device accepts:** with `PUT` only `/api/uploads/v1/<id>/chunk`, at most 5 MiB, eight at a time. Everything passes the same sign-in and role checks as over the relay; the link itself gives no rights.
- **Large files:** over 64 MiB must start on the link, both ways, else the person reads "No direct connection to Laptop". For sending this is said before the file is read. After a break the rest may go over the relay.

## On the same Wi-Fi

The apps reach each other without WebRTC, signalling or internet while both are on one Wi-Fi: [SAME_WIFI](SAME_WIFI.md). It is tried first, then WebRTC, then the relay.

## What doesn't change route in the middle

- **Folder zips** are made on the way and can't be continued. If the direct link breaks, the zip starts again: once more direct if it is
  up, else over the relay, where 64 MiB is the limit. The progress bar never goes back.
- **Older apps** don't send `X-File-Version`, so their files use the relay as before.
- **Thumbnails** and **videos played in the page** still go through the relay: the browser loads them by address.
- **When the phone's tunnel to the relay drops, the phone closes its direct links too** (`RelayTunnelClient`). A restart of Render
  therefore interrupts direct downloads. They go on when the relay is back, within the two minutes. Step 3 left it so; uploads bridge it the same way. Changing it needs the owner's approval (tunnel).

## One entry in Activity

A download that changes its route comes to the phone as several requests, and some overlap. `TransferTracker` keeps them as one entry:
the same person, file and version, asked from a place the entry has already reached (`FilePart`, `startPart`). The phone's own request for
the direct link carries `X-Enablit-Direct`, which is taken out of every request that is passed on from the relay or a direct link; `/api/file-content` uses it to say which file it is about.
If the last request breaks, the entry goes on reading "Downloading" for 15 s, and says "Didn't finish" only if nobody asked for the rest. Someone who asks
within two and a half minutes brings the same entry back. The file is in the history once. After a restart of the app a rest is a new entry.
A download that began over the relay is listed from where the direct link takes over. If that ends early, the entry goes away without a word: the phone can't know how the file ended.

**Stop on the phone** is not a lost link, so the browser must not repair it. The phone says `download_error` with `DOWNLOAD_STOPPED`, and the page ends the download with
"This download was stopped on the device it came from." A browser that asks for the rest all the same (an open tab from before this change, or a stop while the relay was sending) gets 403 with
the same code, on either route, for two and a half minutes (`TransferTracker.wasStopped`). Asking from the beginning is a new download and lifts it. Until then a video of the same file, already playing for that person, may not be able to jump.
A folder sent over the relay is listed as well; stopping it there has not been tried on a phone.

**Cancel in the browser** only ends the connection, which looks like a lost one. So the page also says it: `GET /api/file-content?path=…&cancelled=true` with `Range: bytes=1-1`, for a file and for a folder's zip, on
either route. It is answered with `{"cancelled": true|false}` and never with the file; an app from before this change doesn't know the question and sends one byte. Whoever may download the file may say it, and only about downloads of
their own session. Nothing is stopped for it: an entry that already waits becomes "Stopped", otherwise the next of that person's downloads of the file whose connection ends within 15 s does (`TransferTracker.cancelledThere`). So of the same
file downloaded twice only the cancelled one is marked. The page says it only for a person's Cancel, not for a lost connection, a sign-out or a closed tab. A zip that breaks now also waits 15 s before it says "Interrupted", and over
the direct link it is listed once, not twice.

**The size of a file** decides whether the rest can be asked for. The live relay leaves `Content-Length` out for a whole file (seen 2026-12-26), so the page passes the size from the
folder's list along (`size`). It is only a guess: every further answer must name the same size and version, otherwise the download ends with "The file changed".

## Counting (step 1)

- The phone and the computer count bytes per route: `DIRECT`, `TURN`, `RELAY` (`RouteTraffic`). Amounts only, no names, no people.
  Up to 16 MiB can be lost if the app is killed.
- The route comes from WebRTC's own statistics. Data whose route never became known counts as TURN, so the direct share is never flattered.
- The check-in carries the totals. The backend adds the difference to `node_traffic` per day, kept for 90 days and deleted with the
  device's record. The first totals only set the starting point. At most 5 TB counts between two check-ins.
- Dashboard, Relay page: "How data travels · 30 days". Cross-check with "Data relayed" there, which the relay counts itself.
- The amounts are part of every check-in, like the app version; the switch in the app is only for the phone's model. Devices with an
  older app, or whose owner deleted their record, aren't counted.
- In the browser's console: `[ROUTE] the direct link is direct` or `uses TURN`, and the bytes of each file per route.

The texts "What Enablit shares" in both apps say so. **The privacy policy must say it too before a release.**

## Release order (each step with the owner's approval)

Merging to `main` rebuilds the relay on Render, so step 3 happens with the merge. It doesn't depend on steps 1 and 2.

Steps 1 and 2 were done on 2026-12-28, with the owner's approval.

1. Back up D1, then migration `0009_route_traffic.sql`.
2. The control API, then the dashboard. On the old database the new API fails check-ins with amounts, deleting
   a device, the clean-up job and the overview.
3. The relay with its new web console. Old phones keep working through the relay.
4. The app. Only then do files go direct.

**TURN.** Files will now really use the Azure server, and it costs traffic there. The student subscription must not serve a paid product.

## Tests

`direct-uploads.spec.ts` does for uploads what `direct-downloads.spec.ts` does for downloads, and `DirectDownloadTest` sends a file in the page's frames to a real computer's cloud. On 2026-12-30 the built page in Chrome sent 80 MB to one on the same Mac: 80,005,655 bytes direct, 12,631 over the relay.

`direct-downloads.spec.ts` uses a real WebRTC connection inside one page, with a stand-in for the phone's side. `ComputerNodeTest` checks
the version, the rest of a file and the counted bytes through the real relay. `DirectDownloadTest` connects a browser's stand-in to a computer's cloud through the real relay and
gets 70 MB past it. `DirectWayTest` has two ends of the app itself with the real relay: a link that is cut, silent, lying or refused (`Wire`), an older app, a stop at either end, and once the real library, 100 MB each way. None of them replaces a phone on a real network; that is in the ledger.
