# Stop and file names on the phone, and what that test found

- Tried on the vivo I2221 with `main` `ec197f50`: Stop ends a download over the direct link and over the relay; Activity shows the file's own name (ledger, 2026-12-26).
- Fixed on `fix/activity-stop-in-sight`: a new transfer appears in sight in Activity; downloads over the relay know their size, so a Stop is told as one and a break can be repaired.
- Lesson: in Compose the list's place has to be read before the list is composed; in an effect it has already moved. The first version of the fix failed its test for that reason.
- **Open, for the owner:** the TURN server answers 401 to every sign-in. Compare `TURN_SHARED_SECRET` on Render with `static-auth-secret` on the server, and check the server's clock.
