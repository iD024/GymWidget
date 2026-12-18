package com.gymwidget.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.data.AlertPreferences
import com.gymwidget.app.data.AlertPreferencesStore
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.storage.BackupCodec
import com.gymwidget.core.storage.JsonFileWorkoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class GymCompanionAppTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: GymWidgetApplication
    private var nowMillis = LocalDateTime.of(2026, 12, 14, 9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    private class InMemoryAlertPrefsStore(
        var current: AlertPreferences = AlertPreferences(vibrateOnRestEnd = true, notifyOnRestEnd = true),
    ) : AlertPreferencesStore {
        override fun load(): AlertPreferences = current
        override fun save(preferences: AlertPreferences) {
            current = preferences
        }
    }

    private fun createCoordinator(): AndroidWorkoutCoordinator {
        val stateFile = File(app.filesDir, "ui_test_${System.nanoTime()}.json")
        return AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() },
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
    }

    @Test
    fun `setup screen pins widget, selects starting day and unit, toggles alerts, and shows no purchase prompt`() {
        val coordinator = createCoordinator()
        val alertPrefs = InMemoryAlertPrefsStore()
        var pinRequested = false

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = alertPrefs,
                onRequestPinWidget = {
                    pinRequested = true
                    WidgetPinOutcome.REQUESTED
                },
            )
        }

        composeRule.onNodeWithText("Add Home-Screen Widget").performClick()
        assertTrue(pinRequested)

        composeRule.onNodeWithTag("unit_lb").performScrollTo().performClick()
        assertEquals(WeightUnit.LB, coordinator.currentState().schedule.weightUnit)

        composeRule.onNodeWithTag("start_day_WEDNESDAY").performScrollTo().performClick()
        assertEquals(DayOfWeek.WEDNESDAY, coordinator.currentState().schedule.startingDay)

        composeRule.onNodeWithTag("toggle_vibrate").performScrollTo().performClick()
        assertFalse(alertPrefs.load().vibrateOnRestEnd)

        // Starter plan preview is visible before setup and contains zero paywall copy
        composeRule.onNodeWithText("Bench press", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Upgrade", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Subscribe", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Unlock Pro", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `recovers interrupted active session and shows completed or partial session in history`() {
        val coordinator = createCoordinator()
        val alertPrefs = InMemoryAlertPrefsStore()

        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "ui-s1"))
        coordinator.dispatch(WorkoutAction.SetWeight(60.0, actionToken = "ui-s2"))
        coordinator.dispatch(WorkoutAction.LogSet(actionToken = "ui-s3"))

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = alertPrefs,
            )
        }

        composeRule.onNodeWithTag("card_active_recovery").assertIsDisplayed()
        composeRule.onNodeWithText("Finish Early (Save Partial)").performScrollTo().performClick()

        val updated = coordinator.currentState()
        assertNull(updated.activeSession)
        assertEquals(1, updated.completedSessions.size)
        assertEquals(SessionStatus.PARTIAL, updated.completedSessions.first().status)

        composeRule.onNodeWithTag("tab_history").performClick()
        composeRule.onNodeWithText("Push", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("60 kg × 8", substring = true).assertIsDisplayed()
    }

    @Test
    fun `backup tab exports and restores valid backup JSON and rejects malformed JSON safely`() {
        val coordinator = createCoordinator()
        val alertPrefs = InMemoryAlertPrefsStore()

        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "b-s1"))
        coordinator.dispatch(WorkoutAction.SetWeight(65.0, actionToken = "b-s2"))
        coordinator.dispatch(WorkoutAction.LogSet(actionToken = "b-s3"))
        coordinator.dispatch(WorkoutAction.FinishEarly(actionToken = "b-s4"))

        val exportedJson = BackupCodec.exportJson(coordinator.currentState(), nowMillis)

        // Wipe coordinator state back to clean LB default before restore test
        coordinator.updateAppState {
            StarterCatalog.initialAppState(weightUnit = WeightUnit.LB, startingDay = DayOfWeek.FRIDAY)
        }
        assertEquals(0, coordinator.currentState().completedSessions.size)
        assertEquals(WeightUnit.LB, coordinator.currentState().schedule.weightUnit)

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = alertPrefs,
            )
        }

        composeRule.onNodeWithTag("tab_backup").performClick()

        // Invalid JSON fails safely without overwriting state
        composeRule.onNodeWithTag("backup_json_input").performTextInput("{not-valid-json")
        composeRule.onNodeWithTag("btn_restore_json").performScrollTo().performClick()
        composeRule.onNodeWithTag("backup_status_message").assertIsDisplayed()
        assertEquals(0, coordinator.currentState().completedSessions.size)

        // Valid JSON restores full state (unit KG, completed session, set log 65 kg x 8)
        composeRule.onNodeWithTag("btn_clear_backup_input").performScrollTo().performClick()
        composeRule.onNodeWithTag("backup_json_input").performTextInput(exportedJson)
        composeRule.onNodeWithTag("btn_restore_json").performScrollTo().performClick()

        val restored = coordinator.currentState()
        assertEquals(WeightUnit.KG, restored.schedule.weightUnit)
        assertEquals(1, restored.completedSessions.size)
        assertEquals(65.0, restored.completedSessions.first().setLogs.first().weight!!, 0.001)
    }
}
