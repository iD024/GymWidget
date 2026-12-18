package com.gymwidget.core.engine

import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.LocalDateIsoSerializer
import com.gymwidget.core.model.WeightUnit
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

/**
 * Standard coarse and fine weight increments per [WeightUnit].
 */
object WeightSteps {

    fun coarseStep(unit: WeightUnit): Double = when (unit) {
        WeightUnit.KG -> 5.0
        WeightUnit.LB -> 10.0
    }

    fun fineStep(unit: WeightUnit): Double = when (unit) {
        WeightUnit.KG -> 1.0
        WeightUnit.LB -> 2.5
    }

    fun presetDeltas(unit: WeightUnit): List<Double> = when (unit) {
        WeightUnit.KG -> listOf(-10.0, -5.0, -2.5, -1.0, 1.0, 2.5, 5.0, 10.0)
        WeightUnit.LB -> listOf(-25.0, -10.0, -5.0, -2.5, 2.5, 5.0, 10.0, 25.0)
    }
}

/**
 * Actions processed by [WorkoutEngine] to drive a workout session and widget state.
 */
@Serializable
sealed interface WorkoutAction {
    val actionToken: String
    val expectedStateVersion: Long?

    @Serializable
    data class StartTodayWorkout(
        val sessionId: String? = null,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class StartMissedWorkout(
        @Serializable(with = LocalDateIsoSerializer::class)
        val scheduledDate: LocalDate? = null,
        val dayType: DayType? = null,
        val sessionId: String? = null,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class TogglePreview(
        val open: Boolean? = null,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class ToggleWeightPicker(
        val open: Boolean? = null,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class AdjustReps(
        val delta: Int,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class SetReps(
        val reps: Int,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class AdjustWeight(
        val delta: Double,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class SetWeight(
        val weight: Double?,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class LogSet(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class ExtendRest(
        val deltaSeconds: Int = RestTimerMath.DEFAULT_EXTENSION_SECONDS,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class EndRest(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class BeginNextExercise(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class DoLater(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class SkipExercise(
        val exerciseId: String,
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class Undo(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class FinishEarly(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class FinishSession(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    @Serializable
    data class SyncRestTimer(
        override val actionToken: String = newActionToken(),
        override val expectedStateVersion: Long? = null,
    ) : WorkoutAction

    companion object {
        fun newActionToken(): String = UUID.randomUUID().toString()
    }
}
