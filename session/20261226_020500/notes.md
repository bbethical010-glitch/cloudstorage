# Other devices in the computer app

- The phone's list of devices and its saving and sending moved to node-core; the phone keeps only the Keystore and where files are saved. The format of its list did not change.
- The computer has its own model and screens, after the approved mock-up. Two changes from it: the menu says "the Bin of Laptop" (a name can end in s), and the device row wraps instead of scrolling, because a mouse can't scroll sideways.
- A pasted web link doesn't say whether it leads to a phone or a computer. The app says "that device" and lets the person name it.
- Part 1 sent everything over the relay. Part 2 added `DirectWay`: `OtherCloud` asks it first for the bytes of files, and only for those.
- A full test run found that stopping while a file was being announced left "Waiting" in the other device's Activity. The announcement is now finished and then taken back, in the phone app too.
- Reading part 2 again found that a stop in the middle of a part left that part open on the other device, which would have refused more after eight. The sender now ends it early, and the other device drops it.
- A review found three wrong turns for files over 64 MB, now fixed and tested: a drive that was away read as "Update Enablit", a link that died during sleep read as "No direct connection" instead of being made anew, and a slow greeting read as an old app. A stop now waits at most 8 s for a silent service, before up to 45 s.
- Two computers get their STUN and TURN servers from the relay: the caller asks `/api/turn-credentials`, the host finds them in the offer that the relay passes on.
- With every core busy, the full test run found that a healthy link was dropped while sending: only replies counted as a sign of life, and they wait behind the data. What leaves now counts too. On a slow upload line this would have sent large files through the relay.
