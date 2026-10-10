# S07 — Stream Integrity and Memory Contract

This document records the S07 implementation boundary for C1-10/C1-11. It is not production approval and does not replace Android/WebRTC target verification in [DEVICE_TEST_LEDGER](DEVICE_TEST_LEDGER.md).

## Stream lifecycle

1. The relay registers a download stream channel before sending `streaming-request` to the Android agent. The first `stream-response-start` and any immediate binary frame therefore have an owned receiver.
2. Every stream is bound to the authenticated `AgentConnection` and request UUID. A replaced/disconnected agent closes its pending requests and stream channels; frames from another connection are ignored.
3. A stream completes only after `stream-response-end`, exact declared `Content-Length` validation when present, contiguous sequence validation and all bytes reaching the HTTP/browser receiver.
4. `stream-response-error`, sequence/length/type violations, receiver backpressure timeout, idle timeout and agent disconnect terminate the stream as an error. They cannot resolve a file response as successful content.

## Limits

| Boundary | Limit | Failure |
| --- | ---: | --- |
| Relay stream frame payload | 256 KiB | `STREAM_FRAME_TOO_LARGE` |
| Relay streamed body | 50 MiB | `STREAM_BODY_TOO_LARGE` |
| Relay active receiver queue | 8 frames | backpressure timeout and stream abort |
| Relay stream idle wait | 30 seconds | stream failure/cleanup |
| Relay inline/Base64 response | 1 MiB | `INLINE_RESPONSE_TOO_LARGE` |
| Android streaming proxy body | 50 MiB | `STREAM_BODY_TOO_LARGE` |
| Android streaming proxy response | 1 MiB | `STREAM_RESPONSE_TOO_LARGE` |
| Browser P2P received stream | 50 MiB | receiver abort |

The S06 offline PUT limit remains 25 MiB and is stricter than the generic stream ceiling. The versioned S06 upload caller does not use generic archive/raw stream publication.

## Relay startup and cold-start behavior

- Relay health checks may take up to **30 seconds** because the hosted Render relay can wake from idle and cellular networks can add latency after DNS/TLS establishment.
- Relay HTTP/WebSocket connect, read and write operations allow **45 seconds** for the startup/upgrade path. The existing retry loop remains bounded with exponential backoff capped at 30 seconds.
- A retryable timeout/disconnect reports `Reconnecting` while the retry loop is active. It must not present a terminal connection-error toast when a subsequent attempt can authenticate.
- Endpoint-policy rejection remains terminal `Error` and still requires user action. Successful authentication remains the authoritative transition to `Connected`.

## Browser behavior

- Relay browser fallback validates sequence numbers and payload/body bounds before retaining chunks.
- P2P receivers reject out-of-order/oversized chunks, verify SHA-256 for both in-memory and File System Access API writes, and abort incomplete terminal streams instead of completing partial data after a timeout.
- Large browser responses remain bounded by the declared ceiling; unsupported larger operations fail explicitly before a successful file result is exposed.

## Verification

Durable local regressions cover immediate first-frame delivery, sequence mismatch abort, bounded offline forwarding, Android stream sequence/size failures and browser offline/stream transport paths. Required target verification remains separate: exact Android/WebRTC slow-consumer, abrupt disconnect, provider failure and large-file hash tests must run on a disposable device and matching deployed relay before S07 can be marked DONE.
