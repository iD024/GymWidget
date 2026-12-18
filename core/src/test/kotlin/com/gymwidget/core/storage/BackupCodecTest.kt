package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.model.WorkoutBackup
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupCodecTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `export and restore round-trips units dates exercises sets and sessions`() {
        val sourceState = StorageTestFixtures.richAppState(
            isPreviewOpen = true,
            isWeightPickerOpen = true,
        )
        val exportedAt = 1_797_300_000_000L

        val backup = BackupCodec.toBackup(sourceState, exportedAtEpochMillis = exportedAt)
        assertEquals(WorkoutBackup.CURRENT_BACKUP_VERSION, backup.backupVersion)
        assertEquals(exportedAt, backup.exportedAtEpochMillis)

        val json = BackupCodec.encode(backup)
        val decodedBackup = BackupCodec.decode(json)
        assertEquals(backup, decodedBackup)

        val restoredState = BackupCodec.restoreState(json)
        // Transient UI overlay flags are not carried in portable backups and start closed.
        assertFalse(restoredState.isPreviewOpen)
        assertFalse(restoredState.isWeightPickerOpen)
        assertEquals(
            sourceState.copy(isPreviewOpen = false, isWeightPickerOpen = false),
            restoredState,
        )

        // Explicitly assert units, dates, exercises, and sets survived round-trip.
        assertEquals(WeightUnit.LB, restoredState.schedule.weightUnit)
        assertEquals(DayOfWeek.WEDNESDAY, restoredState.schedule.startingDay)
        assertEquals(DayType.REST, restoredState.schedule.dayTypeFor(DayOfWeek.TUESDAY))
        assertEquals(
            listOf("bench-press", "incline-db-press", "lateral-raise", "triceps-pushdown"),
            restoredState.routines.getValue(DayType.PUSH).exercises.map { it.id },
        )

        assertEquals(2, restoredState.completedSessions.size)
        val pastKgSession = restoredState.completedSessions[0]
        assertEquals(LocalDate.of(2026, 12, 7), pastKgSession.scheduledDate)
        assertEquals(SessionStatus.COMPLETED, pastKgSession.status)
        assertEquals(WeightUnit.KG, pastKgSession.setLogs[0].weightUnit)
        assertEquals(60.0, pastKgSession.setLogs[0].weight)
        assertNull(pastKgSession.setLogs[2].weight)
        assertNull(pastKgSession.setLogs[2].weightUnit)

        val pastPartialSession = restoredState.completedSessions[1]
        assertEquals(LocalDate.of(2026, 12, 9), pastPartialSession.scheduledDate)
        assertEquals(SessionStatus.PARTIAL, pastPartialSession.status)
        assertEquals(0.0, pastPartialSession.setLogs[0].weight)
        assertEquals(WeightUnit.LB, pastPartialSession.setLogs[0].weightUnit)

        val restoredActive = assertNotNull(restoredState.activeSession)
        assertEquals(LocalDate.of(2026, 12, 14), restoredActive.scheduledDate)
        assertEquals(1_797_292_860_000L, restoredActive.restEndEpochMillis)
        assertTrue(restoredActive.exerciseStates.any { it.exerciseId == "bench-press" && it.deferred })
    }

    @Test
    fun `portable backup exports from one store and restores cleanly into a fresh device store`() {
        val sourceStore = JsonFileWorkoutStore(tempDir.resolve("old-phone/workout.json"))
        val targetStore = JsonFileWorkoutStore(tempDir.resolve("new-phone/workout.json"))
        val original = StorageTestFixtures.richAppState()

        sourceStore.save(original)
        val loadedFromOldPhone = assertNotNull(sourceStore.load())
        val exportedJson = BackupCodec.exportJson(loadedFromOldPhone, exportedAtEpochMillis = 1_797_310_000_000L)

        val restoredState = BackupCodec.restoreState(exportedJson)
        targetStore.save(restoredState)

        assertEquals(original, targetStore.load())
    }

    @Test
    fun `decode ignores unknown forward-compatible fields while validating required schema`() {
        val state = StorageTestFixtures.richAppState()
        val json = BackupCodec.exportJson(state, exportedAtEpochMillis = 1_797_310_000_000L)
        val jsonWithExtraField = json.replaceFirst(
            "\"backupVersion\": 1,",
            "\"backupVersion\": 1,\n    \"futureNote\": \"from newer client\",",
        )

        val restored = BackupCodec.restoreState(jsonWithExtraField)
        assertEquals(state, restored)
    }

    @Test
    fun `decode rejects blank, malformed, or incomplete backup JSON`() {
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.restoreState("")
        }
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.restoreState("   \t\n ")
        }
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("{not-json")
        }
        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode("{}")
        }
    }

    @Test
    fun `decode rejects unsupported backupVersion`() {
        val validJson = BackupCodec.exportJson(
            StorageTestFixtures.richAppState(),
            exportedAtEpochMillis = 1_797_310_000_000L,
        )
        val futureVersionJson = validJson.replace("\"backupVersion\": 1", "\"backupVersion\": 2")

        assertFailsWith<IllegalArgumentException> {
            BackupCodec.decode(futureVersionJson)
        }
    }

    @Test
    fun `toAppState rejects routine map entries whose key mismatches routine dayType`() {
        val validBackup = BackupCodec.toBackup(
            StorageTestFixtures.richAppState(),
            exportedAtEpochMillis = 1_797_310_000_000L,
        )
        val corruptedBackup = validBackup.copy(
            routines = mapOf(DayType.PUSH to StorageTestFixtures.pullRoutine()),
        )

        assertFailsWith<IllegalArgumentException> {
            BackupCodec.toAppState(corruptedBackup)
        }
    }

    @Test
    fun `round trips transitioning session with transitionStartEpochMillis and preserved routineSnapshot`() {
        val base = StorageTestFixtures.richAppState()
        val updatedPush = StorageTestFixtures.pushRoutine().let { routine ->
            routine.copy(
                exercises = routine.exercises.map {
                    if (it.id == "bench-press") it.copy(targetReps = 10) else it
                },
            )
        }
        val transitioningState = base.copy(
            schedule = StorageTestFixtures.sampleSchedule(
                startingDay = DayOfWeek.MONDAY,
                weightUnit = WeightUnit.KG,
            ),
            routines = base.routines + (DayType.PUSH to updatedPush),
            activeSession = base.activeSession?.copy(
                status = SessionStatus.TRANSITIONING,
                restEndEpochMillis = null,
                transitionStartEpochMillis = 1_797_292_900_000L,
            ),
        )

        val json = BackupCodec.exportJson(transitioningState, exportedAtEpochMillis = 1_797_292_950_000L)
        val restored = BackupCodec.restoreState(json)

        assertEquals(transitioningState, restored)
        assertEquals(WeightUnit.KG, restored.schedule.weightUnit)
        assertEquals(10, restored.routines.getValue(DayType.PUSH).findExercise("bench-press")?.targetReps)
        // Session snapshot keeps the routine targets from when the session started.
        assertEquals(8, restored.activeSession?.routineSnapshot?.findExercise("bench-press")?.targetReps)
        assertEquals(1_797_292_900_000L, restored.activeSession?.transitionStartEpochMillis)
    }
}
