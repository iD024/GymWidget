package com.gymwidget.core.engine

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WidgetCardState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class WorkoutFlowAndTimersTest {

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
    ): AppState = engine.reduce(
        state = state,
        action = WorkoutAction.StartTodayWorkout(sessionId = "sess-push"),
        nowEpochMillis = startMillis,
        zoneId = zoneUtc,
    ).state

    private fun completeCurrentExercise(
        engine: WorkoutEngine,
        initialState: AppState,
        startTime: Long,
    ): Pair<AppState, Long> {
        var state = initialState
        var t = startTime
        while (true) {
            val session = state.activeSession ?: break
            if (session.status == SessionStatus.TRANSITIONING || session.status == SessionStatus.SUMMARY) break
            if (session.status == SessionStatus.RESTING) {
                state = engine.reduce(state, WorkoutAction.EndRest(), t, zoneUtc).state
                t += 1_000L
            }
            val res = engine.reduce(state, WorkoutAction.LogSet(), t, zoneUtc)
            assertTrue(res.applied)
            state = res.state
            t += 1_000L
        }
        return state to t
    }

    @Test
    fun `do later moves remaining sets to end preserving logged sets and switches to finish early on last exercise`() {
        val engine = WorkoutEngine()
        var t = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = t)

        // Log Set 1 of Bench press at 60 kg
        t += 1_000L
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), t, zoneUtc).state
        t += 1_000L
        state = engine.reduce(state, WorkoutAction.LogSet(), t, zoneUtc).state
        t += 1_000L
        state = engine.reduce(state, WorkoutAction.EndRest(), t, zoneUtc).state

        // Bench press is occupied -> Do later
        t += 1_000L
        val deferred = engine.reduce(state, WorkoutAction.DoLater(), t, zoneUtc)
        assertTrue(deferred.applied)
        state = deferred.state

        val activeAfterDefer = engine.projectCardState(state, t, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals("Incline dumbbell press", activeAfterDefer.exerciseName)
        assertEquals(1, activeAfterDefer.exercisePosition)
        assertEquals(1, activeAfterDefer.setNumber)
        assertEquals("Bench press saved for later.", activeAfterDefer.statusMessage)
        assertFalse(activeAfterDefer.onlyOneExerciseRemaining)

        // Preview reflects reordered list with Bench press deferred at the end and 1/3 sets completed
        val previewOpen = engine.reduce(state, WorkoutAction.TogglePreview(open = true), t + 100L, zoneUtc).state
        val previewCard = engine.projectCardState(previewOpen, t + 100L, zoneUtc) as WidgetCardState.RoutinePreview
        assertEquals(
            listOf("Incline dumbbell press", "Lateral raise", "Triceps pushdown", "Bench press"),
            previewCard.exercises.map { it.name },
        )
        assertTrue(previewCard.exercises[0].isCurrent)
        val deferredRow = previewCard.exercises.last()
        assertTrue(deferredRow.deferred)
        assertEquals(1, deferredRow.completedSets)
        assertEquals(ExerciseProgressStatus.IN_PROGRESS, deferredRow.status)

        // Complete Incline, Lateral, Triceps
        repeat(3) {
            val (nextState, nextT) = completeCurrentExercise(engine, state, t + 1_000L)
            state = nextState
            t = nextT
            assertEquals(SessionStatus.TRANSITIONING, state.activeSession!!.status)
            state = engine.reduce(state, WorkoutAction.BeginNextExercise(), t, zoneUtc).state
            t += 1_000L
        }

        // Now back on Bench press: resumes at Set 2 of 3 and only one exercise remains!
        val benchResumeCard = engine.projectCardState(state, t, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals("Bench press", benchResumeCard.exerciseName)
        assertEquals(2, benchResumeCard.setNumber)
        assertEquals(3, benchResumeCard.totalSets)
        assertTrue(benchResumeCard.onlyOneExerciseRemaining)

        // Do later is not allowed when only one exercise remains (UI replaces it with Finish early)
        val blockedDefer = engine.reduce(state, WorkoutAction.DoLater(), t + 500L, zoneUtc)
        assertFalse(blockedDefer.applied)
        assertEquals(ActionRejectionReason.INVALID_STATE, blockedDefer.rejectionReason)

        // Finish early saves partial session preserving all logged sets (1 from Bench + 9 from others = 10)
        val finishEarly = engine.reduce(state, WorkoutAction.FinishEarly(), t + 1_000L, zoneUtc)
        assertTrue(finishEarly.applied)
        assertNull(finishEarly.state.activeSession)
        val saved = finishEarly.state.completedSessions.single()
        assertEquals(SessionStatus.PARTIAL, saved.status)
        assertEquals(10, saved.setLogs.size)
        assertEquals(1, saved.setLogs.count { it.exerciseId == "push_bench_press" })
    }

    @Test
    fun `skip exercise preserves already logged sets and advances or enters summary`() {
        val engine = WorkoutEngine()
        var t = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = t)

        // Log Set 1 & Set 2 of Bench press
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), t + 500L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), t + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), t + 2_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), t + 3_000L, zoneUtc).state
        t += 4_000L

        // Skip current exercise (Bench press) while resting before Set 3
        val skipCurrent = engine.reduce(
            state,
            WorkoutAction.SkipExercise("push_bench_press"),
            t,
            zoneUtc,
        )
        assertTrue(skipCurrent.applied)
        assertEquals(RestTimerEffect.Cancel, skipCurrent.restTimerEffect)
        state = skipCurrent.state

        val session = state.activeSession!!
        assertEquals(SessionStatus.ACTIVE, session.status)
        assertEquals("push_incline_dumbbell_press", session.currentExerciseId)
        assertEquals(2, session.setLogs.count { it.exerciseId == "push_bench_press" })
        val benchState = session.exerciseStates.first { it.exerciseId == "push_bench_press" }
        assertEquals(ExerciseProgressStatus.SKIPPED, benchState.status)
        assertEquals(2, benchState.completedSets)

        // Skip a future exercise (Triceps pushdown) while on Incline DB press
        t += 1_000L
        val skipFuture = engine.reduce(state, WorkoutAction.SkipExercise("push_triceps_pushdown"), t, zoneUtc)
        assertTrue(skipFuture.applied)
        state = skipFuture.state
        assertEquals("push_incline_dumbbell_press", state.activeSession!!.currentExerciseId)

        // Complete Incline DB press and Lateral raise -> skips directly to Summary
        val afterIncline = completeCurrentExercise(engine, state, t + 1_000L)
        state = engine.reduce(afterIncline.first, WorkoutAction.BeginNextExercise(), afterIncline.second, zoneUtc).state
        val afterLateral = completeCurrentExercise(engine, state, afterIncline.second + 1_000L)
        state = afterLateral.first
        t = afterLateral.second

        assertEquals(SessionStatus.SUMMARY, state.activeSession!!.status)
        val summaryCard = engine.projectCardState(state, t, zoneUtc) as WidgetCardState.Summary
        assertEquals(2, summaryCard.completedExercises)
        assertEquals(4, summaryCard.totalExercises)
        assertEquals(8, summaryCard.completedSets) // 2 bench + 3 incline + 3 lateral
        assertEquals(listOf("Bench press", "Triceps pushdown"), summaryCard.skippedExerciseNames)

        val finished = engine.reduce(state, WorkoutAction.FinishSession(), t + 1_000L, zoneUtc)
        assertTrue(finished.applied)
        assertEquals(SessionStatus.COMPLETED, finished.state.completedSessions.single().status)
        val overview = engine.projectCardState(finished.state, t + 1_000L, zoneUtc) as WidgetCardState.TodayOverview
        assertNotNull(overview.completedToday)
        assertEquals(2, overview.completedToday!!.skippedExercises)
        assertEquals(8, overview.completedToday!!.completedSets)
        assertFalse(overview.completedToday!!.isPartial)
    }

    @Test
    fun `undo restores set values and cancels rest across resting, transitioning, and summary`() {
        val engine = WorkoutEngine()
        var t = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = t)

        // Log Set 1 with 60 kg x 7 -> RESTING
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), t + 100L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.SetReps(7), t + 200L, zoneUtc).state
        val logged = engine.reduce(state, WorkoutAction.LogSet(), t + 1_000L, zoneUtc)
        assertEquals(SessionStatus.RESTING, logged.state.activeSession!!.status)

        // Undo from RESTING cancels rest and restores 60 kg x 7
        val undoFromRest = engine.reduce(logged.state, WorkoutAction.Undo(), t + 2_000L, zoneUtc)
        assertTrue(undoFromRest.applied)
        assertEquals(RestTimerEffect.Cancel, undoFromRest.restTimerEffect)
        val restored = undoFromRest.state.activeSession!!
        assertEquals(SessionStatus.ACTIVE, restored.status)
        assertNull(restored.restEndEpochMillis)
        assertEquals("push_bench_press", restored.currentExerciseId)
        assertEquals(1, restored.currentSetNumber)
        assertEquals(60.0, restored.draftWeight)
        assertEquals(7, restored.draftReps)
        assertTrue(restored.setLogs.isEmpty())
        assertEquals(ExerciseProgressStatus.PENDING, restored.exerciseStates.first().status)

        // Complete Bench press Set 1..3 -> TRANSITIONING, then Undo Set 3
        state = completeCurrentExercise(engine, undoFromRest.state, t + 3_000L).first
        assertEquals(SessionStatus.TRANSITIONING, state.activeSession!!.status)
        val undoFromTransition = engine.reduce(state, WorkoutAction.Undo(), t + 20_000L, zoneUtc)
        assertTrue(undoFromTransition.applied)
        val backOnSet3 = undoFromTransition.state.activeSession!!
        assertEquals(SessionStatus.ACTIVE, backOnSet3.status)
        assertEquals("push_bench_press", backOnSet3.currentExerciseId)
        assertEquals(3, backOnSet3.currentSetNumber)
        assertEquals(2, backOnSet3.exerciseStates.first { it.exerciseId == "push_bench_press" }.completedSets)

        // Finish Bench, Incline, Lateral, Triceps -> SUMMARY, then Undo final set
        state = undoFromTransition.state
        t += 21_000L
        while (state.activeSession!!.status != SessionStatus.SUMMARY) {
            if (state.activeSession!!.status == SessionStatus.TRANSITIONING) {
                state = engine.reduce(state, WorkoutAction.BeginNextExercise(), t, zoneUtc).state
                t += 500L
            }
            val pair = completeCurrentExercise(engine, state, t)
            state = pair.first
            t = pair.second
        }
        assertEquals(SessionStatus.SUMMARY, state.activeSession!!.status)

        val undoFromSummary = engine.reduce(state, WorkoutAction.Undo(), t + 1_000L, zoneUtc)
        assertTrue(undoFromSummary.applied)
        val backOnFinalSet = undoFromSummary.state.activeSession!!
        assertEquals(SessionStatus.ACTIVE, backOnFinalSet.status)
        assertEquals("push_triceps_pushdown", backOnFinalSet.currentExerciseId)
        assertEquals(3, backOnFinalSet.currentSetNumber)
        assertEquals(11, backOnFinalSet.setLogs.size)
    }

    @Test
    fun `duplicate actionToken is ignored and stale expectedStateVersion is rejected`() {
        val engine = WorkoutEngine()
        val t = epochMillis(2026, 12, 14, 10, 0)
        val started = startMondayPush(engine, startMillis = t)

        val firstLog = engine.reduce(
            state = started,
            action = WorkoutAction.LogSet(actionToken = "tap-log-1"),
            nowEpochMillis = t + 1_000L,
            zoneId = zoneUtc,
        )
        assertTrue(firstLog.applied)
        assertEquals(1, firstLog.state.activeSession!!.setLogs.size)
        val vAfterLog = firstLog.state.activeSession!!.stateVersion

        // Replaying the same actionToken on the new state is ignored
        val dupOnNewState = engine.reduce(
            state = firstLog.state,
            action = WorkoutAction.LogSet(actionToken = "tap-log-1"),
            nowEpochMillis = t + 1_200L,
            zoneId = zoneUtc,
        )
        assertFalse(dupOnNewState.applied)
        assertTrue(dupOnNewState.isDuplicate)
        assertEquals(ActionRejectionReason.DUPLICATE_TOKEN, dupOnNewState.rejectionReason)
        assertEquals(RestTimerEffect.None, dupOnNewState.restTimerEffect)
        assertEquals(firstLog.state, dupOnNewState.state)

        // Replaying the same actionToken against the stale state is also ignored
        val dupOnOldState = engine.reduce(
            state = started,
            action = WorkoutAction.LogSet(actionToken = "tap-log-1"),
            nowEpochMillis = t + 1_300L,
            zoneId = zoneUtc,
        )
        assertFalse(dupOnOldState.applied)
        assertTrue(dupOnOldState.isDuplicate)

        // Stale expectedStateVersion is rejected even on a fresh engine instance
        val freshEngine = WorkoutEngine()
        val staleVersionTap = freshEngine.reduce(
            state = firstLog.state,
            action = WorkoutAction.EndRest(expectedStateVersion = vAfterLog - 1L),
            nowEpochMillis = t + 2_000L,
            zoneId = zoneUtc,
        )
        assertFalse(staleVersionTap.applied)
        assertEquals(ActionRejectionReason.STALE_STATE_VERSION, staleVersionTap.rejectionReason)
    }

    @Test
    fun `rest timer math, plus 30s extension, end rest, auto-expiry, and elapsed time work accurately`() {
        assertEquals(1_090_000L, RestTimerMath.restEndEpochMillis(1_000_000L, 90))
        assertEquals(90L, RestTimerMath.remainingSeconds(1_090_000L, 1_000_000L))
        assertEquals(90L, RestTimerMath.remainingSeconds(1_090_000L, 1_000_500L))
        assertEquals(89L, RestTimerMath.remainingSeconds(1_090_000L, 1_001_000L))
        assertEquals(1L, RestTimerMath.remainingSeconds(1_090_000L, 1_089_999L))
        assertEquals(0L, RestTimerMath.remainingSeconds(1_090_000L, 1_090_000L))
        assertFalse(RestTimerMath.isRestComplete(1_090_000L, 1_089_999L))
        assertTrue(RestTimerMath.isRestComplete(1_090_000L, 1_090_000L))
        assertEquals(1_120_000L, RestTimerMath.extendRestEndEpochMillis(1_090_000L, 1_030_000L, 30))
        assertEquals(1_125_000L, RestTimerMath.extendRestEndEpochMillis(1_090_000L, 1_095_000L, 30))
        assertEquals(125L, RestTimerMath.elapsedSeconds(1_000_000L, 1_125_900L))

        val engine = WorkoutEngine()
        val start = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = start)

        val logTime = start + 20_000L
        val logRes = engine.reduce(state, WorkoutAction.LogSet(), logTime, zoneUtc)
        state = logRes.state
        assertEquals(RestTimerEffect.Schedule(logTime + 90_000L), logRes.restTimerEffect)

        // Extend rest by +30s at +30s into rest
        val extendTime = logTime + 30_000L
        val extendRes = engine.reduce(state, WorkoutAction.ExtendRest(30), extendTime, zoneUtc)
        assertTrue(extendRes.applied)
        state = extendRes.state
        val expectedRestEnd = logTime + 120_000L
        assertEquals(RestTimerEffect.Schedule(expectedRestEnd), extendRes.restTimerEffect)

        val restingCard = engine.projectCardState(state, logTime + 40_000L, zoneUtc) as WidgetCardState.Resting
        assertEquals(expectedRestEnd, restingCard.restEndEpochMillis)
        assertEquals(80L, restingCard.remainingSeconds)
        assertEquals(60L, restingCard.elapsedSeconds)
        assertEquals("Bench press", restingCard.nextExerciseName)
        assertEquals(2, restingCard.nextSetNumber)

        // Once saved end time passes, widget projects next set immediately and LogSet works seamlessly
        val afterExpiry = expectedRestEnd + 5_000L
        val expiredCard = engine.projectCardState(state, afterExpiry, zoneUtc) as WidgetCardState.ActiveSet
        assertEquals(2, expiredCard.setNumber)
        assertEquals(145L, expiredCard.elapsedSeconds)

        val set2Log = engine.reduce(state, WorkoutAction.LogSet(), afterExpiry + 1_000L, zoneUtc)
        assertTrue(set2Log.applied)
        assertEquals(2, set2Log.state.activeSession!!.setLogs.size)
    }

    @Test
    fun `next-exercise transition occurs between exercises without alarm and skips countdown after final set`() {
        val engine = WorkoutEngine()
        var t = epochMillis(2026, 12, 14, 10, 0)
        var state = startMondayPush(engine, startMillis = t)

        // Set 1 & 2 of Bench press enter RESTING; Set 3 enters TRANSITIONING without rest countdown
        state = engine.reduce(state, WorkoutAction.LogSet(), t + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), t + 2_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.LogSet(), t + 3_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.EndRest(), t + 4_000L, zoneUtc).state

        val transitionStart = t + 5_000L
        val set3Res = engine.reduce(state, WorkoutAction.LogSet(), transitionStart, zoneUtc)
        assertTrue(set3Res.applied)
        assertEquals(RestTimerEffect.None, set3Res.restTimerEffect)
        state = set3Res.state
        assertEquals(SessionStatus.TRANSITIONING, state.activeSession!!.status)
        assertNull(state.activeSession!!.restEndEpochMillis)
        assertEquals(transitionStart, state.activeSession!!.transitionStartEpochMillis)

        val nextExerciseCard = engine.projectCardState(state, transitionStart + 12_000L, zoneUtc) as WidgetCardState.NextExercise
        assertEquals(2, nextExerciseCard.nextExercisePosition)
        assertEquals(4, nextExerciseCard.totalExercises)
        assertEquals("Incline dumbbell press", nextExerciseCard.nextExerciseName)
        assertEquals(3, nextExerciseCard.nextTotalSets)
        assertEquals(10, nextExerciseCard.nextTargetReps)
        assertEquals(transitionStart, nextExerciseCard.transitionStartEpochMillis)

        val beginNext = engine.reduce(state, WorkoutAction.BeginNextExercise(), transitionStart + 15_000L, zoneUtc)
        assertTrue(beginNext.applied)
        state = beginNext.state
        assertEquals(SessionStatus.ACTIVE, state.activeSession!!.status)

        // Complete Incline, Lateral, Triceps -> final set skips countdown and goes straight to SUMMARY
        t = transitionStart + 16_000L
        repeat(3) { idx ->
            val pair = completeCurrentExercise(engine, state, t)
            state = pair.first
            t = pair.second
            if (idx < 2) {
                state = engine.reduce(state, WorkoutAction.BeginNextExercise(), t, zoneUtc).state
                t += 1_000L
            }
        }

        assertEquals(SessionStatus.SUMMARY, state.activeSession!!.status)
        assertNull(state.activeSession!!.restEndEpochMillis)
        val summaryCard = engine.projectCardState(state, t, zoneUtc) as WidgetCardState.Summary
        assertEquals(4, summaryCard.completedExercises)
        assertEquals(12, summaryCard.completedSets)
        assertTrue(summaryCard.skippedExerciseNames.isEmpty())
        assertEquals(DayType.PULL, summaryCard.nextWorkout!!.dayType)
        assertEquals(DayOfWeek.WEDNESDAY, summaryCard.nextWorkout!!.dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 16), summaryCard.nextWorkout!!.scheduledDate)
    }

    @Test
    fun `missed-day selection offers missed workout alongside today and leaves future schedule dates intact`() {
        val engine = WorkoutEngine()
        val initial = StarterCatalog.initialAppState()

        // On starting day Monday 2026-12-14 with no prior history, nothing is missed yet
        val mondayOverview = engine.projectCardState(
            initial,
            epochMillis(2026, 12, 14, 9, 0),
            zoneUtc,
        ) as WidgetCardState.TodayOverview
        assertEquals(DayType.PUSH, mondayOverview.todayDayType)
        assertNull(mondayOverview.missedWorkout)

        // User skips Monday Push and visits on Tuesday 2026-12-15 (Rest day)
        val tuesdayOverview = engine.projectCardState(
            initial,
            epochMillis(2026, 12, 15, 9, 0),
            zoneUtc,
        ) as WidgetCardState.TodayOverview
        assertTrue(tuesdayOverview.isRestDay)
        assertEquals(DayType.PUSH, tuesdayOverview.missedWorkout!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 14), tuesdayOverview.missedWorkout!!.scheduledDate)
        assertEquals(DayType.PULL, tuesdayOverview.nextWorkout!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 16), tuesdayOverview.nextWorkout!!.scheduledDate)

        // User visits on Wednesday 2026-12-16 (Pull day) -> sees Pull today AND missed Monday Push
        val wednesdayMillis = epochMillis(2026, 12, 16, 18, 0)
        val wednesdayOverview = engine.projectCardState(initial, wednesdayMillis, zoneUtc) as WidgetCardState.TodayOverview
        assertEquals(DayType.PULL, wednesdayOverview.todayDayType)
        assertEquals("Pull", wednesdayOverview.routineName)
        assertFalse(wednesdayOverview.isRestDay)
        assertEquals(DayType.PUSH, wednesdayOverview.missedWorkout!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 14), wednesdayOverview.missedWorkout!!.scheduledDate)
        assertEquals(DayType.LEGS, wednesdayOverview.nextWorkout!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 18), wednesdayOverview.nextWorkout!!.scheduledDate)

        // Pick missed Monday Push on Wednesday
        val startedMissed = engine.reduce(
            state = initial,
            action = WorkoutAction.StartMissedWorkout(sessionId = "sess-missed-push"),
            nowEpochMillis = wednesdayMillis,
            zoneId = zoneUtc,
        )
        assertTrue(startedMissed.applied)
        var state = startedMissed.state
        assertEquals(DayType.PUSH, state.activeSession!!.routineSnapshot.dayType)
        assertEquals(LocalDate.of(2026, 12, 14), state.activeSession!!.scheduledDate)

        // Finish missed Push on Wednesday (early partial or full) -> future Friday Legs stays intact!
        state = engine.reduce(state, WorkoutAction.LogSet(), wednesdayMillis + 1_000L, zoneUtc).state
        state = engine.reduce(state, WorkoutAction.FinishEarly(), wednesdayMillis + 2_000L, zoneUtc).state

        val afterMissedOverview = engine.projectCardState(state, wednesdayMillis + 3_000L, zoneUtc) as WidgetCardState.TodayOverview
        assertNotNull(afterMissedOverview.completedToday)
        assertEquals(DayType.PUSH, afterMissedOverview.completedToday!!.dayType)
        assertNull(afterMissedOverview.missedWorkout)
        // Future date Friday 2026-12-18 Legs is untouched
        assertEquals(DayType.LEGS, afterMissedOverview.nextWorkout!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 18), afterMissedOverview.nextWorkout!!.scheduledDate)

        // On Thursday 2026-12-17 (Rest), next workout is STILL Friday 2026-12-18 Legs
        val nextScheduledAfterWed = ScheduleLookup.nextScheduledWorkout(
            afterDate = LocalDate.of(2026, 12, 17),
            schedule = state.schedule,
            routines = state.routines,
        )
        assertEquals(DayType.LEGS, nextScheduledAfterWed!!.dayType)
        assertEquals(LocalDate.of(2026, 12, 18), nextScheduledAfterWed.scheduledDate)

        // Interrupted active session remains visible across midnight
        val lateMonday = epochMillis(2026, 12, 14, 23, 50)
        val lateStarted = startMondayPush(engine, startMillis = lateMonday)
        val afterMidnightTuesday = epochMillis(2026, 12, 15, 0, 15)
        val midnightCard = engine.projectCardState(lateStarted, afterMidnightTuesday, zoneUtc)
        assertTrue(midnightCard is WidgetCardState.ActiveSet)
        assertEquals(DayType.PUSH, (midnightCard as WidgetCardState.ActiveSet).dayType)
    }
}
