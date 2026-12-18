package com.gymwidget.core.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Info about the next scheduled workout day shown on rest or summary cards.
 */
@Serializable
data class ScheduledWorkoutInfo(
    val dayType: DayType,
    @Serializable(with = DayOfWeekSerializer::class)
    val dayOfWeek: DayOfWeek,
    @Serializable(with = LocalDateIsoSerializer::class)
    val scheduledDate: LocalDate,
    val routineName: String,
)

/**
 * Missed workout available as a one-tap alternative on a later visit.
 */
@Serializable
data class MissedWorkoutOffer(
    @Serializable(with = LocalDateIsoSerializer::class)
    val scheduledDate: LocalDate,
    @Serializable(with = DayOfWeekSerializer::class)
    val dayOfWeek: DayOfWeek,
    val dayType: DayType,
    val routineName: String,
    val exerciseCount: Int,
)

/**
 * Summary of a workout already finished for today's date.
 */
@Serializable
data class CompletedTodaySummary(
    val dayType: DayType,
    val routineName: String,
    val elapsedSeconds: Long,
    val completedSets: Int,
    val totalExercises: Int,
    val skippedExercises: Int,
    val isPartial: Boolean,
)

/**
 * Single row in the widget's routine preview card.
 */
@Serializable
data class PreviewExerciseItem(
    val exerciseId: String,
    val name: String,
    val targetSets: Int,
    val targetReps: Int,
    val restSeconds: Int,
    val completedSets: Int,
    val status: ExerciseProgressStatus,
    val deferred: Boolean,
    val isCurrent: Boolean,
)

/**
 * Render-ready projection of the home-screen widget card for any workout phase.
 */
@Serializable
sealed interface WidgetCardState {

    @Serializable
    data class TodayOverview(
        @Serializable(with = DayOfWeekSerializer::class)
        val todayDayOfWeek: DayOfWeek,
        @Serializable(with = LocalDateIsoSerializer::class)
        val todayDate: LocalDate,
        val todayDayType: DayType,
        val routineName: String?,
        val subtitle: String,
        val exerciseCount: Int,
        val firstExerciseName: String?,
        val isRestDay: Boolean,
        val completedToday: CompletedTodaySummary? = null,
        val missedWorkout: MissedWorkoutOffer? = null,
        val nextWorkout: ScheduledWorkoutInfo? = null,
        val weightUnit: WeightUnit,
    ) : WidgetCardState

    @Serializable
    data class RoutinePreview(
        val dayType: DayType,
        val routineName: String,
        val subtitle: String,
        val isSessionActive: Boolean,
        val canSkipExercises: Boolean,
        val exercises: List<PreviewExerciseItem>,
    ) : WidgetCardState

    @Serializable
    data class ActiveSet(
        val sessionId: String,
        val stateVersion: Long,
        val dayType: DayType,
        val routineName: String = dayType.displayName,
        val exercisePosition: Int,
        val totalExercises: Int,
        val exerciseId: String,
        val exerciseName: String,
        val setNumber: Int,
        val totalSets: Int,
        val targetReps: Int,
        val lastWeight: Double? = null,
        val lastWeightUnit: WeightUnit? = null,
        val lastReps: Int? = null,
        val draftWeight: Double? = null,
        val draftReps: Int,
        val weightUnit: WeightUnit,
        val elapsedSeconds: Long,
        val onlyOneExerciseRemaining: Boolean,
        val isWeightPickerOpen: Boolean = false,
        val statusMessage: String? = null,
    ) : WidgetCardState

    @Serializable
    data class Resting(
        val sessionId: String,
        val stateVersion: Long,
        val restEndEpochMillis: Long,
        val remainingSeconds: Long,
        val savedReps: Int,
        val savedWeight: Double? = null,
        val savedWeightUnit: WeightUnit? = null,
        val nextExerciseName: String,
        val nextSetNumber: Int,
        val nextTotalSets: Int,
        val elapsedSeconds: Long,
    ) : WidgetCardState

    @Serializable
    data class NextExercise(
        val sessionId: String,
        val stateVersion: Long,
        val dayType: DayType,
        val routineName: String = dayType.displayName,
        val nextExercisePosition: Int,
        val totalExercises: Int,
        val nextExerciseId: String,
        val nextExerciseName: String,
        val nextTotalSets: Int,
        val nextTargetReps: Int,
        val lastWeight: Double? = null,
        val lastWeightUnit: WeightUnit? = null,
        val lastReps: Int? = null,
        val weightUnit: WeightUnit,
        val transitionStartEpochMillis: Long,
        val elapsedSeconds: Long,
        val statusMessage: String? = null,
    ) : WidgetCardState

    @Serializable
    data class Summary(
        val sessionId: String,
        val stateVersion: Long,
        val dayType: DayType,
        val routineName: String = dayType.displayName,
        val elapsedSeconds: Long,
        val completedExercises: Int,
        val totalExercises: Int,
        val completedSets: Int,
        val skippedExerciseNames: List<String>,
        val nextWorkout: ScheduledWorkoutInfo? = null,
    ) : WidgetCardState
}
