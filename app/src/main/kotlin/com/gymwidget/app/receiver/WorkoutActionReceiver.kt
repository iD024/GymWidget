package com.gymwidget.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gymwidget.app.GymWidgetApplication

/**
 * Receives widget and notification tap broadcasts and dispatches them synchronously through the coordinator.
 */
class WorkoutActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = WorkoutActionIntentCodec.decodeAction(intent) ?: return
        GymWidgetApplication.containerFrom(context).coordinator.dispatch(action)
    }
}
