# Progress safety

Clearing the app *cache* never touches progress. Uninstalling the app does, and on Android so does
"Clear storage". Two independent layers protect against that.

| Layer | Who gets it | Survives reinstall | Survives "Clear storage" | New phone |
|---|---|---|---|---|
| Android Auto Backup | everyone with Google backup on | yes, last backup | no | yes |
| Google sign-in + Firestore | optional, Android | yes | yes | yes |
| iCloud key-value store | planned for iOS | to be verified | n/a | yes |

Moving progress between Android and iPhone is deliberately not supported.

## Auto Backup

Android copies the app about once a day when the device is idle and on Wi-Fi. The rules in
`androidApp/src/main/res/xml/` list the files explicitly:

- `polish_thousand_progress`, `polish_thousand_resume`: guest progress, backed up.
- `polish_thousand_access`: premium and paywall flags, **never** backed up. A restored backup must not grant premium.
- `polish_thousand_device`: random sync device id, not backed up.
- `polish_thousand_*_firebase_<uid>`: local copy of a signed-in account, not backed up because the cloud has it.

## Cloud sync

- One document per user: `users/{uid}/state/progress`.
- Uploads happen at the end of a lesson or review, on reset, on language change, and when the app goes to
  the background with unsent changes. A tap inside a lesson only marks the progress as changed.
- On return to the app a read happens only if something is unsent or the last sync is older than 15 minutes.
- An unchanged document is not written.
- The guest scope stays active until the first successful sync, so a failed sign-in never hides progress.
- A reset made as a guest does not wipe the account on sign-in.

### Stored format

The document holds `ownerUid`, `schemaVersion`, `updatedAt`, and `progress`: one text field written by
`ProgressSnapshotCodec`. It is compact on purpose, because every sync downloads all of it: about 13 KB for 300
words and 43 KB for all 1000. The rules reject anything above 150,000 characters. Text that cannot be read
counts as a failed sync and is never overwritten.

### Cost

On the Spark plan without a billing account nothing can be charged. When a limit is reached the cloud stops and
the app keeps working locally. A day of use is roughly 6 reads and 4 writes, so with everyone signed in and 300
words on average the free limits are reached at about:

- traffic, 10 GiB a month: 4,600 daily active users;
- writes, 20,000 a day: 5,000;
- reads, 50,000 a day: 8,300.

Do not link a billing account to the project without need: that moves it to Blaze, which has no hard spending
limit for Firestore. Enable App Check first.

## Firebase setup

Project `polishthousand-54c88`, Spark plan. Sign-in, sync, restore, and account deletion were checked with a real
Google account:

- Google sign-in is enabled and the debug key fingerprints (SHA-1, SHA-256) are registered.
- The Firestore database is in `eur3`.

After every change of `firestore.rules` publish them in the console (Firestore → Rules), or publish rules and
indexes with `npx firebase-tools deploy --only firestore --project polishthousand-54c88`.

Still needed for the store build: add the Play App Signing fingerprints (Play Console → App integrity) under
Project settings → Android app. Without them sign-in fails only in the version installed from Google Play. Add
the upload key too if builds signed with it are installed directly.

`androidApp/google-services.json` is gitignored. Download it from Project settings on a new machine. Sign-in
stays hidden in builds whose file has no web OAuth client. Local fingerprints:
`./gradlew :androidApp:signingReport`.

Sign-in needs a device with current Google Play services. The `Pixel_6` emulator image (Android 12) is too old.

## Before a store release

- Privacy policy that names the Google account email, the user id, and learning progress.
- A public web page where a user can request account deletion (required by Google Play in addition to the
  button in Settings).
- Play Console → Data safety, including the deletion link.

## iOS plan

Needs a paid Apple Developer Program membership. Implement `CloudProgressGateway` on top of
`NSUbiquitousKeyValueStore` (1 MB limit) and reuse `ProgressMergePolicy` and `ProgressSnapshotCodec`. No Firebase and no account.
Apple does not state clearly that the data survives a reinstall, so test that on a real iPhone first.
