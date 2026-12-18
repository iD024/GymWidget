package com.gymwidget.core.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

/**
 * Root persisted application state stored atomically as local JSON.
 */
@Serializable
data class AppState(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val schedule: ScheduleConfig,
    val routines: Map<DayType, Routine>,
    val weeklyRoutines: Map<@Serializable(with = DayOfWeekSerializer::class) DayOfWeek, Routine> = emptyMap(),
    val activeSession: Session? = null,
    val completedSessions: List<Session> = emptyList(),
    val isPreviewOpen: Boolean = false,
    val isWeightPickerOpen: Boolean = false,
) {
    init {
        require(schemaVersion >= 1) { "schemaVersion must be >= 1, was $schemaVersion" }
    }

    fun routineFor(dayType: DayType): Routine? = routines[dayType]

    fun routineForDay(dayOfWeek: DayOfWeek): Routine? {
        if (weeklyRoutines.isNotEmpty()) {
            return weeklyRoutines[dayOfWeek]
        }
        val dayType = schedule.dayTypeFor(dayOfWeek)
        return if (dayType.isWorkoutDay) routines[dayType] else null
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Portable JSON backup snapshot preserving user schedule, routines, units, dates, and workout history.
 */
@Serializable
data class WorkoutBackup(
    val backupVersion: Int = CURRENT_BACKUP_VERSION,
    val exportedAtEpochMillis: Long,
    val schedule: ScheduleConfig,
    val routines: Map<DayType, Routine>,
    val weeklyRoutines: Map<@Serializable(with = DayOfWeekSerializer::class) DayOfWeek, Routine> = emptyMap(),
    val activeSession: Session? = null,
    val completedSessions: List<Session> = emptyList(),
) {
    init {
        require(backupVersion >= 1) { "backupVersion must be >= 1, was $backupVersion" }
    }

    companion object {
        const val CURRENT_BACKUP_VERSION = 1
    }
}
