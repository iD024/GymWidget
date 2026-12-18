package com.gymwidget.app.e2e

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import com.gymwidget.app.data.NotificationSurfaceBridge
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.app.data.WidgetSurfaceBridge
import com.gymwidget.app.notification.RestNotificationManager
import com.gymwidget.app.receiver.AlarmManagerRestScheduler
import com.gymwidget.app.receiver.BootRefreshReceiver
import com.gymwidget.app.receiver.RestAlertReceiver
import com.gymwidget.app.receiver.WorkoutActionReceiver
import com.gymwidget.app.widget.GymWidgetProvider
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.ActionRejectionReason
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.storage.BackupCodec
import com.gymwidget.core.storage.JsonFileWorkoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GymWidgetEndToEndTest {

    private lateinit var app: GymWidgetApplication
    private val wednesdayMorning = LocalDateTime.of(2026, 12, 16, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val nextMondayMorning = LocalDateTime.of(2026, 12, 21, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val lateMondayNight = LocalDateTime.of(2026, 12, 14, 23, 55).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun buildEnv(
        stateFile: File,
        clearTokenStore: Boolean = true,
        nowProvider: () -> Long,
    ): Pair<AndroidWorkoutCoordinator, Int> {
        val tokenStore = SharedPrefsProcessedTokenStore(app).also {
            if (clearTokenStore) it.clear()
        }
        val appWidgetManager = AppWidgetManager.getInstance(app)
        val widgetId = 101
        Shadows.shadowOf(appWidgetManager).bindAppWidgetId(widgetId, ComponentName(app, GymWidgetProvider::class.java))
        val notifManager = RestNotificationManager(app) { ZoneOffset.UTC }

        val coordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, now ->
                GymWidgetProvider.refreshAll(app, state, now, ZoneOffset.UTC)
            },
            notificationBridge = NotificationSurfaceBridge { state, now ->
                notifManager.sync(state, now)
            },
            restAlarmBridge = AlarmManagerRestScheduler(app),
            clock = nowProvider,
            zoneProvider = { ZoneOffset.UTC },
        )
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = coordinator
        })
        return coordinator to widgetId
    }

    private fun currentWidgetView(widgetId: Int): View {
        val view = Shadows.shadowOf(AppWidgetManager.getInstance(app)).getViewFor(widgetId)
        assertNotNull("Expected rendered widget view for id $widgetId", view)
        return view
    }

    private fun clickWidgetButtonAndDeliver(widgetId: Int, buttonId: Int) {
        val view = currentWidgetView(widgetId)
        val button = view.findViewById<Button>(buttonId)
        assertNotNull("Missing button $buttonId", button)
        assertEquals(View.VISIBLE, button.visibility)
        assertTrue(button.performClick())
        val broadcast = Shadows.shadowOf(app).broadcastIntents.lastOrNull {
            it.action == "com.gymwidget.app.action.DISPATCH_WORKOUT"
        }
        assertNotNull("Clicking button $buttonId should fire workout action broadcast", broadcast)
        WorkoutActionReceiver().onReceive(app, broadcast)
    }

    @Test
    fun `spec demo flow missed Monday Push on Wednesday, Do later, rep edit, Undo on Summary, and next-week recall`() {
        val stateFile = File(app.filesDir, "e2e_demo_${System.nanoTime()}.json")
        var now = wednesdayMorning
        val (coordinator, widgetId) = buildEnv(stateFile) { now }
        val appWidgetManager = AppWidgetManager.getInstance(app)

        // Wednesday morning after missing Monday Push: widget offers Do missed Push alongside Pull
        GymWidgetProvider().onUpdate(app, appWidgetManager, intArrayOf(widgetId))
        val todayRoot = currentWidgetView(widgetId)
        assertEquals(View.VISIBLE, todayRoot.findViewById<Button>(R.id.btn_today_missed).visibility)
        assertTrue(todayRoot.findViewById<Button>(R.id.btn_today_missed).text.toString().contains("Push"))

        // Tap Do missed Push
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_today_missed)
        assertEquals("Bench press", currentWidgetView(widgetId).findViewById<TextView>(R.id.widget_active_exercise).text.toString())

        // Bench is occupied -> tap Do later -> moves Bench press to end, opens Incline dumbbell press
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_defer_or_finish)
        val afterDefer = currentWidgetView(widgetId)
        assertEquals("Incline dumbbell press", afterDefer.findViewById<TextView>(R.id.widget_active_exercise).text.toString())
        assertTrue(afterDefer.findViewById<TextView>(R.id.widget_active_banner).text.toString().contains("saved for later"))

        // Complete Incline dumbbell press (3 sets), Lateral raise (3 sets), Triceps pushdown (3 sets)
        repeat(3) { exIdx ->
            repeat(3) { setIdx ->
                clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
                now += 2_000L
                if (setIdx < 2) {
                    clickWidgetButtonAndDeliver(widgetId, R.id.btn_rest_end)
                }
            }
            if (exIdx < 2) {
                assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_next_exercise).visibility)
                clickWidgetButtonAndDeliver(widgetId, R.id.btn_next_start)
            }
        }

        // Now NextExercise points back to Bench press -> start it
        assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_next_exercise).visibility)
        assertEquals("Bench press", currentWidgetView(widgetId).findViewById<TextView>(R.id.widget_next_exercise_title).text.toString())
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_next_start)

        // Only Bench press remains -> Do later is replaced by Finish early
        assertEquals("Finish early", currentWidgetView(widgetId).findViewById<Button>(R.id.btn_active_defer_or_finish).text.toString())

        // Open inline weight picker, enter 60 kg via presets/steps, close picker
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_weight)
        assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_weight_picker).visibility)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_weight_preset_3) // 60 kg
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_weight_done)

        // Set 1: Log 60 kg x 8
        assertTrue(currentWidgetView(widgetId).findViewById<Button>(R.id.btn_active_log).text.toString().contains("60 kg × 8"))
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
        now += 91_000L
        coordinator.syncIfRestElapsed(now)

        // Set 2: managed 7 reps instead of 8 -> tap minus once and log
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_reps_minus)
        assertTrue(currentWidgetView(widgetId).findViewById<Button>(R.id.btn_active_log).text.toString().contains("60 kg × 7"))
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_rest_end)

        // Set 3: log 60 kg x 7, lands on Summary -> Undo final set -> adjust back to 8 -> re-log -> Finish
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
        assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_summary).visibility)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_summary_undo)
        assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_active).visibility)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_reps_plus)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)

        assertEquals(View.VISIBLE, currentWidgetView(widgetId).findViewById<View>(R.id.panel_summary).visibility)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_summary_finish)

        val afterFinish = currentWidgetView(widgetId)
        assertEquals("DONE", afterFinish.findViewById<TextView>(R.id.widget_today_badge).text.toString())
        assertTrue(afterFinish.findViewById<TextView>(R.id.widget_today_subtitle).text.toString().contains("Legs"))

        // Next Monday Push: Bench press is back at the top with actual numbers beside it, while Target stays 8
        now = nextMondayMorning
        coordinator.refreshSurfaces(now)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_today_start)

        val nextWeekSet1 = currentWidgetView(widgetId)
        assertEquals("Bench press", nextWeekSet1.findViewById<TextView>(R.id.widget_active_exercise).text.toString())
        assertTrue(nextWeekSet1.findViewById<TextView>(R.id.widget_active_last_time).text.toString().contains("60 kg × 8"))
        assertEquals("Target 8", nextWeekSet1.findViewById<TextView>(R.id.widget_active_target).text.toString())

        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_rest_end)

        val nextWeekSet2 = currentWidgetView(widgetId)
        assertEquals("Set 2 of 3", nextWeekSet2.findViewById<TextView>(R.id.widget_active_set).text.toString())
        assertTrue(nextWeekSet2.findViewById<TextView>(R.id.widget_active_last_time).text.toString().contains("60 kg × 7"))
        assertEquals("Target 8", nextWeekSet2.findViewById<TextView>(R.id.widget_active_target).text.toString())
    }

    @Test
    fun `interrupted session survives midnight and process restart, rejects duplicate taps, and clears finished-rest alert`() {
        val stateFile = File(app.filesDir, "e2e_midnight_${System.nanoTime()}.json")
        var now = lateMondayNight
        val (coordinator1, widgetId) = buildEnv(stateFile) { now }
        val notifManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotif = Shadows.shadowOf(notifManager)

        coordinator1.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "m-start"), now)
        coordinator1.dispatch(WorkoutAction.SetWeight(60.0, actionToken = "m-w"), now)
        val logOutcome = coordinator1.dispatch(WorkoutAction.LogSet(actionToken = "m-log"), now)
        val restEnd = logOutcome.state.activeSession!!.restEndEpochMillis!!

        // Cross midnight + simulate process restart (new coordinator + BootRefreshReceiver)
        now = lateMondayNight + 45_000L // 23:55:45? Let's cross midnight: +6 minutes would pass rest, so start at 23:59:30 -> +45s crosses midnight during rest!
        val midnightStart = LocalDateTime.of(2026, 12, 14, 23, 59, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        val stateFileMidnight = File(app.filesDir, "e2e_midnight2_${System.nanoTime()}.json")
        var clockMidnight = midnightStart
        val (c1, wId) = buildEnv(stateFileMidnight) { clockMidnight }
        c1.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "mm-1"), clockMidnight)
        val r1 = c1.dispatch(WorkoutAction.LogSet(actionToken = "mm-2"), clockMidnight)
        val restEndMidnight = r1.state.activeSession!!.restEndEpochMillis!!

        // 00:00:15 next day (still resting, 45s left)
        clockMidnight = midnightStart + 45_000L
        val (c2, _) = buildEnv(stateFileMidnight, clearTokenStore = false) { clockMidnight }
        BootRefreshReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        val restingView = currentWidgetView(wId)
        assertEquals(View.VISIBLE, restingView.findViewById<View>(R.id.panel_rest).visibility)
        assertTrue(restingView.findViewById<Chronometer>(R.id.widget_rest_chronometer).isCountDown)
        assertNotNull(shadowNotif.getNotification(RestNotificationManager.REST_NOTIFICATION_ID))

        // Duplicate token rejected across restart
        val dupResult = c2.dispatch(WorkoutAction.LogSet(actionToken = "mm-2"), clockMidnight)
        assertFalse(dupResult.applied)
        assertEquals(ActionRejectionReason.DUPLICATE_TOKEN, dupResult.rejectionReason)

        // Rest expires at 00:01:05 -> RestAlertReceiver posts finished alert and moves to Set 2 ACTIVE
        clockMidnight = restEndMidnight + 1_000L
        RestAlertReceiver().onReceive(
            app,
            Intent(app, RestAlertReceiver::class.java).apply {
                action = RestAlertReceiver.ACTION_REST_ENDED
                putExtra(RestAlertReceiver.EXTRA_EXPECTED_END_EPOCH_MS, restEndMidnight)
            },
        )
        assertEquals(SessionStatus.ACTIVE, c2.currentState().activeSession?.status)
        assertNotNull(shadowNotif.getNotification(40_902)) // Rest-complete alert posted

        // Logging Set 2 clears the stale rest-complete alert notification
        c2.dispatch(WorkoutAction.LogSet(actionToken = "mm-3"), clockMidnight)
        assertNull(
            "Rest-complete alert notification should clear once user logs the next set",
            shadowNotif.getNotification(40_902),
        )
        assertNotNull(restEnd)
    }

    @Test
    fun `reps-only history label and backup round-trip preserve units, dates, exercises, and blank vs zero weights`() {
        val stateFile = File(app.filesDir, "e2e_backup_${System.nanoTime()}.json")
        var now = wednesdayMorning
        val (coordinator, widgetId) = buildEnv(stateFile) { now }

        // Complete a Pull session with Set 1 blank weight (12 reps) and Set 2 zero weight (0 kg x 10)
        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "bk-1"), now)
        coordinator.dispatch(WorkoutAction.SetReps(12, actionToken = "bk-2"), now)
        coordinator.dispatch(WorkoutAction.LogSet(actionToken = "bk-3"), now) // blank weight
        coordinator.dispatch(WorkoutAction.EndRest(actionToken = "bk-4"), now)
        coordinator.dispatch(WorkoutAction.SetWeight(0.0, actionToken = "bk-5"), now)
        coordinator.dispatch(WorkoutAction.LogSet(actionToken = "bk-6"), now) // 0.0 kg
        coordinator.dispatch(WorkoutAction.FinishEarly(actionToken = "bk-7"), now)

        val exportedJson = BackupCodec.exportJson(coordinator.currentState(), now)

        // Wipe local state to LB and different starting day, then restore backup
        coordinator.updateAppState(now) {
            StarterCatalog.initialAppState(weightUnit = WeightUnit.LB, startingDay = DayOfWeek.FRIDAY)
        }
        val restored = BackupCodec.restoreState(exportedJson)
        coordinator.updateAppState(now) { restored }

        // Start Pull next week -> Set 1 recalls blank weight + "Last time  12 reps" (explicit "reps" label!)
        now = LocalDateTime.of(2026, 12, 23, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        coordinator.refreshSurfaces(now)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_today_start)

        val set1View = currentWidgetView(widgetId)
        assertEquals("Last time  12 reps", set1View.findViewById<TextView>(R.id.widget_active_last_time).text.toString())
        assertEquals("+ Weight", set1View.findViewById<Button>(R.id.btn_active_weight).text.toString())

        // Set 2 recalls 0 kg distinct from blank
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_active_log)
        clickWidgetButtonAndDeliver(widgetId, R.id.btn_rest_end)
        val set2View = currentWidgetView(widgetId)
        assertEquals("0 kg ▾", set2View.findViewById<Button>(R.id.btn_active_weight).text.toString())
    }
}
