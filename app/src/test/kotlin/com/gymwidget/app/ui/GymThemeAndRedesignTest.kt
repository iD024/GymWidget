package com.gymwidget.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.data.AlertPreferences
import com.gymwidget.app.data.AlertPreferencesStore
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.storage.JsonFileWorkoutStore
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GymThemeAndRedesignTest {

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
        val stateFile = File(app.filesDir, "redesign_test_${System.nanoTime()}.json")
        return AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() },
            clock = { mondayMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
    }

    @Test
    fun `renders bottom navigation, today workout banner, and history metrics strip`() {
        val coordinator = createCoordinator()
        coordinator.dispatch(WorkoutAction.StartTodayWorkout("r1"))
        coordinator.dispatch(WorkoutAction.SetWeight(60.0))
        coordinator.dispatch(WorkoutAction.LogSet())
        coordinator.dispatch(WorkoutAction.FinishEarly())

        composeRule.setContent {
            GymCompanionApp(
                coordinator = coordinator,
                alertPreferencesStore = InMemoryAlertPrefsStore(),
            )
        }

        // Bottom navigation bar hosts all 4 tabs cleanly.
        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_setup").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_plan").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_history").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_backup").assertIsDisplayed()

        // Setup screen displays the live Today workout banner.
        composeRule.onNodeWithTag("today_workout_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Push").assertIsDisplayed()

        // History screen displays the metric summary strip.
        composeRule.onNodeWithTag("tab_history").performClick()
        composeRule.onNodeWithTag("history_metrics_strip").assertIsDisplayed()
    }
}
