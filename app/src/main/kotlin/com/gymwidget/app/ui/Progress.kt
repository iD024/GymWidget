package com.gymwidget.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymwidget.app.ui.theme.*
import com.gymwidget.core.model.AppState
import com.gymwidget.core.progress.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun Options(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(GymColors.SurfaceRecessed, MaterialTheme.shapes.medium).padding(4.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Box(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                    .background(if (active) GymColors.Accent else GymColors.SurfaceRecessed)
                    .selectable(active, role = Role.Tab) { onSelect(i) }
                    .heightIn(min = 44.dp).padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (active) GymColors.Canvas else GymColors.Muted,
                    fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(GymColors.Surface, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun Progress(state: AppState, today: LocalDate, zone: ZoneId) {
    var tab by remember { mutableIntStateOf(0) }
    val schedule = state.schedule
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Options(listOf("Log", "Trends", "Calendar"), tab) { tab = it }
        if (tab == 0) {
            HistoryTab(state.completedSessions, schedule.weightUnit, zone)
        } else {
            val report = remember(state.completedSessions, schedule, today, zone) {
                TrainingReport(state.completedSessions, today, schedule.weightUnit, schedule.startingDay, zone)
            }
            key(tab) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (tab == 1) Trends(state, report) else Calendar(state, report)
                }
            }
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private fun number(value: Double) = String.format(Locale.US, "%,.1f", value).removeSuffix(".0")

@Composable
private fun Chart(points: List<Measurement>, unit: String, title: String) {
    var selected by remember(points) { mutableStateOf(points.last()) }
    val high = points.maxOf { it.value }.coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        points.forEachIndexed { index, point ->
            val color = if (point == selected) GymColors.Accent else GymColors.Rest
            Column(Modifier.weight(1f).testTag("${title}_$index")
                .selectable(selected == point) { selected = point }.semantics {
                contentDescription = "${point.date}, ${number(point.value)} $unit"
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(72.dp).fillMaxWidth(.65f), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().height((70 * point.value / high).toFloat().dp + 2.dp)
                        .background(if (point.value == 0.0) GymColors.BorderStrong else color, MaterialTheme.shapes.small))
                }
                Text(point.date.format(shortDate), fontSize = 11.sp, color = GymColors.Muted)
            }
        }
    }
    Text("${selected.date.format(shortDate)}  ·  ${number(selected.value)} $unit", color = GymColors.Rest)
}

@Composable
private fun Trends(state: AppState, report: TrainingReport) {
    val symbol = report.unit.symbol
    Panel {
        Text("Weekly volume", style = MaterialTheme.typography.titleMedium)
        Text("${number(report.volume.last().value)} $symbol", style = TabularMetricStyle, color = GymColors.Accent)
        Chart(report.volume, symbol, "volume")
        Text("Weight × reps. Tap a week to compare.", style = TabularBodyStyle)
    }
    if (report.lifts.isEmpty()) {
        Panel { Text("Log a set and finish a workout to see your personal records.", style = TabularBodyStyle) }
        return
    }
    var selected by remember(report) { mutableStateOf(report.lifts.first()) }
    var open by remember { mutableStateOf(false) }
    Panel {
        Text("Personal records", style = MaterialTheme.typography.titleMedium)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("lift_picker")) {
                Text("${selected.name}  ▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                report.lifts.forEach { lift ->
                    DropdownMenuItem(text = { Text(lift.name) }, onClick = { selected = lift; open = false })
                }
            }
        }
        Text("Most reps in one set   ${selected.bestReps}", style = TabularBodyStyle)
        selected.record?.let { peak ->
            Text("${number(peak)} $symbol", style = TabularMetricStyle)
            Text("Heaviest set per training day", style = TabularBodyStyle)
            Chart(selected.peaks.takeLast(6), symbol, "strength")
        } ?: Text("Log weight to track your heaviest set.", style = TabularBodyStyle)
        val spec = (0L..6L).flatMap { state.routineForDay(report.today.plusDays(it).dayOfWeek)?.exercises.orEmpty() }
            .firstOrNull { it.name.trim().equals(selected.name.trim(), ignoreCase = true) }
        spec?.let { nextLoad(state.completedSessions, it, report.unit) }?.let { hint ->
            HorizontalDivider(color = GymColors.Border)
            Text("Next time   ${number(hint.weight)} $symbol", color = GymColors.Accent, fontWeight = FontWeight.Bold)
            Text(if (hint.increased) "You met every target at the same weight. The higher preset is optional."
                else "Repeat the last weight until you meet every set and rep target in a full session.",
                style = TabularBodyStyle)
        }
    }
}

