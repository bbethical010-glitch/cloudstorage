# Google Play sync: setup

Updated: 2026-12-23. **Status:** built and tested against sample answers. Step 4 was done on
2026-12-23. Off until the owner finishes the others.

**What it does.** Every 15 minutes the admin Worker reads the app's production releases from Google Play (Play sends no
signal of its own). Once a version is rolled out to everyone:

1. **After 3 hours**, phones on older versions get one notification: "A new version of Enablit is ready".
2. **After 24 hours**, if **Require this update** is on for that version, it becomes the minimum app version. Older versions
   then show only the update screen. Without the switch nothing is ever forced.

The waits are there because Google says changes can take several hours to reach people. In an emergency, raise **Minimum app
version code** by hand; that works at once.

The version that is already out when the sync first runs is noted, not announced. A version in review, partly rolled out or
halted does nothing.

## Owner steps

The app must exist in Play Console with at least one uploaded build.

1. **Google Cloud:** in a Google Cloud project, enable the **Google Play Android Developer API**. Create a service account
   just for this (for example `control-backend-play`), with no Google Cloud role.
   - Don't reuse the push account, or one that uploads builds: an account can have only one open edit, and the sync would
     discard the other's.
2. **Key:** open the account → Keys → Add key → JSON. Treat the file like a password. Never commit it or paste it into chat.
3. **Play Console → Users and permissions → Invite new users:** the service account's email, this app only, starting with
   **View app information (read-only)**.
   - Not verified yet: whether Google lets a read-only account read the rollout share. If the dashboard says Google
     answered 403 "while opening a temporary edit", more access is needed. Release permission would also let this key
     publish, so decide on that deliberately.
4. **Deploy**, from the project's main folder, in this order (the new code needs the new table):
   ```bash
   npm --prefix backend run db:migrate:remote
   ```
   ```bash
   npm --prefix backend run deploy:admin
   ```
5. **Add the key**, from `backend/` (pipe the file; pasting keeps only its first line), then delete the file:
   ```bash
   cat ~/Downloads/<key-file>.json | npx wrangler secret put PLAY_SERVICE_ACCOUNT -c wrangler.admin.jsonc
   ```
6. Open the dashboard → **Remote config** → **Check now**. The current version should show as "Everyone can get it".

To switch the sync off, delete the secret: `npx wrangler secret delete PLAY_SERVICE_ACCOUNT -c wrangler.admin.jsonc`.
To stop only the notifications, turn off **Announce new versions**.

## Good to know

- **Reading the rollout needs an "edit"**, Google's draft of changes. The sync opens one, reads it and deletes it. It has no
  code that submits one, and the tests check that. It opens one only while something is pending, or every 6 hours.
- **A halted release** is noticed within 6 hours. The Overview then warns if the minimum version is one that not everyone can get.
- **After a requirement started**, let older versions back in by lowering **Minimum app version code**. The sync won't raise it again.
- **Who gets the notification:** phones that finished setup, allow notifications and have checked in with an older version.
- **Versions without the update screen** (everything before `feat/required-app-update`) can't be blocked.
- **A release with several version codes** is left alone: set the minimum and send the notification by hand.
