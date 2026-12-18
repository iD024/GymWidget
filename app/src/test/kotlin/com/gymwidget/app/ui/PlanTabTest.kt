package com.gymwidget.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.data.AlertPreferences
import com.gymwidget.app.data.AlertPreferencesStore
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.storage.JsonFileWorkoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: GymWidgetApplication
    private val mondayMillis = LocalDateTime.of(2026, 12, 14, 9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class InMemoryAlertPrefsStore : AlertPreferencesStore {
        private var current = AlertPreferences(vibrateOnRestEnd = true, notifyOnRestEnd = true)
        override fun load(): AlertPreferences = current
        override fun save(preferences: AlertPreferences) {
            current = preferences
        }
    }

    private fun createCoordinator(): AndroidWorkoutCoordinator {
        val stateFile = File(app.filesDir, "plan_tab_test_${System.nanoTime()}.json")
        return AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() },
            clock = { mondayMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
    }

    @Test
    fun `edits weekday routine in-app, saves, and preserves workout history`() {
        val coordinator = createCoordinator()
        // Record a completed session first.
        coordinator.dispatch(WorkoutAction.StartTodayWorkout("hist-1"))
        coordinator.dispatch(WorkoutAction.FinishEarly())
        assertEquals(1, coordinator.currentState().completedSessions.size)

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = InMemoryAlertPrefsStore(),
            )
        }

        composeRule.onNodeWithTag("tab_plan").performClick()
        composeRule.onNodeWithTag("plan_day_MONDAY").performClick()
        composeRule.onNodeWithTag("plan_day_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("plan_day_name_input").performTextInput("Quadzilla Day")
        composeRule.onNodeWithTag("btn_save_plan").performScrollTo().performClick()

        val state = coordinator.currentState()
        assertEquals("Quadzilla Day", state.routineForDay(DayOfWeek.MONDAY)?.name)
        assertEquals(1, state.completedSessions.size)
    }

    @Test
    fun `imports pasted JSON, shows error on invalid JSON, loads template, exports, and resets to starter`() {
        val coordinator = createCoordinator()
        coordinator.dispatch(WorkoutAction.StartTodayWorkout("hist-2"))
        coordinator.dispatch(WorkoutAction.FinishEarly())

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = InMemoryAlertPrefsStore(),
            )
        }

        composeRule.onNodeWithTag("tab_plan").performClick()

        // Invalid JSON shows readable error without mutating state.
        composeRule.onNodeWithTag("plan_json_input").performScrollTo().performTextInput("""{"days":{"NOPE":null}}""")
        composeRule.onNodeWithTag("btn_apply_plan_json").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan_status_message").performScrollTo().assertIsDisplayed()
        assertTrue(coordinator.currentState().weeklyRoutines.isEmpty())

        // Valid custom plan JSON imports cleanly and keeps history.
        val validJson = """
            {
              "name": "Custom Upper Lower",
              "weightUnit": "LB",
              "days": {
                "MONDAY": {
                  "name": "Leg Day",
                  "description": "Heavy lower",
                  "exercises": [
                    { "name": "Back squat", "sets": 4, "reps": 6, "restSeconds": 120 }
                  ]
                },
                "TUESDAY": null,
                "THURSDAY": {
                  "name": "Upper Body",
                  "exercises": [
                    { "name": "Bench press", "sets": 4, "reps": 8, "restSeconds": 90 }
                  ]
                }
              }
            }
        """.trimIndent()
        composeRule.onNodeWithTag("plan_json_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("plan_json_input").performTextInput(validJson)
        composeRule.onNodeWithTag("btn_apply_plan_json").performScrollTo().performClick()

        val imported = coordinator.currentState()
        assertEquals(WeightUnit.LB, imported.schedule.weightUnit)
        assertEquals("Leg Day", imported.routineForDay(DayOfWeek.MONDAY)?.name)
        assertNull(imported.routineForDay(DayOfWeek.TUESDAY))
        assertEquals("Upper Body", imported.routineForDay(DayOfWeek.THURSDAY)?.name)
        assertEquals(1, imported.completedSessions.size)

        // Load template & export buttons populate the editor without crashing.
        composeRule.onNodeWithTag("btn_load_plan_template").performScrollTo().performClick()
        composeRule.onNodeWithTag("btn_export_plan_json").performScrollTo().performClick()

        // Reset to starter PPL restores built-in split while keeping history.
        composeRule.onNodeWithTag("btn_reset_starter_plan").performScrollTo().performClick()
        val reset = coordinator.currentState()
        assertTrue(reset.weeklyRoutines.isEmpty())
        assertEquals("Push", reset.routineForDay(DayOfWeek.MONDAY)?.name)
        assertEquals(1, reset.completedSessions.size)
    }
}
