# Fahrtenbuch Voice — an Android app that AI agents can operate

A German vehicle logbook (*Fahrtenbuch*) that exposes its features as **Android AppFunctions**.
Instead of typing every trip, you say *"Log 42 km to the client in Potsdam"* and an AI agent
such as Gemini calls the app's `logTrip` function. At the end of the month the agent can export a
CSV in the format the tax office expects.

![Agent call demo](docs/screenshot-agent-call.jpg)

▶ [Watch the 30-second demo](docs/demo.mp4) (animated walkthrough of the real adb commands and logs)

> No AI model runs inside the app. The app only **declares** functions; the agent turns your
> sentence into a function call. For testing you play the agent yourself with `adb`.

## How it communicates

```mermaid
sequenceDiagram
    actor User
    participant Agent as AI agent (Gemini, or you via adb)
    participant OS as Android AppFunctions
    participant Svc as TripAppFunctionService (logTrip)
    participant Logic as Logbook.validate()
    participant Repo as TripRepository
    participant UI as Open app screen

    User->>Agent: "Log 42 km to the client in Potsdam"
    Agent->>OS: execute logTrip(distanceKm=42, destination, purpose, tripType)
    OS->>Svc: binds the service and calls logTrip()
    Svc->>Logic: check km, trip type, purpose, date
    alt invalid input
        Logic-->>Svc: InvalidTripException
        Svc-->>Agent: AppFunctionInvalidArgumentException("Business trips need a purpose…")
        Agent-->>User: asks for the missing detail
    else valid
        Svc->>Repo: addTrip(..., source = AGENT)
        Repo->>Repo: save logbook.json
        Repo-->>UI: StateFlow update → trip highlighted purple
        Svc-->>Agent: LoggedTrip(id, odometer, confirmation)
        Agent-->>User: "Logged 42,0 km to Potsdam (business)"
    end
```

