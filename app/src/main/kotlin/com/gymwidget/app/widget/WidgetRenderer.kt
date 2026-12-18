package com.gymwidget.app.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.gymwidget.app.R
import com.gymwidget.app.receiver.WorkoutActionIntentCodec
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.ExerciseProgressStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.model.WidgetCardState
import com.gymwidget.core.progress.nextLoad
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Renders every [WidgetCardState] into the medium home-screen [RemoteViews] layout.
 */
object WidgetRenderer {

    private val allPanelIds = intArrayOf(
        R.id.panel_today,
        R.id.panel_preview,
        R.id.panel_active,
        R.id.panel_weight_picker,
        R.id.panel_rest,
        R.id.panel_next_exercise,
        R.id.panel_summary,
    )

    private val previewRows = listOf(
        PreviewRowIds(R.id.preview_row_0, R.id.preview_name_0, R.id.preview_meta_0, R.id.btn_preview_skip_0),
        PreviewRowIds(R.id.preview_row_1, R.id.preview_name_1, R.id.preview_meta_1, R.id.btn_preview_skip_1),
        PreviewRowIds(R.id.preview_row_2, R.id.preview_name_2, R.id.preview_meta_2, R.id.btn_preview_skip_2),
        PreviewRowIds(R.id.preview_row_3, R.id.preview_name_3, R.id.preview_meta_3, R.id.btn_preview_skip_3),
        PreviewRowIds(R.id.preview_row_4, R.id.preview_name_4, R.id.preview_meta_4, R.id.btn_preview_skip_4),
        PreviewRowIds(R.id.preview_row_5, R.id.preview_name_5, R.id.preview_meta_5, R.id.btn_preview_skip_5),
    )

