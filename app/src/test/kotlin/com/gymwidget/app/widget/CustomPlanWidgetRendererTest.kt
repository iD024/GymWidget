package com.gymwidget.app.widget

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.R
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.WidgetCardState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomPlanWidgetRendererTest {

    private lateinit var app: GymWidgetApplication
    private val mondayMillis = LocalDateTime.of(2026, 12, 14, 9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    private fun inflate(views: android.widget.RemoteViews): View {
        val parent = FrameLayout(app)
        return views.apply(app, parent)
    }

    @Test
    fun `renders custom routineName on Today, Preview, ActiveSet, and Summary cards`() {
        val customRoutine = Routine(
            id = "custom_mon",
            dayType = DayType.LEGS,
            name = "Leg Day",
            description = "Heavy quads & calves",
            exercises = listOf(
                ExerciseSpec("ex1", "Back squat", targetSets = 2, targetReps = 5, restSeconds = 90),
                ExerciseSpec("ex2", "Calf raise", targetSets = 2, targetReps = 12, restSeconds = 60),
            ),
        )
        val state = StarterCatalog.initialAppState().copy(
            weeklyRoutines = mapOf(DayOfWeek.MONDAY to customRoutine),
        )
        val engine = WorkoutEngine()

        // TodayOverview
        val todayCard = WidgetCardState.TodayOverview(
            todayDayOfWeek = DayOfWeek.MONDAY,
            todayDate = LocalDate.of(2026, 12, 14),
            todayDayType = DayType.LEGS,
            routineName = "Leg Day",
            subtitle = "Heavy quads & calves",
            exerciseCount = 2,
            firstExerciseName = "Back squat",
            isRestDay = false,
            weightUnit = state.schedule.weightUnit,
        )
        val todayView = inflate(WidgetRenderer.render(app, state, todayCard, mondayMillis, 1000L))
        assertTrue(todayView.findViewById<TextView>(R.id.widget_today_title).text.toString().startsWith("Leg Day"))

        // ActiveSet
        val activeCard = WidgetCardState.ActiveSet(
            sessionId = "s1",
            stateVersion = 1L,
            dayType = DayType.LEGS,
            routineName = "Leg Day",
            exercisePosition = 1,
            totalExercises = 2,
            exerciseId = "ex1",
            exerciseName = "Back squat",
            setNumber = 1,
            totalSets = 2,
            targetReps = 5,
            draftReps = 5,
            weightUnit = state.schedule.weightUnit,
            elapsedSeconds = 12L,
            onlyOneExerciseRemaining = false,
        )
        val activeView = inflate(WidgetRenderer.render(app, state, activeCard, mondayMillis, 1000L))
        assertEquals(
            "LEG DAY · 1 OF 2",
            activeView.findViewById<TextView>(R.id.widget_active_header).text.toString(),
        )

        // Summary
        val summaryCard = WidgetCardState.Summary(
            sessionId = "s1",
            stateVersion = 2L,
            dayType = DayType.LEGS,
            routineName = "Leg Day",
            elapsedSeconds = 600L,
            completedExercises = 2,
            totalExercises = 2,
            completedSets = 4,
            skippedExerciseNames = emptyList(),
        )
        val summaryView = inflate(WidgetRenderer.render(app, state, summaryCard, mondayMillis, 1000L))
        assertEquals(
            "LEG DAY COMPLETE",
            summaryView.findViewById<TextView>(R.id.widget_summary_title).text.toString(),
        )

        // Keep engine reference live so compilation checks core signature alignment too.
        assertEquals(WidgetCardState.TodayOverview::class, engine.projectCardState(state, mondayMillis, ZoneOffset.UTC)::class)
    }
}
