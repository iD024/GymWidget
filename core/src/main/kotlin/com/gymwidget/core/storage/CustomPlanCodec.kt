package com.gymwidget.core.storage

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.CustomDayPlan
import com.gymwidget.core.model.CustomExerciseInput
import com.gymwidget.core.model.CustomPlan
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.WeightUnit
import kotlinx.serialization.encodeToString
import java.time.DayOfWeek
import java.util.Locale

/**
 * Codec and state applier for portable [CustomPlan] JSON definitions.
 */
object CustomPlanCodec {

    private val workoutFallbackCycle = listOf(DayType.PUSH, DayType.PULL, DayType.LEGS)

    private val dayAliases: Map<String, DayOfWeek> = mapOf(
        "MON" to DayOfWeek.MONDAY,
        "MONDAY" to DayOfWeek.MONDAY,
        "TUE" to DayOfWeek.TUESDAY,
        "TUES" to DayOfWeek.TUESDAY,
        "TUESDAY" to DayOfWeek.TUESDAY,
        "WED" to DayOfWeek.WEDNESDAY,
        "WEDNESDAY" to DayOfWeek.WEDNESDAY,
        "THU" to DayOfWeek.THURSDAY,
        "THUR" to DayOfWeek.THURSDAY,
        "THURS" to DayOfWeek.THURSDAY,
        "THURSDAY" to DayOfWeek.THURSDAY,
        "FRI" to DayOfWeek.FRIDAY,
        "FRIDAY" to DayOfWeek.FRIDAY,
        "SAT" to DayOfWeek.SATURDAY,
        "SATURDAY" to DayOfWeek.SATURDAY,
        "SUN" to DayOfWeek.SUNDAY,
        "SUNDAY" to DayOfWeek.SUNDAY,
    )

    /** Parses and strictly validates a [CustomPlan] JSON string. */
    fun decode(json: String): CustomPlan =
        decodeValidatedJson(json, "CustomPlan", ::validatePlan)

    /** Validates and encodes [plan] as formatted JSON. */
    fun encode(plan: CustomPlan): String {
        validatePlan(plan)
        return storageJson.encodeToString(plan)
    }

    /** Returns an editable starter template illustrating custom day names and rest days. */
    fun templateJson(): String = encode(
        CustomPlan(
            name = "My Custom Split",
            weightUnit = WeightUnit.KG,
            startingDay = DayOfWeek.MONDAY,
            days = linkedMapOf(
                DayOfWeek.MONDAY.name to CustomDayPlan(
                    name = "Leg Day",
                    description = "Quads, hamstrings, calves",
                    exercises = listOf(
                        CustomExerciseInput(name = "Squat", sets = 3, reps = 8, restSeconds = 120),
                        CustomExerciseInput(name = "Romanian deadlift", sets = 3, reps = 8, restSeconds = 120),
                        CustomExerciseInput(name = "Leg curl", sets = 3, reps = 12, restSeconds = 60),
                        CustomExerciseInput(name = "Calf raise", sets = 3, reps = 12, restSeconds = 60),
                    ),
                ),
                DayOfWeek.TUESDAY.name to null,
                DayOfWeek.WEDNESDAY.name to CustomDayPlan(
                    name = "Upper Body",
                    description = "Chest, back, shoulders",
                    exercises = listOf(
                        CustomExerciseInput(name = "Bench press", sets = 3, reps = 8, restSeconds = 90),
                        CustomExerciseInput(name = "Seated cable row", sets = 3, reps = 10, restSeconds = 90),
                        CustomExerciseInput(name = "Lateral raise", sets = 3, reps = 12, restSeconds = 60),
                    ),
                ),
                DayOfWeek.THURSDAY.name to null,
                DayOfWeek.FRIDAY.name to CustomDayPlan(
                    name = "Full Body",
                    description = "Compounds & arms",
                    exercises = listOf(
                        CustomExerciseInput(name = "Lat pulldown", sets = 3, reps = 10, restSeconds = 90),
                        CustomExerciseInput(name = "Incline dumbbell press", sets = 3, reps = 10, restSeconds = 90),
                        CustomExerciseInput(name = "Dumbbell curl", sets = 3, reps = 10, restSeconds = 60),
                        CustomExerciseInput(name = "Triceps pushdown", sets = 3, reps = 12, restSeconds = 60),
                    ),
                ),
                DayOfWeek.SATURDAY.name to null,
                DayOfWeek.SUNDAY.name to null,
            ),
        ),
    )

