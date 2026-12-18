package com.gymwidget.core.model

import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * Lifecycle state of a workout session.
 */
@Serializable
enum class SessionStatus {
    ACTIVE,
    RESTING,
    TRANSITIONING,
    SUMMARY,
    COMPLETED,
    PARTIAL;

    val isOngoing: Boolean
        get() = this == ACTIVE || this == RESTING || this == TRANSITIONING || this == SUMMARY
}

/**
 * Progress status of a single exercise within a session.
 */
@Serializable
enum class ExerciseProgressStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED,
}

/**
 * Per-exercise session tracking including deferred reordering and partial set count.
 */
@Serializable
data class ExerciseState(
    val exerciseId: String,
    val orderIndex: Int,
    val deferred: Boolean = false,
    val status: ExerciseProgressStatus = ExerciseProgressStatus.PENDING,
    val completedSets: Int = 0,
) {
    init {
        require(exerciseId.isNotBlank()) { "exerciseId must not be blank" }
        require(orderIndex >= 0) { "orderIndex must be non-negative, was $orderIndex" }
        require(completedSets >= 0) { "completedSets must be non-negative, was $completedSets" }
    }
}

/**
 * Immutable record of a single completed set.
 * A null [weight] represents reps-only logging and stays distinct from 0.0.
 */
@Serializable
data class SetLog(
    val id: String,
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val setNumber: Int,
    val actualReps: Int,
    val weight: Double? = null,
    val weightUnit: WeightUnit? = null,
    val completedAtEpochMillis: Long,
) {
    init {
        require(id.isNotBlank()) { "SetLog id must not be blank" }
        require(sessionId.isNotBlank()) { "sessionId must not be blank" }
        require(exerciseId.isNotBlank()) { "exerciseId must not be blank" }
        require(exerciseName.isNotBlank()) { "exerciseName must not be blank" }
        require(setNumber >= 1) { "setNumber must be at least 1, was $setNumber" }
        require(actualReps >= 0) { "actualReps must be non-negative, was $actualReps" }
        if (weight != null) {
            require(weight >= 0.0 && weight.isFinite()) {
                "weight must be non-negative and finite, was $weight"
            }
            require(weightUnit != null) { "weightUnit is required when weight is present" }
        }
    }
}

/**
 * Persisted workout session containing a routine snapshot, active cursors, timers, and logged sets.
 */
@Serializable
data class Session(
    val id: String,
    val routineSnapshot: Routine,
    @Serializable(with = LocalDateIsoSerializer::class)
    val scheduledDate: LocalDate,
    val startedAtEpochMillis: Long,
    val finishedAtEpochMillis: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val exerciseStates: List<ExerciseState>,
    val currentExerciseId: String? = null,
    val currentSetNumber: Int = 1,
    val draftReps: Int,
    val draftWeight: Double? = null,
    val restEndEpochMillis: Long? = null,
    val transitionStartEpochMillis: Long? = null,
    val setLogs: List<SetLog> = emptyList(),
    val statusMessage: String? = null,
    val stateVersion: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "Session id must not be blank" }
        require(exerciseStates.isNotEmpty()) { "Session exerciseStates must not be empty" }
        require(currentSetNumber >= 1) { "currentSetNumber must be at least 1, was $currentSetNumber" }
        require(draftReps >= 0) { "draftReps must be non-negative, was $draftReps" }
        if (draftWeight != null) {
            require(draftWeight >= 0.0 && draftWeight.isFinite()) {
                "draftWeight must be non-negative and finite, was $draftWeight"
            }
        }
        require(stateVersion >= 0L) { "stateVersion must be non-negative, was $stateVersion" }
    }
}
