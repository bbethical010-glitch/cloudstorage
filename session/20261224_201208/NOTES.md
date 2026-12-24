# Session note, 2026-12-24: direct first, steps 1 and 2

Branch `feat/direct-first`, from `main` `13767109`. Tested on the V2238 the same evening; nothing deployed.

- Owner's direction: about 99% peer to peer, then TURN, Render last; switches must not be noticeable. Approved steps 1 and 2.
- What was built, limits, release order: `docs/production/DIRECT_FIRST.md`. Evidence: `docs/production/PROGRESS.md`. Phone tests: `docs/production/DEVICE_TEST_LEDGER.md`.
- Choice to confirm with the owner: a file over 64 MiB doesn't start over the relay, but may finish there after a break. Owner, later: small files direct too. They already were; they now also wait for a link that is being set up.
- Not part of this work, left as found in the tree: deleted root notes and `designss/` files, `docs/design/redesign/enablit-desktop-*.html`, `website/`, `relay/relay-data/`.
