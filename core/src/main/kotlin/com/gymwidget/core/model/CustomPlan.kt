package com.gymwidget.core.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

/**
 * Editable exercise entry inside a portable custom weekly training plan JSON document.
 */
@Serializable
data class CustomExerciseInput(
    val name: String,
    val sets: Int,
    val reps: Int,
    val restSeconds: Int = 90,
    val id: String? = null,
)

/**
 * Editable workout day definition mapped to a weekday inside [CustomPlan].
 */
@Serializable
data class CustomDayPlan(
    val name: String,
    val description: String = "",
    val exercises: List<CustomExerciseInput>,
    val id: String? = null,
    val dayType: DayType? = null,
)

/**
 * Portable, human-friendly weekly training system definition.
 * Days omitted from [days] or mapped to null represent rest days.
 */
@Serializable
data class CustomPlan(
    val name: String = "Custom Plan",
    val weightUnit: WeightUnit? = null,
    @Serializable(with = DayOfWeekSerializer::class)
    val startingDay: DayOfWeek? = null,
    val days: Map<String, CustomDayPlan?> = emptyMap(),
)