    /** Exports the active schedule and routines in [state] as a portable [CustomPlan]. */
    fun fromAppState(state: AppState, name: String = "My Training Plan"): CustomPlan {
        val days = linkedMapOf<String, CustomDayPlan?>()
        DayOfWeek.entries.forEach { dayOfWeek ->
            val routine = state.routineForDay(dayOfWeek)
            days[dayOfWeek.name] = routine?.let { r ->
                CustomDayPlan(
                    name = r.name,
                    description = r.description,
                    exercises = r.exercises.map { ex ->
                        CustomExerciseInput(
                            name = ex.name,
                            sets = ex.targetSets,
                            reps = ex.targetReps,
                            restSeconds = ex.restSeconds,
                            id = ex.id,
                        )
                    },
                    id = r.id,
                    dayType = r.dayType,
                )
            }
        }
        return CustomPlan(
            name = name.trim().ifBlank { "My Training Plan" },
            weightUnit = state.schedule.weightUnit,
            startingDay = state.schedule.startingDay,
            days = days,
        )
    }

    /**
     * Validates [plan] and applies it to [currentState] while preserving workout history
     * and any ongoing active session snapshot.
     */
    fun applyToState(plan: CustomPlan, currentState: AppState): AppState {
        validatePlan(plan)
        val normalizedDays = normalizeDays(plan)
        val weeklyRoutines = linkedMapOf<DayOfWeek, Routine>()
        val weeklyPlan = linkedMapOf<DayOfWeek, DayType>()
        val fallbackRoutines = currentState.routines.toMutableMap()
        val seenFallbackTypes = mutableSetOf<DayType>()
        var cycleIndex = 0

        DayOfWeek.entries.forEach { dayOfWeek ->
            val dayPlan = normalizedDays[dayOfWeek]
            if (dayPlan == null) {
                weeklyPlan[dayOfWeek] = DayType.REST
            } else {
                val fallbackType = dayPlan.dayType?.takeIf { it.isWorkoutDay }
                    ?: workoutFallbackCycle[cycleIndex++ % workoutFallbackCycle.size]
                val routineId = dayPlan.id?.trim()?.takeIf { it.isNotBlank() }
                    ?: "custom_${dayOfWeek.name.lowercase(Locale.US)}_${slugify(dayPlan.name)}"
                val usedExerciseIds = mutableSetOf<String>()
                val exercises = dayPlan.exercises.mapIndexed { index, input ->
                    val baseId = input.id?.trim()?.takeIf { it.isNotBlank() }
                        ?: "${routineId}_${slugify(input.name)}_$index"
                    val uniqueId = ensureUniqueId(baseId, usedExerciseIds)
                    ExerciseSpec(
                        id = uniqueId,
                        name = input.name.trim(),
                        targetSets = input.sets,
                        targetReps = input.reps,
                        restSeconds = input.restSeconds,
                    )
                }
                val routine = Routine(
                    id = routineId,
                    dayType = fallbackType,
                    name = dayPlan.name.trim(),
                    description = dayPlan.description.trim(),
                    exercises = exercises,
                )
                weeklyRoutines[dayOfWeek] = routine
                weeklyPlan[dayOfWeek] = fallbackType
                if (seenFallbackTypes.add(fallbackType)) {
                    fallbackRoutines[fallbackType] = routine
                }
            }
        }

        val updatedSchedule = currentState.schedule.copy(
            weeklyPlan = weeklyPlan,
            startingDay = plan.startingDay ?: currentState.schedule.startingDay,
            weightUnit = plan.weightUnit ?: currentState.schedule.weightUnit,
        )
        return currentState.copy(
            schedule = updatedSchedule,
            routines = fallbackRoutines,
            weeklyRoutines = weeklyRoutines,
            isPreviewOpen = if (currentState.activeSession?.status?.isOngoing == true) {
                currentState.isPreviewOpen
            } else {
                false
            },
        )
    }