Every step is logged to Logcat under the tag `FahrtenbuchAF` (see [Watch the logs](#watch-the-logs)).

## The three AppFunctions

| Function | What an agent uses it for | Returns |
|---|---|---|
| `logTrip(distanceKm, destination, purpose = "", tripType = "BUSINESS", date = null)` | "Log 42 km to Potsdam" | `LoggedTrip` with odometer readings and a confirmation sentence |
| `getMonthSummary(month = null)` | "How much did I drive for work in December?" | `MonthSummary` with total, business, private and commute km |
| `exportLogbook(month = null)` | "Export my logbook for the tax office" | `LogbookExport` with the file name and the CSV |

The KDoc on each function in
[`BaseTripAppFunctionService.kt`](app/src/main/kotlin/com/rangam/fahrtenbuch/appfunctions/BaseTripAppFunctionService.kt)
is what the agent reads, so it's written for the agent. App-wide instructions for agents are in
[`res/xml/app_metadata.xml`](app/src/main/res/xml/app_metadata.xml).

## Project structure

```
app/src/main/kotlin/com/rangam/fahrtenbuch/
├── appfunctions/
│   ├── BaseTripAppFunctionService.kt  # @AppFunctionDeclaration functions (KSP generates the service)
│   └── Models.kt                      # @AppFunctionSerializable return types
├── data/
│   ├── Logbook.kt                     # pure rules: validation, totals, CSV (unit tested)
│   ├── TripRepository.kt              # JSON file + StateFlow, shared by UI and service
│   └── DemoData.kt                    # sample Berlin trips
├── ui/                                # Jetpack Compose: Trips, Month, AppFunctions tabs
└── FahrtenbuchApp.kt                  # holds the single repository
```

## Requirements

- Android Studio with **Android Gradle Plugin 9.1.0 or later** (this project uses 9.5.1) and **compileSdk 37**
- An emulator or phone with **Android 16 (API 36) or later**. The app runs on older versions, but agents can only call AppFunctions on Android 16+.
- AppFunctions library `androidx.appfunctions:appfunctions:1.0.0-rc01` with its KSP compiler

Build versions follow Google's official sample, [android/appfunctions](https://github.com/android/appfunctions).

## Build and install

```bash
./gradlew :app:installDebug
./gradlew :app:testDebugUnitTest   # logbook rules
```

Open the app once so it creates its logbook with demo trips.

## Test it with adb (you play the agent)

**1. Check that Android registered the functions**

```bash
adb shell cmd app_function list-app-functions --package com.rangam.fahrtenbuch
```

You should see three functions whose IDs end in `#logTrip`, `#getMonthSummary` and `#exportLogbook`.
Check the exact parameter names in this output before running the next commands.

**2. Log a trip**, with the app open on screen:

```bash
adb shell "cmd app_function execute-app-function \
  --package com.rangam.fahrtenbuch \
  --function 'com.rangam.fahrtenbuch.appfunctions.TripAppFunctionService#logTrip' \
  --parameters '{\"distanceKm\": 42.0, \"destination\": \"Potsdam, Am Kanal 12\", \"purpose\": \"Client visit\", \"tripType\": \"BUSINESS\"}'"
```

The trip appears at the top of the list, highlighted purple with a "Logged by an AI agent" banner.

**3. Ask for the month summary**

```bash
adb shell "cmd app_function execute-app-function \
  --package com.rangam.fahrtenbuch \
  --function 'com.rangam.fahrtenbuch.appfunctions.TripAppFunctionService#getMonthSummary' \
  --parameters '{}'"
```

**4. Export the logbook**

```bash
adb shell "cmd app_function execute-app-function \
  --package com.rangam.fahrtenbuch \
  --function 'com.rangam.fahrtenbuch.appfunctions.TripAppFunctionService#exportLogbook' \
  --parameters '{\"month\": \"2026-12\"}'"
```

**5. Try a bad call** (a business trip with no purpose) to see the error an agent gets back:

```bash
adb shell "cmd app_function execute-app-function \
  --package com.rangam.fahrtenbuch \
  --function 'com.rangam.fahrtenbuch.appfunctions.TripAppFunctionService#logTrip' \
  --parameters '{\"distanceKm\": 12.0, \"destination\": \"Spandau\", \"purpose\": \"\", \"tripType\": \"BUSINESS\"}'"
```

`adb shell cmd app_function` on its own prints help for every option.

## Watch the logs

In a second terminal:

```bash
adb logcat -s FahrtenbuchAF
```

A successful call looks like this:

```
I FahrtenbuchAF: logTrip ← distanceKm=42.0 destination="Potsdam, Am Kanal 12" purpose="Client visit" tripType=BUSINESS date=null
D FahrtenbuchAF: logTrip   validated: type=BUSINESS day=2026-12-20
I FahrtenbuchAF: logTrip → saved id=7 odometer 48547→48589: Logged 42,0 km to Potsdam, Am Kanal 12 (business) on 2026-12-20.
```

A rejected call logs `logTrip ✗ invalid argument: …` with the message the agent receives.

## Testing with real Gemini

Gemini only calls AppFunctions of apps in Google's **Connected Apps Platform** developer preview.
You register an Android MCP connected app in Google Connected Console, upload the app bundle to a
testing track and add the same testers to both. Until then, adb is the way to test.

## Recording the demo

1. Run the emulator (Android 16+) next to a terminal. Open the app on the **Trips** tab.
2. Start `adb logcat -s FahrtenbuchAF` in the terminal's second pane.
3. Run the `logTrip` command. The trip appears at once and the log shows each step.
4. Switch to the **Month** tab to show the business share and the CSV preview.
5. Run `exportLogbook`.

Use the **Reset demo data** button on the AppFunctions tab between takes.

## Status

Written against AppFunctions `1.0.0-rc01` and checked against Google's documentation and sample.
The logbook rules compile and pass their checks; build the whole project in Android Studio before
your first demo, as the AppFunctions API is still changing between releases.

## Ideas for version 2

- Run on **Android Automotive OS** and log trips automatically when the car shifts into Park
  (via the `GEAR_SELECTION` vehicle property), once AppFunctions is available there.
- Room database and a PDF export.
- An in-app "simulate agent" screen using `AppFunctionManager.executeAppFunction`.
