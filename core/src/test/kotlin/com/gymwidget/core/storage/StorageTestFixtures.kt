package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.ExerciseState
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.ScheduleConfig
import com.gymwidget.core.model.Session
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.SetLog
import com.gymwidget.core.model.WeightUnit
import java.time.DayOfWeek
import java.time.LocalDate

internal object StorageTestFixtures {

    fun pushRoutine(): Routine = Routine(
        id = "routine-push",
        dayType = DayType.PUSH,
        name = "Push",
        exercises = listOf(
            ExerciseSpec("bench-press", "Bench press", targetSets = 3, targetReps = 8, restSeconds = 90),
            ExerciseSpec("incline-db-press", "Incline dumbbell press", targetSets = 3, targetReps = 10, restSeconds = 90),
            ExerciseSpec("lateral-raise", "Lateral raise", targetSets = 3, targetReps = 12, restSeconds = 60),
            ExerciseSpec("triceps-pushdown", "Triceps pushdown", targetSets = 3, targetReps = 12, restSeconds = 60),
        ),
    )

    fun pullRoutine(): Routine = Routine(
        id = "routine-pull",
        dayType = DayType.PULL,
        name = "Pull",
        exercises = listOf(
            ExerciseSpec("lat-pulldown", "Lat pulldown", targetSets = 3, targetReps = 10, restSeconds = 90),
            ExerciseSpec("seated-cable-row", "Seated cable row", targetSets = 3, targetReps = 10, restSeconds = 90),
            ExerciseSpec("face-pull", "Face pull", targetSets = 3, targetReps = 12, restSeconds = 60),
            ExerciseSpec("dumbbell-curl", "Dumbbell curl", targetSets = 3, targetReps = 10, restSeconds = 60),
        ),
    )

    fun legsRoutine(): Routine = Routine(
        id = "routine-legs",
        dayType = DayType.LEGS,
        name = "Legs",
        exercises = listOf(
            ExerciseSpec("squat", "Squat", targetSets = 3, targetReps = 8, restSeconds = 120),
            ExerciseSpec("romanian-deadlift", "Romanian deadlift", targetSets = 3, targetReps = 8, restSeconds = 120),
            ExerciseSpec("leg-curl", "Leg curl", targetSets = 3, targetReps = 12, restSeconds = 60),
            ExerciseSpec("calf-raise", "Calf raise", targetSets = 3, targetReps = 12, restSeconds = 60),
        ),
    )

    fun sampleSchedule(
        startingDay: DayOfWeek = DayOfWeek.WEDNESDAY,
        weightUnit: WeightUnit = WeightUnit.LB,
    ): ScheduleConfig = ScheduleConfig(
        weeklyPlan = mapOf(
            DayOfWeek.MONDAY to DayType.PUSH,
            DayOfWeek.TUESDAY to DayType.REST,
            DayOfWeek.WEDNESDAY to DayType.PULL,
            DayOfWeek.THURSDAY to DayType.REST,
            DayOfWeek.FRIDAY to DayType.LEGS,
            DayOfWeek.SATURDAY to DayType.REST,
            DayOfWeek.SUNDAY to DayType.REST,
        ),
        startingDay = startingDay,
        weightUnit = weightUnit,
    )

    fun sampleRoutines(): Map<DayType, Routine> = mapOf(
        DayType.PUSH to pushRoutine(),
        DayType.PULL to pullRoutine(),
        DayType.LEGS to legsRoutine(),
    )

    fun completedSession(): Session {
        val routine = pushRoutine()
        return Session(
            id = "session-2026-12-07-push",
            routineSnapshot = routine,
            scheduledDate = LocalDate.of(2026, 12, 7),
            startedAtEpochMillis = 1_796_630_400_000L,
            finishedAtEpochMillis = 1_796_632_692_000L,
            status = SessionStatus.COMPLETED,
            exerciseStates = routine.exercises.mapIndexed { index, spec ->
                ExerciseState(
                    exerciseId = spec.id,
                    orderIndex = index,
                    deferred = false,
                    status = ExerciseProgressStatus.COMPLETED,
                    completedSets = spec.targetSets,
                )
            },
            currentExerciseId = null,
            currentSetNumber = 1,
            draftReps = 12,
            draftWeight = 20.0,
            setLogs = listOf(
                SetLog(
                    id = "set-1",
                    sessionId = "session-2026-12-07-push",
                    exerciseId = "bench-press",
                    exerciseName = "Bench press",
                    setNumber = 1,
                    actualReps = 8,
                    weight = 60.0,
                    weightUnit = WeightUnit.KG,
                    completedAtEpochMillis = 1_796_630_460_000L,
                ),
                SetLog(
                    id = "set-2",
                    sessionId = "session-2026-12-07-push",
                    exerciseId = "bench-press",
                    exerciseName = "Bench press",
                    setNumber = 2,
                    actualReps = 7,
                    weight = 60.0,
                    weightUnit = WeightUnit.KG,
                    completedAtEpochMillis = 1_796_630_550_000L,
                ),
                SetLog(
                    id = "set-3",
                    sessionId = "session-2026-12-07-push",
                    exerciseId = "lateral-raise",
                    exerciseName = "Lateral raise",
                    setNumber = 1,
                    actualReps = 12,
                    weight = null,
                    weightUnit = null,
                    completedAtEpochMillis = 1_796_630_700_000L,
                ),
            ),
            stateVersion = 12L,
        )
    }

