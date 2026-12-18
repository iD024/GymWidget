package com.gymwidget.core.storage

import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonFileWorkoutStoreTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `load returns null when store file does not exist`() {
        val store: WorkoutStore = JsonFileWorkoutStore(tempDir.resolve("missing/workout-state.json"))

        assertNull(store.load())
    }

    @Test
    fun `save creates missing parent directories and persists interrupted session across restarts and midnight`() {
        val storePath = tempDir.resolve("nested/data/workout-state.json")
        val initialStore: WorkoutStore = JsonFileWorkoutStore(storePath)
        val original = StorageTestFixtures.richAppState(
            isPreviewOpen = true,
            isWeightPickerOpen = true,
        )

        initialStore.save(original)

        // Simulate process restart after midnight with a fresh store instance reading the same file.
        val restartedStore: WorkoutStore = JsonFileWorkoutStore(storePath)
        val loaded = restartedStore.load()

        assertNotNull(loaded)
        assertEquals(original, loaded)

        val active = assertNotNull(loaded.activeSession)
        assertEquals(LocalDate.of(2026, 12, 14), active.scheduledDate)
        assertEquals(SessionStatus.RESTING, active.status)
        assertEquals(1_797_292_860_000L, active.restEndEpochMillis)
        assertEquals("incline-db-press", active.currentExerciseId)
        assertEquals(2, active.currentSetNumber)
        assertEquals(52.5, active.draftWeight)
        assertEquals("Bench press saved for later.", active.statusMessage)
        assertTrue(active.exerciseStates.last().deferred)
        assertEquals(ExerciseProgressStatus.SKIPPED, active.exerciseStates[2].status)

        // Verify reps-only (null weight), zero weight (0.0), and weighted sets remain distinct.
        assertEquals(135.5, active.setLogs[0].weight)
        assertEquals(WeightUnit.LB, active.setLogs[0].weightUnit)
        assertEquals(0.0, active.setLogs[1].weight)
        assertEquals(WeightUnit.LB, active.setLogs[1].weightUnit)
        assertNull(active.setLogs[2].weight)
        assertNull(active.setLogs[2].weightUnit)
    }

    @Test
    fun `atomic overwrite updates state and leaves no leftover temp files`() {
        val storePath = tempDir.resolve("workout-state.json")
        val store = JsonFileWorkoutStore(storePath)

        val firstState = StorageTestFixtures.richAppState()
        val updatedState = firstState.copy(
            schedule = StorageTestFixtures.sampleSchedule(
                startingDay = DayOfWeek.MONDAY,
                weightUnit = WeightUnit.KG,
            ),
            activeSession = firstState.activeSession?.copy(
                status = SessionStatus.SUMMARY,
                currentExerciseId = null,
                restEndEpochMillis = null,
                stateVersion = 99L,
            ),
        )

        store.save(firstState)
        store.save(updatedState)

        val reloaded = JsonFileWorkoutStore(storePath).load()
        assertEquals(updatedState, reloaded)

        val directoryEntries = Files.list(tempDir).use { stream ->
            stream.map { it.fileName.toString() }.toList()
        }
        assertEquals(listOf("workout-state.json"), directoryEntries)
    }

    @Test
    fun `orphaned temp file from interrupted write does not affect committed state`() {
        val storePath = tempDir.resolve("workout-state.json")
        val store = JsonFileWorkoutStore(storePath)
        val committed = StorageTestFixtures.richAppState()
        store.save(committed)

        // Simulate a crash mid-write leaving a truncated sibling temp file behind.
        Files.writeString(tempDir.resolve(".workout-state.json.crashed.tmp"), "{truncated")

        val reloaded = JsonFileWorkoutStore(storePath).load()
        assertEquals(committed, reloaded)
    }

    @Test
    fun `load rejects corrupt or blank store files instead of silently dropping data`() {
        val storePath = tempDir.resolve("workout-state.json")
        val store = JsonFileWorkoutStore(storePath)

        Files.writeString(storePath, "{not valid json")
        assertFailsWith<IllegalArgumentException> {
            store.load()
        }

        Files.writeString(storePath, "   \n  ")
        assertFailsWith<IllegalArgumentException> {
            store.load()
        }
    }

    @Test
    fun `load rejects unsupported future schemaVersion`() {
        val storePath = tempDir.resolve("workout-state.json")
        val store = JsonFileWorkoutStore(storePath)
        store.save(StorageTestFixtures.richAppState())

        val futureJson = Files.readString(storePath)
            .replace("\"schemaVersion\": 1", "\"schemaVersion\": 999")
        Files.writeString(storePath, futureJson)

        assertFailsWith<IllegalArgumentException> {
            store.load()
        }
    }

    @Test
    fun `file constructor persists and loads identical state`() {
        val file = tempDir.resolve("android-files-dir/workout.json").toFile()
        val store = JsonFileWorkoutStore(file)
        val state = StorageTestFixtures.richAppState()

        store.save(state)

        assertEquals(state, JsonFileWorkoutStore(file).load())
        assertEquals(DayType.PUSH, state.routines.getValue(DayType.PUSH).dayType)
    }

    @Test
    fun `concurrent saves never corrupt persisted state`() {
        val storePath = tempDir.resolve("concurrent.json")
        val store = JsonFileWorkoutStore(storePath)
        val base = StorageTestFixtures.richAppState()
        val executor = Executors.newFixedThreadPool(4)
        try {
            val futures: List<Future<*>> = (1..20).map { version ->
                executor.submit {
                    val snapshot = base.copy(
                        activeSession = base.activeSession?.copy(stateVersion = version.toLong()),
                    )
                    store.save(snapshot)
                }
            }
            futures.forEach { it.get() }
        } finally {
            executor.shutdownNow()
        }

        val finalState = store.load()
        assertNotNull(finalState)
        val finalVersion = assertNotNull(finalState.activeSession).stateVersion
        assertTrue(finalVersion in 1L..20L)
    }

    @Test
    fun `invalid save rejects before touching existing committed state`() {
        val storePath = tempDir.resolve("workout-state.json")
        val store = JsonFileWorkoutStore(storePath)
        val committed = StorageTestFixtures.richAppState()
        store.save(committed)

        val invalidState = committed.copy(schemaVersion = AppState.CURRENT_SCHEMA_VERSION + 1)
        assertFailsWith<IllegalArgumentException> {
            store.save(invalidState)
        }

        assertEquals(committed, store.load())
    }

    @Test
    fun `persists fresh state with no active or completed sessions`() {
        val storePath = tempDir.resolve("fresh-state.json")
        val store = JsonFileWorkoutStore(storePath)
        val freshState = AppState(
            schedule = StorageTestFixtures.sampleSchedule(
                startingDay = DayOfWeek.MONDAY,
                weightUnit = WeightUnit.KG,
            ),
            routines = StorageTestFixtures.sampleRoutines(),
            activeSession = null,
            completedSessions = emptyList(),
        )

        store.save(freshState)

        val loaded = JsonFileWorkoutStore(storePath).load()
        assertEquals(freshState, loaded)
    }
}
