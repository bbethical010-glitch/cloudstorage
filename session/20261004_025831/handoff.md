# Handoff

## Resume from here

S00/S01 DONE. S02, S03 and S04 are **DEFERRED_TESTS**, not production-approved. S04 C1-06/C1-07 local implementation is complete and available gates pass. S05–S25 remain PENDING; no implementation step is ACTIVE. User authorized APK delivery and Git publication to the existing origin on 2026-10-07; preserve required prior repairs.

Final S04 checks PASS: **144 app tests, 23 relay tests, 31 Chrome tests**, UI/debug/release/test-APK builds, lint (90 debug/89 release warnings, no errors), debug/test APK signatures and exact UI/app/relay/APK/JAR asset parity. Exact commands/failure history/artifacts/source digest are in `s04_evidence.md`; earlier S03 evidence remains in `s03_evidence.md`. No Android runtime checks passed.

## Next actions

1. S04 repair publication is complete: runtime commit `d81496cf72c2130dc6f149725d2a3f2b732df77a` pushed to the requested GitHub origin and remote hash verified. This handoff is a documentation-only delivery checkpoint. Check Git status/timeline before any future publication.
2. With a disposable target, follow `docs/production/APK_VERIFICATION_S04.md` for S04-D01/D02 and `APK_VERIFICATION_S02_S03.md` for the eight earlier deferred rows. Current source-set digest is `4dc471ce07c7f54f0a3efba93df35c6a4a97432dd9a1cf6c0836b946e1b80c83`; debug APK hash `68ee595b17c3444d08f24df50bc8501cde7fd187cc189f9cd9577d30d610edd3`.
3. Next ordered implementation is S05 (offline bytes, identity-bound queue/replay/recovery). It is PENDING, not begun or authorized by this S04 completion request. Read its master acceptance criteria and claim it only when that work actually starts under user direction.
4. Preserve the final route/role/share contracts and all deferred evidence. Revalidate affected earlier guarantees after future edits; an actual code/assertion failure is not covered by device deferral.

## Watch outs

- Master table owns status; PROGRESS owns current subtasks/evidence; session notes preserve history. One ACTIVE/BLOCKED implementation step maximum.
- Device deferral permits authorized work, not ignored code/assertion failures. New behavioral defects in deferred steps must be repaired/revalidated.
- S03 preserves new session/invite state across ordinary transport restart; logout is per-session; reset/replacement revoke all. Media capabilities are session-bound. Local recovery requires explicit confirmation and preserves files/node identity.
- APK test config `ui/vite.apk-verification.config.ts` routes test traffic only to loopback relay 8787; normal Vite config has no API proxy. This checkpoint's embedded assets are byte-identical to current UI; verify identity again after future builds (S17).
- S04 changes `/api/auth/me.profileId` to an opaque session-scoped workspace ID, not a display name. Do not auto-claim/migrate old private directories; OWNER retains access. Stable profiles/client mapping remain S15.
- No Android target/AVD at last check. Release APK is unsigned, not installed. Playwright-managed fixture servers stopped with the suite; no new live infrastructure was operated. Authorized runtime commit/push succeeded; no live deployment or production approval. Only private untracked `__agent__/` state remained after the runtime push; it is intentionally preserved locally.
- No deadline-driven feature removal; preserve unsupported/unfamiliar surfaces and user files.
