package com.gymwidget.app.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.core.model.SessionStatus

/**
 * Fires when a scheduled rest countdown completes; ignores stale or cancelled alarms.
 */
class RestAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_REST_ENDED) return
        val expectedEnd = intent.getLongExtra(EXTRA_EXPECTED_END_EPOCH_MS, -1L)
        if (expectedEnd <= 0L) return

        val coordinator = GymWidgetApplication.containerFrom(context).coordinator
        val state = coordinator.currentState()
        val session = state.activeSession ?: return
        if (session.status != SessionStatus.RESTING || session.restEndEpochMillis != expectedEnd) {
            return
        }

        val transitioned = coordinator.syncIfRestElapsed()
        if (!transitioned) return

        val updatedState = coordinator.currentState()
        val prefs = GymWidgetApplication.containerFrom(context).alertPreferences(context).load()
        if (prefs.vibrateOnRestEnd) {
            triggerVibration(context)
        }
        if (prefs.notifyOnRestEnd) {
            postRestFinishedAlert(context, updatedState.activeSession?.currentExerciseId, updatedState)
        }
    }

    private fun triggerVibration(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return
        runCatching {
            vibrator.vibrate(VibrationEffect.createOneShot(REST_VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun postRestFinishedAlert(
        context: Context,
        exerciseId: String?,
        state: com.gymwidget.core.model.AppState,
    ) {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Rest finished alerts",
                NotificationManager.IMPORTANCE_HIGH,
            )
            manager.createNotificationChannel(channel)
        }

        val exerciseName = state.activeSession?.routineSnapshot?.findExercise(exerciseId.orEmpty())?.name
            ?: "Next set"
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest complete")
            .setContentText("Ready for $exerciseName")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching {
            notifications.notify(ALERT_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val ACTION_REST_ENDED = "com.gymwidget.app.action.REST_ENDED"
        const val EXTRA_EXPECTED_END_EPOCH_MS = "extra_expected_end_epoch_ms"
        private const val ALERT_CHANNEL_ID = "gym_rest_alert"
        const val ALERT_NOTIFICATION_ID = 40_902
        private const val REST_VIBRATE_MS = 250L
    }
}