    fun render(
        context: Context,
        state: AppState,
        card: WidgetCardState,
        nowEpochMillis: Long,
        elapsedRealtimeMillis: Long,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_gym)
        when (card) {
            is WidgetCardState.TodayOverview -> bindToday(context, views, card)
            is WidgetCardState.RoutinePreview -> bindPreview(context, views, card, state.activeSession?.stateVersion)
            is WidgetCardState.ActiveSet -> {
                if (card.isWeightPickerOpen) {
                    bindWeightPicker(context, views, state, card)
                } else {
                    bindActiveSet(context, views, state, card, nowEpochMillis, elapsedRealtimeMillis)
                }
            }
            is WidgetCardState.Resting -> bindResting(context, views, card, nowEpochMillis, elapsedRealtimeMillis)
            is WidgetCardState.NextExercise -> bindNextExercise(context, views, state, card, nowEpochMillis, elapsedRealtimeMillis)
            is WidgetCardState.Summary -> bindSummary(context, views, card)
        }
        WidgetStyle.read(context).bind(views, context, state, card)
        return views
    }

    private fun bindToday(
        context: Context,
        views: RemoteViews,
        card: WidgetCardState.TodayOverview,
    ) {
        showPanel(views, R.id.panel_today)
        views.setTextViewText(R.id.widget_today_weekday, card.todayDayOfWeek.name)

        val completed = card.completedToday
        if (completed != null) {
            views.setTextViewText(R.id.widget_today_badge, if (completed.isPartial) "PARTIAL" else "DONE")
            views.setTextViewText(
                R.id.widget_today_title,
                "${completed.routineName} · ${formatDuration(completed.elapsedSeconds)}",
            )
            val nextText = card.nextWorkout?.let {
                " · Next ${it.routineName} on ${formatDayName(it.dayOfWeek)}"
            }.orEmpty()
            views.setTextViewText(
                R.id.widget_today_subtitle,
                "${completed.completedSets} sets logged$nextText",
            )
            views.setViewVisibility(R.id.btn_today_start, View.GONE)
            views.setViewVisibility(R.id.btn_today_missed, View.GONE)
            views.setViewVisibility(R.id.btn_today_preview, View.VISIBLE)
            views.setTextViewText(R.id.btn_today_preview, "Preview")
            views.setOnClickPendingIntent(
                R.id.btn_today_preview,
                pendingAction(context, WorkoutAction.TogglePreview(open = true), REQ_TODAY_PREVIEW),
            )
            views.setOnClickPendingIntent(
                R.id.widget_today_title,
                pendingAction(context, WorkoutAction.TogglePreview(open = true), REQ_TODAY_TITLE_PREVIEW),
            )
            return
        }

        if (card.isRestDay) {
            views.setTextViewText(R.id.widget_today_badge, "REST")
            views.setTextViewText(R.id.widget_today_title, "Rest day")
            val nextText = card.nextWorkout?.let {
                "Next   ${it.routineName} on ${formatDayName(it.dayOfWeek)}"
            } ?: "Recovery day"
            views.setTextViewText(R.id.widget_today_subtitle, nextText)
            views.setViewVisibility(R.id.btn_today_start, View.GONE)
            if (card.nextWorkout != null) {
                views.setViewVisibility(R.id.btn_today_preview, View.VISIBLE)
                views.setTextViewText(R.id.btn_today_preview, "Preview next")
                views.setOnClickPendingIntent(
                    R.id.btn_today_preview,
                    pendingAction(context, WorkoutAction.TogglePreview(open = true), REQ_TODAY_PREVIEW),
                )
            } else {
                views.setViewVisibility(R.id.btn_today_preview, View.GONE)
            }
        } else {
            views.setTextViewText(R.id.widget_today_badge, "TODAY")
            val title = card.routineName ?: card.todayDayType.displayName
            views.setTextViewText(R.id.widget_today_title, title)
            val focus = card.subtitle.takeIf { it.isNotBlank() && card.missedWorkout == null }?.let { "$it\n" }.orEmpty()
            val firstEx = card.firstExerciseName?.let { " · $it first" }.orEmpty()
            views.setTextViewText(
                R.id.widget_today_subtitle,
                "$focus${card.exerciseCount} exercises$firstEx",
            )
            views.setViewVisibility(R.id.btn_today_preview, View.VISIBLE)
            views.setTextViewText(R.id.btn_today_preview, "Preview")
            views.setViewVisibility(R.id.btn_today_start, View.VISIBLE)
            views.setTextViewText(R.id.btn_today_start, "Start")

            views.setOnClickPendingIntent(
                R.id.widget_today_title,
                pendingAction(context, WorkoutAction.TogglePreview(open = true), REQ_TODAY_TITLE_PREVIEW),
            )
            views.setOnClickPendingIntent(
                R.id.btn_today_preview,
                pendingAction(context, WorkoutAction.TogglePreview(open = true), REQ_TODAY_PREVIEW),
            )
            views.setOnClickPendingIntent(
                R.id.btn_today_start,
                pendingAction(context, WorkoutAction.StartTodayWorkout(), REQ_TODAY_START),
            )
        }

        val missed = card.missedWorkout
        if (missed != null) {
            views.setViewVisibility(R.id.btn_today_missed, View.VISIBLE)
            views.setTextViewText(
                R.id.btn_today_missed,
                "Do missed ${missed.routineName} (${formatDayName(missed.dayOfWeek)})",
            )
            views.setOnClickPendingIntent(
                R.id.btn_today_missed,
                pendingAction(
                    context,
                    WorkoutAction.StartMissedWorkout(
                        scheduledDate = missed.scheduledDate,
                        dayType = missed.dayType,
                    ),
                    REQ_TODAY_MISSED,
                ),
            )
        } else {
            views.setViewVisibility(R.id.btn_today_missed, View.GONE)
        }
    }

    private fun bindPreview(
        context: Context,
        views: RemoteViews,
        card: WidgetCardState.RoutinePreview,
        activeStateVersion: Long?,
    ) {
        showPanel(views, R.id.panel_preview)
        views.setTextViewText(
            R.id.widget_preview_title,
            "${card.routineName.uppercase(Locale.US)} PREVIEW",
        )
        views.setOnClickPendingIntent(
            R.id.btn_preview_back,
            pendingAction(
                context,
                WorkoutAction.TogglePreview(open = false, expectedStateVersion = activeStateVersion),
                REQ_PREVIEW_BACK,
            ),
        )

        previewRows.forEachIndexed { index, rowIds ->
            val item = card.exercises.getOrNull(index)
            if (item == null) {
                views.setViewVisibility(rowIds.rowId, View.GONE)
            } else {
                views.setViewVisibility(rowIds.rowId, View.VISIBLE)
                views.setTextViewText(rowIds.nameId, item.name)
                val statusLabel = when (item.status) {
                    ExerciseProgressStatus.COMPLETED -> "Done"
                    ExerciseProgressStatus.SKIPPED -> "Skipped"
                    ExerciseProgressStatus.IN_PROGRESS ->
                        "${item.completedSets}/${item.targetSets} · ${item.targetReps}r"
                    ExerciseProgressStatus.PENDING ->
                        if (item.deferred) "Later · ${item.completedSets}/${item.targetSets}"
                        else "${item.targetSets}×${item.targetReps}"
                }
                views.setTextViewText(rowIds.metaId, statusLabel)

                val canSkip = card.canSkipExercises &&
                    (item.status == ExerciseProgressStatus.PENDING ||
                        item.status == ExerciseProgressStatus.IN_PROGRESS)
                if (canSkip) {
                    views.setViewVisibility(rowIds.skipBtnId, View.VISIBLE)
                    views.setOnClickPendingIntent(
                        rowIds.skipBtnId,
                        pendingAction(
                            context,
                            WorkoutAction.SkipExercise(
                                exerciseId = item.exerciseId,
                                expectedStateVersion = activeStateVersion,
                            ),
                            REQ_PREVIEW_SKIP_BASE + index,
                        ),
                    )
                } else {
                    views.setViewVisibility(rowIds.skipBtnId, View.GONE)
                }
            }
        }
    }

    private fun bindActiveSet(
        context: Context,
        views: RemoteViews,
        state: AppState,
        card: WidgetCardState.ActiveSet,
        nowEpochMillis: Long,
        elapsedRealtimeMillis: Long,
    ) {
        showPanel(views, R.id.panel_active)
        views.setTextViewText(
            R.id.widget_active_header,
            "${card.routineName.uppercase(Locale.US)} · ${card.exercisePosition} OF ${card.totalExercises}",
        )
        val startedAt = state.activeSession?.startedAtEpochMillis
            ?: (nowEpochMillis - card.elapsedSeconds * 1000L)
        val elapsedMs = (nowEpochMillis - startedAt).coerceAtLeast(0L)
        views.setChronometerCountDown(R.id.widget_active_chronometer, false)
        views.setChronometer(R.id.widget_active_chronometer, elapsedRealtimeMillis - elapsedMs, null, true)

        views.setTextViewText(R.id.widget_active_exercise, card.exerciseName)
        views.setTextViewText(R.id.widget_active_set, "Set ${card.setNumber} of ${card.totalSets}")
        views.setTextViewText(R.id.widget_active_target, "Target ${card.targetReps}")

        val lastTimeText = if (card.lastReps != null) {
            val weight = card.lastWeight
            if (weight != null) {
                "Last time  ${formatWeight(weight, card.lastWeightUnit ?: card.weightUnit)} × ${card.lastReps}"
            } else {
                "Last time  ${card.lastReps} reps"
            }
        } else {
            "First time"
        }
        views.setTextViewText(R.id.widget_active_last_time, lastTimeText)

        if (!card.statusMessage.isNullOrBlank()) {
            views.setViewVisibility(R.id.widget_active_banner, View.VISIBLE)
            views.setTextViewText(R.id.widget_active_banner, card.statusMessage)
        } else {
            views.setViewVisibility(R.id.widget_active_banner, View.GONE)
        }

        val weightBtnText = card.draftWeight?.let {
            "${formatWeight(it, card.weightUnit)} ▾"
        } ?: "+ Weight"
        views.setTextViewText(R.id.btn_active_weight, weightBtnText)
        views.setOnClickPendingIntent(
            R.id.btn_active_weight,
            pendingAction(
                context,
                WorkoutAction.ToggleWeightPicker(open = true, expectedStateVersion = card.stateVersion),
                REQ_ACTIVE_WEIGHT,
            ),
        )

        views.setTextViewText(R.id.widget_active_reps, "${card.draftReps} reps")
        views.setOnClickPendingIntent(
            R.id.btn_active_reps_minus,
            pendingAction(
                context,
                WorkoutAction.AdjustReps(delta = -1, expectedStateVersion = card.stateVersion),
                REQ_ACTIVE_REPS_MINUS,
            ),
        )
        views.setOnClickPendingIntent(
            R.id.btn_active_reps_plus,
            pendingAction(
                context,
                WorkoutAction.AdjustReps(delta = 1, expectedStateVersion = card.stateVersion),
                REQ_ACTIVE_REPS_PLUS,
            ),
        )

        if (card.onlyOneExerciseRemaining) {
            views.setTextViewText(R.id.btn_active_defer_or_finish, "Finish early")
            views.setOnClickPendingIntent(
                R.id.btn_active_defer_or_finish,
                pendingAction(
                    context,
                    WorkoutAction.FinishEarly(expectedStateVersion = card.stateVersion),
                    REQ_ACTIVE_DEFER,
                ),
            )
        } else {
            views.setTextViewText(R.id.btn_active_defer_or_finish, "Do later")
            views.setOnClickPendingIntent(
                R.id.btn_active_defer_or_finish,
                pendingAction(
                    context,
                    WorkoutAction.DoLater(expectedStateVersion = card.stateVersion),
                    REQ_ACTIVE_DEFER,
                ),
            )
        }

        val logLabel = card.draftWeight?.let {
            "Log ${formatWeight(it, card.weightUnit)} × ${card.draftReps}"
        } ?: "Log ${card.draftReps} reps"
        views.setTextViewText(R.id.btn_active_log, logLabel)
        views.setOnClickPendingIntent(
            R.id.btn_active_log,
            pendingAction(
                context,
                WorkoutAction.LogSet(expectedStateVersion = card.stateVersion),
                REQ_ACTIVE_LOG,
            ),
        )
    }

    private fun bindWeightPicker(
        context: Context,
        views: RemoteViews,
        state: AppState,
        card: WidgetCardState.ActiveSet,
    ) {
        showPanel(views, R.id.panel_weight_picker)
        views.setTextViewText(
            R.id.widget_weight_title,
            "${card.exerciseName} · Weight (${card.weightUnit.symbol})",
        )
        views.setTextViewText(
            R.id.widget_weight_value,
            card.draftWeight?.let { formatWeight(it, card.weightUnit) } ?: "Blank (reps only)",
        )
        views.setOnClickPendingIntent(
            R.id.btn_weight_done,
            pendingAction(
                context,
                WorkoutAction.ToggleWeightPicker(open = false, expectedStateVersion = card.stateVersion),
                REQ_WEIGHT_DONE,
            ),
        )

        val isKg = card.weightUnit == WeightUnit.KG
        val coarseBig = if (isKg) 10.0 else 25.0
        val coarseSmall = if (isKg) 5.0 else 10.0
        val fineBig = if (isKg) 2.5 else 5.0
        val fineSmall = if (isKg) 1.0 else 2.5

        bindWeightDeltaButton(context, views, R.id.btn_weight_coarse_minus_big, -coarseBig, card.stateVersion, REQ_WEIGHT_CM2)
        bindWeightDeltaButton(context, views, R.id.btn_weight_coarse_minus, -coarseSmall, card.stateVersion, REQ_WEIGHT_CM1)
        bindWeightDeltaButton(context, views, R.id.btn_weight_coarse_plus, coarseSmall, card.stateVersion, REQ_WEIGHT_CP1)
        bindWeightDeltaButton(context, views, R.id.btn_weight_coarse_plus_big, coarseBig, card.stateVersion, REQ_WEIGHT_CP2)

        bindWeightDeltaButton(context, views, R.id.btn_weight_fine_minus_half, -fineBig, card.stateVersion, REQ_WEIGHT_FM2)
        bindWeightDeltaButton(context, views, R.id.btn_weight_fine_minus, -fineSmall, card.stateVersion, REQ_WEIGHT_FM1)
        bindWeightDeltaButton(context, views, R.id.btn_weight_fine_plus, fineSmall, card.stateVersion, REQ_WEIGHT_FP1)
        bindWeightDeltaButton(context, views, R.id.btn_weight_fine_plus_half, fineBig, card.stateVersion, REQ_WEIGHT_FP2)

        val presets = if (isKg) listOf(20.0, 40.0, 60.0) else listOf(45.0, 95.0, 135.0)
        val hint = state.activeSession?.routineSnapshot?.findExercise(card.exerciseId)?.let {
            nextLoad(state.completedSessions, it, card.weightUnit)
        }
        bindPresetWeightButton(context, views, R.id.btn_weight_preset_1, hint?.weight ?: presets[0],
            card.weightUnit, card.stateVersion, REQ_WEIGHT_P1)
        if (hint != null) {
            val label = if (hint.increased) "Try" else "Last"
            views.setTextViewText(R.id.btn_weight_preset_1, "$label ${formatNumber(hint.weight)}")
        }
        bindPresetWeightButton(context, views, R.id.btn_weight_preset_2, presets[1], card.weightUnit, card.stateVersion, REQ_WEIGHT_P2)
        bindPresetWeightButton(context, views, R.id.btn_weight_preset_3, presets[2], card.weightUnit, card.stateVersion, REQ_WEIGHT_P3)

        views.setOnClickPendingIntent(
            R.id.btn_weight_clear,
            pendingAction(
                context,
                WorkoutAction.SetWeight(weight = null, expectedStateVersion = card.stateVersion),
                REQ_WEIGHT_CLEAR,
            ),
        )
    }

    private fun bindWeightDeltaButton(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        delta: Double,
        stateVersion: Long,
        requestCode: Int,
    ) {
        val sign = if (delta > 0) "+" else ""
        views.setTextViewText(viewId, "$sign${formatNumber(delta)}")
        views.setOnClickPendingIntent(
            viewId,
            pendingAction(
                context,
                WorkoutAction.AdjustWeight(delta = delta, expectedStateVersion = stateVersion),
                requestCode,
            ),
        )
    }

    private fun bindPresetWeightButton(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        weight: Double,
        unit: WeightUnit,
        stateVersion: Long,
        requestCode: Int,
    ) {
        views.setTextViewText(viewId, formatWeight(weight, unit))
        views.setOnClickPendingIntent(
            viewId,
            pendingAction(
                context,
                WorkoutAction.SetWeight(weight = weight, expectedStateVersion = stateVersion),
                requestCode,
            ),
        )
    }

    private fun bindResting(
        context: Context,
        views: RemoteViews,
        card: WidgetCardState.Resting,
        nowEpochMillis: Long,
        elapsedRealtimeMillis: Long,
    ) {
        showPanel(views, R.id.panel_rest)
        val remainingMs = (card.restEndEpochMillis - nowEpochMillis).coerceAtLeast(0L)
        views.setChronometerCountDown(R.id.widget_rest_chronometer, true)
        views.setChronometer(R.id.widget_rest_chronometer, elapsedRealtimeMillis + remainingMs, null, true)

        val savedText = card.savedWeight?.let {
            "Saved  ${formatWeight(it, card.savedWeightUnit ?: WeightUnit.KG)} × ${card.savedReps}"
        } ?: "Saved  ${card.savedReps} reps"
        views.setTextViewText(R.id.widget_rest_saved, savedText)
        views.setTextViewText(
            R.id.widget_rest_next,
            "Next   ${card.nextExerciseName} · Set ${card.nextSetNumber} of ${card.nextTotalSets}",
        )

        views.setOnClickPendingIntent(
            R.id.btn_rest_undo,
            pendingAction(
                context,
                WorkoutAction.Undo(expectedStateVersion = card.stateVersion),
                REQ_REST_UNDO,
            ),
        )
        views.setOnClickPendingIntent(
            R.id.btn_rest_plus30,
            pendingAction(
                context,
                WorkoutAction.ExtendRest(expectedStateVersion = card.stateVersion),
                REQ_REST_PLUS30,
            ),
        )
        views.setOnClickPendingIntent(
            R.id.btn_rest_end,
            pendingAction(
                context,
                WorkoutAction.EndRest(expectedStateVersion = card.stateVersion),
                REQ_REST_END,
            ),
        )
    }

    private fun bindNextExercise(
        context: Context,
        views: RemoteViews,
        state: AppState,
        card: WidgetCardState.NextExercise,
        nowEpochMillis: Long,
        elapsedRealtimeMillis: Long,
    ) {
        showPanel(views, R.id.panel_next_exercise)
        views.setTextViewText(
            R.id.widget_next_header,
            "NEXT EXERCISE · ${card.nextExercisePosition} OF ${card.totalExercises}",
        )
        val setupMs = (nowEpochMillis - card.transitionStartEpochMillis).coerceAtLeast(0L)
        views.setChronometerCountDown(R.id.widget_next_setup_chronometer, false)
        views.setChronometer(R.id.widget_next_setup_chronometer, elapsedRealtimeMillis - setupMs, null, true)

        views.setTextViewText(R.id.widget_next_exercise_title, card.nextExerciseName)
        views.setTextViewText(
            R.id.widget_next_exercise_detail,
            "${card.nextTotalSets} sets × ${card.nextTargetReps} reps",
        )
        val lastText = if (card.lastReps != null) {
            val weight = card.lastWeight
            if (weight != null) {
                "Last time  ${formatWeight(weight, card.lastWeightUnit ?: card.weightUnit)} × ${card.lastReps}"
            } else {
                "Last time  ${card.lastReps} reps"
            }
        } else {
            "First time"
        }
        views.setTextViewText(R.id.widget_next_exercise_last, lastText)

        views.setOnClickPendingIntent(
            R.id.btn_next_undo,
            pendingAction(
                context,
                WorkoutAction.Undo(expectedStateVersion = card.stateVersion),
                REQ_NEXT_UNDO,
            ),
        )
        val remainingExercises = state.activeSession?.exerciseStates?.count {
            it.status == ExerciseProgressStatus.PENDING || it.status == ExerciseProgressStatus.IN_PROGRESS
        } ?: 2
        if (remainingExercises <= 1) {
            views.setTextViewText(R.id.btn_next_defer, "Finish early")
            views.setOnClickPendingIntent(
                R.id.btn_next_defer,
                pendingAction(
                    context,
                    WorkoutAction.FinishEarly(expectedStateVersion = card.stateVersion),
                    REQ_NEXT_DEFER,
                ),
            )
        } else {
            views.setTextViewText(R.id.btn_next_defer, "Do later")
            views.setOnClickPendingIntent(
                R.id.btn_next_defer,
                pendingAction(
                    context,
                    WorkoutAction.DoLater(expectedStateVersion = card.stateVersion),
                    REQ_NEXT_DEFER,
                ),
            )
        }
        views.setOnClickPendingIntent(
            R.id.btn_next_start,
            pendingAction(
                context,
                WorkoutAction.BeginNextExercise(expectedStateVersion = card.stateVersion),
                REQ_NEXT_START,
            ),
        )
    }

    private fun bindSummary(
        context: Context,
        views: RemoteViews,
        card: WidgetCardState.Summary,
    ) {
        showPanel(views, R.id.panel_summary)
        views.setTextViewText(
            R.id.widget_summary_title,
            "${card.routineName.uppercase(Locale.US)} COMPLETE",
        )
        views.setTextViewText(R.id.widget_summary_elapsed, formatDuration(card.elapsedSeconds))
        views.setTextViewText(
            R.id.widget_summary_counts,
            "${card.completedExercises} of ${card.totalExercises} exercises · ${card.completedSets} sets",
        )
        if (card.skippedExerciseNames.isNotEmpty()) {
            views.setViewVisibility(R.id.widget_summary_skipped, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_summary_skipped,
                "Skipped: ${card.skippedExerciseNames.joinToString(", ")}",
            )
        } else {
            views.setViewVisibility(R.id.widget_summary_skipped, View.GONE)
        }
        val nextText = card.nextWorkout?.let {
            "Next   ${it.routineName} on ${formatDayName(it.dayOfWeek)}"
        } ?: "Schedule complete"
        views.setTextViewText(R.id.widget_summary_next, nextText)

        views.setOnClickPendingIntent(
            R.id.btn_summary_undo,
            pendingAction(
                context,
                WorkoutAction.Undo(expectedStateVersion = card.stateVersion),
                REQ_SUMMARY_UNDO,
            ),
        )
        views.setOnClickPendingIntent(
            R.id.btn_summary_finish,
            pendingAction(
                context,
                WorkoutAction.FinishSession(expectedStateVersion = card.stateVersion),
                REQ_SUMMARY_FINISH,
            ),
        )
    }

    private fun showPanel(views: RemoteViews, visibleId: Int) {
        for (panelId in allPanelIds) {
            views.setViewVisibility(panelId, if (panelId == visibleId) View.VISIBLE else View.GONE)
        }
    }

    private fun pendingAction(context: Context, action: WorkoutAction, requestCode: Int) =
        WorkoutActionIntentCodec.createPendingIntent(context, action, requestCode)

    private fun formatDayName(dayOfWeek: DayOfWeek): String =
        dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)

    private fun formatWeight(weight: Double, unit: WeightUnit): String =
        "${formatNumber(weight)} ${unit.symbol}"

    private fun formatNumber(value: Double): String {
        val roundedLong = value.toLong()
        return if (value == roundedLong.toDouble()) {
            roundedLong.toString()
        } else {
            String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun formatDuration(totalSeconds: Long): String {
        val clamped = totalSeconds.coerceAtLeast(0L)
        val minutes = clamped / 60L
        val seconds = clamped % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    private data class PreviewRowIds(
        val rowId: Int,
        val nameId: Int,
        val metaId: Int,
        val skipBtnId: Int,
    )

    private const val REQ_TODAY_START = 101
    private const val REQ_TODAY_PREVIEW = 102
    private const val REQ_TODAY_MISSED = 103
    private const val REQ_TODAY_TITLE_PREVIEW = 104
    private const val REQ_PREVIEW_BACK = 200
    private const val REQ_PREVIEW_SKIP_BASE = 210
    private const val REQ_ACTIVE_WEIGHT = 301
    private const val REQ_ACTIVE_REPS_MINUS = 302
    private const val REQ_ACTIVE_REPS_PLUS = 303
    private const val REQ_ACTIVE_DEFER = 304
    private const val REQ_ACTIVE_LOG = 305
    private const val REQ_WEIGHT_DONE = 400
    private const val REQ_WEIGHT_CM2 = 401
    private const val REQ_WEIGHT_CM1 = 402
    private const val REQ_WEIGHT_CP1 = 403
    private const val REQ_WEIGHT_CP2 = 404
    private const val REQ_WEIGHT_FM2 = 405
    private const val REQ_WEIGHT_FM1 = 406
    private const val REQ_WEIGHT_FP1 = 407
    private const val REQ_WEIGHT_FP2 = 408
    private const val REQ_WEIGHT_P1 = 411
    private const val REQ_WEIGHT_P2 = 412
    private const val REQ_WEIGHT_P3 = 413
    private const val REQ_WEIGHT_CLEAR = 414
    private const val REQ_REST_UNDO = 501
    private const val REQ_REST_PLUS30 = 502
    private const val REQ_REST_END = 503
    private const val REQ_NEXT_UNDO = 601
    private const val REQ_NEXT_DEFER = 602
    private const val REQ_NEXT_START = 603
    private const val REQ_SUMMARY_UNDO = 701
    private const val REQ_SUMMARY_FINISH = 702
}
