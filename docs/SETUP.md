# Setup

OpenSplit needs a Firebase project. The app **will not build** without a
`google-services.json`, because the `com.google.gms.google-services` Gradle plugin
requires it.

## 1. Prerequisites

- Android Studio (latest stable) or the Android SDK command-line tools
- JDK 11+
- A Google account (for Firebase)

## 2. Create the Firebase project

1. Go to the [Firebase console](https://console.firebase.google.com/) and create a
   project.
2. Add an **Android app** with the package name / application ID:

   ```
   com.opensplit
   ```

   (This is the `applicationId` in `app/build.gradle.kts`. If you change that value,
   register the app under the new ID instead.)
3. Download the generated **`google-services.json`** and place it at:

   ```
   app/google-services.json
   ```

   This file is git-ignored on purpose — never commit it.

## 3. Enable Firebase services

In the Firebase console:

- **Authentication** → enable **Email/Password** and **Google** sign-in.
- **Cloud Firestore** → create a database.
- Deploy the security rules from [`firestore.rules`](../firestore.rules):

  ```bash
  # with the Firebase CLI
  firebase deploy --only firestore:rules
  ```

  The app also enables **offline persistence**, so it works without a connection and
  syncs when back online.

## 4. Gemini API key (optional — receipt scanning)

Receipt OCR uses the Gemini API. Copy `.env.example` to `.env` and set your key:

```
GEMINI_API_KEY=your_key_here
```

The Secrets Gradle plugin injects it as `BuildConfig.GEMINI_API_KEY` at build time.
Without a key, the rest of the app works normally; only "Scan receipt (AI)" in the
itemized split is unavailable (it degrades gracefully with a toast).

## 5. Push notifications (free — Cloudflare Workers)

The app registers each signed-in user's FCM token on `users/{uid}.fcmToken` and shows
local notifications via `OpenSplitMessagingService`. Client SDKs cannot send FCM to
other devices, so one small job must run with server credentials.

The free option is the Cloudflare Worker in [`worker/`](../worker): a cron trigger runs
every minute, looks for expenses, settlements, membership/expense changes and friend
invites created since its last run, then sends the same FCM data messages as the
optional Cloud Functions. The Workers Free plan needs no card and no Blaze plan: 100,000
requests per day (only 1,440 are scheduled), 10 ms CPU per invocation and 50 subrequests
per invocation (the worker budgets 45 and continues on the next minute).

1. In the Firebase console open **Project settings → Service accounts** and click
   **Generate new private key**. This is free and does not enable billing.
2. Deploy the collection-group indexes the worker queries (also free, no Blaze):

   ```bash
   firebase deploy --only firestore:indexes
   ```

   Index builds can take a few minutes; until they finish, the worker log links to any
   missing index.
3. Install Wrangler and log in to your Cloudflare account once:

   ```bash
   cd worker
   npm install
   npx wrangler login
   ```
4. Deploy the worker, then store the service-account JSON as an encrypted secret:

   ```bash
   npx wrangler deploy
   npx wrangler secret put FIREBASE_SERVICE_ACCOUNT
   ```

   Paste the whole JSON file when prompted. The cron trigger in `wrangler.toml` starts
   on the next minute once the secret exists; the first run only initializes the
   checkpoint, so no backlog is sent.
5. Optional: set `MANUAL_RUN_SECRET` with the same command and `POST` to
   `https://opensplit-push.<your-subdomain>.workers.dev/run` with
   `Authorization: Bearer <secret>` to trigger a run. A plain `GET` to the worker URL
   reports that it is running, and `npx wrangler tail` streams logs.

How it behaves:

- **Expenses** notify every group member except the person who added the expense
  (including the friend in a one-to-one group).
- **Settlements** notify the other party, using the new `createdBy` field.
- **Activity** notifies members about joins/leaves and expense edits/deletes.
- **Friend invites** notify an existing user when an invite is sent to their email.
- The last processed timestamp is kept in Firestore at `system/pushNotifications`, so
  each poll only reads new documents.

Delivery lags by about a minute. If a minute has more notifications than the free
subrequest budget allows, the remainder is sent on the following minutes; the checkpoint
only advances past handled documents.

**Instant delivery (optional, requires Blaze):** deploy the Cloud Functions instead:

```bash
cd functions
npm install
firebase deploy --only functions
```

They use the shared logic in `functions/push-core.js`, while the worker implements the
same messages in `worker/src/index.js`. Do **not** run both the Worker and the functions
at the same time, or recipients get duplicate notifications.

## 6. Get an APK without a local toolchain (GitHub Actions)

Every push to `main` (or a manual run via the Actions tab → **Build Debug APK** →
*Run workflow*) builds `app-debug.apk` and uploads it as an artifact. Download it from
the run's **Artifacts** section, then `adb install -r app-debug.apk`.

- By default CI uses a placeholder `google-services.json` (`.github/google-services.debug.json`)
  so the build succeeds — the app installs and the UI works, but Firebase (sign-in, sync)
  won't function.
- For a fully working APK, add a repo secret **`GOOGLE_SERVICES_JSON`** =
  `base64 -w0 app/google-services.json` and the workflow will use it instead.

The wrapper is committed, so `./gradlew` works after `git pull` (Gradle 9.3.1).

## 7. Recurring expenses (Firestore index)

Recurring expenses are materialized by a daily WorkManager job that queries each of
your groups for due templates (`recurrence.nextOccurrence <= now`). Firestore
auto-creates the required single-field index on first run; if prompted in the console
or logs, follow the offered link to create it.

## 8. Run on an emulator or device

The Gradle **wrapper is committed**, so you don't need Gradle installed — use `./gradlew`
on macOS/Linux or `.\gradlew.bat` on Windows.

**Prerequisites:** `app/google-services.json` must be present (step 2.3) or the build stops
at the `google-services` plugin. For the friend-invite feature, deploy the Firestore rules
(step 3).

### One-command run (Linux/macOS)

With an emulator running (or a device connected via USB debugging):

```bash
./scripts/run-emulator.sh
```

It pulls the latest `main`, checks your emulator is connected, builds + installs the debug
APK (`:app:installDebug`), and launches OpenSplit — all in one step. Pass `--no-pull` to
build the current working tree without pulling.

> **Google sign-in not completing?** If the Google account chooser appears but sign-in
> doesn't finish, this build's signing **SHA-1** is almost certainly not registered in your
> Firebase project. Print it with:
> ```bash
> ./scripts/print-debug-sha1.sh
> ```
> then add the `SHA1` value in **Firebase console → Project settings → your Android app →
> Add fingerprint**, re-download `google-services.json` into `app/`, and re-run.

```bash
# 1. Get the latest code
git pull origin main

# 2. Start an emulator (or plug in a device with USB debugging enabled)
emulator -list-avds                 # list your AVDs
emulator -avd <your_avd_name>       # e.g. Pixel_7_API_34  (run in a separate terminal)
adb devices                         # must show it as "device" (not unauthorized/offline)

# 3. Build + install to the connected device/emulator, then launch
./gradlew :app:installDebug         # Windows: .\gradlew.bat :app:installDebug
adb shell monkey -p com.opensplit -c android.intent.category.LAUNCHER 1
```

**Android Studio (simplest):** open the project, pick your emulator/device in the toolbar
dropdown, and hit **Run ▶** — it builds, installs, and launches in one click.

### Build / test / lint

```bash
./gradlew :app:assembleDebug        # build the debug APK
./gradlew :app:testDebugUnitTest    # unit tests (split math, balances, currency)
./gradlew :app:lintDebug            # lint
```

Prefer not to build locally? Grab the prebuilt APK from
[Releases](https://github.com/SutharShantanu/OpenSplit/releases) (see the README).

## Troubleshooting

- **`File google-services.json is missing`** — you skipped step 2.3.
- **Sign-in fails with Google** — ensure the SHA-1 of your signing key is added to the
  Firebase Android app settings.
- **Permission-denied reads/writes** — confirm the Firestore rules from
  `firestore.rules` are deployed and you are signed in.

## 9. Firestore rules and push notifications

Deploy the security rules (invite links, friend requests, self-join) and the
collection-group indexes used by the free push worker:

```bash
firebase deploy --only firestore
```

Push fan-out is covered in §5: the Cloudflare Worker under `worker/` is the free
default; the Cloud Functions under `functions/` are an optional instant alternative for
Blaze projects. Without either, every feature still works and you just won't get pushes
for other people's actions. Users choose which notification types they want in Settings.

Invite links open `https://opensplit-fe83f.firebaseapp.com/join/<token>`. For Android to
open them in the app, add the SHA-256 of your signing key to the Firebase Android app
(App Links verification); otherwise paste the link into Groups → "Join with invite link".

