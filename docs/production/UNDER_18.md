# People under 18 (2026-12-28, branch `feature/under-18-setup`)

People under 18 can use Enablit when a parent or guardian sets it up with them, and Enablit gets less data from their cloud.

## What this is not

**It does not verify the parent's identity.** The parent or guardian ticks two boxes and presses a button. That is their word. Rule 10 of India's DPDP Rules 2025 describes verifiable
consent: reliable proof of the parent's identity and age. Nothing here gives that, so no text in the apps, the docs or on the website may call the parent or the consent "verified".
There is no ID upload and no DigiLocker. The owner asks a lawyer first.

## The question

Before the name and password, on the phone (`AgeQuestionV2.kt` in `SetupFlowV2`) and on the computer (`SetupScreen.kt`): **"Who will use this cloud?"**, "I'm 18 or older" or "Someone under 18".
Nothing is chosen in advance and nobody is asked for a date of birth. "Someone under 18" leads to the parent's part, and setup doesn't go on without it.

- For an adult the button says "Agree to the Terms and go on". After "Someone under 18" it says "Go on with a parent or guardian", because the parent, not the young person, agrees to the Terms on the next page.
- **An app that was set up before this** asks once, when it is opened. The cloud stays as it is, on or off, and nothing that names the device is sent until it is answered.
- **Where it is kept:** `SetupAgreement` in `:node-core`, over the phone's `setup_agreement` preferences or the computer's settings. It holds the answer, its time, the parent's agreement and the version of the Terms.
  It is never in a check-in, a log line or a report. Both pages have the same name in a report, so the name can't give the answer away. The phone leaves the file out of backups.
- **`SetupAgreement.TERMS_VERSION`** is the date on https://enablit.pages.dev/terms/. Change both together.

## What is sent

| | Before the answer | 18 or older | Someone under 18 | After a withdrawal |
|---|---|---|---|---|
| Check-ins (versions, data totals) | no | as before | no | no |
| Push token, phone model | no | only when allowed | no | no |
| Oldest supported version (`/v1/public/config`, names nothing) | yes | yes | yes | yes |
| A problem report, when somebody presses Send | yes | yes | yes | yes |
| The relay, while the cloud is on | yes | yes | yes | the cloud is off |

- One gate each: `ControlPlane.mayCheckIn` on the phone, `CheckIns.checkInNow` on the computer. Every way to a check-in or a push token goes through it.
- **The relay goes on enforcing pauses and blocks.** The app itself may not know the reason, as after deleting a record.
- **A record from before** is deleted with the existing forget request as soon as "Someone under 18" is chosen, not only when the parent has agreed. `record_may_exist` / `control_record` is set before a check-in
  goes out, so one whose answer got lost counts too. If the deletion fails, the app says so, with a report, and tries again: when the app is opened or a check-in would be due (at most every 10 minutes on a phone,
  30 on a computer, there also with the cloud off), and with "Try now". A cloud that never sent anything sends no forget request either.
- An adult who had their record deleted stays silent after answering.

## Taking it back

Phone: More, Privacy. Computer: More, Advanced, What Enablit shares. Before it happens the app says what it does: the cloud turns off, any record at the service is deleted, the files stay on the drive.
The cloud goes off first, whatever the service answers, and stays off after a restart or an update. Whoever turns it on again gets the question again; "Someone under 18" alone doesn't start it, a parent has to agree.

## On the way

- **Firebase makes no token by itself** (`firebase_messaging_auto_init_enabled` is false). `ControlPlane.followPush` turns it on for an adult's cloud while notifications are allowed, and deletes the token otherwise.
- **Android 8 to 12** don't ask about notifications, so the app does ("Tell you when your cloud stops?"), once, and has a switch under More, Privacy.
- **Guests:** where the owner adds or invites somebody, one line says that a parent or guardian has to agree. The web console has no such place. Visitors of a share link are asked nothing.
- **On the computer**, "Remove Enablit's data" deletes the reports that wait too, the switch for computer details starts off, and Advanced opens the Terms as well as the Privacy Policy.

## Limits

- An adult can't change their answer to "Someone under 18" later without setting the app up again. Only the way back from under 18 exists.
- Nothing stops a young person from choosing "18 or older" or ticking the parent's boxes.
- **A failed deletion** has the same words, code and log lines for everybody (`RecordNotDeleted`, `RECORD_NOT_DELETED`), without the place in the code, which would tell a child's cloud from an adult's.
  The log does show that a deletion was asked for, and a cloud without check-ins has none in its log. Neither says why, but somebody who knows the app could guess.
- A problem report can say what kind of phone or computer it is from, also for someone under 18, but only when somebody turns that switch on in the report.
- The relay sees what it always sees of a cloud that is on: its code, internet addresses, and the data passing through.

## Tests

`SetupAgreementTest` (node-core); `UnderEighteenTest`, `AgeQuestionInTheAppTest`, `ForgetThisPhoneTest` (phone); `AppModelTest`, `CheckInsTest`, `ScreensTest` (computer). Checks for real devices: [ledger](DEVICE_TEST_LEDGER.md), U1 to U9.
