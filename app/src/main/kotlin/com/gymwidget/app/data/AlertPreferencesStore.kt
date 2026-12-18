package com.gymwidget.app.data

import android.content.Context

data class AlertPreferences(
    val vibrateOnRestEnd: Boolean = true,
    val notifyOnRestEnd: Boolean = true,
)

interface AlertPreferencesStore {
    fun load(): AlertPreferences
    fun save(preferences: AlertPreferences)
}

class SharedPrefsAlertPreferencesStore(
    context: Context,
) : AlertPreferencesStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): AlertPreferences = AlertPreferences(
        vibrateOnRestEnd = prefs.getBoolean(KEY_VIBRATE, true),
        notifyOnRestEnd = prefs.getBoolean(KEY_NOTIFY, true),
    )

    override fun save(preferences: AlertPreferences) {
        prefs.edit()
            .putBoolean(KEY_VIBRATE, preferences.vibrateOnRestEnd)
            .putBoolean(KEY_NOTIFY, preferences.notifyOnRestEnd)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "gym_widget_alert_prefs"
        private const val KEY_VIBRATE = "vibrate_on_rest_end"
        private const val KEY_NOTIFY = "notify_on_rest_end"
    }
}
