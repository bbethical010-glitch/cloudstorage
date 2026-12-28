# Push notifications (FCM): setup and integration plan

Updated: 2026-12-11. Part of build step 4 in [BACKEND_PLAN.md](BACKEND_PLAN.md).

**Status:** Part B (code) is built and the backend is deployed. Waiting on the owner for Part A: a new Firebase project, the new `google-services.json`, and the `FCM_SERVICE_ACCOUNT` secret.

**Goal.** The control backend (Cloudflare Workers) sends push notifications to the owner's phone through
Firebase Cloud Messaging (FCM) HTTP v1. The first notification is **"Your cloud went offline"**: when the
relay sees a phone disconnect and it doesn't come back within a grace period, the phone gets a notification
that opens the app to restart the node. FCM is delivered by Google Play services, so it arrives even when an
OEM has killed the app.

**What changes hands.** The backend stores one FCM registration token per phone, and only if notifications are
allowed. It never stores message contents beyond the notification text, and no file data goes to Firebase.

---

## Part A: owner steps (Firebase / Google Cloud console)

### A1. Create the Firebase project
Decision 2026-12-11: create a **new** project. The old `app/google-services.json` (project `easy-storage-cloud`,
created Aug 2026) is replaced in A2 and must not ship.

1. Open https://console.firebase.google.com → **Create a project**.
2. Pick a name (Firebase may add a suffix to the project ID).
3. **Turn Google Analytics off.** It isn't needed, and leaving it off keeps the Play Data safety form smaller.

### A2. Register the Android app
1. Project overview → **Add app** → Android.
2. Package name: `com.pratham.cloudstorage`. The nickname is optional. FCM doesn't need the SHA-1.
3. Download **`google-services.json`** and replace `app/google-services.json` with it.
   - This file isn't a secret: it identifies the project, and the app needs it. But restrict its API key (A5).
4. Skip the "Add Firebase SDK" steps. They're done in code (Part B).

### A3. Make sure FCM HTTP v1 is on
1. Project settings (gear icon) → **Cloud Messaging**.
2. **Firebase Cloud Messaging API (V1)** should say *Enabled*. If it doesn't, follow the link and enable it in Google
   Cloud. The legacy API is shut down and isn't used.

### A4. Create a sending credential with the least power
Don't use the default `firebase-adminsdk` account: it can do far more than send messages.

1. Open https://console.cloud.google.com → select the same project → **IAM & Admin → Service accounts →
   Create service account**.
   - Name: `control-backend-fcm`.
   - Role: **Firebase Cloud Messaging API Admin** (`roles/firebasecloudmessaging.admin`). Nothing else.
2. Open the new account → **Keys → Add key → Create new key → JSON**. A file downloads.
3. Treat that file like a password:
   - Never commit it.
   - Never paste it into chat.
   - Delete it after step A6.

### A5. Restrict the Android API key
Google Cloud → **APIs & Services → Credentials** → the "Android key (auto created by Firebase)" key:
- **Application restrictions:** Android apps → add `com.pratham.cloudstorage` with your release signing SHA-1.
  Add the debug SHA-1 too while testing.
- **API restrictions:** limit it to the Firebase APIs the app uses: Firebase Installations API and FCM Registration API.

### A6. Give the credential to the admin Worker (never to anyone else)
The admin Worker sends: it runs the offline-alert schedule and the dashboard's test button. The public API Worker
only stores tokens and never holds this key. From `backend/`, upload the JSON file as a secret, then delete the file:
```bash
cat ~/Downloads/<project>-<id>.json | npx wrangler secret put FCM_SERVICE_ACCOUNT -c wrangler.admin.jsonc
rm -P ~/Downloads/<project>-<id>.json
```
The Worker reads the project ID and signing key from it. To rotate later, create a new key in A4, run this again,
and delete the old key in Google Cloud.

### A7. Legal and paperwork (before release)
- Firebase console → Project settings → **Privacy** (or Data processing terms): review and accept the **Data
  Processing Terms**.
- Privacy policy: add Google Firebase (Cloud Messaging) as a processor, and say the backend keeps an FCM token
  per phone until notifications are turned off, the phone is removed, or FCM reports the token invalid.
