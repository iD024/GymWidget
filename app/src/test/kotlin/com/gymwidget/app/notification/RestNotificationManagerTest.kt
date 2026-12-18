package com.gymwidget.app.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.gymwidget.app.AppContainer
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.NotificationSurfaceBridge
import com.gymwidget.app.data.SharedPrefsProcessedTokenStore
import com.gymwidget.app.receiver.WorkoutActionIntentCodec
import com.gymwidget.app.receiver.WorkoutActionReceiver
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.SessionStatus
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
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestNotificationManagerTest {

    private lateinit var app: GymWidgetApplication
    private var nowMillis = LocalDateTime.of(2026, 12, 14, 9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun createCoordinator(): Pair<AndroidWorkoutCoordinator, RestNotificationManager> {
        val stateFile = File(app.filesDir, "notif_test_${System.nanoTime()}.json")
        val tokenStore = SharedPrefsProcessedTokenStore(app).also { it.clear() }
        val notifManager = RestNotificationManager(app) { ZoneOffset.UTC }
        val coordinator = AndroidWorkoutCoordinator(
            store = JsonFileWorkoutStore(stateFile),
            processedTokenStore = tokenStore,
            notificationBridge = NotificationSurfaceBridge { state, now ->
                notifManager.sync(state, now)
            },
            clock = { nowMillis },
            zoneProvider = { ZoneOffset.UTC },
        )
        app.overrideContainerForTest(object : AppContainer {
            override val coordinator: AndroidWorkoutCoordinator = coordinator
        })
        return coordinator to notifManager
    }

    @Test
    fun `posts ongoing countdown notification with next set details and +30s, End rest, Undo actions`() {
        val (coordinator, _) = createCoordinator()
        val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotifications = Shadows.shadowOf(notificationManager)

        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "n1"))
        coordinator.dispatch(WorkoutAction.SetWeight(60.0, actionToken = "n2"))
        coordinator.dispatch(WorkoutAction.AdjustReps(-1, actionToken = "n3"))
        val logOutcome = coordinator.dispatch(WorkoutAction.LogSet(actionToken = "n4"))
        assertTrue(logOutcome.applied)

        val expectedEnd = logOutcome.state.activeSession!!.restEndEpochMillis!!
        val posted = shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID)
        assertNotNull("Expected ongoing rest notification", posted)
        assertTrue((posted.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue(posted.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(posted.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(expectedEnd, posted.`when`)

        val title = posted.extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString().orEmpty()
        val text = posted.extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString().orEmpty()
        assertTrue("Expected next exercise/set in title or text: $title / $text", "$title $text".contains("Bench press"))
        assertTrue("Expected Set 2 of 3 in title or text: $title / $text", "$title $text".contains("Set 2 of 3"))
        assertTrue("Expected Target 8 in title or text: $title / $text", "$title $text".contains("Target 8"))
        assertTrue("Expected saved set 60 kg × 7: $title / $text", "$title $text".contains("60 kg × 7"))

        val actions = posted.actions?.toList().orEmpty()
        assertEquals(3, actions.size)
        assertEquals(listOf("+30s", "End rest", "Undo"), actions.map { it.title.toString() })

        // Trigger +30s via notification action PendingIntent
        val plus30ShadowPi = Shadows.shadowOf(actions[0].actionIntent)
        WorkoutActionReceiver().onReceive(app, plus30ShadowPi.savedIntent)

        val extendedEnd = coordinator.currentState().activeSession!!.restEndEpochMillis!!
        assertEquals(expectedEnd + 30_000L, extendedEnd)
        val updatedNotif = shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID)
        assertEquals(extendedEnd, updatedNotif.`when`)

        // Trigger End rest via notification action PendingIntent -> cancels notification & resumes ACTIVE
        val updatedActions = updatedNotif.actions.toList()
        val endRestPi = Shadows.shadowOf(updatedActions[1].actionIntent)
        WorkoutActionReceiver().onReceive(app, endRestPi.savedIntent)
        assertEquals(SessionStatus.ACTIVE, coordinator.currentState().activeSession?.status)
        assertNull(shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID))

        // Log set 2 and trigger Undo via notification action PendingIntent -> cancels notification & restores set 2
        coordinator.dispatch(WorkoutAction.LogSet(actionToken = "n5"))
        val afterSet2 = shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID)
        assertNotNull(afterSet2)
        val undoPi = Shadows.shadowOf(afterSet2.actions[2].actionIntent)
        val decodedUndo = WorkoutActionIntentCodec.decodeAction(undoPi.savedIntent)
        assertTrue(decodedUndo is WorkoutAction.Undo)
        WorkoutActionReceiver().onReceive(app, undoPi.savedIntent)

        assertEquals(SessionStatus.ACTIVE, coordinator.currentState().activeSession?.status)
        assertEquals(2, coordinator.currentState().activeSession?.currentSetNumber)
        assertNull(shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID))
    }

    @Test
    fun `handles disabled notification permission gracefully without blocking workout session`() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val (coordinator, notifManager) = createCoordinator()
        val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotifications = Shadows.shadowOf(notificationManager)

        coordinator.dispatch(WorkoutAction.StartTodayWorkout(actionToken = "d1"))
        val outcome = coordinator.dispatch(WorkoutAction.LogSet(actionToken = "d2"))

        assertTrue(outcome.applied)
        assertEquals(SessionStatus.RESTING, outcome.state.activeSession?.status)
        assertFalse(notifManager.sync(outcome.state, nowMillis))
        assertNull(shadowNotifications.getNotification(RestNotificationManager.REST_NOTIFICATION_ID))
    }
}
