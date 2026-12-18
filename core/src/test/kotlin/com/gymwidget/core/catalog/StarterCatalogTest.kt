package com.gymwidget.core.catalog

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.ExerciseState
import com.gymwidget.core.model.Session
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.SetLog
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.model.WidgetCardState
import com.gymwidget.core.model.WorkoutBackup
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate

class StarterCatalogTest {

    private data class ExpectedExercise(
        val name: String,
        val sets: Int,
        val reps: Int,
        val restSeconds: Int,
    )

    @Test
    fun `starter weekly schedule maps Monday Push, Wednesday Pull, Friday Legs, and rest days`() {
        val schedule = StarterCatalog.defaultSchedule

        assertEquals(DayType.PUSH, schedule.dayTypeFor(DayOfWeek.MONDAY))
        assertEquals(DayType.REST, schedule.dayTypeFor(DayOfWeek.TUESDAY))
        assertEquals(DayType.PULL, schedule.dayTypeFor(DayOfWeek.WEDNESDAY))
        assertEquals(DayType.REST, schedule.dayTypeFor(DayOfWeek.THURSDAY))
        assertEquals(DayType.LEGS, schedule.dayTypeFor(DayOfWeek.FRIDAY))
        assertEquals(DayType.REST, schedule.dayTypeFor(DayOfWeek.SATURDAY))
        assertEquals(DayType.REST, schedule.dayTypeFor(DayOfWeek.SUNDAY))
        assertEquals(DayOfWeek.MONDAY, schedule.startingDay)
        assertEquals(WeightUnit.KG, schedule.weightUnit)

        assertEquals("Push", StarterCatalog.routineForDay(DayOfWeek.MONDAY)?.name)
        assertNull(StarterCatalog.routineForDay(DayOfWeek.TUESDAY))
        assertEquals("Pull", StarterCatalog.routineForDay(DayOfWeek.WEDNESDAY)?.name)
        assertNull(StarterCatalog.routineForDay(DayOfWeek.THURSDAY))
        assertEquals("Legs", StarterCatalog.routineForDay(DayOfWeek.FRIDAY)?.name)
        assertNull(StarterCatalog.routineForDay(DayOfWeek.SATURDAY))
        assertNull(StarterCatalog.routineForDay(DayOfWeek.SUNDAY))
    }

    @Test
    fun `starter catalog defines all 12 exercises with exact sets, reps, and rest seconds`() {
        val expectedPush = listOf(
            ExpectedExercise("Bench press", sets = 3, reps = 8, restSeconds = 90),
            ExpectedExercise("Incline dumbbell press", sets = 3, reps = 10, restSeconds = 90),
            ExpectedExercise("Lateral raise", sets = 3, reps = 12, restSeconds = 60),
            ExpectedExercise("Triceps pushdown", sets = 3, reps = 12, restSeconds = 60),
        )
        val expectedPull = listOf(
            ExpectedExercise("Lat pulldown", sets = 3, reps = 10, restSeconds = 90),
            ExpectedExercise("Seated cable row", sets = 3, reps = 10, restSeconds = 90),
            ExpectedExercise("Face pull", sets = 3, reps = 12, restSeconds = 60),
            ExpectedExercise("Dumbbell curl", sets = 3, reps = 10, restSeconds = 60),
        )
        val expectedLegs = listOf(
            ExpectedExercise("Squat", sets = 3, reps = 8, restSeconds = 120),
            ExpectedExercise("Romanian deadlift", sets = 3, reps = 8, restSeconds = 120),
            ExpectedExercise("Leg curl", sets = 3, reps = 12, restSeconds = 60),
            ExpectedExercise("Calf raise", sets = 3, reps = 12, restSeconds = 60),
        )

        val push = assertNotNullAndGet(StarterCatalog.routineFor(DayType.PUSH))
        val pull = assertNotNullAndGet(StarterCatalog.routineFor(DayType.PULL))
        val legs = assertNotNullAndGet(StarterCatalog.routineFor(DayType.LEGS))

        assertNull(StarterCatalog.routineFor(DayType.REST))
        assertEquals(DayType.PUSH, push.dayType)
        assertEquals(DayType.PULL, pull.dayType)
        assertEquals(DayType.LEGS, legs.dayType)

        assertRoutineMatches(expectedPush, push.exercises)
        assertRoutineMatches(expectedPull, pull.exercises)
        assertRoutineMatches(expectedLegs, legs.exercises)

        val allExercises = push.exercises + pull.exercises + legs.exercises
        assertEquals(12, allExercises.size)
        assertEquals(12, allExercises.map { it.id }.toSet().size)
        assertTrue(allExercises.all { it.id.isNotBlank() })
    }

