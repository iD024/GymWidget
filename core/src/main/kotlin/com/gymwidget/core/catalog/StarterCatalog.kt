package com.gymwidget.core.catalog

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.ScheduleConfig
import com.gymwidget.core.model.WeightUnit
import java.time.DayOfWeek

/**
 * Built-in Push/Pull/Legs starter schedule and 12-exercise catalog matching the product spec.
 */
object StarterCatalog {

    val defaultSchedule: ScheduleConfig = ScheduleConfig(
        weeklyPlan = mapOf(
            DayOfWeek.MONDAY to DayType.PUSH,
            DayOfWeek.TUESDAY to DayType.REST,
            DayOfWeek.WEDNESDAY to DayType.PULL,
            DayOfWeek.THURSDAY to DayType.REST,
            DayOfWeek.FRIDAY to DayType.LEGS,
            DayOfWeek.SATURDAY to DayType.REST,
            DayOfWeek.SUNDAY to DayType.REST,
        ),
        startingDay = DayOfWeek.MONDAY,
        weightUnit = WeightUnit.KG,
    )

    val pushRoutine: Routine = Routine(
        id = "push",
        dayType = DayType.PUSH,
        name = DayType.PUSH.displayName,
        description = DayType.PUSH.subtitle,
        exercises = listOf(
            ExerciseSpec(
                id = "push_bench_press",
                name = "Bench press",
                targetSets = 3,
                targetReps = 8,
                restSeconds = 90,
            ),
            ExerciseSpec(
                id = "push_incline_dumbbell_press",
                name = "Incline dumbbell press",
                targetSets = 3,
                targetReps = 10,
                restSeconds = 90,
            ),
            ExerciseSpec(
                id = "push_lateral_raise",
                name = "Lateral raise",
                targetSets = 3,
                targetReps = 12,
                restSeconds = 60,
            ),
            ExerciseSpec(
                id = "push_triceps_pushdown",
                name = "Triceps pushdown",
                targetSets = 3,
                targetReps = 12,
                restSeconds = 60,
            ),
        ),
    )

    val pullRoutine: Routine = Routine(
        id = "pull",
        dayType = DayType.PULL,
        name = DayType.PULL.displayName,
        description = DayType.PULL.subtitle,
        exercises = listOf(
            ExerciseSpec(
                id = "pull_lat_pulldown",
                name = "Lat pulldown",
                targetSets = 3,
                targetReps = 10,
                restSeconds = 90,
            ),
            ExerciseSpec(
                id = "pull_seated_cable_row",
                name = "Seated cable row",
                targetSets = 3,
                targetReps = 10,
                restSeconds = 90,
            ),
            ExerciseSpec(
                id = "pull_face_pull",
                name = "Face pull",
                targetSets = 3,
                targetReps = 12,
                restSeconds = 60,
            ),
            ExerciseSpec(
                id = "pull_dumbbell_curl",
                name = "Dumbbell curl",
                targetSets = 3,
                targetReps = 10,
                restSeconds = 60,
            ),
        ),
    )

    val legsRoutine: Routine = Routine(
        id = "legs",
        dayType = DayType.LEGS,
        name = DayType.LEGS.displayName,
        description = DayType.LEGS.subtitle,
        exercises = listOf(
            ExerciseSpec(
                id = "legs_squat",
                name = "Squat",
                targetSets = 3,
                targetReps = 8,
                restSeconds = 120,
            ),
            ExerciseSpec(
                id = "legs_romanian_deadlift",
                name = "Romanian deadlift",
                targetSets = 3,
                targetReps = 8,
                restSeconds = 120,
            ),
            ExerciseSpec(
                id = "legs_leg_curl",
                name = "Leg curl",
                targetSets = 3,
                targetReps = 12,
                restSeconds = 60,
            ),
            ExerciseSpec(
                id = "legs_calf_raise",
                name = "Calf raise",
                targetSets = 3,
                targetReps = 12,
                restSeconds = 60,
            ),
        ),
    )

    val routines: Map<DayType, Routine> = mapOf(
        DayType.PUSH to pushRoutine,
        DayType.PULL to pullRoutine,
        DayType.LEGS to legsRoutine,
    )

    fun routineFor(dayType: DayType): Routine? = routines[dayType]

    fun routineForDay(
        dayOfWeek: DayOfWeek,
        schedule: ScheduleConfig = defaultSchedule,
    ): Routine? = routineFor(schedule.dayTypeFor(dayOfWeek))

    fun initialAppState(
        weightUnit: WeightUnit = WeightUnit.KG,
        startingDay: DayOfWeek = DayOfWeek.MONDAY,
    ): AppState = AppState(
        schedule = defaultSchedule.copy(
            startingDay = startingDay,
            weightUnit = weightUnit,
        ),
        routines = routines,
    )
}
