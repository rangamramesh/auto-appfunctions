# Fahrtenbuch Voice: a tamper-proof logbook that AI agents can fill in

A German vehicle logbook (*Fahrtenbuch*) for Android. Trips are recorded automatically when
you drive, odometer readings come from the car through Android Auto, and an AI agent such as
Gemini completes the entries through **Android AppFunctions**: *"That drive to Potsdam was a
client visit at Müller GmbH."* The logbook is append-only and hash-chained, so changes and
deletions are visible, as the tax office requires.

![Agent call demo](docs/screenshot-agent-call.jpg)

▶ [Watch the 30-second ad](docs/ad.mp4) · [v1 demo with adb](docs/demo.mp4)

> No AI model runs inside the app. The app declares functions; the agent decides when to call
> them. For testing you play the agent with `adb`.

## What's new in v2

| Area | v1 (demo) | v2 |
| --- | --- | --- |
| Storage | Editable JSON file | Room database, **append-only**: SQLite triggers refuse every UPDATE and DELETE |
| Integrity | None | Every row is SHA-256 **hash-chained** to the one before; `verifyLogbook` and the export show a checksum |
| Corrections | Overwrite | New revision with a **reason**; the full history stays visible |
| Locking | None | Entries lock **7 days** after logging; trips can only be added for the last 7 days |
| Business trips | Purpose | Purpose **and business partner** required |
| Capture | Typed or spoken | **Automatic trip detection**: vehicle transitions + GPS distance + optional car Bluetooth filter |
| Odometer | Calculated | **Read from the car** through Android Auto when connected, otherwise calculated |
| Agent functions | 3 | 6: `logTrip`, `listPendingTrips`, `classifyTrip`, `getMonthSummary`, `exportLogbook`, `verifyLogbook` |
| Export | Month CSV | Month or year, **PDF** for the tax office or **CSV** for payroll, with totals and checksum |
| Quality | — | `:core` module with JVM unit tests, Room instrumented tests, Hilt, GitHub Actions CI, release signing, R8, privacy policy |

## How it works

```mermaid
sequenceDiagram
    actor Driver
    participant AR as Activity Recognition
    participant Rec as TripRecorderService (GPS)
    participant Auto as Android Auto (odometer)
    participant Repo as LogbookRepository
    participant DB as Room (append-only, hash chain)
    participant Agent as AI agent (Gemini / adb)

    Driver->>AR: gets into the car
    AR->>Rec: IN_VEHICLE enter → start foreground service
    Auto-->>Repo: odometer reading (if connected)
    Driver->>AR: gets out
    AR->>Rec: IN_VEHICLE exit → stop
    Rec->>Repo: recordDetectedTrip(distance, addresses, odometer)
    Repo->>DB: append revision #n (prevHash = hash #n-1)
    Rec-->>Driver: notification "Drive recorded: add the purpose"
    Driver->>Agent: "That was a client visit at Müller GmbH"
    Agent->>Repo: listPendingTrips → classifyTrip(id, BUSINESS, purpose, partner)
    Repo->>DB: append CLASSIFIED revision
    Agent-->>Driver: "Trip 12 to Potsdam is logged as business."
```

Agents can add and complete trips and read reports. **Corrections and cancellations are only
possible in the app, by the user, with a reason**: the logbook is a tax record.

## Project structure

```
core/   Plain-Kotlin rules, no Android APIs, fully unit tested
  Ledger.kt          create / classify / correct / void → one new revision each
  HashChain.kt       SHA-256 chain and verification
  Reports.kt         month totals and the tax-office CSV
  DistanceTracker.kt GPS distance with noise filtering
app/
  data/              Room entity + DAO (insert/read only), triggers, repository, settings
  appfunctions/      the 6 AppFunctions and their return types
  detection/         activity transitions, Bluetooth car filter, recorder service, notifications
  auto/              Android Auto CarAppService reading the odometer
  ui/                Compose: Trips, Month (integrity + export), Settings
```

## Build

- Android Studio with **Android Gradle Plugin 9.1+** (this project uses 9.5.1) and **compileSdk 37**
- Android 16 (API 36) or later for AppFunctions; the app itself runs from Android 8

```bash
./gradlew :core:testDebugUnitTest          # logbook rules
./gradlew :app:installDebug
./gradlew :app:connectedDebugAndroidTest   # append-only database, on an emulator
```

In a debug build, **Settings → Add demo trips** fills the logbook, including one drive that
waits for a purpose.

### Release

Signing reads `FB_KEYSTORE_FILE`, `FB_KEYSTORE_PASSWORD`, `FB_KEY_ALIAS` and `FB_KEY_PASSWORD`
from the environment or `~/.gradle/gradle.properties`, never from the repo.

