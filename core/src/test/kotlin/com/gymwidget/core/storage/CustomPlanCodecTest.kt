package com.gymwidget.core.storage

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.WeightUnit
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomPlanCodecTest {

    private val fourDaySplitJson = """
        {
          "name": "My 4-Day Split",
          "weightUnit": "LB",
          "startingDay": "MONDAY",
          "days": {
            "monday": {
              "name": "Leg Day",
              "description": "Quads & hamstrings",
              "exercises": [
                { "name": "Back squat", "sets": 4, "reps": 6, "restSeconds": 150 },
                { "name": "Leg curl", "sets": 3, "reps": 12, "restSeconds": 60 }
              ]
            },
            "tuesday": null,
            "wed": {
              "name": "Upper Power",
              "description": "Heavy chest & back",
              "exercises": [
                { "name": "Bench press", "sets": 4, "reps": 5, "restSeconds": 120 }
              ]
            },
            "THURSDAY": {
              "name": "Shoulders & Arms",
              "exercises": [
                { "name": "Overhead press", "sets": 3, "reps": 8, "restSeconds": 90 },
                { "name": "Overhead press", "sets": 2, "reps": 12, "restSeconds": 60 }
              ]
            },
            "FRI": {
              "name": "Posterior Chain",
              "exercises": [
                { "name": "Deadlift", "sets": 3, "reps": 5, "restSeconds": 180 }
              ]
            }
          }
        }
    """.trimIndent()

    @Test
    fun `decodes 4 unique custom workout days with case-insensitive weekdays and null or omitted rest days`() {
        val plan = CustomPlanCodec.decode(fourDaySplitJson)
        val baseState = StarterCatalog.initialAppState()
        val updated = CustomPlanCodec.applyToState(plan, baseState)

        assertEquals(WeightUnit.LB, updated.schedule.weightUnit)
        assertEquals(DayOfWeek.MONDAY, updated.schedule.startingDay)
        assertEquals(4, updated.weeklyRoutines.size)

        val monday = assertNotNull(updated.weeklyRoutines[DayOfWeek.MONDAY])
        assertEquals("Leg Day", monday.name)
        assertEquals("Quads & hamstrings", monday.description)
        assertEquals(2, monday.exercises.size)
        assertEquals(4, monday.exercises[0].targetSets)
        assertEquals(6, monday.exercises[0].targetReps)
        assertEquals(150, monday.exercises[0].restSeconds)

        assertNull(updated.weeklyRoutines[DayOfWeek.TUESDAY])
        assertEquals("Upper Power", assertNotNull(updated.weeklyRoutines[DayOfWeek.WEDNESDAY]).name)
        val thursday = assertNotNull(updated.weeklyRoutines[DayOfWeek.THURSDAY])
        assertEquals("Shoulders & Arms", thursday.name)
        // Duplicate exercise names receive distinct generated IDs.
        assertNotEquals(thursday.exercises[0].id, thursday.exercises[1].id)
        assertEquals("Posterior Chain", assertNotNull(updated.weeklyRoutines[DayOfWeek.FRIDAY]).name)
        assertNull(updated.weeklyRoutines[DayOfWeek.SATURDAY])
        assertNull(updated.weeklyRoutines[DayOfWeek.SUNDAY])
    }

    @Test
    fun `round-trips export and import including starter plan template`() {
        val template = CustomPlanCodec.templateJson()
        val decodedTemplate = CustomPlanCodec.decode(template)
        val applied = CustomPlanCodec.applyToState(decodedTemplate, StarterCatalog.initialAppState())

        val exported = CustomPlanCodec.encode(CustomPlanCodec.fromAppState(applied, "Exported Split"))
        val reimported = CustomPlanCodec.applyToState(CustomPlanCodec.decode(exported), StarterCatalog.initialAppState())

        assertEquals(applied.weeklyRoutines.keys, reimported.weeklyRoutines.keys)
        applied.weeklyRoutines.forEach { (day, routine) ->
            val other = assertNotNull(reimported.weeklyRoutines[day])
            assertEquals(routine.name, other.name)
            assertEquals(routine.exercises.map { it.name }, other.exercises.map { it.name })
            assertEquals(routine.exercises.map { it.targetSets }, other.exercises.map { it.targetSets })
            assertEquals(routine.exercises.map { it.targetReps }, other.exercises.map { it.targetReps })
            assertEquals(routine.exercises.map { it.restSeconds }, other.exercises.map { it.restSeconds })
        }
    }

    @Test
    fun `rejects invalid weekdays, blank names, non-positive sets or reps, negative rest, and empty plans`() {
        val badWeekday = """{"days":{"FUNDAY":{"name":"Bad","exercises":[{"name":"X","sets":3,"reps":8}]}}}"""
        assertTrue(assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(badWeekday) }.message.orEmpty().contains("FUNDAY", ignoreCase = true))

        val blankDayName = """{"days":{"MONDAY":{"name":"   ","exercises":[{"name":"X","sets":3,"reps":8}]}}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(blankDayName) }

        val zeroSets = """{"days":{"MONDAY":{"name":"Leg Day","exercises":[{"name":"Squat","sets":0,"reps":8}]}}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(zeroSets) }

        val zeroReps = """{"days":{"MONDAY":{"name":"Leg Day","exercises":[{"name":"Squat","sets":3,"reps":0}]}}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(zeroReps) }

        val negativeRest = """{"days":{"MONDAY":{"name":"Leg Day","exercises":[{"name":"Squat","sets":3,"reps":8,"restSeconds":-10}]}}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(negativeRest) }

        val emptyExercises = """{"days":{"MONDAY":{"name":"Leg Day","exercises":[]}}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(emptyExercises) }

        val allRest = """{"days":{"MONDAY":null,"TUESDAY":null}}"""
        assertFailsWith<IllegalArgumentException> { CustomPlanCodec.decode(allRest) }
    }

    @Test
    fun `applying custom plan and resetting to starter preserve completedSessions and activeSession`() {
        val engine = WorkoutEngine()
        val mondayMillis = LocalDateTime.of(2026, 12, 14, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val base = StarterCatalog.initialAppState()

        // Complete a workout session first.
        var state = engine.reduce(base, WorkoutAction.StartTodayWorkout("s1"), mondayMillis, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.FinishEarly(), mondayMillis + 60_000L, ZoneOffset.UTC).state
        val completedHistory = state.completedSessions
        assertEquals(1, completedHistory.size)

        // Start a second active session.
        val activeState = engine.reduce(state, WorkoutAction.StartTodayWorkout("s2"), mondayMillis + 120_000L, ZoneOffset.UTC).state
        val activeSnapshot = assertNotNull(activeState.activeSession)

        val customPlan = CustomPlanCodec.decode(fourDaySplitJson)
        val afterCustom = CustomPlanCodec.applyToState(customPlan, activeState)
        assertEquals(completedHistory, afterCustom.completedSessions)
        assertEquals(activeSnapshot, afterCustom.activeSession)
        assertEquals("Leg Day", afterCustom.routineForDay(DayOfWeek.MONDAY)?.name)

        val afterReset = CustomPlanCodec.resetToStarter(afterCustom)
        assertEquals(completedHistory, afterReset.completedSessions)
        assertEquals(activeSnapshot, afterReset.activeSession)
        assertTrue(afterReset.weeklyRoutines.isEmpty())
        assertEquals(DayType.PUSH, afterReset.schedule.dayTypeFor(DayOfWeek.MONDAY))
        assertEquals("Push", afterReset.routineForDay(DayOfWeek.MONDAY)?.name)
    }
}
