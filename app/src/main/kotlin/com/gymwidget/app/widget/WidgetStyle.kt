package com.gymwidget.app.widget

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.gymwidget.app.R
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.WidgetCardState

enum class Detail { Compact, Standard, Expanded }
enum class Accent(val color: Int, val button: Int) {
    Lime(0xFFC1F76A.toInt(), R.drawable.widget_btn_primary),
    Sky(0xFF9DD9FF.toInt(), R.drawable.widget_btn_sky),
    Peach(0xFFFFB597.toInt(), R.drawable.widget_btn_peach),
}

data class WidgetStyle(val detail: Detail = Detail.Standard, val accent: Accent = Accent.Lime) {
    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("widget_style", Context.MODE_PRIVATE)
        fun read(context: Context): WidgetStyle {
            val saved = prefs(context)
            return WidgetStyle(
                Detail.entries.find { it.name == saved.getString("detail", null) } ?: Detail.Standard,
                Accent.entries.find { it.name == saved.getString("accent", null) } ?: Accent.Lime,
            )
        }
    }

    fun save(context: Context) {
        prefs(context).edit().putString("detail", detail.name).putString("accent", accent.name).apply()
    }

    fun bind(views: RemoteViews, context: Context, state: AppState, card: WidgetCardState) {
        // Reset every switch on reapply. Launchers can reuse an existing RemoteViews tree.
        for (id in listOf(R.id.btn_today_start, R.id.btn_active_log, R.id.btn_weight_done,
            R.id.btn_rest_end, R.id.btn_next_start, R.id.btn_summary_finish)) {
            views.setInt(id, "setBackgroundResource", accent.button)
        }
        for (id in listOf(R.id.widget_today_weekday, R.id.widget_today_badge, R.id.widget_preview_title,
            R.id.widget_active_header, R.id.widget_active_set, R.id.widget_weight_title,
            R.id.widget_rest_saved, R.id.widget_next_header, R.id.widget_summary_title)) {
            views.setTextColor(id, accent.color)
        }
        views.setImageViewResource(R.id.widget_art, when (accent) {
            Accent.Lime -> R.drawable.ic_plates
            Accent.Peach -> R.drawable.ic_plates_peach
            Accent.Sky -> R.drawable.ic_plates_sky
        })
        val compact = detail == Detail.Compact
        val expanded = detail == Detail.Expanded
        val missed = (card as? WidgetCardState.TodayOverview)?.missedWorkout != null
        val padding = ((if (compact || missed) 7 else 12) * context.resources.displayMetrics.density).toInt()
        views.setViewPadding(R.id.widget_root, padding, padding, padding, padding)
        views.setTextViewTextSize(R.id.widget_today_title, TypedValue.COMPLEX_UNIT_SP, if (compact || missed) 22f else 28f)
        for (id in listOf(R.id.widget_active_last_time, R.id.widget_rest_saved, R.id.widget_next_exercise_last)) {
            views.setViewVisibility(id, if (compact) View.GONE else View.VISIBLE)
        }
        views.setInt(R.id.widget_today_subtitle, "setMaxLines", when {
            missed || compact -> 1
            expanded -> 3
            else -> 2
        })
        views.setTextViewTextSize(R.id.widget_today_subtitle, TypedValue.COMPLEX_UNIT_SP, 14f)
        val overview = card as? WidgetCardState.TodayOverview
        val routine = overview?.takeIf { !it.isRestDay && it.completedToday == null && it.missedWorkout == null }
            ?.let { state.routineForDay(it.todayDayOfWeek) }
        views.setViewVisibility(R.id.widget_art, if (routine != null && detail == Detail.Standard) View.VISIBLE else View.GONE)
        if (routine != null && expanded) {
            views.setTextViewTextSize(R.id.widget_today_subtitle, TypedValue.COMPLEX_UNIT_SP, 12f)
            val sets = routine.exercises.sumOf { it.targetSets }
            val names = routine.exercises.joinToString(" · ") { it.name }
            views.setTextViewText(R.id.widget_today_subtitle, "${routine.exercises.size} exercises · $sets sets\n$names")
        } else if (routine != null && compact) {
            views.setTextViewText(R.id.widget_today_subtitle, "${routine.exercises.size} exercises")
        }
        if (card is WidgetCardState.ActiveSet && expanded) {
            val rest = state.activeSession?.routineSnapshot?.findExercise(card.exerciseId)?.restSeconds
            if (rest != null) views.setTextViewText(R.id.widget_active_target, "${card.targetReps} reps · ${rest}s rest")
        }
    }
}
