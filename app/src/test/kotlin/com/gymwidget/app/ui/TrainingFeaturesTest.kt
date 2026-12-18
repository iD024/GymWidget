package com.gymwidget.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gymwidget.app.widget.WidgetStyle
import com.gymwidget.app.widget.Accent
import com.gymwidget.app.widget.Detail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.time.DayOfWeek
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
class TrainingFeaturesTest {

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
    fun guideRotatesScheduleAndPersistsStyle() {
        val coordinator = createCoordinator()
        var finished = false
        composeRule.setContent {
            GymCompanionApp(coordinator, InMemoryAlertPrefsStore(), showGuide = true,
                onGuideFinished = { finished = true })
        }
        composeRule.onNodeWithText("Pounds").performScrollTo().performClick()
        composeRule.onNodeWithTag("guide_day_TUESDAY").performScrollTo().performClick()
        composeRule.onNodeWithText("Choose widget style").performScrollTo().performClick()
        composeRule.onNodeWithText("Compact").performScrollTo().performClick()
        composeRule.onNodeWithTag("accent_Sky").performScrollTo().performClick()
        composeRule.onNodeWithText("Save setup").performScrollTo().performClick()
        composeRule.onNodeWithText("Add widget").performScrollTo().performClick()
        composeRule.onNodeWithText("Long-press", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Go to Home").performScrollTo().performClick()
        assertTrue(finished)
        assertEquals("lb", coordinator.currentState().schedule.weightUnit.symbol)
        assertEquals("Push", coordinator.currentState().routineForDay(DayOfWeek.TUESDAY)?.name)
        assertEquals(WidgetStyle(Detail.Compact, Accent.Sky), WidgetStyle.read(app))
    }

    @Test
    fun libraryAddsToSelectedPlan() {
        val coordinator = createCoordinator()
        composeRule.setContent { GymCompanionApp(coordinator, InMemoryAlertPrefsStore()) }
        composeRule.onNodeWithTag("tab_plan").performClick()
        composeRule.onNodeWithTag("open_library").performScrollTo().performClick()
        composeRule.onNodeWithTag("exercise_search").performTextInput("glutes bodyweight")
        composeRule.onNodeWithText("Glute bridge").performClick()
        composeRule.onNodeWithTag("btn_save_plan").performScrollTo().performClick()
        assertEquals("Glute bridge", coordinator.currentState().routineForDay(DayOfWeek.MONDAY)?.exercises?.last()?.name)
    }

    @Test
    fun savedSessionAppearsInReportAndCalendar() {
        val coordinator = createCoordinator()
        coordinator.dispatch(WorkoutAction.StartTodayWorkout())
        coordinator.dispatch(WorkoutAction.SetWeight(60.0))
        coordinator.dispatch(WorkoutAction.LogSet())
        coordinator.dispatch(WorkoutAction.FinishEarly())
        composeRule.setContent { GymCompanionApp(coordinator, InMemoryAlertPrefsStore()) }
        composeRule.onNodeWithTag("tab_history").performClick()
        composeRule.onNodeWithText("Trends").performClick()
        composeRule.onNodeWithText("480 kg").assertIsDisplayed()
        composeRule.onNodeWithTag("volume_4").performScrollTo().performClick()
        composeRule.onNodeWithText("Dec 7  ·  0 kg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Next time   60 kg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Calendar").performClick()
        composeRule.onNodeWithTag("previous_month").performScrollTo().performClick()
        composeRule.onNodeWithText("November 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Today").performScrollTo().performClick()
        composeRule.onNodeWithText("Bench press · 8 reps").performScrollTo().assertIsDisplayed()
    }
}
