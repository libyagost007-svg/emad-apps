# Test Report — Status Monitor V1.0.1

Date: 2026-12-18

This report distinguishes, honestly, between tests that were **actually executed**
in the build sandbox and tests that **could not be run here** and must be run in
Android Studio.

---

## 1. Actually executed and passing ✅

The pure (Android-free) core was compiled with `kotlinc` (Kotlin 2.0.21, JDK 21)
and executed as a standalone program. **39 / 39 assertions passed.**

Compiled & run files:
`ServiceStatus, StatusEvent, Session, Stats, MonitoredService, SessionEngine,
StatsAggregator, CheckScheduler, SettingsStore (+InMemory), TimeFormat, CsvBuilder`.

Coverage of the executed assertions:

| Area | Checks |
|------|--------|
| SessionEngine | empty input, single open session, transitions & durations, merging identical consecutive states, unsorted input, window clipping, totals by status |
| StatsAggregator | uptime/downtime/ratio, longest session, daily bucketization across day boundaries, empty input |
| **Fix #4 — outage before window** | outage that *started before* the window is **not** counted as a new outage; its in-window overlap still counts as downtime; online-session count reflects only sessions started in-window |
| **Fix #1 — CheckScheduler** | never-checked ⇒ due; not due before interval; due at interval; per-service intervals independent (fast due, slow not); disabled never due |
| **Fix #2/#3 — settings persistence** | default = mock; chosen source (http) survives a simulated restart over the same backing store; invalid value normalizes to mock |
| TimeFormat / CsvBuilder | duration & percent formatting; CSV header, row count, comma-quoting |

Re-run it yourself:
```
kotlinc <the core files listed above> EngineVerification.kt -include-runtime -d engine.jar
java -jar engine.jar
```

These same behaviours are also encoded as JUnit tests in `app/src/test/` so they
run under Gradle too (see below): `SessionEngineTest`, `StatsAggregatorTest`
(incl. `outageStartingBeforeWindow...`), `CsvBuilderTest`, `CheckSchedulerTest`,
`SettingsPersistenceTest`.

## 2. Could NOT be run in this sandbox ⚠️

The sandbox has JDK + Gradle + Kotlin but **no Android SDK**, and the Android
dependency repositories (`dl.google.com`, Maven Central, Gradle plugin portal) are
blocked here. Therefore the following were **not** executed and are expected to be
run in Android Studio, where the SDK and network are present:

- **`./gradlew testDebugUnitTest`** — the JUnit unit tests above, run through the
  Android/Gradle toolchain. (The logic they assert is already verified in §1.)
- **`./gradlew connectedDebugAndroidTest`** — instrumented Room test
  `StatusEventDaoTest` (needs a device/emulator).
- **`./gradlew assembleDebug`** — compiling the Android layers (Compose, Room/KSP,
  WorkManager) and producing an APK.

## 3. No APK produced

No APK was built, because building one requires the Android SDK, which is not
available in this environment. **No APK download link is provided** — none exists
yet. To produce one: open the project in Android Studio and Build → Build APK(s),
or run `./gradlew assembleDebug` locally (or wire a CI/GitHub Actions job and I can
provide the exact workflow).

## 4. Static checks performed on the Android layer

Not a substitute for a compile, but done here:
- All `R.string.*` references resolve against `values/strings.xml`; ar/en key sets
  are identical.
- All `R.drawable/mipmap/xml/color` references resolve to existing resources.
- FileProvider authority in the manifest (`${applicationId}.fileprovider`) matches
  the authority used in `MonitorViewModel.shareFile`.
