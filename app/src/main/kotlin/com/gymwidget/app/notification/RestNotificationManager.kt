package com.gymwidget.app.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gymwidget.app.MainActivity
import com.gymwidget.app.receiver.RestAlertReceiver
import com.gymwidget.app.receiver.WorkoutActionIntentCodec
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.WidgetCardState
import java.time.ZoneId
import java.util.Locale

/**
 * Manages the ongoing Lock Screen / shade rest countdown notification using the same saved [AppState].
 */
class RestNotificationManager(
    private val context: Context,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) {

    fun sync(state: AppState, nowEpochMillis: Long): Boolean {
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        val compatManager = NotificationManagerCompat.from(context)

        // Clear any prior rest-finished chime notification once the user moves to the next state.
        systemManager.cancel(RestAlertReceiver.ALERT_NOTIFICATION_ID)

        val card = WorkoutEngine().projectCardState(state, nowEpochMillis, zoneProvider())
        if (card !is WidgetCardState.Resting) {
            systemManager.cancel(REST_NOTIFICATION_ID)
            return false
        }

        if (!canPostNotifications(compatManager)) {
            systemManager.cancel(REST_NOTIFICATION_ID)
            return false
        }

        ensureChannel(systemManager)

        val activeSession = state.activeSession
        val targetReps = activeSession?.currentExerciseId
            ?.let { activeSession.routineSnapshot.findExercise(it)?.targetReps }

        val savedText = card.savedWeight?.let { weight ->
            val unit = card.savedWeightUnit ?: state.schedule.weightUnit
            "${formatNumber(weight)} ${unit.symbol} × ${card.savedReps}"
        } ?: "${card.savedReps} reps"

        val targetSuffix = targetReps?.let { " · Target $it" }.orEmpty()
        val contentIntent = PendingIntent.getActivity(
            context,
            REQ_CONTENT_ACTIVITY,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val plus30Intent = WorkoutActionIntentCodec.createPendingIntent(
            context = context,
            action = WorkoutAction.ExtendRest(deltaSeconds = 30, expectedStateVersion = card.stateVersion),
            requestCode = REQ_NOTIF_PLUS30,
        )
        val endRestIntent = WorkoutActionIntentCodec.createPendingIntent(
            context = context,
            action = WorkoutAction.EndRest(expectedStateVersion = card.stateVersion),
            requestCode = REQ_NOTIF_END,
        )
        val undoIntent = WorkoutActionIntentCodec.createPendingIntent(
            context = context,
            action = WorkoutAction.Undo(expectedStateVersion = card.stateVersion),
            requestCode = REQ_NOTIF_UNDO,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest · ${card.nextExerciseName} · Set ${card.nextSetNumber} of ${card.nextTotalSets}")
            .setContentText("Saved $savedText$targetSuffix")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(card.restEndEpochMillis)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "+30s", plus30Intent)
            .addAction(0, "End rest", endRestIntent)
            .addAction(0, "Undo", undoIntent)
            .build()

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            compatManager.notify(REST_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun canPostNotifications(compatManager: NotificationManagerCompat): Boolean {
        if (!compatManager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return true
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Rest countdown",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Ongoing rest countdown and quick actions between sets."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun formatNumber(value: Double): String {
        val roundedLong = value.toLong()
        return if (value == roundedLong.toDouble()) {
            roundedLong.toString()
        } else {
            String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
        }
    }

    companion object {
        const val CHANNEL_ID = "gym_rest_ongoing"
        const val REST_NOTIFICATION_ID = 40_910
        private const val REQ_CONTENT_ACTIVITY = 800
        private const val REQ_NOTIF_PLUS30 = 801
        private const val REQ_NOTIF_END = 802
        private const val REQ_NOTIF_UNDO = 803
    }
}
