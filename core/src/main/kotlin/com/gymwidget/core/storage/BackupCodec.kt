package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.WorkoutBackup
import kotlinx.serialization.encodeToString

/**
 * Portable JSON codec and state converter for [WorkoutBackup].
 */
object BackupCodec {

    /**
     * Captures durable user state (schedule, routines, active and completed sessions) into a [WorkoutBackup].
     */
    fun toBackup(state: AppState, exportedAtEpochMillis: Long): WorkoutBackup {
        validateAppState(state)
        return WorkoutBackup(
            backupVersion = WorkoutBackup.CURRENT_BACKUP_VERSION,
            exportedAtEpochMillis = exportedAtEpochMillis,
            schedule = state.schedule,
            routines = state.routines,
            weeklyRoutines = state.weeklyRoutines,
            activeSession = state.activeSession,
            completedSessions = state.completedSessions,
        )
    }

    /**
     * Converts a validated [WorkoutBackup] back into an [AppState] with transient UI overlays closed.
     */
    fun toAppState(backup: WorkoutBackup): AppState {
        validateBackup(backup)
        return AppState(
            schemaVersion = AppState.CURRENT_SCHEMA_VERSION,
            schedule = backup.schedule,
            routines = backup.routines,
            weeklyRoutines = backup.weeklyRoutines,
            activeSession = backup.activeSession,
            completedSessions = backup.completedSessions,
            isPreviewOpen = false,
            isWeightPickerOpen = false,
        )
    }

    /**
     * Encodes a [WorkoutBackup] into portable JSON.
     */
    fun encode(backup: WorkoutBackup): String {
        validateBackup(backup)
        return storageJson.encodeToString(backup)
    }

    /**
     * Decodes and validates portable backup JSON into a [WorkoutBackup].
     */
    fun decode(json: String): WorkoutBackup =
        decodeValidatedJson(json, "WorkoutBackup", ::validateBackup)

    /**
     * Exports [state] directly as portable backup JSON.
     */
    fun exportJson(state: AppState, exportedAtEpochMillis: Long): String =
        encode(toBackup(state, exportedAtEpochMillis))

    /**
     * Parses, validates, and converts portable backup JSON into an [AppState].
     */
    fun restoreState(json: String): AppState =
        toAppState(decode(json))
}
