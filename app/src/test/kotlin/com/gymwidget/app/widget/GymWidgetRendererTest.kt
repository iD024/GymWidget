package com.gymwidget.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.view.View
import android.widget.Button
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.AppContainer
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.R
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.app.data.WidgetSurfaceBridge
import com.gymwidget.app.receiver.WorkoutActionReceiver
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.storage.JsonFileWorkoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GymWidgetRendererTest {

    private lateinit var app: GymWidgetApplication
    private val mondayMorningMillis = LocalDateTime.of(2026, 12, 14, 8, 30)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()
    private val tuesdayMorningMillis = LocalDateTime.of(2026, 12, 15, 8, 30)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()
    private val wednesdayMorningMillis = LocalDateTime.of(2026, 12, 16, 8, 30)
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

    private fun createWidgetCoordinator(
        nowProvider: () -> Long,
    ): Pair<AndroidWorkoutCoordinator, Int> {
        val stateFile = File(app.filesDir, "widget_test_${System.nanoTime()}.json")
        val tokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() }
        val appWidgetManager = AppWidgetManager.getInstance(app)
        val shadowWidgetManager = Shadows.shadowOf(appWidgetManager)
        val widgetId = 77
        shadowWidgetManager.bindAppWidgetId(widgetId, ComponentName(app, GymWidgetProvider::class.java))

        lateinit var coordinator: AndroidWorkoutCoordinator
        coordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, now ->
                GymWidgetProvider.refreshAll(app, state, now)
            },
            clock = nowProvider,
            zoneProvider = { ZoneOffset.UTC },
        )
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = coordinator
        })
        return coordinator to widgetId
    }

    @Test
    fun `renders TodayOverview for workout day, rest day, and missed-day offer`() {
        val engine = WorkoutEngine()
        val state = StarterCatalog.initialAppState()

        // Monday -> Push workout today
        val mondayCard = engine.projectCardState(state, mondayMorningMillis, ZoneOffset.UTC)
        val mondayView = inflate(
            WidgetRenderer.render(app, state, mondayCard, mondayMorningMillis, 10_000L),
        )
        assertEquals("MONDAY", mondayView.findViewById<TextView>(R.id.widget_today_weekday).text.toString())
        assertEquals("TODAY", mondayView.findViewById<TextView>(R.id.widget_today_badge).text.toString())
        assertTrue(
            mondayView.findViewById<TextView>(R.id.widget_today_title).text.toString()
                .contains("Push"),
        )
        assertTrue(
            mondayView.findViewById<TextView>(R.id.widget_today_subtitle).text.toString()
                .contains("4 exercises"),
        )
        assertEquals(View.VISIBLE, mondayView.findViewById<Button>(R.id.btn_today_start).visibility)
        assertEquals(View.VISIBLE, mondayView.findViewById<Button>(R.id.btn_today_preview).visibility)
        assertEquals(View.GONE, mondayView.findViewById<Button>(R.id.btn_today_missed).visibility)

        // Tuesday -> Rest day with Monday missed Push alternative
        val tuesdayCard = engine.projectCardState(state, tuesdayMorningMillis, ZoneOffset.UTC)
        val tuesdayView = inflate(
            WidgetRenderer.render(app, state, tuesdayCard, tuesdayMorningMillis, 10_000L),
        )
        assertEquals("TUESDAY", tuesdayView.findViewById<TextView>(R.id.widget_today_weekday).text.toString())
        assertEquals("REST", tuesdayView.findViewById<TextView>(R.id.widget_today_badge).text.toString())
        assertTrue(
            tuesdayView.findViewById<TextView>(R.id.widget_today_subtitle).text.toString()
                .contains("Pull"),
        )
        assertEquals(View.GONE, tuesdayView.findViewById<Button>(R.id.btn_today_start).visibility)
        assertEquals(View.VISIBLE, tuesdayView.findViewById<Button>(R.id.btn_today_missed).visibility)
        assertTrue(
            tuesdayView.findViewById<Button>(R.id.btn_today_missed).text.toString()
                .contains("Push"),
        )
    }

    @Test
    fun `renders ActiveSet with Chronometer, Last time, Target, Do later vs Finish early, and Inline Weight Picker`() {
        val engine = WorkoutEngine()
        var now = mondayMorningMillis
        var state = StarterCatalog.initialAppState(weightUnit = WeightUnit.KG)
        state = engine.reduce(state, WorkoutAction.StartTodayWorkout(), now, ZoneOffset.UTC).state
        now += 65_000L // 1m05s elapsed

        val activeCard = engine.projectCardState(state, now, ZoneOffset.UTC)
        val activeView = inflate(
            WidgetRenderer.render(app, state, activeCard, now, 100_000L),
        )

        val elapsedChrono = activeView.findViewById<Chronometer>(R.id.widget_active_chronometer)
        assertNotNull(elapsedChrono)
        assertEquals(View.VISIBLE, elapsedChrono.visibility)
        assertEquals(100_000L - 65_000L, elapsedChrono.base)

        assertEquals("Bench press", activeView.findViewById<TextView>(R.id.widget_active_exercise).text.toString())
        assertEquals("Set 1 of 3", activeView.findViewById<TextView>(R.id.widget_active_set).text.toString())
        assertEquals("Target 8", activeView.findViewById<TextView>(R.id.widget_active_target).text.toString())
        assertTrue(
            activeView.findViewById<Button>(R.id.btn_active_log).text.toString()
                .contains("Log 8 reps"),
        )
        assertEquals("Do later", activeView.findViewById<Button>(R.id.btn_active_defer_or_finish).text.toString())

        // Open weight picker inside widget
        state = engine.reduce(state, WorkoutAction.ToggleWeightPicker(open = true), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), now, ZoneOffset.UTC).state
        val pickerCard = engine.projectCardState(state, now, ZoneOffset.UTC)
        val pickerView = inflate(WidgetRenderer.render(app, state, pickerCard, now, 100_000L))

        assertEquals(View.VISIBLE, pickerView.findViewById<View>(R.id.panel_weight_picker).visibility)
        assertTrue(
            pickerView.findViewById<TextView>(R.id.widget_weight_value).text.toString()
                .contains("60"),
        )
        assertEquals(View.VISIBLE, pickerView.findViewById<Button>(R.id.btn_weight_coarse_plus).visibility)
        assertEquals(View.VISIBLE, pickerView.findViewById<Button>(R.id.btn_weight_fine_plus).visibility)
        assertEquals(View.VISIBLE, pickerView.findViewById<Button>(R.id.btn_weight_clear).visibility)
        assertEquals(View.VISIBLE, pickerView.findViewById<Button>(R.id.btn_weight_done).visibility)

        // Close weight picker -> Log button now displays "Log 60 kg × 8"
        state = engine.reduce(state, WorkoutAction.ToggleWeightPicker(open = false), now, ZoneOffset.UTC).state
        val updatedActive = inflate(
            WidgetRenderer.render(app, state, engine.projectCardState(state, now, ZoneOffset.UTC), now, 100_000L),
        )
        assertTrue(
            updatedActive.findViewById<Button>(R.id.btn_active_log).text.toString()
                .contains("60 kg"),
        )

        // Skip 3 exercises so only 1 remains -> Do later becomes Finish early
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_incline_dumbbell_press"), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_lateral_raise"), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_triceps_pushdown"), now, ZoneOffset.UTC).state
        val lastExView = inflate(
            WidgetRenderer.render(app, state, engine.projectCardState(state, now, ZoneOffset.UTC), now, 100_000L),
        )
        assertEquals(
            "Finish early",
            lastExView.findViewById<Button>(R.id.btn_active_defer_or_finish).text.toString(),
        )
    }

    @Test
    fun `renders RoutinePreview, Resting countdown Chronometer, NextExercise transition, Summary, and Result`() {
        val engine = WorkoutEngine()
        var now = mondayMorningMillis
        var state = StarterCatalog.initialAppState()
        state = engine.reduce(state, WorkoutAction.StartTodayWorkout(), now, ZoneOffset.UTC).state

        // Log set 1 -> Resting card
        state = engine.reduce(state, WorkoutAction.SetWeight(60.0), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.AdjustReps(-1), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.LogSet(), now, ZoneOffset.UTC).state

        val restingCard = engine.projectCardState(state, now, ZoneOffset.UTC)
        val restingView = inflate(WidgetRenderer.render(app, state, restingCard, now, 200_000L))
        val restChrono = restingView.findViewById<Chronometer>(R.id.widget_rest_chronometer)
        assertTrue(restChrono.isCountDown)
        assertEquals(200_000L + 90_000L, restChrono.base)
        assertTrue(restingView.findViewById<TextView>(R.id.widget_rest_saved).text.toString().contains("60 kg × 7"))
        assertTrue(restingView.findViewById<TextView>(R.id.widget_rest_next).text.toString().contains("Bench press"))
        assertEquals(View.VISIBLE, restingView.findViewById<Button>(R.id.btn_rest_undo).visibility)
        assertEquals(View.VISIBLE, restingView.findViewById<Button>(R.id.btn_rest_plus30).visibility)
        assertEquals(View.VISIBLE, restingView.findViewById<Button>(R.id.btn_rest_end).visibility)

        // Preview while active -> shows Done/In progress and Skip buttons
        state = engine.reduce(state, WorkoutAction.TogglePreview(open = true), now, ZoneOffset.UTC).state
        val previewCard = engine.projectCardState(state, now, ZoneOffset.UTC)
        val previewView = inflate(WidgetRenderer.render(app, state, previewCard, now, 200_000L))
        assertEquals(View.VISIBLE, previewView.findViewById<View>(R.id.panel_preview).visibility)
        assertEquals(View.VISIBLE, previewView.findViewById<Button>(R.id.btn_preview_back).visibility)
        assertTrue(previewView.findViewById<TextView>(R.id.preview_name_0).text.toString().contains("Bench press"))
        assertEquals(View.VISIBLE, previewView.findViewById<Button>(R.id.btn_preview_skip_0).visibility)
        state = engine.reduce(state, WorkoutAction.TogglePreview(open = false), now, ZoneOffset.UTC).state

        // End rest -> complete Bench press sets 2 & 3 -> NextExercise card
        state = engine.reduce(state, WorkoutAction.EndRest(), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.LogSet(), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.EndRest(), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.LogSet(), now, ZoneOffset.UTC).state

        val nextCard = engine.projectCardState(state, now, ZoneOffset.UTC)
        val nextView = inflate(WidgetRenderer.render(app, state, nextCard, now, 250_000L))
        assertEquals(View.VISIBLE, nextView.findViewById<View>(R.id.panel_next_exercise).visibility)
        assertTrue(
            nextView.findViewById<TextView>(R.id.widget_next_exercise_title).text.toString()
                .contains("Incline dumbbell press"),
        )
        assertEquals(View.VISIBLE, nextView.findViewById<Button>(R.id.btn_next_start).visibility)
        assertEquals(View.VISIBLE, nextView.findViewById<Button>(R.id.btn_next_undo).visibility)

        // Skip remaining 3 exercises -> Summary card
        state = engine.reduce(state, WorkoutAction.BeginNextExercise(), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_incline_dumbbell_press"), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_lateral_raise"), now, ZoneOffset.UTC).state
        state = engine.reduce(state, WorkoutAction.SkipExercise("push_triceps_pushdown"), now, ZoneOffset.UTC).state
        now += 600_000L
        val summaryView = inflate(
            WidgetRenderer.render(app, state, engine.projectCardState(state, now, ZoneOffset.UTC), now, 300_000L),
        )
        assertEquals(View.VISIBLE, summaryView.findViewById<View>(R.id.panel_summary).visibility)
        assertTrue(summaryView.findViewById<TextView>(R.id.widget_summary_title).text.toString().contains("PUSH"))
        assertEquals(View.VISIBLE, summaryView.findViewById<Button>(R.id.btn_summary_undo).visibility)
        assertEquals(View.VISIBLE, summaryView.findViewById<Button>(R.id.btn_summary_finish).visibility)

        // Finish -> Post-finish Result card
        state = engine.reduce(state, WorkoutAction.FinishSession(), now, ZoneOffset.UTC).state
        val resultView = inflate(
            WidgetRenderer.render(app, state, engine.projectCardState(state, now, ZoneOffset.UTC), now, 310_000L),
        )
        assertEquals(View.VISIBLE, resultView.findViewById<View>(R.id.panel_today).visibility)
        assertEquals("DONE", resultView.findViewById<TextView>(R.id.widget_today_badge).text.toString())
        assertTrue(resultView.findViewById<TextView>(R.id.widget_today_subtitle).text.toString().contains("Pull"))
    }

    @Test
    fun `tapping Start and Log PendingIntents on rendered widget updates AppWidgetManager state`() {
        var now = wednesdayMorningMillis
        val (coordinator, widgetId) = createWidgetCoordinator { now }
        val appWidgetManager = AppWidgetManager.getInstance(app)
        val shadowWidgetManager = Shadows.shadowOf(appWidgetManager)

        GymWidgetProvider().onUpdate(app, appWidgetManager, intArrayOf(widgetId))
        val initialRoot = shadowWidgetManager.getViewFor(widgetId)
        assertNotNull(initialRoot)

        initialRoot.findViewById<Button>(R.id.btn_today_start).performClick()

        // Extract PendingIntent broadcast sent via Robolectric when clicking RemoteViews button
        val broadcastIntents = Shadows.shadowOf(app).broadcastIntents
        val startBroadcast = broadcastIntents.lastOrNull {
            it.action == "com.gymwidget.app.action.DISPATCH_WORKOUT"
        }
        assertNotNull("Clicking Start should dispatch a workout PendingIntent", startBroadcast)
        WorkoutActionReceiver().onReceive(app, startBroadcast)

        assertNotNull(coordinator.currentState().activeSession)
        val activeRoot = shadowWidgetManager.getViewFor(widgetId)
        assertNotNull(activeRoot)
        assertEquals("Lat pulldown", activeRoot.findViewById<TextView>(R.id.widget_active_exercise).text.toString())
    }
    @Test
    fun stylesReapplyWithoutHidingWorkoutActions() {
        val engine = WorkoutEngine()
        val state = StarterCatalog.initialAppState()
        val card = engine.projectCardState(state, mondayMorningMillis, ZoneOffset.UTC)
        fun render() = WidgetRenderer.render(app, state, card, mondayMorningMillis, 10_000L)
        val view = inflate(render())
        for (detail in Detail.entries) {
            for (accent in Accent.entries) {
                WidgetStyle(detail, accent).save(app)
                render().reapply(app, view)
                assertEquals(accent.color, view.findViewById<TextView>(R.id.widget_today_weekday).currentTextColor)
                assertEquals(View.VISIBLE, view.findViewById<View>(R.id.btn_today_start).visibility)
                assertEquals(View.VISIBLE, view.findViewById<View>(R.id.btn_today_preview).visibility)
                val subtitle = view.findViewById<TextView>(R.id.widget_today_subtitle).text.toString()
                when (detail) {
                    Detail.Compact -> assertEquals("4 exercises", subtitle)
                    Detail.Standard -> assertTrue(subtitle.contains("first"))
                    Detail.Expanded -> assertTrue(subtitle.contains("12 sets"))
                }
            }
        }
    }

    @Test
    fun weightSuggestionUsesExistingPresetAndLeavesDraftUntouched() {
        val engine = WorkoutEngine()
        var state = StarterCatalog.initialAppState()
        var now = mondayMorningMillis
        fun apply(action: WorkoutAction) {
            val result = engine.reduce(state, action, now, ZoneOffset.UTC)
            assertTrue(result.applied)
            state = result.state
        }
        apply(WorkoutAction.StartTodayWorkout())
        StarterCatalog.pushRoutine.exercises.drop(1).forEach { apply(WorkoutAction.SkipExercise(it.id)) }
        repeat(3) { set ->
            if (set > 0) apply(WorkoutAction.EndRest())
            apply(WorkoutAction.SetWeight(60.0))
            apply(WorkoutAction.LogSet())
        }
        apply(WorkoutAction.FinishSession())
        now += 7 * 86_400_000L
        apply(WorkoutAction.StartTodayWorkout())
        apply(WorkoutAction.ToggleWeightPicker(true))
        val card = engine.projectCardState(state, now, ZoneOffset.UTC)
        val view = inflate(WidgetRenderer.render(app, state, card, now, 10_000L))
        assertEquals("Try 62.5", view.findViewById<Button>(R.id.btn_weight_preset_1).text.toString())
        assertEquals(60.0, state.activeSession!!.draftWeight!!, .001)
    }
}
