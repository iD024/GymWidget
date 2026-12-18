package com.gymwidget.core.engine

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.WidgetCardState
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CustomPlanEngineTest {

    private fun customStateWithFourDays() = StarterCatalog.initialAppState().copy(
        weeklyRoutines = mapOf(
            DayOfWeek.MONDAY to Routine(
                id = "custom_mon",
                dayType = DayType.LEGS,
                name = "Leg Day",
                description = "Quads & calves",
                exercises = listOf(
                    ExerciseSpec("mon_squat", "Squat", targetSets = 1, targetReps = 5, restSeconds = 0),
                    ExerciseSpec("mon_calf", "Calf raise", targetSets = 1, targetReps = 12, restSeconds = 0),
                ),
            ),
            DayOfWeek.TUESDAY to Routine(
                id = "custom_tue",
                dayType = DayType.PUSH,
                name = "Chest & Tris",
                description = "Pressing focus",
                exercises = listOf(
                    ExerciseSpec("tue_bench", "Bench press", targetSets = 1, targetReps = 8, restSeconds = 60),
                ),
            ),
            DayOfWeek.THURSDAY to Routine(
                id = "custom_thu",
                dayType = DayType.PUSH, // intentionally shares fallback DayType with Tuesday
                name = "Shoulders & Arms",
                description = "Delts, biceps, triceps",
                exercises = listOf(
                    ExerciseSpec("thu_ohp", "Overhead press", targetSets = 1, targetReps = 10, restSeconds = 60),
                ),
            ),
            DayOfWeek.SATURDAY to Routine(
                id = "custom_sat",
                dayType = DayType.PULL,
                name = "Back Day",
                description = "Rows & pulldowns",
                exercises = listOf(
                    ExerciseSpec("sat_row", "Barbell row", targetSets = 1, targetReps = 8, restSeconds = 90),
                ),
            ),
        ),
    )

    @Test
    fun `ScheduleLookup resolves custom weeklyRoutines and ignores absent weekdays as rest`() {
        val state = customStateWithFourDays()
        val monday = LocalDate.of(2026, 12, 14) // Monday
        val wednesday = LocalDate.of(2026, 12, 16) // Wednesday (absent => Rest)

        val mondayInfo = ScheduleLookup.daySchedule(monday, state.schedule, state.routines, state.weeklyRoutines)
        assertFalse(mondayInfo.isRestDay)
        assertEquals("Leg Day", mondayInfo.routine?.name)

        val wedInfo = ScheduleLookup.daySchedule(wednesday, state.schedule, state.routines, state.weeklyRoutines)
        assertTrue(wedInfo.isRestDay)
        assertEquals(null, wedInfo.routine)

        val nextAfterWed = ScheduleLookup.nextScheduledWorkout(wednesday, state.schedule, state.routines, state.weeklyRoutines)
        assertNotNull(nextAfterWed)
        assertEquals(DayOfWeek.THURSDAY, nextAfterWed.dayOfWeek)
        assertEquals("Shoulders & Arms", nextAfterWed.routineName)
    }

    @Test
    fun `missed workout lookup and start resolve exact custom routine even when DayType collides`() {
        val engine = WorkoutEngine()
        val state = customStateWithFourDays()
        val fridayMorning = LocalDateTime.of(2026, 12, 18, 8, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

        val overview = assertIs<WidgetCardState.TodayOverview>(engine.projectCardState(state, fridayMorning, ZoneOffset.UTC))
        assertTrue(overview.isRestDay)
        val missed = assertNotNull(overview.missedWorkout)
        assertEquals(DayOfWeek.THURSDAY, missed.dayOfWeek)
        assertEquals("Shoulders & Arms", missed.routineName)

        // Starting the missed Thursday workout must start "Shoulders & Arms", NOT Tuesday's "Chest & Tris".
        val started = engine.reduce(
            state,
            WorkoutAction.StartMissedWorkout(scheduledDate = missed.scheduledDate, dayType = missed.dayType),
            fridayMorning,
            ZoneOffset.UTC,
        )
        assertTrue(started.applied)
        assertEquals("Shoulders & Arms", started.state.activeSession?.routineSnapshot?.name)
    }

    @Test
    fun `projects custom routineName across Today, Preview, ActiveSet, NextExercise, and Summary`() {
        val engine = WorkoutEngine()
        val state = customStateWithFourDays()
        val mondayMorning = LocalDateTime.of(2026, 12, 14, 8, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

        val overview = assertIs<WidgetCardState.TodayOverview>(engine.projectCardState(state, mondayMorning, ZoneOffset.UTC))
        assertEquals("Leg Day", overview.routineName)
        assertEquals("Quads & calves", overview.subtitle)

        val previewState = engine.reduce(state, WorkoutAction.TogglePreview(open = true), mondayMorning, ZoneOffset.UTC).state
        val preview = assertIs<WidgetCardState.RoutinePreview>(engine.projectCardState(previewState, mondayMorning, ZoneOffset.UTC))
        assertEquals("Leg Day", preview.routineName)

        var current = engine.reduce(state, WorkoutAction.StartTodayWorkout("s-leg"), mondayMorning, ZoneOffset.UTC).state
        val active = assertIs<WidgetCardState.ActiveSet>(engine.projectCardState(current, mondayMorning, ZoneOffset.UTC))
        assertEquals("Leg Day", active.routineName)

        current = engine.reduce(current, WorkoutAction.LogSet(), mondayMorning + 10_000L, ZoneOffset.UTC).state
        val nextEx = assertIs<WidgetCardState.NextExercise>(engine.projectCardState(current, mondayMorning + 10_000L, ZoneOffset.UTC))
        assertEquals("Leg Day", nextEx.routineName)

        current = engine.reduce(current, WorkoutAction.BeginNextExercise(), mondayMorning + 20_000L, ZoneOffset.UTC).state
        current = engine.reduce(current, WorkoutAction.LogSet(), mondayMorning + 30_000L, ZoneOffset.UTC).state
        val summary = assertIs<WidgetCardState.Summary>(engine.projectCardState(current, mondayMorning + 30_000L, ZoneOffset.UTC))
        assertEquals("Leg Day", summary.routineName)
    }
}
