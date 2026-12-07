<div align="center">

# OpenSplit

**Free, open-source expense splitting for Android. Built-in Gemini AI, zero paywalls, no locked features.**

Split bills with roommates, trips, and friends. Track balances per currency, settle up with the
fewest payments, speak or scan receipts with built-in Gemini AI (or bring your own API key), and
review expenses even when offline.

[![Build](https://github.com/SutharShantanu/OpenSplit/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/SutharShantanu/OpenSplit/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/SutharShantanu/OpenSplit?label=release)](https://github.com/SutharShantanu/OpenSplit/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/SutharShantanu/OpenSplit/total)](https://github.com/SutharShantanu/OpenSplit/releases)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Material 3](https://img.shields.io/badge/Material-3%20Expressive-4C662B)

**[⬇️ Download latest APK](https://github.com/SutharShantanu/OpenSplit/releases/latest)** &nbsp;·&nbsp;
[Nightly build](https://github.com/SutharShantanu/OpenSplit/releases/download/nightly/OpenSplit.apk) &nbsp;·&nbsp;
[All releases](https://github.com/SutharShantanu/OpenSplit/releases)

</div>

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/onboarding_1.png" width="24%" alt="Onboarding: track expenses together" />
  <img src="docs/screenshots/onboarding_2.png" width="24%" alt="Onboarding: AI receipt parsing" />
  <img src="docs/screenshots/onboarding_3.png" width="24%" alt="Onboarding: always open" />
  <img src="docs/screenshots/signin.png" width="24%" alt="Sign in with Google" />
</p>
<p align="center">
  <img src="docs/screenshots/groups.png" width="24%" alt="Groups tab with net balance and pinned groups" />
  <img src="docs/screenshots/new_group.png" width="24%" alt="Create group sheet with avatar and currency" />
  <img src="docs/screenshots/group_detail.png" width="24%" alt="Group detail with expenses, split Settle Up button, and tabs" />
  <img src="docs/screenshots/add_expense.png" width="24%" alt="Add expense sheet with AI/Manual tabs and categories" />
</p>
<p align="center">
  <img src="docs/screenshots/activity.png" width="24%" alt="Activity feed with filters and timeline" />
  <img src="docs/screenshots/insights.png" width="24%" alt="Insights with monthly comparison, budgets, and cash flow" />
  <img src="docs/screenshots/people.png" width="24%" alt="People tab with per-currency friend balances and invite link" />
  <img src="docs/screenshots/invite_qr.png" width="24%" alt="Add friend QR code sheet and share targets" />
</p>
<p align="center">
  <img src="docs/screenshots/settings.png" width="24%" alt="Settings with profile, AI quota bar, and categorized preferences" />
  <img src="docs/screenshots/ai_settings.png" width="24%" alt="AI settings with built-in OpenSplit AI and optional BYOK" />
  <img src="docs/screenshots/appearance.png" width="24%" alt="Appearance and theme selection with font and accessibility options" />
  <img src="docs/screenshots/bug_report.png" width="24%" alt="In-app bug report with media attachments and diagnostics" />
</p>

---

## Install

1. Download `OpenSplit-v*.apk` from the **[latest release](https://github.com/SutharShantanu/OpenSplit/releases/latest)** (or `OpenSplit.apk` from [Nightly](https://github.com/SutharShantanu/OpenSplit/releases/download/nightly/OpenSplit.apk)).
2. Open it on your Android device (`Android 7.0+`) and allow installs from your browser when prompted.
3. Sign in with Google, pick your default currency, and create or join a group.

Or install via `adb`:

```bash
adb install -r OpenSplit-v1.0.70.apk
```

| Channel | What you get | When it updates |
|---|---|---|
| **Release** `v1.0.N` | Signed release **APK** + **AAB** + SHA-256 `checksums.txt` | Automatically after every green `main` build |
| **Nightly** (`nightly`) | Latest debug **APK** from `main` | Every push to `main` |
| **Payment Detection** (`v1.0.N-pd`) | Pre-release channel; includes the same UPI/bank notification listener as normal releases | Automatically after every green `payment-detection` build |

> **Payment detection on both channels**
>
> Normal releases and `-pd` pre-releases both declare `NotificationListenerService`, so automatic UPI/bank payment parsing is available in either build (`PaymentDetector.isIncluded()` checks at runtime). Google Play Protect often blocks sideloaded APKs that declare this service; on Android 13+ you may need to allow restricted settings for the app before granting notification access. The `-pd` channel remains the pre-release track.

---

## Features

### Groups & People
- **Group avatars & management:** Preset emoji, letter/monogram, custom image, or AI-suggested avatars from the group name; pin up to **3 groups** and archive settled groups without losing balances.
- **Per-currency accounting:** Group currency locks once expenses exist. Balances are strictly tracked and netted **per currency** across groups and 1:1 friends — never summed into mixed totals.
- **Invites, Links & QR:** Share group join links (`opensplit-fe83f.firebaseapp.com/join/<token>`) with configurable expiry (`1 hour` to `never`) and optional max use limits, or friend links (`/friend/<token>`), with a live **CameraX + ML Kit QR scanner**, App Links web fallback (`hosting/index.html`), and a **Share via** bar (SMS, WhatsApp, Email, Telegram, System chooser).
- **Friend requests & 1:1 splits:** Send invites by email, accept/decline incoming requests, and split direct expenses outside named groups.

### Expenses
- **Five split modes:** **Equal**, **Exact**, **Percentage**, **Shares**, and **Itemized** (assign line items to people with a live proportional **tax & tip calculator**).
- **Rich metadata:** Multi-payer expenses, arbitrary participant subsets, auto-suggested categories, notes, and image/PDF receipt attachments (Firebase Storage).
- **Recurring bills:** Daily, weekly, fortnightly, monthly, or yearly schedules with pause/resume, materialized automatically on the creator's device via `WorkManager` (`RecurringExpenseWorker`).
- **History, Comments & Recovery:** Field-by-field **edit history** (`ExpenseChange`), **per-expense comment threads**, instant **undo** on delete, and a 90-day **Recently deleted** trash screen (with individual restore and Empty Trash).
- **Search & Filters:** Global search across groups, friends, and expenses, plus category chips, sort order, actor filters, and date ranges.

### Settle Up & Payment Detection
- **Minimal transfers:** `DebtSimplifier` minimizes the number of payments needed across a group (`simplifyDebts` toggle per group).
- **UPI & payment methods:** Record settlements as **UPI**, **Cash**, **Bank transfer**, or **Other**. Add your UPI ID (`name@bank`) in Account & Security so friends can launch one-tap UPI payments from Settle Up.
- **Settlement history & reminders:** Cross-group settlement ledger plus periodic `WorkManager` debt reminder notifications (`DebtReminderWorker`).
- **Payment detection (normal and `-pd` builds):** Parses local notifications from GPay, PhonePe, Paytm, BHIM, Amazon Pay, CRED, major Indian banks, and bank sender SMS IDs on-device to pre-fill expenses or settlements — notification text is never saved, synced, or logged.

### Insights & Data Management
- **Interactive analytics:** Filter by `All Groups` or individual groups across `Month`, `Year`, and `All Time` periods with Month Summary cards, Month-over-Month change badges, Weekly & Monthly Cash Flow bar charts, interactive Category Donut breakdowns, and rule-based local takeaways.
- **Category budgets:** Set monthly budgets per category and monitor usage with wavy progress indicators.
- **Export & Settings Backup:** Export expenses to **CSV**, **JSON**, or **PDF**, inspect real-time Firestore **Cloud Sync** latency, clear cache, and **Back up / Restore** app preferences (theme, currency, notifications, budgets, pinned groups — excluding API keys) as `opensplit-settings.json`.
- **Import a group from CSV.** In **Account → Backup & Export → Import a group**, choose an export with `Date,Description,Category,Cost,Currency` followed by one signed balance column per member. Review the balances, select your own name, and optionally link other members by their OpenSplit account emails. Blank emails create named guests. The import supports single-currency, single-payer expenses and two-person payment rows. Reopening the same file on the same account takes you back to the imported group.

### Built-in Open-Source AI + Optional Bring Your Own Key (BYOK)
OpenSplit includes pre-hosted open-source AI out of the box (requiring no API key and no paid Google account) and optionally lets you connect your own keys for higher throughput:

- **OpenSplit AI (Built-in Open Source):** Uses pre-hosted keyless OpenAI-compatible open-weight models (**Pollinations `gpt-oss-20b`**, **OVHcloud `Meta-Llama-3_3-70B-Instruct`**, **`gpt-oss-120b`**, **`Mistral-Small-3.2`**, and **`Qwen2.5-VL` / `qwen3-vl`** for receipts) with instant on-device heuristic fallbacks.
- **Optional BYOK (Unlimited):** Configure encrypted keys (`EncryptedSharedPreferences`) for **Anthropic Claude**, **OpenAI**, **Google Gemini**, **Groq**, **Mistral AI**, **DeepSeek**, or any **Custom / Local OpenAI-compatible** endpoint (e.g., Ollama, OpenRouter) with automatic fallback across saved keys and live model discovery + key testing.
- **Where AI helps:**
  - **Describe an expense (Voice or Text):** Type plain sentences or tap the mic to speak splits with on-device speech recognition and a real-time audio visualizer (`VoiceVisualizerIconButton`).
  - **Receipt scanning:** Extract merchant, total, date, payer, and itemized line items from camera photos, gallery images, or PDFs.
  - **Smart categories, split suggestions, group icon picks, and spending insights:** Every AI feature can be toggled individually and has an offline heuristic fallback.

### Experience, Widgets & Diagnostics
- **Material 3 Expressive (`1.5.0-rc01`):** 100% Jetpack Compose using the **Sage green** baseline palette (`#4C662B`) or dynamic wallpaper colors (`Wallpaper colours`), `System / Light / Dark` modes, **Google Sans Flex** + **JetBrains Mono** bundled variable typography (monospaced aligned currency digits), `FloatingNavBar`, `ActionFabMenu`, `HeaderButtonGroup`, `SplitButton`, wavy progress indicators, haptic feedback, and `Reduce motion` support.
- **Adaptive layouts:** `WideNavigationRail` and two-pane `ListDetail` navigation on tablets and foldables (`>= 600dp`).
- **Widgets, Tile & Shortcuts:** **Glance** Balance and Quick Actions home-screen widgets, **Quick Settings Tile** (`Add Expense`), and long-press **Launcher Shortcuts** (`Add expense`, `Settle up`, `Scan QR`).
- **In-app Updates & Bug Reporting:** Checks GitHub Releases directly, shows release notes / What's New sheets, verifies SHA-256 checksums (`checksums.txt`), and installs via Android `PackageInstaller`. Includes automatic crash log capture on next launch (`CrashReportDialog`), an in-app **Report a bug** flow with up to 5 media attachments + device diagnostics, and **Open Source Licenses** (`AboutLibraries`).
- **Offline-first:** Cloud Firestore persistent cache lets you browse and queue writes without an internet connection.

---

## How It Works

### Settling with the Fewest Payments

Raw balances after a trip often form a web of small debts. `DebtSimplifier` computes net balances per person and greedily matches creditors with debtors so everyone settles in minimal transfers.

```mermaid
flowchart LR
  subgraph Before["Before: 5 payments"]
    direction LR
    A1[Alex] -- "₹500" --> B1[Bea]
    B1 -- "₹300" --> C1[Chen]
    C1 -- "₹200" --> A1
    A1 -- "₹400" --> C1
    B1 -- "₹100" --> A1
  end
  subgraph After["After: 2 payments"]
    direction LR
    A2[Alex] -- "₹600" --> C2[Chen]
    B2[Bea] -- "₹100" --> C2
  end
  Before -. "DebtSimplifier" .-> After
```

### Architecture

Clean MVVM across `ui/`, `domain/`, and `data/` layers. ViewModels interact with domain repository interfaces via manual DI (`di/AppContainer.kt`) rather than accessing Firestore directly.

```mermaid
flowchart TB
  UI["ui/<br/>Compose screens · ViewModels · NavGraph · M3E Theme"]
  DOM["domain/<br/>Models · Repository interfaces · SplitCalculator · DebtSimplifier"]
  DATA["data/<br/>Firestore + DataStore repositories · AI proxy/providers · PDF/CSV/JSON export"]
  FB[("Firebase Auth · Cloud Firestore<br/>Storage · FCM · Cloud Functions")]
  AI[("Built-in Open-Source AI<br/>(gpt-oss · Llama 3.3 · Qwen VL)<br/>or BYOK / Ollama")]
  WM["WorkManager + Glance<br/>Recurring bills · Reminders · Widgets"]

  UI --> DOM
  DATA -. implements .-> DOM
  DATA --> FB
  DATA --> AI
  WM --> DATA
```

```
app/src/main/java/com/opensplit/
  domain/     models, repository interfaces, pure logic (SplitCalculator, DebtSimplifier, BalanceCalculator)
  data/       Firebase/DataStore repos, AI service & providers, export generators, WorkManager workers, updater
  di/         AppContainer (manual DI with test override hooks)
  service/    FCM messaging, local notifications, payment notification parser
  ui/         screens, viewmodels, navigation, M3 Expressive theme, shared components
  widget/     Glance home-screen widgets and Quick Settings tile
  util/       CurrencyFormatter, UPI validator, storage stats, crash log
functions/    Optional instant push fan-out via Cloud Functions (Blaze plan)
worker/       Free Cloudflare Worker cron that polls Firestore and sends FCM pushes
hosting/      App Links fallback landing page (/join & /friend)
```

---

## Tech Stack

| Area | Choice |
|---|---|
| Language & Toolchain | Kotlin `2.4.0`, AGP `9.4.1`, Gradle `9.6.0` |
| SDK | `compileSdk 37`, `targetSdk 36`, `minSdk 24` |
| UI | Jetpack Compose, Material 3 Expressive (`1.5.0-rc01`), Haze (`1.3.1`), Material Symbols Rounded |
| Typography | Bundled variable fonts: **Google Sans Flex** & **JetBrains Mono** |
| Architecture & DI | MVVM (`domain / data / ui`), Manual DI (`di/AppContainer`) |
| Backend | Firebase BoM `34.12.0` (Auth, Cloud Firestore offline persistence, Storage, FCM, Cloud Functions) |
| Local Persistence | Preferences DataStore (`1.1.7`), `EncryptedSharedPreferences` (`security-crypto 1.1.0`) |
| Background & Widgets | WorkManager (`2.10.0`), Jetpack Glance (`1.2.0`), Quick Settings Tile |
| Camera & QR | CameraX (`1.5.0`), ML Kit Barcode Scanning (`18.3.1`), ZXing (`3.5.3`) |
| Performance & OSS | Baseline Profiles (`baselineprofile` module + `profileinstaller`), AboutLibraries (`15.0.3`) |
| Testing | JUnit4, Coroutines Test (`1.10.2`), Robolectric (`4.16.1`), Roborazzi (`1.59.0`) |

---

## Build It Yourself

Full environment setup instructions live in **[docs/SETUP.md](docs/SETUP.md)**.

```bash
# 1. Place your Firebase config at app/google-services.json (git-ignored)
# 2. Optional: create .env with GEMINI_API_KEY=... (see .env.example)
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Additional useful Gradle / helper commands:

```bash
./gradlew :app:verifyRoborazziDebug   # Verify Roborazzi UI screenshots
./gradlew :app:recordRoborazziDebug   # Update Roborazzi golden screenshots
./gradlew :app:lintDebug              # Run Android Lint
./scripts/run-emulator.sh             # Pull, build, install, and launch on connected AVD/device
./scripts/print-debug-sha1.sh         # Print signing SHA-1 for Firebase Google Sign-In
```

---

## CI/CD

Both APKs and AABs are built and published automatically by GitHub Actions:

```mermaid
flowchart LR
  P["push to main / payment-detection"] --> B["Build Debug APK<br/>(android.yml)"]
  B -- "success on main" --> N[("nightly release<br/>OpenSplit.apk")]
  B -- "workflow_run: success" --> R["Publish Release<br/>(release.yml)"]
  T["push tag v* / manual dispatch"] --> R
  R --> V[("v1.0.N / v1.0.N-pd<br/>APK · AAB · checksums.txt")]
```

- **[`.github/workflows/android.yml`](.github/workflows/android.yml):** Runs unit tests (`:app:testDebugUnitTest`) and builds `OpenSplit.apk` on pushes to `main` and `payment-detection`, uploads the artifact, and refreshes the `nightly` rolling pre-release on `main`.
- **[`.github/workflows/release.yml`](.github/workflows/release.yml):** Triggers after **Build Debug APK** succeeds (or on `v*` tag / manual dispatch), builds signed release APK + AAB, generates `checksums.txt`, and publishes `OpenSplit-v1.0.<run_number>` (or `-pd` pre-release from `payment-detection`).

### Repository Secrets

Configured under **Settings → Secrets and variables → Actions**:

| Secret | Purpose | If missing |
|---|---|---|
| `DEBUG_KEYSTORE_BASE64` | `base64 -w0 debug.keystore` for consistent Google Sign-In SHA-1 | Workflows fail fast rather than signing with a throwaway key |
| `GOOGLE_SERVICES_JSON` | `base64 -w0 app/google-services.json` | Falls back to `.github/google-services.debug.json` (UI runs, Firebase disabled) |
| `GEMINI_API_KEY` | Optional default Gemini key injected into `BuildConfig` | Empty string (`""`) |
| `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | Production release keystore signing | Falls back to `DEBUG_KEYSTORE_BASE64` |

---

## Roadmap

Planned improvements — open an issue to vote or contribute:

- [ ] **Guests / shadow members:** Add people without an OpenSplit account and let them claim their balance later via invite link.
- [ ] **Offline draft queue:** Save partial expenses offline and review queued drafts before posting.
- [ ] **Approximate currency conversion:** Optional cached exchange-rate display (strictly informational; never used to mix balances).
- [ ] **Biometric app lock:** Optional fingerprint / device credential lock on launch.
- [ ] **Localization:** Translations beyond English.
- [ ] **F-Droid & Play Store:** Packaging and store metadata compliance.

**Recently shipped:** Material 3 Expressive UI overhaul with Sage baseline theme and Google Sans Flex / JetBrains Mono typography, keyless pre-hosted open-source AI default (`gpt-oss-20b`, `Llama 3.3`, `Qwen VL`) with on-device fallback and optional BYOK, voice expense entry with live audio visualizer, itemized tax & tip proportional calculator, per-expense comments & edit history, UPI VPA settlement deep links, Payment Detection in both release channels, settings JSON backup/restore, Glance home-screen widgets & Quick Settings tile, Baseline Profiles, crash report recovery dialog, and SHA-256 verified in-app updates.

---

## Contributing

See **[CONTRIBUTING.md](CONTRIBUTING.md)**. Keep it free, Material 3 only, respect the `ui` / `domain` / `data` boundaries, and add unit tests whenever modifying split, balance, or currency logic.

## License

Open source. A `LICENSE` file is still to be chosen before wider distribution.
