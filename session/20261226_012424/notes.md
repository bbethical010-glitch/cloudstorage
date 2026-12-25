# The hang in the Windows self-check

- The failed run 51835008372 printed its stacks: `RTCPeerConnection.close` on the main thread, and `addIceCandidate` on both ends' own threads, each waiting for the other. The library had loaded.
- The deadline for loading (`e84de4d2`) had nothing to do with it. The next runs passed by luck.
- Old code, repeated here: stuck in the first round with the same three calls. New code: 400 rounds out of 400 came back. Kept as `DirectCheckComesBackTest`.
- A VPN was on on this Mac, so nothing could connect directly here; `DirectDownloadTest` and the "connected" part of the check are for CI this time.
