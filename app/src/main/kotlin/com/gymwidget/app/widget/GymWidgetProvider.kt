package com.gymwidget.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import com.gymwidget.app.GymWidgetApplication
import com.gymwidget.core.engine.WorkoutEngine
import com.gymwidget.core.model.AppState
import java.time.ZoneId

/**
 * Home-screen [AppWidgetProvider] rendering persisted workout state synchronously after every action.
 */
class GymWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        GymWidgetApplication.containerFrom(context).coordinator.refreshSurfaces()
    }

    companion object {
        fun refreshAll(
            context: Context,
            state: AppState,
            nowEpochMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val widgetIds = manager.getAppWidgetIds(ComponentName(context, GymWidgetProvider::class.java))
            if (widgetIds.isEmpty()) return

            val card = WorkoutEngine().projectCardState(state, nowEpochMillis, zoneId)
            val views = WidgetRenderer.render(
                context = context,
                state = state,
                card = card,
                nowEpochMillis = nowEpochMillis,
                elapsedRealtimeMillis = SystemClock.elapsedRealtime(),
            )
            manager.updateAppWidget(widgetIds, views)
        }
    }
}
