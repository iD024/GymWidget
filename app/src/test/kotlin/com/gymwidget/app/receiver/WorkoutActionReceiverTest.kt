package com.gymwidget.app.receiver

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Vibrator
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.AppContainer
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.NotificationSurfaceBridge
import com.gymwidget.app.data.RestAlarmBridge
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.app.data.WidgetSurfaceBridge
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.ActionRejectionReason
import com.gymwidget.core.engine.RestTimerEffect
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.storage.JsonFileWorkoutStore
import com.gymwidget.core.storage.WorkoutStore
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
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkoutActionReceiverTest {

    private lateinit var app: GymWidgetApplication
    private var nowMillis: Long = LocalDateTime.of(2026, 12, 14, 9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `commits state synchronously before refreshing widget or notification and aborts refresh if save fails`() {
        val events = mutableListOf<String>()
        val backingFile = File(app.filesDir, "test_order_${System.nanoTime()}.json")
        val delegateStore = JsonFileWorkoutStore(backingFile)
        var shouldFailSave = false

        val trackedStore = object : WorkoutStore {
            override fun load(): AppState? = delegateStore.load()
            override fun save(state: AppState) {
                events.add("save")
                if (shouldFailSave) {
                    throw IllegalStateException("disk full")
                }
                delegateStore.save(state)
            }
        }

        val coordinator = AndroidWorkoutCoordinator(
            store = trackedStore,
            processedTokenStore = SharedPrefsProcessedTokenStore(app),
            widgetBridge = WidgetSurfaceBridge { _, _ -> events.add("widget") },
            notificationBridge = NotificationSurfaceBridge { _, _ -> events.add("notification") },
            restAlarmBridge = object : RestAlarmBridge {
                override fun scheduleRestEnd(restEndEpochMillis: Long) {
                    events.add("alarm_schedule")
                }

                override fun cancelRestEnd() {
                    events.add("alarm_cancel")
                }
            },
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )

        val startOutcome = coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "tok-start"))
        assertTrue(startOutcome.applied)
        assertEquals(listOf("save", "widget", "notification"), events)

        events.clear()
        shouldFailSave = true
        val failedOutcome = runCatching {
            coordinator.dispatch(WorkoutAction.LogSet(actionToken = "tok-fail"))
        }
        assertTrue(failedOutcome.isFailure)
        assertEquals(listOf("save"), events)
    }

    @Test
    fun `WorkoutActionReceiver processes encoded action and rejects duplicate tokens across process restart`() {
        val stateFile = File(app.filesDir, "test_dedup_${System.nanoTime()}.json")
        val tokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() }
        val widgetRefreshStates = mutableListOf<AppState>()

        fun buildCoordinator(): AndroidWorkoutCoordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, _ -> widgetRefreshStates.add(state) },
            restAlarmBridge = AlarmManagerRestScheduler(app),
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )

        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = buildCoordinator()
        })

        val receiver = WorkoutActionReceiver()
        val startIntent = WorkoutActionIntentCodec.createIntent(
            app,
            WorkoutAction.StartTodayWorkout(actionToken = "dup-start-1"),
        )
        receiver.onReceive(app, startIntent)

        val loadedAfterStart = JsonFileWorkoutStore(stateFile).load()
        assertNotNull(loadedAfterStart?.activeSession)
        assertEquals(1, widgetRefreshStates.size)

        // Simulate app process restart by replacing the coordinator with a new WorkoutEngine instance
        val restartedCoordinator = buildCoordinator()
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = restartedCoordinator
        })

        receiver.onReceive(app, startIntent)
        assertEquals(1, widgetRefreshStates.size)

        val staleResult = restartedCoordinator.dispatch(
            WorkoutAction.LogSet(actionToken = "stale-log", expectedStateVersion = 999L),
        )
        assertFalse(staleResult.applied)
        assertEquals(ActionRejectionReason.STALE_STATE_VERSION, staleResult.rejectionReason)
    }

    @Test
    fun `schedules rest alarm on log, updates on +30s, cancels on end rest, and ignores stale alarms`() {
        val stateFile = File(app.filesDir, "test_alarm_${System.nanoTime()}.json")
        val tokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() }
        val widgetRefreshCount = mutableListOf<SessionStatus?>()

        val coordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, _ ->
                widgetRefreshCount.add(state.activeSession?.status)
            },
            restAlarmBridge = AlarmManagerRestScheduler(app),
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = coordinator
        })

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)

        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "a1"))
        val logOutcome = coordinator.dispatch(WorkoutAction.LogSet(actionToken = "a2"))
        assertTrue(logOutcome.applied)
        assertTrue(logOutcome.restTimerEffect is RestTimerEffect.Schedule)

        val scheduledFirst = shadowAlarm.nextScheduledAlarm
        assertNotNull(scheduledFirst)
        val firstRestEnd = logOutcome.state.activeSession!!.restEndEpochMillis!!
        assertEquals(firstRestEnd, scheduledFirst!!.triggerAtMs)

        // Extend rest by +30s -> alarm updates
        val extendOutcome = coordinator.dispatch(WorkoutAction.ExtendRest(deltaSeconds = 30, actionToken = "a3"))
        assertTrue(extendOutcome.applied)
        val extendedRestEnd = extendOutcome.state.activeSession!!.restEndEpochMillis!!
        assertEquals(firstRestEnd + 30_000L, extendedRestEnd)
        assertEquals(extendedRestEnd, shadowAlarm.nextScheduledAlarm!!.triggerAtMs)

        // Old alarm fires late -> ignored because expected end millis != active restEndEpochMillis
        nowMillis = firstRestEnd + 1_000L
        val staleAlarmIntent = Intent(app, RestAlertReceiver::class.java).apply {
            action = RestAlertReceiver.ACTION_REST_ENDED
            putExtra(RestAlertReceiver.EXTRA_EXPECTED_END_EPOCH_MS, firstRestEnd)
        }
        RestAlertReceiver().onReceive(app, staleAlarmIntent)
        assertEquals(SessionStatus.RESTING, coordinator.currentState().activeSession?.status)

        // Actual extended alarm fires -> transitions to ACTIVE and cancels rest
        nowMillis = extendedRestEnd + 500L
        val validAlarmIntent = Intent(app, RestAlertReceiver::class.java).apply {
            action = RestAlertReceiver.ACTION_REST_ENDED
            putExtra(RestAlertReceiver.EXTRA_EXPECTED_END_EPOCH_MS, extendedRestEnd)
        }
        RestAlertReceiver().onReceive(app, validAlarmIntent)
        assertEquals(SessionStatus.ACTIVE, coordinator.currentState().activeSession?.status)
        assertNull(coordinator.currentState().activeSession?.restEndEpochMillis)

        // Log set 2 and then EndRest cancels scheduled alarm
        val log2 = coordinator.dispatch(WorkoutAction.LogSet(actionToken = "a4"))
        assertTrue(log2.applied)
        assertNotNull(shadowAlarm.nextScheduledAlarm)

        val endRest = coordinator.dispatch(WorkoutAction.EndRest(actionToken = "a5"))
        assertTrue(endRest.applied)
        assertEquals(RestTimerEffect.Cancel, endRest.restTimerEffect)
        assertNull(shadowAlarm.nextScheduledAlarm)
    }

    @Test
    fun `BootRefreshReceiver refreshes surfaces and restores pending rest alarm after reboot`() {
        val stateFile = File(app.filesDir, "test_boot_${System.nanoTime()}.json")
        val tokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() }
        val refreshes = mutableListOf<AppState>()

        val coordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, _ -> refreshes.add(state) },
            restAlarmBridge = AlarmManagerRestScheduler(app),
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "b1"))
        val resting = coordinator.dispatch(WorkoutAction.LogSet(actionToken = "b2"))
        val restEnd = resting.state.activeSession!!.restEndEpochMillis!!

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)
        shadowAlarm.scheduledAlarms.clear()
        refreshes.clear()

        val restartedCoordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            widgetBridge = WidgetSurfaceBridge { state, _ -> refreshes.add(state) },
            restAlarmBridge = AlarmManagerRestScheduler(app),
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = restartedCoordinator
        })

        BootRefreshReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(1, refreshes.size)
        assertEquals(restEnd, shadowAlarm.nextScheduledAlarm?.triggerAtMs)
    }
}