- Play Data safety: declare **Device or other IDs** (the FCM token) as collected, used for app functionality,
  not shared and not sold.
- Since 2026-12-28 Firebase makes no token by itself: only for an adult's cloud while notifications are allowed, and on Android 8 to 12 after a yes in the app ([UNDER_18](UNDER_18.md)).
- Consent comes from the Android 13+ `POST_NOTIFICATIONS` permission, which the app already asks for. No token is
  sent while it's denied.

---

## Part B: what gets built (code)

### B1. Android app
- Gradle: the Google Services plugin and `firebase-messaging` through the Firebase BoM. No Analytics and no
  Crashlytics. Firebase Installations is the only implicit dependency.
- **Manifest (danger zone, needs approval):**
  - A `FirebaseMessagingService` subclass with the `com.google.firebase.MESSAGING_EVENT` intent filter.
  - `firebase_analytics_collection_deactivated` set to true as a belt-and-braces setting.
  - No new permissions: `POST_NOTIFICATIONS` already exists.
- `PushMessagingService`:
  - `onNewToken`: saves the token and triggers a check-in.
  - `onMessageReceived`: shows a notification on a new **Cloud status** channel, and tapping it opens the app on
    Home with a "Start" action.
- Check-in: adds `fcmToken` only when notifications are allowed. When they're denied (`notificationsEnabled: false`),
  the backend deletes the stored token.
- Settings: the Service check-in card shows "Push notifications: on/off", with a link to the system setting.
- **Not in the first version:** starting the node straight from a push. Android allows a foreground-service start
  from a high-priority message, but Google may lower the priority of pushes that show no notification. That gets
  tested separately.

### B2. Backend (Workers + D1)
- Migration `0003_push_tokens.sql`: `push_tokens(node_id PK, token, updated_at)` and `push_log(id, node_id, kind, at,
  status, error)`. Retention is 90 days for the log; a token is deleted when it becomes invalid.
- The API Worker's check-in accepts `fcmToken`: it stores or replaces it, and deletes it when `notificationsEnabled` is false.
- `fcm.ts` sender (admin Worker):
  - Builds an RS256 JWT with Web Crypto from `FCM_SERVICE_ACCOUNT` and exchanges it at `oauth2.googleapis.com/token`.
  - Caches the access token for about 55 minutes.
  - POSTs to `https://fcm.googleapis.com/v1/projects/<project>/messages:send`.
  - Deletes the stored token on `UNREGISTERED` / `INVALID_ARGUMENT`, and retries 429/5xx once.
- **Offline alert:** the admin Worker's cron (it can be switched off in Remote config) finds nodes with `relay_online = 0` for at least 10 minutes and no alert in the last 6 hours,
  then sends: *"Your cloud is offline. Open Enablit to restart it."* It needs the relay link (PR #17)
  to be live.
- Dashboard:
  - Phones: a "Push" column and a **Send test notification** button (needs a fresh passkey confirmation; audited).
  - Credentials: `FCM_SERVICE_ACCOUNT` status.
  - Overview: pushes sent in the last 24 hours and failures.
- Tests: JWT signing against a test RSA key, token caching, a mocked FCM API, invalid-token cleanup, alert timing
  and its 6-hour cap.

### B3. Later (separate approval)
- "Upload finished from your browser" and "A share link was opened" both need node events. "Storage almost full"
  needs storage numbers in the check-in.
- Starting the node from a high-priority push, after testing it on OnePlus/vivo.

---

## Part C: verification
1. Build and install the APK, allow notifications, and start the node. Dashboard → Phones shows **Push: on**.
2. Click **Send test notification**: it arrives on the phone, and the audit log shows `push.test`.
3. Force-stop the app (or leave it frozen on "Optimised"). About 10 minutes after the relay reports it offline, the
   offline notification arrives. Tapping it opens the app, and the node starts with one tap.
4. Turn off notifications for the app: the next check-in reports them off, and the dashboard shows **Push: off**.
5. Delete the app and send a test: FCM returns `UNREGISTERED`, and the token disappears from the backend.
