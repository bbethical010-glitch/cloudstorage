# S07 Engineering Verification — Streaming Integrity and Bounds

This procedure supplements the manual APK flow and is required before S07 can be marked DONE. It must use the matching `1.14` APK, test APK, relay JAR/source commit and a disposable SAF tree. Local JVM/browser tests do not establish Android WebRTC, provider or OS disconnect behavior.

## Required identities

Record the APK SHA-256, source commit, relay deployment commit, Android model/API, browser version, storage provider/tree, network topology and test timestamp. Do not record passwords, bearer tokens, full share URLs, SAF tree URIs or file contents.

## Stream matrix

For each case compare exact SHA-256, byte count, terminal status, visible error and cleanup:

1. Immediate first frame: empty, 1-byte, 16 KiB, 64 KiB and 256 KiB boundary responses.
2. Delayed first frame: pause before the first chunk and confirm no timeout or dropped prefix.
3. Large response: run 1 MiB, 25 MiB and 50 MiB files; verify bounded progress and exact hashes. A response above 50 MiB must fail explicitly before successful completion.
4. Concurrent streams: at least four downloads/uploads with distinct IDs; verify no cross-file bytes or progress.
5. Slow consumer: throttle the browser/device receiver and confirm bounded memory/backpressure, eventual completion or explicit timeout, and no silent truncation.
6. Faults: sequence gap/duplicate, declared-length mismatch, downstream error response, agent disconnect, DataChannel close, relay reconnect and browser cancellation. Each must fail/cleanup and never present partial data as a completed file.
7. Upload fallback: exercise the supported v1 upload path and confirm generic legacy/archive/raw stream paths fail with `UPLOAD_CONTRACT_V1_REQUIRED` before buffering.

## Local commands

```bash
./gradlew :app:testDebugUnitTest :relay:test --console=plain
cd ui && PLAYWRIGHT_CHANNEL=chrome npm run test:relay-auth -- --workers=1
cd .. && python3 session/20261004_025831/verify_s04_artifacts.py
```

The current local S07 checkpoint includes 186 app tests/25 suites, 30 relay tests/4 suites, 75 Chrome tests from the browser checkpoint, host Compose screenshot validation 1/1, strict offline typecheck, embedded build, lint and artifact parity. These results do not replace the matrix above.

## Evidence form

```text
Timestamp / device / Android / browser / network:
APK, test APK, relay and source identities:
Storage provider/tree class:
Case and expected behavior:
Actual bytes/hash/status/error/cleanup:
Observed memory/backpressure/timeout behavior:
PASS, FAIL or NOT RUN:
Remaining cases and next action:
```
