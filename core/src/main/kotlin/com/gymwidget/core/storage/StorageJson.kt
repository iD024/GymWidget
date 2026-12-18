package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.WorkoutBackup
import kotlinx.serialization.json.Json

internal val storageJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    prettyPrint = true
}

internal inline fun <reified T> decodeValidatedJson(
    raw: String,
    label: String,
    validate: (T) -> Unit,
): T {
    require(raw.isNotBlank()) { "$label JSON must not be blank" }
    val decoded = storageJson.decodeFromString<T>(raw)
    validate(decoded)
    return decoded
}

internal fun validateAppState(state: AppState) {
    require(state.schemaVersion in 1..AppState.CURRENT_SCHEMA_VERSION) {
        "Unsupported AppState schemaVersion: ${state.schemaVersion}"
    }
    validateRoutines(state.routines)
}

internal fun validateBackup(backup: WorkoutBackup) {
    require(backup.backupVersion in 1..WorkoutBackup.CURRENT_BACKUP_VERSION) {
        "Unsupported WorkoutBackup backupVersion: ${backup.backupVersion}"
    }
    validateRoutines(backup.routines)
}

private fun validateRoutines(routines: Map<DayType, Routine>) {
    routines.forEach { (dayType, routine) ->
        require(dayType == routine.dayType) {
            "Routine map key $dayType does not match routine.dayType ${routine.dayType}"
        }
    }
}
