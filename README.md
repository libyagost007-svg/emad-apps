# Status Monitor (مراقب الحالة) — v1.0.1

## Changelog — v1.0.1
- **Per-service check intervals** now actually applied (new pure `CheckScheduler`);
  the foreground loop ticks on a short base interval but probes each service only
  when its own interval has elapsed. No more one-interval-for-all.
- **Data source (Mock/HTTP) persisted** via SharedPreferences (`SettingsStore`);
  the choice survives app restart.
- **WorkManager uses the persisted source** — the worker calls
  `applyPersistedSource()` so a fresh process matches the user's selection.
- **`outageCount` fixed**: an outage that began before the reporting window is no
  longer counted as a new outage in it (its overlapping downtime still counts).
- **Room**: removed destructive fallback; added a migrations hook so updates
  preserve user history.
- Detail screen reloads correctly after process restore; version → 1.0.1.

See `TEST_REPORT.md` for exactly which tests ran (39/39 core assertions passed)
and which must run in Android Studio.

---


A production-structured Android app that monitors the **availability (Online/Offline)**
of services/endpoints, records every transition, and turns the history into
sessions, statistics, charts, and exportable reports.

The monitoring **engine is fully decoupled from the data source** through a single
`StatusProvider` interface, so the source can be swapped without touching storage,
analytics, or UI. Two providers ship:

- **MockStatusProvider** — deterministic simulation for testing the whole pipeline
  end-to-end with no network.
- **HttpStatusProvider** — a real, authorized uptime probe over HTTP(S) using only
  `java.net` (no third-party HTTP library).

## Tech stack
Kotlin · Jetpack Compose (Material 3) · Room · WorkManager · MVVM · Coroutines/Flow ·
Arabic RTL + English · Light/Dark themes · built-in PDF (`PdfDocument`) + CSV export.

## Architecture
```
core/
  model/      domain models (ServiceStatus, StatusEvent, Session, Stats, MonitoredService)
  engine/     SessionEngine (events -> sessions), StatsAggregator (sessions -> stats/buckets)
  provider/   StatusProvider interface + Mock + Http implementations
  util/       pure formatting helpers
data/
  db/         Room entities, DAOs, database, type converters
  repository/ MonitorRepository — single source of truth, ties provider + storage + engine
worker/       StatusCheckWorker — periodic background checks (WorkManager)
notifications/NotificationHelper — channels + status-change notifications
export/       CsvBuilder (pure) + CsvExporter/PdfExporter (Android wrappers)
ui/           Compose theme, MonitorViewModel, screens, custom Canvas charts
```

### Why this design
`core/engine` and `core/model` have **zero Android dependencies**. That is what makes
the availability logic unit-testable on a plain JVM and the data source replaceable.

## Build & run
1. Open the folder in **Android Studio** (Koala or newer) and let Gradle sync.
2. Run the `app` configuration on a device/emulator (minSdk 26, targetSdk 34).
3. On first launch the app seeds three sample services with a week of simulated
   history so the stats and charts have data immediately. Toggle the source chip in
   the top bar to switch Mock ⇄ real HTTP.

Requires JDK 17 (bundled with Android Studio) and internet access for the first
Gradle sync (Google Maven + Maven Central).

## Tests
- **Unit** (`app/src/test`) — `SessionEngineTest`, `StatsAggregatorTest`,
  `CsvBuilderTest`. Run: `./gradlew testDebugUnitTest`.
- **Instrumented** (`app/src/androidTest`) — `StatusEventDaoTest` (Room, in-memory).
  Run on a device/emulator: `./gradlew connectedDebugAndroidTest`.

The pure engine logic (39 assertions covering `SessionEngine`, `StatsAggregator`,
`CheckScheduler`, `SettingsStore`, `TimeFormat`, `CsvBuilder`) was compiled with
`kotlinc` and executed before packaging; all passed. The Android-dependent layers
compile in Android Studio with the Android SDK present. See `TEST_REPORT.md`.

## Note on the data source
`HttpStatusProvider` probes availability of **services you are authorized to monitor**
(your own servers/endpoints). The engine treats a monitored entity purely as an
ONLINE/OFFLINE time series — it has no concept of, and makes no attempt to observe,
any person's presence on any platform.
