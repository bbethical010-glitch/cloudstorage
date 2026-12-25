# Other devices in the computer app

- The phone's list of devices and its saving and sending moved to node-core; the phone keeps only the Keystore and where files are saved. The format of its list did not change.
- The computer has its own model and screens, after the approved mock-up. Two changes from it: the menu says "the Bin of Laptop" (a name can end in s), and the device row wraps instead of scrolling, because a mouse can't scroll sideways.
- A pasted web link doesn't say whether it leads to a phone or a computer. The app says "that device" and lets the person name it.
- Part 1 sent everything over the relay. Part 2 added `DirectWay`: `OtherCloud` asks it first for the bytes of files, and only for those.
- A full test run found that stopping while a file was being announced left "Waiting" in the other device's Activity. The announcement is now finished and then taken back, in the phone app too.
- Reading part 2 again found that a stop in the middle of a part left that part open on the other device, which would have refused more after eight. The sender now ends it early, and the other device drops it.
