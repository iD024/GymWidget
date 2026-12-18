# Gym Widget

**Log a workout from your Android home screen.** Pick a weight, tap to save a set, and watch the rest timer count down. If a machine is busy, tap **Do later** to keep moving without losing your place.

<p align="center">
  <img src="docs/previews/widget.png" width="32%" alt="Monday Push workout with Preview and Start buttons">
  <img src="docs/previews/active.png" width="32%" alt="Bench press set with weight, reps and one-tap logging">
  <img src="docs/previews/rest.png" width="32%" alt="Rest countdown with Undo, add 30 seconds and End rest">
</p>

**Kotlin · Jetpack Compose · RemoteViews · Android 8.0+**
Works offline. No account, server, or network permission required.

[Build and install](#build-and-install) · [Customize a plan](#customize-a-plan) · [Architecture](#architecture)

## From the first set to the next

With your usual weight and reps already set, tap **Start**, **Log**, then **End rest** when you're ready. You can also let the timer run out. The widget shows one stage at a time, from the first lift to the session summary. Undo a set, skip an exercise, or finish early and save a partial workout.

The companion app handles planning and review. Choose your training days, add exercises, and see how your lifts change over time.

<p align="center">
  <img src="docs/previews/home.png" width="24%" alt="Home with today's workout and expandable weekly split">
  <img src="docs/previews/library.png" width="24%" alt="Searchable exercise library with highlighted muscle groups">
  <img src="docs/previews/trends.png" width="24%" alt="Six weeks of training volume and bench press records">
  <img src="docs/previews/calendar.png" width="24%" alt="Workout calendar showing a six-week streak and daily set totals">
</p>

*Android UI previews rendered with Robolectric using sample workouts.*

### Progress you can check between sessions

- **Volume and strength.** Tap a bar to inspect six weeks of total weight × reps or the last six training days for a lift. Weighted sets convert to the selected unit. Reps-only sets still count toward rep records.
- **Personal records.** Select an exercise to see its heaviest successful set and most reps in one set. History groups exercises by name, ignoring case and surrounding spaces.
- **Consistency.** The calendar uses the local date a workout started, including catch-up sessions. A week counts toward the streak once you save a set. An unfinished current week keeps the previous streak alive.
- **Optional weight suggestions.** After a completed workout at a consistent load, meeting every set and rep target suggests an increase of 2.5 kg or 5 lb. Otherwise the picker can offer the last load. Mixed loads, changed units, and reps-only sets don’t trigger an increase. You choose whether to use it.

[See the weight picker](docs/previews/weights.png) · [View the workout log](docs/previews/history.png)

## Build and install

Use **JDK 17**, **Android SDK 35**, and the included Gradle wrapper. Set `ANDROID_HOME` to your SDK directory or set `sdk.dir` in a local `local.properties` file.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. To install on a connected Android device with USB debugging enabled, run `./gradlew :app:installDebug`.

1. Open **Gym Widget**. The [setup guide](docs/previews/guide.png) lets you select kg or lb and choose the first day of a Push / Pull / Legs split.
2. Choose a [widget style](docs/previews/style.png), then tap **Add widget**. If your launcher doesn't support pinning, long-press the home screen and select **Widgets → Gym Workout Widget**.
3. Allow a 4 × 3 space. Change the layout and accent anytime in **Home**. The settings apply to all pinned copies.

| [Compact · Peach](docs/previews/compact.png) | [Standard · Lime](docs/previews/widget.png) | [Expanded · Sky](docs/previews/expanded.png) |
| --- | --- | --- |
| Tighter spacing and fewer details | Workout focus and the first lift | Exercise list, set totals and planned rest |

## Customize a plan

In **[Plan](docs/previews/plan.png)**, select a day, choose Workout or Rest, and edit your routine. Search 30 illustrated exercises by name, muscle group or equipment, or enter your own. Set the reps, sets and rest time for each exercise, then save. An active session keeps its original routine.

<details>
<summary>Import a plan from JSON</summary>

Paste the following into the Plan editor or open a JSON file. Omitted and null days are rest days. The importer generates missing IDs.

```json
{
  "name": "Two-day split",
  "weightUnit": "KG",
  "startingDay": "MONDAY",
  "days": {
    "MONDAY": {
      "name": "Upper body",
      "exercises": [
        { "name": "Bench press", "sets": 3, "reps": 8, "restSeconds": 90 },
        { "name": "Seated cable row", "sets": 3, "reps": 10, "restSeconds": 90 }
      ]
    },
    "THURSDAY": {
      "name": "Lower body",
      "exercises": [
        { "name": "Squat", "sets": 3, "reps": 8, "restSeconds": 120 },
        { "name": "Leg curl", "sets": 3, "reps": 12, "restSeconds": 60 }
      ]
    }
  }
}
```

</details>

**[Backup](docs/previews/backup.png)** exports the schedule, routines, active session and workout history. Restoring a backup replaces local workout data. Widget appearance and alert preferences stay on the device.

## Architecture

The central design constraint is that Android can recreate a widget between taps. Each action carries an identifier, and session controls include a state version. The app validates the action, saves the resulting state, then refreshes the widget and rest alerts.

| Component | Responsibility |
| --- | --- |
| [WorkoutEngine](core/src/main/kotlin/com/gymwidget/core/engine/WorkoutEngine.kt) | Pure Kotlin workout transitions, session recovery, and widget state |
| [TrainingReport](core/src/main/kotlin/com/gymwidget/core/progress/TrainingReport.kt) | Unit conversion, records, streaks, weekly totals, and weight suggestions |
| [JsonFileWorkoutStore](core/src/main/kotlin/com/gymwidget/core/storage/JsonFileWorkoutStore.kt) | Validated JSON persistence with temporary files and atomic replacement |
| [AndroidWorkoutCoordinator](app/src/main/kotlin/com/gymwidget/app/data/AndroidWorkoutCoordinator.kt) | Action deduplication, persistence, alarms, and Android updates |
| [WidgetRenderer](app/src/main/kotlin/com/gymwidget/app/widget/WidgetRenderer.kt) | Maps workout state to interactive RemoteViews and PendingIntents |
| [Compose UI](app/src/main/kotlin/com/gymwidget/app/ui) | Setup, plan editor, progress charts, calendar, and backups |

### Verification

The [core tests](core/src/test/kotlin/com/gymwidget/core) exercise the workout engine, reports and storage. [Android tests](app/src/test/kotlin/com/gymwidget/app) cover Compose interactions, widget actions, style changes and recovery with Robolectric. Run Android lint separately with `./gradlew :app:lintDebug`.

[GitHub Actions](.github/workflows/android-release.yml) runs the tests and builds a debug APK on pushes and pull requests to `main` or `master`. Version tags matching `v*` publish the debug APK and its SHA-256 checksum.
