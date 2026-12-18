package com.gymwidget.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gymwidget.app.GymWidgetApplication

/**
 * Restores widget display, active session timers, and pending rest alarms after device reboot or app update.
 */
class BootRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            GymWidgetApplication.containerFrom(context).coordinator.refreshSurfaces()
        }
    }
}