@Composable
private fun Calendar(state: AppState, report: TrainingReport) {
    var chosen by remember(report.today) { mutableStateOf(report.today) }
    val month = YearMonth.from(chosen)
    val start = state.schedule.startingDay
    val leading = (month.atDay(1).dayOfWeek.value - start.value + 7) % 7
    Panel {
        Text(when (report.streak) {
            0 -> "Start a weekly streak"
            1 -> "1 active week"
            else -> "${report.streak} active weeks in a row"
        }, style = MaterialTheme.typography.titleMedium)
        Text("A week counts when you save at least one set.", style = TabularBodyStyle)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { chosen = month.minusMonths(1).atDay(1) }, Modifier.testTag("previous_month").semantics { contentDescription = "Previous month" }) { Text("‹", fontSize = 26.sp) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(chosen.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)), fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { chosen = month.plusMonths(1).atDay(1) }, Modifier.testTag("next_month").semantics { contentDescription = "Next month" }) { Text("›", fontSize = 26.sp) }
        }
        Row {
            repeat(7) { offset ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(start.plus(offset.toLong()).name.take(2), style = EyebrowStyle)
                }
            }
        }
        repeat((leading + month.lengthOfMonth() + 6) / 7) { week ->
            Row {
                repeat(7) { column ->
                    val day = week * 7 + column - leading + 1
                    if (day !in 1..month.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val date = month.atDay(day)
                        val trained = date in report.calendar
                        val selected = date == chosen
                        Box(Modifier.weight(1f).height(40.dp).clip(CircleShape)
                            .background(when {
                                selected -> GymColors.Accent
                                trained -> GymColors.RestSurface
                                else -> GymColors.Surface
                            }).testTag("date_$date").semantics {
                                contentDescription = if (trained) "$date, trained" else date.toString()
                            }.selectable(selected) { chosen = date }, contentAlignment = Alignment.Center) {
                            if (trained) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp)
                                .background(if (selected) GymColors.Canvas else GymColors.Rest, CircleShape))
                            Text("$day", color = when {
                                selected -> GymColors.Canvas
                                trained -> GymColors.Rest
                                else -> GymColors.Muted
                            }, fontWeight = if (trained) FontWeight.Black else FontWeight.Normal)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dots mark training days", Modifier.weight(1f), style = TabularBodyStyle, color = GymColors.Rest)
            TextButton(onClick = { chosen = report.today }) { Text("Today") }
        }
    }
    Panel {
        Text(chosen.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)), style = MaterialTheme.typography.titleMedium)
        val entries = report.calendar[chosen].orEmpty()
        if (entries.isEmpty()) {
            val plan = state.routineForDay(chosen.dayOfWeek)
            Text(when {
                chosen < report.today -> "No sets logged"
                plan == null -> "Rest day"
                else -> "Planned · ${plan.name}"
            }, style = TabularBodyStyle)
        }
        entries.forEach { session ->
            Text("${session.routineSnapshot.name} · ${session.setLogs.size} sets", color = GymColors.Accent)
            session.setLogs.groupBy { it.exerciseName }.forEach { (name, logs) ->
                Text("$name · ${logs.sumOf { it.actualReps }} reps", style = TabularBodyStyle)
            }
        }
    }
}
