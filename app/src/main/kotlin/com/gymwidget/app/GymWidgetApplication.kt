package com.gymwidget.app

import android.app.Application
import android.content.Context
import com.gymwidget.app.data.AlertPreferencesStore
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.data.DefaultAppContainer
import com.gymwidget.app.data.SharedPrefsAlertPreferencesStore

/**
 * Application entry point holding the shared [AppContainer] for widget, notification, and companion UI.
 */
class GymWidgetApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }

    fun overrideContainerForTest(testContainer: AppContainer) {
        container = testContainer
    }

    companion object {
        fun containerFrom(context: Context): AppContainer {
            val app = context.applicationContext as GymWidgetApplication
            return app.container
        }
    }
}

interface AppContainer {
    val coordinator: AndroidWorkoutCoordinator

    fun alertPreferences(context: Context): AlertPreferencesStore =
        SharedPrefsAlertPreferencesStore(context)
}
