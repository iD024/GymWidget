package com.gymwidget.core.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

/**
 * Supported display and logging weight units.
 */
@Serializable
enum class WeightUnit(val symbol: String) {
    KG("kg"),
    LB("lb"),
}

/**
 * Training split day categories for the weekly schedule.
 */
@Serializable
enum class DayType(
    val displayName: String,
    val subtitle: String,
) {
    PUSH("Push", "Chest, shoulders, triceps"),
    PULL("Pull", "Back, rear delts, biceps"),
    LEGS("Legs", "Quads, hamstrings, calves"),
    REST("Rest", "Recovery day");

    val isWorkoutDay: Boolean
        get() = this != REST
}

/**
 * User's weekly workout schedule and display preferences.
 */
@Serializable
data class ScheduleConfig(
    val weeklyPlan: Map<@Serializable(with = DayOfWeekSerializer::class) DayOfWeek, DayType>,
    @Serializable(with = DayOfWeekSerializer::class)
    val startingDay: DayOfWeek = DayOfWeek.MONDAY,
    val weightUnit: WeightUnit = WeightUnit.KG,
) {
    init {
        require(weeklyPlan.isNotEmpty()) { "weeklyPlan must not be empty" }
    }

    fun dayTypeFor(dayOfWeek: DayOfWeek): DayType = weeklyPlan[dayOfWeek] ?: DayType.REST
}