    fun partialSession(): Session {
        val routine = pullRoutine()
        return Session(
            id = "session-2026-12-09-pull",
            routineSnapshot = routine,
            scheduledDate = LocalDate.of(2026, 12, 9),
            startedAtEpochMillis = 1_796_803_200_000L,
            finishedAtEpochMillis = 1_796_804_100_000L,
            status = SessionStatus.PARTIAL,
            exerciseStates = listOf(
                ExerciseState("lat-pulldown", orderIndex = 0, status = ExerciseProgressStatus.COMPLETED, completedSets = 3),
                ExerciseState("seated-cable-row", orderIndex = 1, status = ExerciseProgressStatus.SKIPPED, completedSets = 1),
                ExerciseState("face-pull", orderIndex = 2, status = ExerciseProgressStatus.PENDING, completedSets = 0),
                ExerciseState("dumbbell-curl", orderIndex = 3, status = ExerciseProgressStatus.PENDING, completedSets = 0),
            ),
            currentExerciseId = "seated-cable-row",
            currentSetNumber = 2,
            draftReps = 10,
            draftWeight = 0.0,
            setLogs = listOf(
                SetLog(
                    id = "set-pull-1",
                    sessionId = "session-2026-12-09-pull",
                    exerciseId = "seated-cable-row",
                    exerciseName = "Seated cable row",
                    setNumber = 1,
                    actualReps = 10,
                    weight = 0.0,
                    weightUnit = WeightUnit.LB,
                    completedAtEpochMillis = 1_796_803_500_000L,
                ),
            ),
            statusMessage = "Ended early",
            stateVersion = 5L,
        )
    }

    fun interruptedMidnightSession(): Session {
        val routine = pushRoutine()
        return Session(
            id = "session-2026-12-14-late",
            routineSnapshot = routine,
            scheduledDate = LocalDate.of(2026, 12, 14),
            startedAtEpochMillis = 1_797_291_900_000L, // 2026-12-14T23:45:00Z
            finishedAtEpochMillis = null,
            status = SessionStatus.RESTING,
            exerciseStates = listOf(
                ExerciseState("incline-db-press", orderIndex = 0, deferred = false, status = ExerciseProgressStatus.IN_PROGRESS, completedSets = 1),
                ExerciseState("lateral-raise", orderIndex = 1, deferred = false, status = ExerciseProgressStatus.COMPLETED, completedSets = 3),
                ExerciseState("triceps-pushdown", orderIndex = 2, deferred = false, status = ExerciseProgressStatus.SKIPPED, completedSets = 0),
                ExerciseState("bench-press", orderIndex = 3, deferred = true, status = ExerciseProgressStatus.PENDING, completedSets = 1),
            ),
            currentExerciseId = "incline-db-press",
            currentSetNumber = 2,
            draftReps = 10,
            draftWeight = 52.5,
            restEndEpochMillis = 1_797_292_860_000L, // 2026-12-15T00:01:00Z (after midnight)
            transitionStartEpochMillis = null,
            setLogs = listOf(
                SetLog(
                    id = "late-set-1",
                    sessionId = "session-2026-12-14-late",
                    exerciseId = "bench-press",
                    exerciseName = "Bench press",
                    setNumber = 1,
                    actualReps = 8,
                    weight = 135.5,
                    weightUnit = WeightUnit.LB,
                    completedAtEpochMillis = 1_797_292_020_000L,
                ),
                SetLog(
                    id = "late-set-2",
                    sessionId = "session-2026-12-14-late",
                    exerciseId = "incline-db-press",
                    exerciseName = "Incline dumbbell press",
                    setNumber = 1,
                    actualReps = 10,
                    weight = 0.0,
                    weightUnit = WeightUnit.LB,
                    completedAtEpochMillis = 1_797_292_400_000L,
                ),
                SetLog(
                    id = "late-set-3",
                    sessionId = "session-2026-12-14-late",
                    exerciseId = "lateral-raise",
                    exerciseName = "Lateral raise",
                    setNumber = 1,
                    actualReps = 12,
                    weight = null,
                    weightUnit = null,
                    completedAtEpochMillis = 1_797_292_700_000L,
                ),
            ),
            statusMessage = "Bench press saved for later.",
            stateVersion = 7L,
        )
    }

    fun richAppState(
        isPreviewOpen: Boolean = false,
        isWeightPickerOpen: Boolean = false,
    ): AppState = AppState(
        schemaVersion = AppState.CURRENT_SCHEMA_VERSION,
        schedule = sampleSchedule(),
        routines = sampleRoutines(),
        activeSession = interruptedMidnightSession(),
        completedSessions = listOf(completedSession(), partialSession()),
        isPreviewOpen = isPreviewOpen,
        isWeightPickerOpen = isWeightPickerOpen,
    )
}