```bash
./gradlew :app:bundleRelease
```

## Test the agent functions with adb

```bash
adb shell cmd app_function list-app-functions --package com.rangam.fahrtenbuch
```

Check the exact parameter names in that output, then:

```bash
F=com.rangam.fahrtenbuch.appfunctions.TripAppFunctionService

# Log a business trip
adb shell "cmd app_function execute-app-function --package com.rangam.fahrtenbuch \
  --function '$F#logTrip' \
  --parameters '{\"distanceKm\": 42.0, \"destination\": \"Potsdam, Am Kanal 12\", \"tripType\": \"BUSINESS\", \"purpose\": \"Client visit\", \"businessPartner\": \"Müller GmbH\"}'"

# Drives recorded automatically that need a purpose
adb shell "cmd app_function execute-app-function --package com.rangam.fahrtenbuch \
  --function '$F#listPendingTrips' --parameters '{}'"

# Complete one of them (use an id from the list)
adb shell "cmd app_function execute-app-function --package com.rangam.fahrtenbuch \
  --function '$F#classifyTrip' \
  --parameters '{\"tripId\": 5, \"tripType\": \"BUSINESS\", \"purpose\": \"Flight to Munich\", \"businessPartner\": \"Siemens AG\"}'"

# Integrity check and export
adb shell "cmd app_function execute-app-function --package com.rangam.fahrtenbuch --function '$F#verifyLogbook' --parameters '{}'"
adb shell "cmd app_function execute-app-function --package com.rangam.fahrtenbuch --function '$F#exportLogbook' --parameters '{\"period\": \"2026\", \"format\": \"PDF\"}'"
```

Watch every call: `adb logcat -s FahrtenbuchAF FahrtenbuchLog TripDetection TripRecorder`

## Test automatic detection

Activity Recognition doesn't fire on most emulators, and the recorder service isn't exported,
so adb can't start it. In a debug build:

1. **Settings → Record drives automatically**, and allow location.
2. **Settings → Start recording now (debug build)**.
3. Play a GPX route in the emulator's Extended Controls (**⋯ → Location**).
4. Stop from the notification. The drive appears under **Needs a purpose**.

On a real phone, turn on **Settings → Record drives automatically**, allow location "all the
time", and drive.

## Export the logbook

- **In the app:** **Month → Export**, choose **This month** or the **whole year**, then
  **PDF for the tax office** or **CSV**. The share sheet opens (email, Drive, …).
- **By an agent:** *"Export my logbook for 2026 as PDF."* `exportLogbook(period, format)` saves
  the file to **Download/Fahrtenbuch** on the phone and tells the user where it is, with the
  totals and the integrity result.

Both formats list every trip in the period: date, times, odometer at start and end (and
whether it came from the car), km, start, destination, purpose, business partner, type, status
and number of revisions. They end with the totals per type and the logbook checksum. The CSV
uses German column names and `;` separators, so it opens directly in a German Excel.

The exported file is a copy and can be edited once it leaves the app. The tamper-proof record
is the hash-chained database inside the app; compare a file's checksum with
**Settings → Check integrity** to show it matches.

## Test Android Auto

Use the [Desktop Head Unit](https://developer.android.com/training/cars/testing/dhu) with a
debug build (the host validator allows all hosts in debug builds). Allow odometer access on the
car screen. Real odometer values depend on the car.

**Publishing note:** Google reviews Android Auto apps by category, and a trip logbook has no
dedicated one. The manifest declares the IoT category so the app runs in the DHU; before
publishing to Play, confirm with Google which category, if any, applies, or ship the Android
Auto part as a separate build.

## Known limits

- **Built in CI, not yet on real hardware.** GitHub Actions builds the app, runs lint, the
  `:core` unit tests and the Room tests on an API 36 emulator for every push. It hasn't run on
  a real phone, in a real car, or through the Desktop Head Unit yet.
- **Gemini.** As of May 2026, Gemini calls AppFunctions only in a private preview with trusted
  testers. Until then, test with adb or Google's AppFunctions test agent, and apply to the
  early access program to ship it
  ([Android Developers Blog](https://android-developers.googleblog.com/2026/05/android-ai-intelligence-system.html)).
- **Tax compliance.** The design follows the published requirements (prompt entries, no silent
  changes, business partner, odometer readings), but no logbook app is officially certified in
  Germany. Have a tax advisor review it before relying on it.
- **The PDF isn't digitally signed.** It carries the checksum, which proves a match only
  against the app's own database.
- **v1 data isn't imported, on purpose.** v1 was a demo that filled its file with sample trips;
  v2 starts with an empty logbook so no sample data ends up in a tax record.

See [PRIVACY.md](PRIVACY.md) for what the app stores and shares.
