package com.gymwidget.core.engine

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.model.WidgetCardState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class WorkoutLoggingTest {

    private val zoneUtc = ZoneOffset.UTC

    private fun epochMillis(year: Int, month: Int, day: Int, hour: Int = 10, minute: Int = 0): Long =
        LocalDate.of(year, month, day)
            .atTime(LocalTime.of(hour, minute))
            .toInstant(zoneUtc)
            .toEpochMilli()

    private fun startMondayPush(
        engine: WorkoutEngine,
        state: AppState = StarterCatalog.initialAppState(),
        startMillis: Long = epochMillis(2026, 12, 14, 10, 0),
    ): AppState {
        val result = engine.reduce(
            state = state,
            action = WorkoutAction.StartTodayWorkout(sessionId = "sess-push"),
            nowEpochMillis = startMillis,
            zoneId = zoneUtc,
        )
        assertTrue(result.applied)
        return result.state
    }

    @Test
    fun `first visit starts with blank weight, routine target reps, and logs reps-only`() {
        val engine = WorkoutEngine()
        val startMillis = epochMillis(2026, 12, 14, 10, 0)
        val startedState = startMondayPush(engine, startMillis = startMillis)

        val initialCard = engine.projectCardState(startedState, startMillis, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals("Bench press", initialCard.exerciseName)
        assertEquals(1, initialCard.exercisePosition)
        assertEquals(4, initialCard.totalExercises)
        assertEquals(1, initialCard.setNumber)
        assertEquals(3, initialCard.totalSets)
        assertEquals(8, initialCard.targetReps)
        assertNull(initialCard.lastWeight)
        assertNull(initialCard.lastWeightUnit)
        assertNull(initialCard.lastReps)
        assertNull(initialCard.draftWeight)
        assertEquals(8, initialCard.draftReps)
        assertFalse(initialCard.onlyOneExerciseRemaining)

        val logTime = startMillis + 25_000L
        val loggedResult = engine.reduce(
            state = startedState,
            action = WorkoutAction.LogSet(),
            nowEpochMillis = logTime,
            zoneId = zoneUtc,
        )
        assertTrue(loggedResult.applied)
        assertEquals(RestTimerEffect.Schedule(logTime + 90_000L), loggedResult.restTimerEffect)

        val sessionAfterSet1 = loggedResult.state.activeSession!!
        assertEquals(SessionStatus.RESTING, sessionAfterSet1.status)
        assertEquals(1, sessionAfterSet1.setLogs.size)
        val firstSetLog = sessionAfterSet1.setLogs.single()
        assertEquals("push_bench_press", firstSetLog.exerciseId)
        assertEquals(1, firstSetLog.setNumber)
        assertEquals(8, firstSetLog.actualReps)
        assertNull(firstSetLog.weight)
        assertNull(firstSetLog.weightUnit)

        val afterRest = engine.reduce(
            state = loggedResult.state,
            action = WorkoutAction.EndRest(),
            nowEpochMillis = logTime + 10_000L,
            zoneId = zoneUtc,
        )
        assertTrue(afterRest.applied)
        val set2Card = engine.projectCardState(afterRest.state, logTime + 10_000L, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals(2, set2Card.setNumber)
        assertNull(set2Card.draftWeight)
        assertEquals(8, set2Card.draftReps)
    }

    @Test
    fun `rep minus and plus adjust draft reps and clamp at zero`() {
        val engine = WorkoutEngine()
        val startMillis = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = startMillis)

        state = engine.reduce(state, WorkoutAction.AdjustReps(-1), startMillis + 1_000L, zoneUtc).state
        assertEquals(7, state.activeSession!!.draftReps)

        state = engine.reduce(state, WorkoutAction.AdjustReps(+2), startMillis + 2_000L, zoneUtc).state
        assertEquals(9, state.activeSession!!.draftReps)

        state = engine.reduce(state, WorkoutAction.AdjustReps(-20), startMillis + 3_000L, zoneUtc).state
        assertEquals(0, state.activeSession!!.draftReps)

        val logged = engine.reduce(state, WorkoutAction.LogSet(), startMillis + 4_000L, zoneUtc)
        assertTrue(logged.applied)
        assertEquals(0, logged.state.activeSession!!.setLogs.single().actualReps)
    }

    @Test
    fun `coarse and fine weight entry reach 60 kg cleanly and carry weight to set 2 on first visit`() {
        val engine = WorkoutEngine()
        val startMillis = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = startMillis)

        assertEquals(5.0, WeightSteps.coarseStep(WeightUnit.KG))
        assertEquals(1.0, WeightSteps.fineStep(WeightUnit.KG))
        assertEquals(10.0, WeightSteps.coarseStep(WeightUnit.LB))
        assertEquals(2.5, WeightSteps.fineStep(WeightUnit.LB))

        state = engine.reduce(state, WorkoutAction.ToggleWeightPicker(open = true), startMillis + 500L, zoneUtc).state
        val openCard = engine.projectCardState(state, startMillis + 500L, zoneUtc) as WidgetCardState.ActiveSet
        assertTrue(openCard.isWeightPickerOpen)

        repeat(5) { idx ->
            state = engine.reduce(
                state,
                WorkoutAction.AdjustWeight(10.0),
                startMillis + 1_000L + idx * 200L,
                zoneUtc,
            ).state
        }
        state = engine.reduce(state, WorkoutAction.AdjustWeight(5.0), startMillis + 2_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.AdjustWeight(2.5), startMillis + 2_200L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.AdjustWeight(2.5), startMillis + 2_400L, zoneUtc).state
        assertEquals(60.0, state.activeSession!!.draftWeight)

        state = engine.reduce(state, WorkoutAction.AdjustWeight(1.0), startMillis + 2_600L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.AdjustWeight(-0.5), startMillis + 2_800L, zoneUtc).state
        assertEquals(60.5, state.activeSession!!.draftWeight)

        state = engine.reduce(state, WorkoutAction.LogSet(), startMillis + 3_000L, zoneUtc).state
        assertFalse(state.isWeightPickerOpen)
        val loggedSet = state.activeSession!!.setLogs.single()
        assertEquals(60.5, loggedSet.weight)
        assertEquals(WeightUnit.KG, loggedSet.weightUnit)

        state = engine.reduce(state, WorkoutAction.EndRest(), startMillis + 4_000L, zoneUtc).state
        val set2Card = engine.projectCardState(state, startMillis + 4_000L, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals(2, set2Card.setNumber)
        assertEquals(60.5, set2Card.draftWeight)
        assertNull(set2Card.lastWeight)
    }

    @Test
    fun `blank weight stays distinct from zero weight across edits and logging`() {
        val engine = WorkoutEngine()
        val startMillis = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = startMillis)

        // Decreasing blank weight keeps it blank (null), never coercing to 0.0
        state = engine.reduce(state, WorkoutAction.AdjustWeight(-5.0), startMillis + 500L, zoneUtc).state
        assertNull(state.activeSession!!.draftWeight)

        // Log Set 1 with blank weight
        state = engine.reduce(state, WorkoutAction.LogSet(), startMillis + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), startMillis + 2_000L, zoneUtc).state

        // Set 2 explicitly uses 0.0 kg
        state = engine.reduce(state, WorkoutAction.SetWeight(0.0), startMillis + 2_500L, zoneUtc).state
        assertEquals(0.0, state.activeSession!!.draftWeight)

        // Decreasing from 0.0 clamps at 0.0 (does not revert to null)
        state = engine.reduce(state, WorkoutAction.AdjustWeight(-5.0), startMillis + 3_000L, zoneUtc).state
        assertEquals(0.0, state.activeSession!!.draftWeight)

        // Increasing then decreasing back to 0.0 yields +0.0 (never -0.0 or null)
        state = engine.reduce(state, WorkoutAction.AdjustWeight(2.5), startMillis + 3_200L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.AdjustWeight(-2.5), startMillis + 3_400L, zoneUtc).state
        assertEquals(0.0, state.activeSession!!.draftWeight)

        state = engine.reduce(state, WorkoutAction.LogSet(), startMillis + 4_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), startMillis + 5_000L, zoneUtc).state

        // Set 3 explicitly cleared back to blank
        state = engine.reduce(state, WorkoutAction.SetWeight(20.0), startMillis + 5_500L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.SetWeight(null), startMillis + 6_000L, zoneUtc).state
        assertNull(state.activeSession!!.draftWeight)

        val logs = state.activeSession!!.setLogs
        assertEquals(2, logs.size)
        assertNull(logs[0].weight)
        assertNull(logs[0].weightUnit)
        assertEquals(0.0, logs[1].weight)
        assertEquals(WeightUnit.KG, logs[1].weightUnit)
    }

    @Test
    fun `previous-set recall restores actual weight and reps per set while preserving target reps`() {
        val engine = WorkoutEngine()
        val week1Start = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = week1Start)

        // Week 1 Bench press: Set 1 = 60 x 8, Set 2 = 60 x 7, Set 3 = blank x 6
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), week1Start + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), week1Start + 2_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), week1Start + 3_000L, zoneUtc).state

        state = engine.reduce(state, WorkoutAction.AdjustReps(-1), week1Start + 4_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), week1Start + 5_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), week1Start + 6_000L, zoneUtc).state

        state = engine.reduce(state, WorkoutAction.SetWeight(null), week1Start + 7_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.SetReps(6), week1Start + 8_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), week1Start + 9_000L, zoneUtc).state

        // Transition to Incline DB press, set 0.0 kg x 10 on Set 1, then finish early
        state = engine.reduce(state, WorkoutAction.BeginNextExercise(), week1Start + 10_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.SetWeight(0.0), week1Start + 11_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), week1Start + 12_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.FinishEarly(), week1Start + 13_000L, zoneUtc).state

        // Week 2 Monday Push
        val week2Start = epochMillis(2026, 12, 21, 10, 0)
        state = engine.reduce(
            state,
            WorkoutAction.StartTodayWorkout(sessionId = "sess-push-2"),
            week2Start,
            zoneUtc,
        ).state

        val w2Set1 = engine.projectCardState(state, week2Start, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals(60.0, w2Set1.lastWeight)
        assertEquals(WeightUnit.KG, w2Set1.lastWeightUnit)
        assertEquals(8, w2Set1.lastReps)
        assertEquals(60.0, w2Set1.draftWeight)
        assertEquals(8, w2Set1.draftReps)
        assertEquals(8, w2Set1.targetReps)

        state = engine.reduce(state, WorkoutAction.LogSet(), week2Start + 2_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), week2Start + 3_000L, zoneUtc).state

        val w2Set2 = engine.projectCardState(state, week2Start + 3_000L, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals(60.0, w2Set2.lastWeight)
        assertEquals(7, w2Set2.lastReps)
        assertEquals(60.0, w2Set2.draftWeight)
        assertEquals(7, w2Set2.draftReps)
        assertEquals(8, w2Set2.targetReps)

        state = engine.reduce(state, WorkoutAction.LogSet(), week2Start + 4_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), week2Start + 5_000L, zoneUtc).state

        val w2Set3 = engine.projectCardState(state, week2Start + 5_000L, zoneUtc) as WidgetCardState.ActiveSet
        assertNull(w2Set3.lastWeight)
        assertNull(w2Set3.lastWeightUnit)
        assertEquals(6, w2Set3.lastReps)
        assertNull(w2Set3.draftWeight)
        assertEquals(6, w2Set3.draftReps)
        assertEquals(8, w2Set3.targetReps)

        state = engine.reduce(state, WorkoutAction.LogSet(), week2Start + 6_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.BeginNextExercise(), week2Start + 7_000L, zoneUtc).state

        val w2InclineSet1 = engine.projectCardState(state, week2Start + 7_000L, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals("Incline dumbbell press", w2InclineSet1.exerciseName)
        assertEquals(0.0, w2InclineSet1.lastWeight)
        assertEquals(WeightUnit.KG, w2InclineSet1.lastWeightUnit)
        assertEquals(10, w2InclineSet1.lastReps)
        assertEquals(0.0, w2InclineSet1.draftWeight)
        assertEquals(10, w2InclineSet1.draftReps)
    }

    @Test
    fun `suggested set is never counted as completed until explicitly logged`() {
        val engine = WorkoutEngine()
        val startMillis = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = startMillis)

        state = engine.reduce(state, WorkoutAction.SetWeight(50.0), startMillis + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.AdjustReps(2), startMillis + 2_000L, zoneUtc).state
        val finished = engine.reduce(state, WorkoutAction.FinishEarly(), startMillis + 3_000L, zoneUtc)

        assertTrue(finished.applied)
        val savedSession = finished.state.completedSessions.single()
        assertEquals(SessionStatus.PARTIAL, savedSession.status)
        assertTrue(savedSession.setLogs.isEmpty())
        assertTrue(savedSession.exerciseStates.all { it.completedSets == 0 })
    }
}
