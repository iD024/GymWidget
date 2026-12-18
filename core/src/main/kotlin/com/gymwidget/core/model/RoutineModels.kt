package com.gymwidget.core.model

import kotlinx.serialization.Serializable

/**
 * Immutable specification of a single exercise inside a workout routine.
 */
@Serializable
data class ExerciseSpec(
    val id: String,
    val name: String,
    val targetSets: Int,
    val targetReps: Int,
    val restSeconds: Int,
) {
    init {
        require(id.isNotBlank()) { "ExerciseSpec id must not be blank" }
        require(name.isNotBlank()) { "ExerciseSpec name must not be blank" }
        require(targetSets > 0) { "targetSets must be positive, was $targetSets" }
        require(targetReps > 0) { "targetReps must be positive, was $targetReps" }
        require(restSeconds >= 0) { "restSeconds must be non-negative, was $restSeconds" }
    }
}

/**
 * Ordered list of exercises for a single training day type.
 */
@Serializable
data class Routine(
    val id: String,
    val dayType: DayType,
    val name: String,
    val description: String = dayType.subtitle,
    val exercises: List<ExerciseSpec>,
) {
    init {
        require(id.isNotBlank()) { "Routine id must not be blank" }
        require(dayType.isWorkoutDay) { "Routine dayType must be a workout day, was $dayType" }
        require(name.isNotBlank()) { "Routine name must not be blank" }
        require(exercises.isNotEmpty()) { "Routine must contain at least one exercise" }
        require(exercises.map { it.id }.toSet().size == exercises.size) {
            "Routine exercise IDs must be unique"
        }
    }

    fun findExercise(exerciseId: String): ExerciseSpec? =
        exercises.firstOrNull { it.id == exerciseId }
}
