package com.gymwidget.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymwidget.app.R
import com.gymwidget.app.data.AlertPreferencesStore
import com.gymwidget.app.data.AndroidWorkoutCoordinator
import com.gymwidget.app.ui.theme.CodeInputStyle
import com.gymwidget.app.ui.theme.EyebrowStyle
import com.gymwidget.app.ui.theme.GymColors
import com.gymwidget.app.ui.theme.GymWidgetTheme
import com.gymwidget.app.ui.theme.TabularBodyStyle
import com.gymwidget.app.ui.theme.TabularMetricStyle
import com.gymwidget.app.widget.WidgetStyle
import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.engine.RestTimerMath
import com.gymwidget.core.engine.WorkoutAction
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.Session
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.WeightUnit
import com.gymwidget.core.storage.BackupCodec
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

enum class WidgetPinOutcome {
    REQUESTED,
    UNSUPPORTED,
}

private enum class CompanionTab(val label: String, val tag: String, val icon: Int) {
    SETUP("Home", "tab_setup", R.drawable.ic_home),
    PLAN("Plan", "tab_plan", R.drawable.ic_plan),
    HISTORY("History", "tab_history", R.drawable.ic_history),
    BACKUP("Backup", "tab_backup", R.drawable.ic_backup),
}

@Composable
fun GymCompanionApp(
    coordinator: AndroidWorkoutCoordinator,
    alertPreferencesStore: AlertPreferencesStore,
    onRequestPinWidget: () -> WidgetPinOutcome = { WidgetPinOutcome.UNSUPPORTED },
    onLaunchExportBackup: () -> Unit = {},
    onLaunchImportBackup: () -> Unit = {},
    onLaunchImportPlan: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    externalBackupMessage: String? = null,
    onClearExternalBackupMessage: () -> Unit = {},
    externalPlanMessage: String? = null,
    onClearExternalPlanMessage: () -> Unit = {},
    refreshRevision: Int = 0,
    showGuide: Boolean = false,
    onGuideFinished: () -> Unit = {},
) {
    var appState by remember { mutableStateOf(coordinator.currentState()) }
    var alertPrefs by remember { mutableStateOf(alertPreferencesStore.load()) }
    var activeTab by rememberSaveable { mutableStateOf(CompanionTab.SETUP) }
    var pinStatus by remember { mutableStateOf<String?>(null) }

    val refreshState = {
        appState = coordinator.currentState()
    }

    val context = LocalContext.current
    var widgetStyle by remember { mutableStateOf(WidgetStyle.read(context)) }
    var guiding by rememberSaveable { mutableStateOf(showGuide) }
    LaunchedEffect(refreshRevision, externalPlanMessage, externalBackupMessage) { refreshState() }

    GymWidgetTheme {
        if (guiding) {
            SetupGuide(
                initial = widgetStyle,
                onSkip = { guiding = false; onGuideFinished() },
                onApply = { unit, day, style ->
                    widgetStyle = style
                    style.save(context)
                    appState = coordinator.updateAppState { current ->
                        if (current != StarterCatalog.initialAppState()) current else {
                            val rotated = StarterCatalog.defaultSchedule.weeklyPlan.mapKeys { (key, _) ->
                                key.plus(day.value.toLong() - 1)
                            }
                            current.copy(schedule = current.schedule.copy(weightUnit = unit, startingDay = day, weeklyPlan = rotated))
                        }
                    }
                },
                onPin = onRequestPinWidget,
                onDone = { plan ->
                    guiding = false
                    onGuideFinished()
                    if (plan) activeTab = CompanionTab.PLAN
                },
            )
            return@GymWidgetTheme
        }
        Scaffold(
            containerColor = GymColors.Canvas,
            topBar = {
                CompanionTopBar(activeTab, coordinator.currentDate())
            },
            bottomBar = {
                CompanionBottomBar(
                    activeTab = activeTab,
                    onSelectTab = { activeTab = it },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                appState.activeSession?.takeIf { it.status.isOngoing }?.let { activeSession ->
                    BoxWithConstraints {
                        ActiveRecoveryCard(
                            session = activeSession,
                            modifier = Modifier.heightIn(max = maxHeight * .48f),
                            onRefreshWidget = {
                                coordinator.refreshSurfaces()
                                refreshState()
                            },
                            onFinishEarly = {
                                coordinator.dispatch(WorkoutAction.FinishEarly())
                                refreshState()
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                when (activeTab) {
                    CompanionTab.SETUP -> SetupTab(
                        state = appState,
                        todayDayOfWeek = coordinator.currentDate().dayOfWeek,
                        alertVibrate = alertPrefs.vibrateOnRestEnd,
                        alertNotify = alertPrefs.notifyOnRestEnd,
                        pinStatus = pinStatus,
                        widgetStyle = widgetStyle,
                        onStyle = {
                            widgetStyle = it
                            it.save(context)
                            coordinator.refreshSurfaces()
                        },
                        onPinWidget = {
                            pinStatus = when (onRequestPinWidget()) {
                                WidgetPinOutcome.REQUESTED -> "Widget pin dialog opened."
                                WidgetPinOutcome.UNSUPPORTED ->
                                    "Long-press home screen → Widgets → Gym Workout Widget."
                            }
                        },
                        onSelectUnit = { unit ->
                            appState = coordinator.updateAppState { current ->
                                current.copy(schedule = current.schedule.copy(weightUnit = unit))
                            }
                        },
                        onSelectStartingDay = { day ->
                            appState = coordinator.updateAppState { current ->
                                current.copy(schedule = current.schedule.copy(startingDay = day))
                            }
                        },
                        onToggleVibrate = {
                            val next = alertPrefs.copy(vibrateOnRestEnd = !alertPrefs.vibrateOnRestEnd)
                            alertPreferencesStore.save(next)
                            alertPrefs = next
                        },
                        onToggleNotify = {
                            val nextNotify = !alertPrefs.notifyOnRestEnd
                            val next = alertPrefs.copy(notifyOnRestEnd = nextNotify)
                            alertPreferencesStore.save(next)
                            alertPrefs = next
                            if (nextNotify) {
                                onRequestNotificationPermission()
                            }
                        },
                    )

                    CompanionTab.PLAN -> PlanTab(
                        state = appState,
                        externalPlanMessage = externalPlanMessage,
                        onLaunchImportPlan = onLaunchImportPlan,
                        onApplyState = { next ->
                            appState = coordinator.updateAppState { next }
                        },
                        onClearExternalPlanMessage = onClearExternalPlanMessage,
                    )

                    CompanionTab.HISTORY -> Progress(appState, coordinator.currentDate(), coordinator.currentZone())

                    CompanionTab.BACKUP -> BackupTab(
                        state = appState,
                        externalBackupMessage = externalBackupMessage,
                        onLaunchExportBackup = onLaunchExportBackup,
                        onLaunchImportBackup = onLaunchImportBackup,
                        onRestoreFromJson = { json ->
                            onClearExternalBackupMessage()
                            val restored = BackupCodec.restoreState(json)
                            appState = coordinator.updateAppState { restored }
                            restored
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompanionTopBar(tab: CompanionTab, date: LocalDate) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_barbell), null, Modifier.size(30.dp).rotate(-28f), tint = GymColors.Accent)
        Text(
            when (tab) {
                CompanionTab.SETUP -> "Gym Widget"
                CompanionTab.PLAN -> "Training plan"
                CompanionTab.HISTORY -> "History"
                CompanionTab.BACKUP -> "Backup"
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)), style = TabularBodyStyle)
    }
}

@Composable
private fun CompanionBottomBar(activeTab: CompanionTab, onSelectTab: (CompanionTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(GymColors.Surface).navigationBarsPadding()
            .selectableGroup().testTag("bottom_nav_bar"),
    ) {
        CompanionTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val tint = if (selected) GymColors.Accent else GymColors.Muted
            Column(
                modifier = Modifier.weight(1f).testTag(tab.tag)
                    .selectable(selected, role = Role.Tab) { onSelectTab(tab) }
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(painterResource(tab.icon), null, Modifier.size(23.dp), tint = tint)
                Text(tab.label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ActiveRecoveryCard(
    session: Session,
    onRefreshWidget: () -> Unit,
    onFinishEarly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("card_active_recovery"),
        color = GymColors.RestSurface,
        border = BorderStroke(1.dp, GymColors.Rest),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ACTIVE SESSION",
                    style = EyebrowStyle.copy(color = GymColors.Rest),
                )
                Text(
                    text = "${session.setLogs.size} sets logged",
                    style = TabularBodyStyle.copy(color = GymColors.Rest, fontSize = 13.sp),
                )
            }
            Text(
                text = "${session.routineSnapshot.name} · ${session.scheduledDate}",
                style = MaterialTheme.typography.titleSmall,
                color = GymColors.Ink,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    onClick = onRefreshWidget,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, GymColors.BorderStrong),
                ) {
                    Text("Refresh Widget", fontSize = 13.sp, color = GymColors.Ink)
                }
                Button(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    onClick = onFinishEarly,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GymColors.Rest,
                        contentColor = GymColors.Canvas,
                    ),
                ) {
                    Text("Finish Early (Save Partial)", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SetupTab(
    state: AppState,
    todayDayOfWeek: DayOfWeek,
    alertVibrate: Boolean,
    alertNotify: Boolean,
    pinStatus: String?,
    widgetStyle: WidgetStyle,
    onStyle: (WidgetStyle) -> Unit,
    onPinWidget: () -> Unit,
    onSelectUnit: (WeightUnit) -> Unit,
    onSelectStartingDay: (DayOfWeek) -> Unit,
    onToggleVibrate: () -> Unit,
    onToggleNotify: () -> Unit,
) {
    val today = todayDayOfWeek
    val todayRoutine = state.routineForDay(today)

    val schedule = DayOfWeek.entries.mapNotNull { day ->
        state.routineForDay(day)?.let { day to it }
    }
    val highlight = if (todayRoutine == null) GymColors.Rest else GymColors.Accent
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("today_workout_banner"),
            shape = MaterialTheme.shapes.large,
            color = highlight,
            contentColor = GymColors.Canvas,
        ) {
            Box {
                WorkoutArt(Modifier.align(Alignment.TopEnd).widthIn(max = 320.dp).fillMaxWidth(.42f).aspectRatio(1f))
                Column(Modifier.padding(18.dp)) {
                    Text("TODAY  /  ${today.name}", style = EyebrowStyle, color = GymColors.Canvas)
                    Text(
                        todayRoutine?.name ?: "Rest day",
                        Modifier.fillMaxWidth(.57f).padding(vertical = 4.dp),
                        fontWeight = FontWeight.Black, fontSize = 38.sp, lineHeight = 40.sp,
                        letterSpacing = (-1.4).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        todayRoutine?.let { "${it.exercises.size} exercises  ·  ${it.exercises.sumOf { ex -> ex.targetSets }} sets" }
                            ?: "Time to recover",
                        modifier = Modifier.fillMaxWidth(.57f),
                        style = TabularBodyStyle, color = GymColors.Canvas,
                    )
                    Button(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = onPinWidget,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GymColors.Canvas, contentColor = GymColors.Ink),
                    ) {
                        Icon(painterResource(R.drawable.ic_add), null, Modifier.size(18.dp), tint = highlight)
                        Spacer(Modifier.width(8.dp))
                        Text("Add Home-Screen Widget", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (pinStatus != null) Text(pinStatus, style = TabularBodyStyle)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Weekly split", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (state.weeklyRoutines.isEmpty()) "Starter PPL" else "Custom plan", style = TabularBodyStyle)
        }
        Surface(shape = MaterialTheme.shapes.medium, color = GymColors.Surface) {
            Column {
                schedule.forEachIndexed { index, (day, routine) ->
                    if (index > 0) HorizontalDivider(color = GymColors.Border)
                    var expanded by remember(day, routine) { mutableStateOf(false) }
                    val dayColor = if (day == today) GymColors.Accent else GymColors.Muted
                    Column(
                        Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Collapse" else "Show exercises") {
                            expanded = !expanded
                        }.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                Modifier.size(46.dp).background(dayColor.copy(alpha = .10f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(day.getDisplayName(TextStyle.SHORT, Locale.US), color = dayColor,
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("${routine.name} · ${routine.exercises.size} exercises",
                                    fontWeight = FontWeight.Bold, color = GymColors.Ink, fontSize = 15.sp)
                                if (!expanded) {
                                    Text(routine.exercises.joinToString(", ") { it.name }, style = TabularBodyStyle,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Icon(painterResource(R.drawable.ic_chevron), null,
                                Modifier.size(20.dp).rotate(if (expanded) 180f else 0f), tint = GymColors.Muted)
                        }
                        if (expanded) {
                            if (routine.description.isNotBlank()) Text(routine.description, style = TabularBodyStyle)
                            routine.exercises.forEach { exercise ->
                                Row {
                                    Text(exercise.name, Modifier.weight(1f), style = TabularBodyStyle, color = GymColors.Ink)
                                    Text("${exercise.targetSets} × ${exercise.targetReps}", style = TabularBodyStyle)
                                }
                            }
                        }
                    }
                }
            }
        }

        StylePicker(widgetStyle, onStyle)
        Text("Preferences", style = MaterialTheme.typography.titleMedium)
        Surface(shape = MaterialTheme.shapes.medium, color = GymColors.Surface) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Weight unit", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    WeightUnit.entries.forEach { unit ->
                        ChoiceChip(unit.symbol, state.schedule.weightUnit == unit, "unit_${unit.symbol}") {
                            onSelectUnit(unit)
                        }
                    }
                }
                HorizontalDivider(color = GymColors.Border)
                Text("First day of the week", fontWeight = FontWeight.Medium)
                WeekSelector(state.schedule.startingDay, "start_day", onSelectStartingDay)
                HorizontalDivider(color = GymColors.Border)
                AlertRow("Vibrate after rest", "toggle_vibrate", alertVibrate, onToggleVibrate)
                AlertRow("Rest notifications", "toggle_notify", alertNotify, onToggleNotify)
            }
        }
    }
}

@Composable
private fun AlertRow(label: String, tag: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
            .toggleable(checked, role = Role.Switch) { onToggle() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            uncheckedThumbColor = GymColors.Muted, uncheckedTrackColor = GymColors.SurfaceRecessed,
        ))
    }
}

@Composable
internal fun HistoryTab(
    sessions: List<Session>,
    defaultUnit: WeightUnit,
    zone: ZoneId,
) {
    val totalSets = sessions.sumOf { it.setLogs.size }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Tabular KPI strip
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("history_metrics_strip"),
            color = GymColors.Surface,
            border = BorderStroke(1.dp, GymColors.Border),
            shape = MaterialTheme.shapes.medium,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(vertical = 22.dp),
            ) {
                MetricCell(label = "SESSIONS", value = "${sessions.size}", modifier = Modifier.weight(1f))
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(GymColors.Border))
                MetricCell(label = "SETS", value = "$totalSets", modifier = Modifier.weight(1f))
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(GymColors.Border))
                MetricCell(
                    label = "UNIT",
                    value = defaultUnit.symbol.uppercase(Locale.US),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (sessions.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(painterResource(R.drawable.ic_history), null, Modifier.size(48.dp), tint = GymColors.Accent)
                Text("Your first workout", style = MaterialTheme.typography.titleMedium)
                Text(
                    textAlign = TextAlign.Center,
                    text = "No completed sessions yet. Start a workout from the home-screen widget.",
                    fontSize = 14.sp,
                    color = GymColors.Muted,
                )
            }
            return@Column
        }

        sessions.asReversed().forEach { session ->
            val finishedAt = session.finishedAtEpochMillis ?: session.startedAtEpochMillis
            val elapsedSec = RestTimerMath.elapsedSeconds(session.startedAtEpochMillis, finishedAt)
            val isPartial = session.status == SessionStatus.PARTIAL
            val badgeText = if (isPartial) "PARTIAL" else "DONE"
            val badgeColor = if (isPartial) GymColors.Rest else GymColors.Success
            Surface(
                color = GymColors.Surface,
                border = BorderStroke(1.dp, GymColors.Border),
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${session.routineSnapshot.name}\n${Instant.ofEpochMilli(session.startedAtEpochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))}",
                            modifier = Modifier.weight(1f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = GymColors.Ink,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatDuration(elapsedSec),
                                style = TabularBodyStyle.copy(fontSize = 13.sp, color = GymColors.Ink),
                            )
                            Text(
                                text = badgeText,
                                style = EyebrowStyle.copy(fontSize = 11.sp, color = badgeColor),
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = GymColors.Border)
                    session.setLogs.forEach { log ->
                        val weightPart = log.weight?.let { w ->
                            val unit = log.weightUnit ?: defaultUnit
                            "${formatWeightNum(w)} ${unit.symbol} × "
                        }.orEmpty()
                        val display = if (log.weight != null) "$weightPart${log.actualReps}" else "${log.actualReps} reps"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                modifier = Modifier.weight(1f),
                                text = "${log.exerciseName} #${log.setNumber}",
                                fontSize = 14.sp,
                                color = GymColors.Muted,
                            )
                            Text(
                                text = display,
                                style = TabularBodyStyle.copy(fontSize = 14.sp, color = GymColors.Ink),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = value, style = TabularMetricStyle, color = GymColors.Accent)
        Text(text = label, style = EyebrowStyle.copy(fontSize = 11.sp))
    }
}

@Composable
private fun BackupTab(
    state: AppState,
    externalBackupMessage: String?,
    onLaunchExportBackup: () -> Unit,
    onLaunchImportBackup: () -> Unit,
    onRestoreFromJson: (String) -> AppState,
) {
    var jsonText by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf<String?>(null) }
    val statusToShow = localStatus ?: externalBackupMessage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            color = GymColors.Surface,
            border = BorderStroke(1.dp, GymColors.Border),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Backup file", style = MaterialTheme.typography.titleMedium)
                Text("Save your plan and history to a file. Restoring a backup replaces the data on this device.", style = TabularBodyStyle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { localStatus = null; onLaunchExportBackup() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Save JSON file", fontSize = 14.sp, color = GymColors.Ink)
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = { localStatus = null; onLaunchImportBackup() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Open JSON file", fontSize = 14.sp, color = GymColors.Ink)
                    }
                }
            }
        }

        if (statusToShow != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_status_message"),
                color = GymColors.SurfaceRecessed,
                border = BorderStroke(1.dp, GymColors.BorderStrong),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = statusToShow,
                    modifier = Modifier.padding(16.dp),
                    fontSize = 14.sp,
                    color = GymColors.Ink,
                )
            }
        }

        Surface(
            color = GymColors.Surface,
            border = BorderStroke(1.dp, GymColors.Border),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Backup text", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            jsonText = BackupCodec.exportJson(state, System.currentTimeMillis())
                            localStatus = "Exported ${state.completedSessions.size} sessions to JSON."
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_generate_backup_json"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GymColors.SurfaceRecessed,
                            contentColor = GymColors.Ink,
                        ),
                    ) {
                        Text("Export", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            runCatching { onRestoreFromJson(jsonText) }
                                .onSuccess { restored ->
                                    localStatus =
                                        "Restored ${restored.completedSessions.size} sessions (${restored.schedule.weightUnit.symbol})."
                                }
                                .onFailure { err ->
                                    localStatus = "Restore failed: ${err.message ?: "invalid backup JSON"}"
                                }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_restore_json"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GymColors.Accent,
                            contentColor = GymColors.OnAccent,
                        ),
                    ) {
                        Text("Restore", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = {
                            jsonText = ""
                            localStatus = null
                        },
                        modifier = Modifier.testTag("btn_clear_backup_input"),
                    ) {
                        Text("Clear", fontSize = 13.sp, color = GymColors.Muted)
                    }
                }

                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .testTag("backup_json_input"),
                    textStyle = CodeInputStyle,
                    label = { Text("Portable backup JSON", fontSize = 13.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GymColors.Accent,
                        unfocusedBorderColor = GymColors.BorderStrong,
                        focusedLabelColor = GymColors.Accent,
                        unfocusedLabelColor = GymColors.Muted,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun WeekSelector(
    selectedDay: DayOfWeek,
    tagPrefix: String,
    onSelect: (DayOfWeek) -> Unit,
    workoutName: ((DayOfWeek) -> String?)? = null,
) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DayOfWeek.entries.forEach { day ->
            val selected = day == selectedDay
            val workout = workoutName?.invoke(day)
            val name = day.getDisplayName(TextStyle.FULL, Locale.US)
            Column(
                Modifier.weight(1f)
                    .background(if (selected) GymColors.Accent else GymColors.SurfaceRecessed, MaterialTheme.shapes.small)
                    .testTag("${tagPrefix}_${day.name}")
                    .semantics {
                        contentDescription = if (workoutName == null) name else "$name, ${workout ?: "Rest"}"
                    }
                    .selectable(selected, role = Role.RadioButton) { onSelect(day) }
                    .heightIn(min = 48.dp).padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                Text(name.take(2), color = if (selected) GymColors.Canvas else GymColors.Ink,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (workoutName != null) {
                    val dotColor = if (selected) GymColors.Canvas else GymColors.Accent
                    Box(Modifier.size(6.dp).background(if (workout != null) dotColor else dotColor.copy(alpha = .18f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .testTag(tag)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) GymColors.Accent else GymColors.SurfaceRecessed,
        border = if (selected) null else BorderStroke(1.dp, GymColors.Border),
    ) {
        Text(
            text = label.uppercase(Locale.US),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = if (selected) GymColors.Canvas else GymColors.Muted,
        )
    }
}

private fun formatWeightNum(value: Double): String {
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) {
        asLong.toString()
    } else {
        String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val clamped = totalSeconds.coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d", clamped / 60L, clamped % 60L)
}