    /**
     * Restores the built-in Push/Pull/Legs starter schedule while keeping user units,
     * starting day, completed history, and any active session intact.
     */
    fun resetToStarter(currentState: AppState): AppState = currentState.copy(
        schedule = StarterCatalog.defaultSchedule.copy(
            startingDay = currentState.schedule.startingDay,
            weightUnit = currentState.schedule.weightUnit,
        ),
        routines = StarterCatalog.routines,
        weeklyRoutines = emptyMap(),
        isPreviewOpen = if (currentState.activeSession?.status?.isOngoing == true) {
            currentState.isPreviewOpen
        } else {
            false
        },
    )

    /** Resolves a weekday string like `"monday"` or `"mon"` to [DayOfWeek], or throws. */
    fun parseDayOfWeek(raw: String): DayOfWeek {
        val key = raw.trim().uppercase(Locale.US)
        return dayAliases[key]
            ?: throw IllegalArgumentException(
                "Invalid weekday '$raw'. Use MONDAY..SUNDAY or MON..SUN.",
            )
    }

    private fun validatePlan(plan: CustomPlan) {
        val normalized = normalizeDays(plan)
        val workoutDays = normalized.filterValues { it != null }
        require(workoutDays.isNotEmpty()) {
            "Plan must include at least one workout day."
        }
        workoutDays.forEach { (day, dayPlan) ->
            requireNotNull(dayPlan)
            val label = day.name.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() }
            require(dayPlan.name.isNotBlank()) {
                "$label workout name must not be blank."
            }
            require(dayPlan.dayType == null || dayPlan.dayType.isWorkoutDay) {
                "$label dayType cannot be REST for a workout day."
            }
            require(dayPlan.exercises.isNotEmpty()) {
                "$label must include at least one exercise."
            }
            val explicitIds = mutableSetOf<String>()
            dayPlan.exercises.forEachIndexed { index, ex ->
                require(ex.name.isNotBlank()) {
                    "$label exercise #${index + 1} name must not be blank."
                }
                require(ex.sets > 0) {
                    "$label '${ex.name}' sets must be > 0, was ${ex.sets}."
                }
                require(ex.reps > 0) {
                    "$label '${ex.name}' reps must be > 0, was ${ex.reps}."
                }
                require(ex.restSeconds >= 0) {
                    "$label '${ex.name}' restSeconds must be >= 0, was ${ex.restSeconds}."
                }
                val explicitId = ex.id?.trim()?.takeIf { it.isNotBlank() }
                if (explicitId != null) {
                    require(explicitIds.add(explicitId)) {
                        "$label contains duplicate exercise id '$explicitId'."
                    }
                }
            }
        }
    }

    private fun normalizeDays(plan: CustomPlan): Map<DayOfWeek, CustomDayPlan?> {
        val resolved = linkedMapOf<DayOfWeek, CustomDayPlan?>()
        plan.days.forEach { (rawKey, dayPlan) ->
            val day = parseDayOfWeek(rawKey)
            require(!resolved.containsKey(day)) {
                "Duplicate weekday entry for ${day.name}."
            }
            resolved[day] = dayPlan
        }
        return resolved
    }

    private fun slugify(value: String): String {
        val cleaned = value.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return cleaned.ifBlank { "item" }
    }

    private fun ensureUniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var suffix = 2
        while (!used.add("${base}_$suffix")) {
            suffix++
        }
        return "${base}_$suffix"
    }
}
