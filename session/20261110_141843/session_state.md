# Session State

## 2026-11-10 — physical-device ledger reconciliation

The user supplied an untracked root `DEVICE_TEST_LEDGER.md` with physical Android test results dated 2026-11-04. The debug host APK hash matches the November 3 candidate. It provides representative real-device evidence that camera permission denial/grant no longer crashes and that a relay WebSocket reset no longer kills the Android process. It also reports a reproducible large relay-upload threshold: 1 MiB succeeds with a recorded hash, while 3 MiB and 7 MiB reset the relay transport.

The browser/relay revision and instrumentation APK were not established. Reported absence of V2 share-revocation/vault UI must therefore be handled as deployed-artifact provenance mismatch until a matching deployment is identified. It is not accepted as either a source regression or successful acceptance test.

Current boundary: S08 ACTIVE. Large-transfer correctness is owned by S06/S07, scanner acceptance by S13, vault lifecycle by S14. Next: prove APK/browser/relay provenance, reproduce the threshold with redacted evidence, then repair and retest the owning path. Do not commit, deploy, or alter user runtime data without explicit authorization.
