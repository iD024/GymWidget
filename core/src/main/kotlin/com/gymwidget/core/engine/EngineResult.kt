package com.gymwidget.core.engine

import com.gymwidget.core.model.AppState

/**
 * Reason why an incoming [WorkoutAction] did not mutate state.
 */
enum class ActionRejectionReason {
    DUPLICATE_TOKEN,
    STALE_STATE_VERSION,
    INVALID_ACTION,
    INVALID_STATE,
    NO_WORKOUT_AVAILABLE,
}

/**
 * Side-effect directive describing how the host app should schedule or cancel rest alerts.
 */
sealed interface RestTimerEffect {
    data object None : RestTimerEffect
    data class Schedule(val restEndEpochMillis: Long) : RestTimerEffect
    data object Cancel : RestTimerEffect
}

/**
 * Output of [WorkoutEngine.reduce], combining the resulting state, status, and timer side effects.
 */
data class EngineResult(
    val state: AppState,
    val applied: Boolean,
    val rejectionReason: ActionRejectionReason? = null,
    val restTimerEffect: RestTimerEffect = RestTimerEffect.None,
) {
    val isDuplicate: Boolean
        get() = rejectionReason == ActionRejectionReason.DUPLICATE_TOKEN
}
