package com.gymwidget.core.engine

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.CompletedTodaySummary
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.ExerciseState
import com.gymwidget.core.model.PreviewExerciseItem
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.Session
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.SetLog
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.model.WidgetCardState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.round

/**
 * Idempotent workout session reducer and widget card projection engine.
 *
 * Tracks processed action tokens in a bounded FIFO cache so duplicate button taps or redelivered
 * widget broadcasts are safely ignored without mutating state.
 */
class WorkoutEngine(
    private val maxRememberedTokens: Int = DEFAULT_MAX_REMEMBERED_TOKENS,
) {
    private val tokenLock = Any()
    private val seenTokens = HashSet<String>()
    private val tokenQueue = ArrayDeque<String>()

    init {
        require(maxRememberedTokens >= 1) {
            "maxRememberedTokens must be at least 1, was $maxRememberedTokens"
        }
    }

    /** Returns true if [actionToken] has already been applied by this engine instance. */
    fun isTokenProcessed(actionToken: String): Boolean = synchronized(tokenLock) {
        actionToken in seenTokens
    }

    /** Reduces [action] against [state] at [nowEpochMillis], returning updated state and timer effects. */
    fun reduce(
        state: AppState,
        action: WorkoutAction,
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EngineResult {
        if (action.actionToken.isBlank()) {
            return rejected(state, ActionRejectionReason.INVALID_ACTION)
        }
        if (isTokenProcessed(action.actionToken)) {
            return rejected(state, ActionRejectionReason.DUPLICATE_TOKEN)
        }
        val expectedVersion = action.expectedStateVersion
        if (expectedVersion != null && state.activeSession?.stateVersion != expectedVersion) {
            return rejected(state, ActionRejectionReason.STALE_STATE_VERSION)
        }

        val result = dispatch(state, action, nowEpochMillis, zoneId)
        if (result.applied) {
            recordToken(action.actionToken)
        }
        return result
    }

    /** Projects [state] at [nowEpochMillis] into a render-ready [WidgetCardState]. */
    fun projectCardState(
        state: AppState,
        nowEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WidgetCardState {
        val todayDate = localDateFor(nowEpochMillis, zoneId)
        val activeSession = state.activeSession?.takeIf { it.status.isOngoing }

        if (state.isPreviewOpen) {
            projectPreviewCard(state, activeSession, todayDate, zoneId)?.let { return it }
        }

        if (activeSession != null) {
            return projectActiveSessionCard(state, activeSession, nowEpochMillis, todayDate)
        }

        return projectTodayOverview(state, todayDate, zoneId)
    }

    private fun dispatch(
        state: AppState,
        action: WorkoutAction,
        nowEpochMillis: Long,
        zoneId: ZoneId,
    ): EngineResult {
        val todayDate = localDateFor(nowEpochMillis, zoneId)
        return when (action) {
            is WorkoutAction.StartTodayWorkout -> handleStartToday(state, action, nowEpochMillis, todayDate)
            is WorkoutAction.StartMissedWorkout -> handleStartMissed(state, action, nowEpochMillis, todayDate)
            is WorkoutAction.TogglePreview -> handleTogglePreview(state, action, todayDate)
            is WorkoutAction.ToggleWeightPicker -> handleToggleWeightPicker(state, action, nowEpochMillis)
            is WorkoutAction.AdjustReps -> handleEditDraftReps(state, nowEpochMillis) { it + action.delta }
            is WorkoutAction.SetReps -> handleEditDraftReps(state, nowEpochMillis) { action.reps }
            is WorkoutAction.AdjustWeight -> handleAdjustWeight(state, action.delta, nowEpochMillis)
            is WorkoutAction.SetWeight -> handleSetWeight(state, action.weight, nowEpochMillis)
            is WorkoutAction.LogSet -> handleLogSet(state, nowEpochMillis)
            is WorkoutAction.ExtendRest -> handleExtendRest(state, action.deltaSeconds, nowEpochMillis)
            is WorkoutAction.EndRest -> handleEndRest(state)
            is WorkoutAction.BeginNextExercise -> handleBeginNextExercise(state)
            is WorkoutAction.DoLater -> handleDoLater(state, nowEpochMillis)
            is WorkoutAction.SkipExercise -> handleSkipExercise(state, action.exerciseId, nowEpochMillis)
            is WorkoutAction.Undo -> handleUndo(state)
            is WorkoutAction.FinishEarly -> handleFinishSession(state, nowEpochMillis, allowPartial = true)
            is WorkoutAction.FinishSession -> handleFinishSession(state, nowEpochMillis, allowPartial = false)
            is WorkoutAction.SyncRestTimer -> handleSyncRestTimer(state, nowEpochMillis)
        }
    }

    private fun handleStartToday(
        state: AppState,
        action: WorkoutAction.StartTodayWorkout,
        nowEpochMillis: Long,
        todayDate: LocalDate,
    ): EngineResult {
        if (hasOngoingSession(state)) return rejected(state, ActionRejectionReason.INVALID_STATE)
        val todayInfo = ScheduleLookup.daySchedule(todayDate, state.schedule, state.routines, state.weeklyRoutines)
        val routine = todayInfo.routine ?: return rejected(state, ActionRejectionReason.NO_WORKOUT_AVAILABLE)
        return startSession(state, routine, todayDate, action.sessionId, nowEpochMillis)
    }

    private fun handleStartMissed(
        state: AppState,
        action: WorkoutAction.StartMissedWorkout,
        nowEpochMillis: Long,
        todayDate: LocalDate,
    ): EngineResult {
        if (hasOngoingSession(state)) return rejected(state, ActionRejectionReason.INVALID_STATE)
        val offer = if (action.scheduledDate == null || action.dayType == null) {
            ScheduleLookup.findMissedWorkout(
                todayDate = todayDate,
                schedule = state.schedule,
                routines = state.routines,
                completedSessions = state.completedSessions,
                weeklyRoutines = state.weeklyRoutines,
            )
        } else {
            null
        }
        val targetDate = action.scheduledDate ?: offer?.scheduledDate
            ?: return rejected(state, ActionRejectionReason.NO_WORKOUT_AVAILABLE)
        val targetDayType = action.dayType ?: offer?.dayType
            ?: return rejected(state, ActionRejectionReason.NO_WORKOUT_AVAILABLE)
        if (!targetDayType.isWorkoutDay) {
            return rejected(state, ActionRejectionReason.INVALID_ACTION)
        }
        val routine = if (state.weeklyRoutines.isNotEmpty()) {
            ScheduleLookup.daySchedule(targetDate, state.schedule, state.routines, state.weeklyRoutines).routine
                ?: state.routineFor(targetDayType)
        } else {
            state.routineFor(targetDayType)
        } ?: return rejected(state, ActionRejectionReason.NO_WORKOUT_AVAILABLE)
        return startSession(state, routine, targetDate, action.sessionId, nowEpochMillis)
    }

    private fun startSession(
        state: AppState,
        routine: Routine,
        scheduledDate: LocalDate,
        requestedSessionId: String?,
        nowEpochMillis: Long,
    ): EngineResult {
        val firstExercise = routine.exercises.first()
        val seed = recallDraftValues(
            completedSessions = state.completedSessions,
            currentSessionLogs = emptyList(),
            spec = firstExercise,
            setNumber = 1,
            targetUnit = state.schedule.weightUnit,
        )
        val sessionId = requestedSessionId?.takeIf { it.isNotBlank() }
            ?: "session-$nowEpochMillis-${UUID.randomUUID().toString().take(8)}"
        val exerciseStates = routine.exercises.mapIndexed { index, spec ->
            ExerciseState(exerciseId = spec.id, orderIndex = index)
        }
        val session = Session(
            id = sessionId,
            routineSnapshot = routine,
            scheduledDate = scheduledDate,
            startedAtEpochMillis = nowEpochMillis,
            status = SessionStatus.ACTIVE,
            exerciseStates = exerciseStates,
            currentExerciseId = firstExercise.id,
            currentSetNumber = 1,
            draftReps = seed.draftReps,
            draftWeight = seed.draftWeight,
            stateVersion = 0L,
        )
        return applied(
            state.copy(
                activeSession = session,
                isPreviewOpen = false,
                isWeightPickerOpen = false,
            ),
        )
    }

    private fun handleTogglePreview(
        state: AppState,
        action: WorkoutAction.TogglePreview,
        todayDate: LocalDate,
    ): EngineResult {
        val targetOpen = action.open ?: !state.isPreviewOpen
        if (targetOpen && resolvePreviewRoutine(state, state.activeSession?.takeIf { it.status.isOngoing }, todayDate) == null) {
            return rejected(state, ActionRejectionReason.NO_WORKOUT_AVAILABLE)
        }
        return applied(
            state.copy(
                isPreviewOpen = targetOpen,
                isWeightPickerOpen = if (targetOpen) false else state.isWeightPickerOpen,
            ),
        )
    }

    private fun handleToggleWeightPicker(
        state: AppState,
        action: WorkoutAction.ToggleWeightPicker,
        nowEpochMillis: Long,
    ): EngineResult {
        val session = activeSessionAfterExpiry(state, nowEpochMillis)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val targetOpen = action.open ?: !state.isWeightPickerOpen
        return applied(
            state.copy(
                activeSession = session,
                isWeightPickerOpen = targetOpen,
            ),
        )
    }

    private inline fun handleEditDraftReps(
        state: AppState,
        nowEpochMillis: Long,
        transform: (Int) -> Int,
    ): EngineResult {
        val session = activeSessionAfterExpiry(state, nowEpochMillis)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val updatedReps = transform(session.draftReps).coerceAtLeast(0)
        val updatedSession = session.copy(
            draftReps = updatedReps,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(state.copy(activeSession = updatedSession))
    }

    private fun handleAdjustWeight(
        state: AppState,
        delta: Double,
        nowEpochMillis: Long,
    ): EngineResult {
        if (!delta.isFinite()) return rejected(state, ActionRejectionReason.INVALID_ACTION)
        val session = activeSessionAfterExpiry(state, nowEpochMillis)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val current = session.draftWeight
        val nextWeight: Double? = when {
            current == null && delta > 0.0 -> normalizeWeight(delta)
            current == null -> null
            else -> normalizeWeight((current + delta).coerceAtLeast(0.0))
        }
        val updatedSession = session.copy(
            draftWeight = nextWeight,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(state.copy(activeSession = updatedSession))
    }

    private fun handleSetWeight(
        state: AppState,
        weight: Double?,
        nowEpochMillis: Long,
    ): EngineResult {
        if (weight != null && (!weight.isFinite() || weight < 0.0)) {
            return rejected(state, ActionRejectionReason.INVALID_ACTION)
        }
        val session = activeSessionAfterExpiry(state, nowEpochMillis)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val updatedSession = session.copy(
            draftWeight = weight?.let { normalizeWeight(it) },
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(state.copy(activeSession = updatedSession))
    }

    private fun handleLogSet(state: AppState, nowEpochMillis: Long): EngineResult {
        val session = activeSessionAfterExpiry(state, nowEpochMillis)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val currentId = session.currentExerciseId
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val currentSpec = session.routineSnapshot.findExercise(currentId)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)

        val setNumber = session.currentSetNumber
        val loggedWeight = session.draftWeight?.let { normalizeWeight(it) }
        val newLog = SetLog(
            id = "${session.id}:$currentId:$setNumber",
            sessionId = session.id,
            exerciseId = currentSpec.id,
            exerciseName = currentSpec.name,
            setNumber = setNumber,
            actualReps = session.draftReps,
            weight = loggedWeight,
            weightUnit = if (loggedWeight != null) state.schedule.weightUnit else null,
            completedAtEpochMillis = nowEpochMillis,
        )
        val updatedLogs = session.setLogs + newLog
        val updatedExercises = session.exerciseStates.map { ex ->
            if (ex.exerciseId != currentId) {
                ex
            } else {
                val nextCompleted = ex.completedSets + 1
                val nextStatus = if (nextCompleted >= currentSpec.targetSets) {
                    ExerciseProgressStatus.COMPLETED
                } else {
                    ExerciseProgressStatus.IN_PROGRESS
                }
                ex.copy(completedSets = nextCompleted, status = nextStatus)
            }
        }
        val updatedCurrentState = updatedExercises.first { it.exerciseId == currentId }

        return if (updatedCurrentState.status != ExerciseProgressStatus.COMPLETED) {
            advanceWithinCurrentExercise(state, session, currentSpec, updatedExercises, updatedLogs, nowEpochMillis)
        } else {
            advanceAfterExerciseCompleted(state, session, updatedExercises, updatedLogs, nowEpochMillis)
        }
    }

    private fun advanceWithinCurrentExercise(
        state: AppState,
        session: Session,
        spec: ExerciseSpec,
        updatedExercises: List<ExerciseState>,
        updatedLogs: List<SetLog>,
        nowEpochMillis: Long,
    ): EngineResult {
        val nextSetNumber = session.currentSetNumber + 1
        val seed = recallDraftValues(
            completedSessions = state.completedSessions,
            currentSessionLogs = updatedLogs,
            spec = spec,
            setNumber = nextSetNumber,
            targetUnit = state.schedule.weightUnit,
        )
        val hasRest = spec.restSeconds > 0
        val restEnd = if (hasRest) RestTimerMath.restEndEpochMillis(nowEpochMillis, spec.restSeconds) else null
        val updatedSession = session.copy(
            status = if (hasRest) SessionStatus.RESTING else SessionStatus.ACTIVE,
            exerciseStates = updatedExercises,
            currentExerciseId = spec.id,
            currentSetNumber = nextSetNumber,
            draftReps = seed.draftReps,
            draftWeight = seed.draftWeight,
            restEndEpochMillis = restEnd,
            transitionStartEpochMillis = null,
            setLogs = updatedLogs,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(
                activeSession = updatedSession,
                isPreviewOpen = false,
                isWeightPickerOpen = false,
            ),
            restTimerEffect = if (restEnd != null) RestTimerEffect.Schedule(restEnd) else RestTimerEffect.None,
        )
    }

    private fun advanceAfterExerciseCompleted(
        state: AppState,
        session: Session,
        updatedExercises: List<ExerciseState>,
        updatedLogs: List<SetLog>,
        nowEpochMillis: Long,
    ): EngineResult = transitionToNextOrSummary(
        state = state,
        session = session,
        updatedExercises = updatedExercises,
        updatedLogs = updatedLogs,
        nextStatus = SessionStatus.TRANSITIONING,
        transitionStartEpochMillis = nowEpochMillis,
        statusMessage = null,
        closePreview = true,
    )

    private fun handleExtendRest(
        state: AppState,
        deltaSeconds: Int,
        nowEpochMillis: Long,
    ): EngineResult {
        if (deltaSeconds <= 0) return rejected(state, ActionRejectionReason.INVALID_ACTION)
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val currentEnd = session.restEndEpochMillis
        if (session.status != SessionStatus.RESTING || currentEnd == null) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val newEnd = RestTimerMath.extendRestEndEpochMillis(currentEnd, nowEpochMillis, deltaSeconds)
        val updatedSession = session.copy(
            restEndEpochMillis = newEnd,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(activeSession = updatedSession),
            restTimerEffect = RestTimerEffect.Schedule(newEnd),
        )
    }

    private fun handleEndRest(state: AppState): EngineResult {
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (session.status != SessionStatus.RESTING) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val updatedSession = session.copy(
            status = SessionStatus.ACTIVE,
            restEndEpochMillis = null,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(activeSession = updatedSession),
            restTimerEffect = RestTimerEffect.Cancel,
        )
    }

    private fun handleBeginNextExercise(state: AppState): EngineResult {
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (session.status != SessionStatus.TRANSITIONING) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val updatedSession = session.copy(
            status = SessionStatus.ACTIVE,
            transitionStartEpochMillis = null,
            restEndEpochMillis = null,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(
                activeSession = updatedSession,
                isWeightPickerOpen = false,
            ),
        )
    }

    private fun handleDoLater(state: AppState, nowEpochMillis: Long): EngineResult {
        val rawSession = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val currentId = rawSession.currentExerciseId
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val normalized = normalizeExpiredRest(rawSession, nowEpochMillis)
        if (normalized.status != SessionStatus.ACTIVE && normalized.status != SessionStatus.TRANSITIONING) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }

        val ordered = normalized.exerciseStates.sortedBy { it.orderIndex }
        val remaining = ordered.filter { it.isIncomplete() }
        if (remaining.size <= 1) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val currentState = ordered.firstOrNull { it.exerciseId == currentId }
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (!currentState.isIncomplete()) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val currentSpec = normalized.routineSnapshot.findExercise(currentId)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)

        val reordered = (ordered.filter { it.exerciseId != currentId } + currentState.copy(deferred = true))
            .mapIndexed { index, exerciseState -> exerciseState.copy(orderIndex = index) }

        return transitionToNextOrSummary(
            state = state,
            session = normalized,
            updatedExercises = reordered,
            updatedLogs = normalized.setLogs,
            nextStatus = SessionStatus.ACTIVE,
            transitionStartEpochMillis = null,
            statusMessage = "${currentSpec.name} saved for later.",
            closePreview = false,
            restTimerEffectOnTransition = if (rawSession.status == SessionStatus.RESTING) {
                RestTimerEffect.Cancel
            } else {
                RestTimerEffect.None
            },
        )
    }

    private fun handleSkipExercise(
        state: AppState,
        exerciseId: String,
        nowEpochMillis: Long,
    ): EngineResult {
        val rawSession = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (!rawSession.status.isOngoing || rawSession.status == SessionStatus.SUMMARY) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val session = normalizeExpiredRest(rawSession, nowEpochMillis)
        val targetState = session.exerciseStates.firstOrNull { it.exerciseId == exerciseId }
            ?: return rejected(state, ActionRejectionReason.INVALID_ACTION)
        if (!targetState.isIncomplete()) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val targetSpec = session.routineSnapshot.findExercise(exerciseId)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)

        val updatedExercises = session.exerciseStates.map { ex ->
            if (ex.exerciseId == exerciseId) {
                ex.copy(status = ExerciseProgressStatus.SKIPPED)
            } else {
                ex
            }
        }
        val wasResting = rawSession.status == SessionStatus.RESTING
        val nextRemaining = firstIncompleteExercise(updatedExercises)

        if (nextRemaining != null && session.currentExerciseId != exerciseId) {
            val updatedSession = session.copy(
                exerciseStates = updatedExercises,
                stateVersion = session.stateVersion + 1L,
            )
            return applied(state = state.copy(activeSession = updatedSession))
        }

        return transitionToNextOrSummary(
            state = state,
            session = session,
            updatedExercises = updatedExercises,
            updatedLogs = session.setLogs,
            nextStatus = SessionStatus.ACTIVE,
            transitionStartEpochMillis = null,
            statusMessage = "${targetSpec.name} skipped.",
            closePreview = false,
            restTimerEffectOnTransition = if (wasResting) RestTimerEffect.Cancel else RestTimerEffect.None,
        )
    }

    private fun transitionToNextOrSummary(
        state: AppState,
        session: Session,
        updatedExercises: List<ExerciseState>,
        updatedLogs: List<SetLog>,
        nextStatus: SessionStatus,
        transitionStartEpochMillis: Long?,
        statusMessage: String?,
        closePreview: Boolean,
        restTimerEffectOnTransition: RestTimerEffect = RestTimerEffect.None,
    ): EngineResult {
        val nextState = firstIncompleteExercise(updatedExercises)
        if (nextState == null) {
            val summarySession = session.copy(
                status = SessionStatus.SUMMARY,
                exerciseStates = updatedExercises,
                currentExerciseId = null,
                restEndEpochMillis = null,
                transitionStartEpochMillis = null,
                setLogs = updatedLogs,
                statusMessage = null,
                stateVersion = session.stateVersion + 1L,
            )
            return applied(
                state = state.copy(
                    activeSession = summarySession,
                    isPreviewOpen = false,
                    isWeightPickerOpen = false,
                ),
                restTimerEffect = restTimerEffectOnTransition,
            )
        }

        val nextSpec = session.routineSnapshot.findExercise(nextState.exerciseId)
            ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val nextSetNumber = nextState.completedSets + 1
        val seed = recallDraftValues(
            completedSessions = state.completedSessions,
            currentSessionLogs = updatedLogs,
            spec = nextSpec,
            setNumber = nextSetNumber,
            targetUnit = state.schedule.weightUnit,
        )
        val updatedSession = session.copy(
            status = nextStatus,
            exerciseStates = updatedExercises,
            currentExerciseId = nextSpec.id,
            currentSetNumber = nextSetNumber,
            draftReps = seed.draftReps,
            draftWeight = seed.draftWeight,
            restEndEpochMillis = null,
            transitionStartEpochMillis = transitionStartEpochMillis,
            setLogs = updatedLogs,
            statusMessage = statusMessage,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(
                activeSession = updatedSession,
                isPreviewOpen = if (closePreview) false else state.isPreviewOpen,
                isWeightPickerOpen = false,
            ),
            restTimerEffect = restTimerEffectOnTransition,
        )
    }

    private fun handleUndo(state: AppState): EngineResult {
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (!session.status.isOngoing || session.setLogs.isEmpty()) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val removedLog = session.setLogs.last()
        val updatedLogs = session.setLogs.dropLast(1)
        val updatedExercises = session.exerciseStates.map { ex ->
            if (ex.exerciseId != removedLog.exerciseId) {
                ex
            } else {
                val restoredCompleted = (ex.completedSets - 1).coerceAtLeast(0)
                val restoredStatus = if (restoredCompleted > 0) {
                    ExerciseProgressStatus.IN_PROGRESS
                } else {
                    ExerciseProgressStatus.PENDING
                }
                ex.copy(completedSets = restoredCompleted, status = restoredStatus)
            }
        }
        val updatedSession = session.copy(
            status = SessionStatus.ACTIVE,
            finishedAtEpochMillis = null,
            exerciseStates = updatedExercises,
            currentExerciseId = removedLog.exerciseId,
            currentSetNumber = removedLog.setNumber,
            draftReps = removedLog.actualReps,
            draftWeight = removedLog.weight,
            restEndEpochMillis = null,
            transitionStartEpochMillis = null,
            setLogs = updatedLogs,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(
                activeSession = updatedSession,
                isPreviewOpen = false,
                isWeightPickerOpen = false,
            ),
            restTimerEffect = RestTimerEffect.Cancel,
        )
    }

    private fun handleFinishSession(
        state: AppState,
        nowEpochMillis: Long,
        allowPartial: Boolean,
    ): EngineResult {
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (!session.status.isOngoing) return rejected(state, ActionRejectionReason.INVALID_STATE)
        if (!allowPartial && session.status != SessionStatus.SUMMARY) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }

        val allExercisesCompleted = session.exerciseStates.all { it.status == ExerciseProgressStatus.COMPLETED }
        val finalStatus = if (allowPartial && !allExercisesCompleted) {
            SessionStatus.PARTIAL
        } else {
            SessionStatus.COMPLETED
        }
        val wasResting = session.status == SessionStatus.RESTING
        val finishedSession = session.copy(
            status = finalStatus,
            finishedAtEpochMillis = nowEpochMillis,
            currentExerciseId = null,
            restEndEpochMillis = null,
            transitionStartEpochMillis = null,
            statusMessage = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(
                activeSession = null,
                completedSessions = state.completedSessions + finishedSession,
                isPreviewOpen = false,
                isWeightPickerOpen = false,
            ),
            restTimerEffect = if (wasResting) RestTimerEffect.Cancel else RestTimerEffect.None,
        )
    }

    private fun handleSyncRestTimer(state: AppState, nowEpochMillis: Long): EngineResult {
        val session = state.activeSession ?: return rejected(state, ActionRejectionReason.INVALID_STATE)
        val restEnd = session.restEndEpochMillis
        if (session.status != SessionStatus.RESTING || restEnd == null || !RestTimerMath.isRestComplete(restEnd, nowEpochMillis)) {
            return rejected(state, ActionRejectionReason.INVALID_STATE)
        }
        val updatedSession = session.copy(
            status = SessionStatus.ACTIVE,
            restEndEpochMillis = null,
            stateVersion = session.stateVersion + 1L,
        )
        return applied(
            state = state.copy(activeSession = updatedSession),
            restTimerEffect = RestTimerEffect.Cancel,
        )
    }

    private fun projectPreviewCard(
        state: AppState,
        activeSession: Session?,
        todayDate: LocalDate,
        zoneId: ZoneId,
    ): WidgetCardState.RoutinePreview? {
        if (activeSession != null && activeSession.status != SessionStatus.SUMMARY) {
            val ordered = activeSession.exerciseStates.sortedBy { it.orderIndex }
            val items = ordered.mapNotNull { ex ->
                val spec = activeSession.routineSnapshot.findExercise(ex.exerciseId) ?: return@mapNotNull null
                PreviewExerciseItem(
                    exerciseId = spec.id,
                    name = spec.name,
                    targetSets = spec.targetSets,
                    targetReps = spec.targetReps,
                    restSeconds = spec.restSeconds,
                    completedSets = ex.completedSets,
                    status = ex.status,
                    deferred = ex.deferred,
                    isCurrent = ex.exerciseId == activeSession.currentExerciseId,
                )
            }
            return WidgetCardState.RoutinePreview(
                dayType = activeSession.routineSnapshot.dayType,
                routineName = activeSession.routineSnapshot.name,
                subtitle = activeSession.routineSnapshot.description,
                isSessionActive = true,
                canSkipExercises = true,
                exercises = items,
            )
        }

        val previewRoutine = resolvePreviewRoutine(state, activeSession, todayDate) ?: return null
        val completedToday = ScheduleLookup.findCompletedToday(state.completedSessions, todayDate, zoneId)
            ?.takeIf { it.routineSnapshot.id == previewRoutine.id }
        val items = previewRoutine.exercises.map { spec ->
            val doneInToday = completedToday?.exerciseStates?.firstOrNull { it.exerciseId == spec.id }
            PreviewExerciseItem(
                exerciseId = spec.id,
                name = spec.name,
                targetSets = spec.targetSets,
                targetReps = spec.targetReps,
                restSeconds = spec.restSeconds,
                completedSets = doneInToday?.completedSets ?: 0,
                status = doneInToday?.status ?: ExerciseProgressStatus.PENDING,
                deferred = doneInToday?.deferred ?: false,
                isCurrent = false,
            )
        }
        return WidgetCardState.RoutinePreview(
            dayType = previewRoutine.dayType,
            routineName = previewRoutine.name,
            subtitle = previewRoutine.description,
            isSessionActive = false,
            canSkipExercises = false,
            exercises = items,
        )
    }

    private fun projectActiveSessionCard(
        state: AppState,
        rawSession: Session,
        nowEpochMillis: Long,
        todayDate: LocalDate,
    ): WidgetCardState {
        val session = normalizeExpiredRest(rawSession, nowEpochMillis)
        val elapsedSeconds = RestTimerMath.elapsedSeconds(session.startedAtEpochMillis, nowEpochMillis)
        val ordered = session.exerciseStates.sortedBy { it.orderIndex }

        return when (session.status) {
            SessionStatus.ACTIVE -> {
                val spec = resolveCurrentExerciseSpec(session, ordered)
                val position = ordered.indexOfFirst { it.exerciseId == spec.id } + 1
                val remainingCount = ordered.count { it.isIncomplete() }
                val lastLog = findPreviousSetLog(state.completedSessions, spec.id, session.currentSetNumber)
                WidgetCardState.ActiveSet(
                    sessionId = session.id,
                    stateVersion = session.stateVersion,
                    dayType = session.routineSnapshot.dayType,
                    routineName = session.routineSnapshot.name,
                    exercisePosition = position,
                    totalExercises = ordered.size,
                    exerciseId = spec.id,
                    exerciseName = spec.name,
                    setNumber = session.currentSetNumber,
                    totalSets = spec.targetSets,
                    targetReps = spec.targetReps,
                    lastWeight = lastLog?.weight,
                    lastWeightUnit = lastLog?.weightUnit,
                    lastReps = lastLog?.actualReps,
                    draftWeight = session.draftWeight,
                    draftReps = session.draftReps,
                    weightUnit = state.schedule.weightUnit,
                    elapsedSeconds = elapsedSeconds,
                    onlyOneExerciseRemaining = remainingCount <= 1,
                    isWeightPickerOpen = state.isWeightPickerOpen,
                    statusMessage = session.statusMessage,
                )
            }

            SessionStatus.RESTING -> {
                val restEnd = session.restEndEpochMillis ?: nowEpochMillis
                val nextSpec = resolveCurrentExerciseSpec(session, ordered)
                val lastSaved = session.setLogs.lastOrNull()
                WidgetCardState.Resting(
                    sessionId = session.id,
                    stateVersion = session.stateVersion,
                    restEndEpochMillis = restEnd,
                    remainingSeconds = RestTimerMath.remainingSeconds(restEnd, nowEpochMillis),
                    savedReps = lastSaved?.actualReps ?: session.draftReps,
                    savedWeight = lastSaved?.weight,
                    savedWeightUnit = lastSaved?.weightUnit,
                    nextExerciseName = nextSpec.name,
                    nextSetNumber = session.currentSetNumber,
                    nextTotalSets = nextSpec.targetSets,
                    elapsedSeconds = elapsedSeconds,
                )
            }

            SessionStatus.TRANSITIONING -> {
                val nextSpec = resolveCurrentExerciseSpec(session, ordered)
                val nextPos = ordered.indexOfFirst { it.exerciseId == nextSpec.id } + 1
                val lastLog = findPreviousSetLog(state.completedSessions, nextSpec.id, session.currentSetNumber)
                WidgetCardState.NextExercise(
                    sessionId = session.id,
                    stateVersion = session.stateVersion,
                    dayType = session.routineSnapshot.dayType,
                    routineName = session.routineSnapshot.name,
                    nextExercisePosition = nextPos,
                    totalExercises = ordered.size,
                    nextExerciseId = nextSpec.id,
                    nextExerciseName = nextSpec.name,
                    nextTotalSets = nextSpec.targetSets,
                    nextTargetReps = nextSpec.targetReps,
                    lastWeight = lastLog?.weight,
                    lastWeightUnit = lastLog?.weightUnit,
                    lastReps = lastLog?.actualReps,
                    weightUnit = state.schedule.weightUnit,
                    transitionStartEpochMillis = session.transitionStartEpochMillis ?: nowEpochMillis,
                    elapsedSeconds = elapsedSeconds,
                    statusMessage = session.statusMessage,
                )
            }

            SessionStatus.SUMMARY,
            SessionStatus.COMPLETED,
            SessionStatus.PARTIAL,
            -> {
                val completedExercises = ordered.count { it.status == ExerciseProgressStatus.COMPLETED }
                val skippedNames = ordered
                    .filter { it.status == ExerciseProgressStatus.SKIPPED }
                    .mapNotNull { session.routineSnapshot.findExercise(it.exerciseId)?.name }
                WidgetCardState.Summary(
                    sessionId = session.id,
                    stateVersion = session.stateVersion,
                    dayType = session.routineSnapshot.dayType,
                    routineName = session.routineSnapshot.name,
                    elapsedSeconds = elapsedSeconds,
                    completedExercises = completedExercises,
                    totalExercises = ordered.size,
                    completedSets = session.setLogs.size,
                    skippedExerciseNames = skippedNames,
                    nextWorkout = ScheduleLookup.nextScheduledWorkout(todayDate, state.schedule, state.routines, state.weeklyRoutines),
                )
            }
        }
    }

    private fun projectTodayOverview(
        state: AppState,
        todayDate: LocalDate,
        zoneId: ZoneId,
    ): WidgetCardState.TodayOverview {
        val todayInfo = ScheduleLookup.daySchedule(todayDate, state.schedule, state.routines, state.weeklyRoutines)
        val completedSession = ScheduleLookup.findCompletedToday(state.completedSessions, todayDate, zoneId)
        val completedToday = completedSession?.let { session ->
            val finishedAt = session.finishedAtEpochMillis ?: session.startedAtEpochMillis
            CompletedTodaySummary(
                dayType = session.routineSnapshot.dayType,
                routineName = session.routineSnapshot.name,
                elapsedSeconds = RestTimerMath.elapsedSeconds(session.startedAtEpochMillis, finishedAt),
                completedSets = session.setLogs.size,
                totalExercises = session.exerciseStates.size,
                skippedExercises = session.exerciseStates.count { it.status == ExerciseProgressStatus.SKIPPED },
                isPartial = session.status == SessionStatus.PARTIAL,
            )
        }
        val missedWorkout = if (completedToday == null) {
            ScheduleLookup.findMissedWorkout(
                todayDate = todayDate,
                schedule = state.schedule,
                routines = state.routines,
                completedSessions = state.completedSessions,
                weeklyRoutines = state.weeklyRoutines,
            )
        } else {
            null
        }
        val nextWorkout = ScheduleLookup.nextScheduledWorkout(
            afterDate = todayDate,
            schedule = state.schedule,
            routines = state.routines,
            weeklyRoutines = state.weeklyRoutines,
        )
        return WidgetCardState.TodayOverview(
            todayDayOfWeek = todayInfo.dayOfWeek,
            todayDate = todayDate,
            todayDayType = todayInfo.dayType,
            routineName = todayInfo.routine?.name,
            subtitle = todayInfo.routine?.description ?: todayInfo.dayType.subtitle,
            exerciseCount = todayInfo.routine?.exercises?.size ?: 0,
            firstExerciseName = todayInfo.routine?.exercises?.firstOrNull()?.name,
            isRestDay = todayInfo.isRestDay,
            completedToday = completedToday,
            missedWorkout = missedWorkout,
            nextWorkout = nextWorkout,
            weightUnit = state.schedule.weightUnit,
        )
    }

    private fun activeSessionAfterExpiry(state: AppState, nowEpochMillis: Long): Session? {
        val session = state.activeSession ?: return null
        val normalized = normalizeExpiredRest(session, nowEpochMillis)
        return normalized.takeIf { it.status == SessionStatus.ACTIVE }
    }

    private fun normalizeExpiredRest(session: Session, nowEpochMillis: Long): Session {
        val restEnd = session.restEndEpochMillis
        return if (session.status == SessionStatus.RESTING && restEnd != null && RestTimerMath.isRestComplete(restEnd, nowEpochMillis)) {
            session.copy(status = SessionStatus.ACTIVE, restEndEpochMillis = null)
        } else {
            session
        }
    }

    private fun resolvePreviewRoutine(
        state: AppState,
        activeSession: Session?,
        todayDate: LocalDate,
    ): Routine? {
        if (activeSession != null) return activeSession.routineSnapshot
        val todayRoutine = ScheduleLookup.daySchedule(todayDate, state.schedule, state.routines, state.weeklyRoutines).routine
        if (todayRoutine != null) return todayRoutine
        val missed = ScheduleLookup.findMissedWorkout(
            todayDate = todayDate,
            schedule = state.schedule,
            routines = state.routines,
            completedSessions = state.completedSessions,
            weeklyRoutines = state.weeklyRoutines,
        )
        if (missed != null) {
            return ScheduleLookup.daySchedule(missed.scheduledDate, state.schedule, state.routines, state.weeklyRoutines).routine
                ?: state.routineFor(missed.dayType)
        }
        val next = ScheduleLookup.nextScheduledWorkout(todayDate, state.schedule, state.routines, state.weeklyRoutines)
        return next?.let {
            ScheduleLookup.daySchedule(it.scheduledDate, state.schedule, state.routines, state.weeklyRoutines).routine
                ?: state.routineFor(it.dayType)
        }
    }

    private fun resolveCurrentExerciseSpec(
        session: Session,
        orderedStates: List<ExerciseState>,
    ): ExerciseSpec {
        val targetId = session.currentExerciseId
            ?: orderedStates.firstOrNull { it.isIncomplete() }?.exerciseId
            ?: orderedStates.first().exerciseId
        return session.routineSnapshot.findExercise(targetId)
            ?: session.routineSnapshot.exercises.first()
    }

    private fun recallDraftValues(
        completedSessions: List<Session>,
        currentSessionLogs: List<SetLog>,
        spec: ExerciseSpec,
        setNumber: Int,
        targetUnit: WeightUnit,
    ): DraftSeed {
        val lastLog = findPreviousSetLog(completedSessions, spec.id, setNumber)
        if (lastLog != null) {
            val recalledWeight = when {
                lastLog.weight == null -> null
                lastLog.weight == 0.0 -> 0.0
                lastLog.weightUnit == targetUnit -> lastLog.weight
                else -> null
            }
            return DraftSeed(
                draftWeight = recalledWeight,
                draftReps = lastLog.actualReps,
            )
        }
        val currentExerciseWeight = currentSessionLogs
            .lastOrNull { it.exerciseId == spec.id }
            ?.weight
        return DraftSeed(
            draftWeight = currentExerciseWeight,
            draftReps = spec.targetReps,
        )
    }

    private fun findPreviousSetLog(
        completedSessions: List<Session>,
        exerciseId: String,
        setNumber: Int,
    ): SetLog? {
        for (i in completedSessions.indices.reversed()) {
            val match = completedSessions[i].setLogs.lastOrNull {
                it.exerciseId == exerciseId && it.setNumber == setNumber
            }
            if (match != null) return match
        }
        return null
    }

    private fun firstIncompleteExercise(exerciseStates: List<ExerciseState>): ExerciseState? =
        exerciseStates
            .sortedBy { it.orderIndex }
            .firstOrNull { it.isIncomplete() }

    private fun ExerciseState.isIncomplete(): Boolean =
        status == ExerciseProgressStatus.PENDING || status == ExerciseProgressStatus.IN_PROGRESS

    private fun hasOngoingSession(state: AppState): Boolean =
        state.activeSession?.status?.isOngoing == true

    private fun localDateFor(epochMillis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()

    private fun normalizeWeight(value: Double): Double {
        val rounded = round(value * 100.0) / 100.0
        return if (rounded == 0.0) 0.0 else rounded
    }

    private fun recordToken(token: String) {
        synchronized(tokenLock) {
            if (seenTokens.add(token)) {
                tokenQueue.addLast(token)
                while (tokenQueue.size > maxRememberedTokens) {
                    val evicted = tokenQueue.removeFirst()
                    seenTokens.remove(evicted)
                }
            }
        }
    }

    private fun applied(
        state: AppState,
        restTimerEffect: RestTimerEffect = RestTimerEffect.None,
    ): EngineResult = EngineResult(
        state = state,
        applied = true,
        rejectionReason = null,
        restTimerEffect = restTimerEffect,
    )

    private fun rejected(
        state: AppState,
        reason: ActionRejectionReason,
    ): EngineResult = EngineResult(
        state = state,
        applied = false,
        rejectionReason = reason,
        restTimerEffect = RestTimerEffect.None,
    )

    private data class DraftSeed(
        val draftWeight: Double?,
        val draftReps: Int,
    )

    companion object {
        const val DEFAULT_MAX_REMEMBERED_TOKENS: Int = 256
    }
}
