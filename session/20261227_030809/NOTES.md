# 2026-12-27: when the phone turns the cloud off

Branch `feat/stopped-by-phone` from `main` `23d48999`. The owner asked for a mockup first, then "Build it".

- **Why:** the V2025's battery control (`com.vivo.abe`) force-stopped Enablit with the cloud on (ledger, 2026-12-27). The cloud stayed off until the app was opened, and nothing said why.
- **Built:** the card on Home, the page "Keep your cloud on", a line in Keep it running and in setup, "One setting to fix" in More, and a sentence on the web sign-in page. How it works: `docs/production/PHONE_LAYOUT.md`.
- **Found on the way:**
  - A wide button cut its words off with the phone's largest text ("Stop this from happe..."). Wide buttons now go on in a second line, everywhere in the app.
  - The card said "Your cloud is on again" under a weather card that said "Waiting for internet". It now needs the cloud to be reachable.
- **Not changed:** manifest, permissions, `BootReceiver`, sign-in, version numbers.

## Evidence

- App tests 624, node-core 89, relay 105, desktop 203 (2 skipped): no failures. Browser tests 444 passed. Screens drawn and pressed through: 144, 10 of them new.
- Debug and release builds, lint, and all 16 artifact checks pass. Secrets check: 0 problems.
- New pictures compared with the mockup in light, dark and at double text size.
- Not run: anything on a phone (P1 to P5 in the ledger).

## Brought together with `main` after PR #91 (2026-12-27)

- Conflicts in Home, More, two docs and the built web page; both features kept, the web page built again from the merged source.
- The app now opens on the opening screen while the cloud is off, so the card shows there too, with "Stop this from happening", "Not now" and the report.
- Found on the way: on a small phone with large text the words ran over the drawing of the drive. It is left out where the words need more than the screen.
