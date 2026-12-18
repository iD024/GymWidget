package com.gymwidget.app.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gymwidget.app.data.RestAlarmBridge
import com.gymwidget.core.engine.WorkoutAction
import kotlinx.serialization.json.Json

object WorkoutActionIntentCodec {
    const val ACTION_DISPATCH_WORKOUT = "com.gymwidget.app.action.DISPATCH_WORKOUT"
    const val EXTRA_ACTION_JSON = "extra_action_json"

    private val codecJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun createIntent(context: Context, action: WorkoutAction): Intent =
        Intent(context, WorkoutActionReceiver::class.java).apply {
            this.action = ACTION_DISPATCH_WORKOUT
            putExtra(EXTRA_ACTION_JSON, codecJson.encodeToString(WorkoutAction.serializer(), action))
        }

    fun decodeAction(intent: Intent?): WorkoutAction? {
        if (intent?.action != ACTION_DISPATCH_WORKOUT) return null
        val raw = intent.getStringExtra(EXTRA_ACTION_JSON) ?: return null
        return runCatching {
            codecJson.decodeFromString(WorkoutAction.serializer(), raw)
        }.getOrNull()
    }

    fun createPendingIntent(
        context: Context,
        action: WorkoutAction,
        requestCode: Int,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        createIntent(context, action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/**
 * Schedules and cancels rest-end alarms on Android's [AlarmManager].
 */
class AlarmManagerRestScheduler(
    private val context: Context,
) : RestAlarmBridge {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun scheduleRestEnd(restEndEpochMillis: Long) {
        val manager = alarmManager ?: return
        val pendingIntent = createAlarmPendingIntent(restEndEpochMillis)
        manager.cancel(pendingIntent)

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, restEndEpochMillis, pendingIntent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, restEndEpochMillis, pendingIntent)
        }
    }

    override fun cancelRestEnd() {
        val manager = alarmManager ?: return
        val existing = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            Intent(context, RestAlertReceiver::class.java).apply {
                action = RestAlertReceiver.ACTION_REST_ENDED
            },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (existing != null) {
            manager.cancel(existing)
            existing.cancel()
        }
    }

    private fun createAlarmPendingIntent(restEndEpochMillis: Long): PendingIntent {
        val intent = Intent(context, RestAlertReceiver::class.java).apply {
            action = RestAlertReceiver.ACTION_REST_ENDED
            putExtra(RestAlertReceiver.EXTRA_EXPECTED_END_EPOCH_MS, restEndEpochMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val ALARM_REQUEST_CODE = 40_901
    }
}