    @Test
    fun `day types expose workout flag and starter initialAppState respects unit and starting day`() {
        assertTrue(DayType.PUSH.isWorkoutDay)
        assertTrue(DayType.PULL.isWorkoutDay)
        assertTrue(DayType.LEGS.isWorkoutDay)
        assertFalse(DayType.REST.isWorkoutDay)

        val state = StarterCatalog.initialAppState(
            weightUnit = WeightUnit.LB,
            startingDay = DayOfWeek.WEDNESDAY,
        )

        assertEquals(WeightUnit.LB, state.schedule.weightUnit)
        assertEquals(DayOfWeek.WEDNESDAY, state.schedule.startingDay)
        assertEquals(setOf(DayType.PUSH, DayType.PULL, DayType.LEGS), state.routines.keys)
        assertNull(state.activeSession)
        assertTrue(state.completedSessions.isEmpty())
    }

    @Test
    fun `domain models serialize and deserialize cleanly while preserving blank vs zero weights`() {
        val json = Json { ignoreUnknownKeys = true }
        val push = StarterCatalog.pushRoutine
        val blankWeightLog = SetLog(
            id = "sess-1:push_bench_press:1",
            sessionId = "sess-1",
            exerciseId = "push_bench_press",
            exerciseName = "Bench press",
            setNumber = 1,
            actualReps = 8,
            weight = null,
            weightUnit = null,
            completedAtEpochMillis = 1_700_000_060_000L,
        )
        val zeroWeightLog = SetLog(
            id = "sess-1:push_bench_press:2",
            sessionId = "sess-1",
            exerciseId = "push_bench_press",
            exerciseName = "Bench press",
            setNumber = 2,
            actualReps = 7,
            weight = 0.0,
            weightUnit = WeightUnit.KG,
            completedAtEpochMillis = 1_700_000_150_000L,
        )
        val session = Session(
            id = "sess-1",
            routineSnapshot = push,
            scheduledDate = LocalDate.of(2026, 12, 14),
            startedAtEpochMillis = 1_700_000_000_000L,
            finishedAtEpochMillis = 1_700_002_000_000L,
            status = SessionStatus.COMPLETED,
            exerciseStates = push.exercises.mapIndexed { idx, spec ->
                ExerciseState(
                    exerciseId = spec.id,
                    orderIndex = idx,
                    deferred = false,
                    status = ExerciseProgressStatus.COMPLETED,
                    completedSets = spec.targetSets,
                )
            },
            currentExerciseId = null,
            currentSetNumber = 1,
            draftReps = 8,
            draftWeight = null,
            setLogs = listOf(blankWeightLog, zeroWeightLog),
            stateVersion = 5L,
        )
        val appState = StarterCatalog.initialAppState().copy(
            completedSessions = listOf(session),
        )
        val backup = WorkoutBackup(
            exportedAtEpochMillis = 1_700_003_000_000L,
            schedule = appState.schedule,
            routines = appState.routines,
            activeSession = appState.activeSession,
            completedSessions = appState.completedSessions,
        )
        val cardState: WidgetCardState = WidgetCardState.ActiveSet(
            sessionId = "sess-1",
            stateVersion = 2L,
            dayType = DayType.PUSH,
            exercisePosition = 1,
            totalExercises = 4,
            exerciseId = "push_bench_press",
            exerciseName = "Bench press",
            setNumber = 2,
            totalSets = 3,
            targetReps = 8,
            lastWeight = 60.0,
            lastWeightUnit = WeightUnit.KG,
            lastReps = 8,
            draftWeight = 60.0,
            draftReps = 8,
            weightUnit = WeightUnit.KG,
            elapsedSeconds = 522L,
            onlyOneExerciseRemaining = false,
            isWeightPickerOpen = false,
            statusMessage = null,
        )

        val decodedState = json.decodeFromString<AppState>(json.encodeToString(appState))
        val decodedBackup = json.decodeFromString<WorkoutBackup>(json.encodeToString(backup))
        val decodedCard = json.decodeFromString<WidgetCardState>(json.encodeToString(cardState))

        assertEquals(appState, decodedState)
        assertEquals(backup, decodedBackup)
        assertEquals(cardState, decodedCard)
        assertNull(decodedState.completedSessions.single().setLogs[0].weight)
        assertEquals(0.0, decodedState.completedSessions.single().setLogs[1].weight)
    }

    private fun <T> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    private fun assertRoutineMatches(
        expected: List<ExpectedExercise>,
        actual: List<com.gymwidget.core.model.ExerciseSpec>,
    ) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (exp, act) ->
            assertEquals(exp.name, act.name)
            assertEquals(exp.sets, act.targetSets)
            assertEquals(exp.reps, act.targetReps)
            assertEquals(exp.restSeconds, act.restSeconds)
        }
    }
}
