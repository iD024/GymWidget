package com.gymwidget.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymwidget.app.ui.theme.*
import com.gymwidget.app.widget.Accent
import com.gymwidget.app.widget.Detail
import com.gymwidget.app.widget.WidgetStyle
import com.gymwidget.core.model.WeightUnit
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun StylePicker(style: WidgetStyle, change: (WidgetStyle) -> Unit) {
    val accent = Color(style.accent.color)
    Panel {
        Text("Widget layout", style = MaterialTheme.typography.titleMedium)
        Options(Detail.entries.map { it.name }, style.detail.ordinal) { change(style.copy(detail = Detail.entries[it])) }
        Text(when (style.detail) {
            Detail.Compact -> "Just the essentials, with tighter spacing."
            Detail.Standard -> "Show the first exercise and your last set."
            Detail.Expanded -> "Show the routine list and planned rest between sets."
        }, style = TabularBodyStyle)
        Text("Accent", style = EyebrowStyle)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Accent.entries.forEach { choice ->
                val selected = choice == style.accent
                Button(
                    onClick = { change(style.copy(accent = choice)) },
                    modifier = Modifier.weight(1f).testTag("accent_${choice.name}"),
                    contentPadding = PaddingValues(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) accent else GymColors.SurfaceRecessed,
                        contentColor = if (selected) GymColors.Canvas else Color(choice.color),
                    ),
                ) { Text(choice.name, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
internal fun SetupGuide(
    initial: WidgetStyle,
    onSkip: () -> Unit,
    onApply: (WeightUnit, DayOfWeek, WidgetStyle) -> Unit,
    onPin: () -> WidgetPinOutcome,
    onDone: (Boolean) -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var unit by rememberSaveable { mutableStateOf(WeightUnit.KG) }
    var day by rememberSaveable { mutableStateOf(DayOfWeek.MONDAY) }
    var detail by rememberSaveable { mutableStateOf(initial.detail) }
    var accent by rememberSaveable { mutableStateOf(initial.accent) }
    var pin by rememberSaveable { mutableStateOf<WidgetPinOutcome?>(null) }
    val style = WidgetStyle(detail, accent)
    BackHandler { if (step == 1) step = 0 else onSkip() }
    Column(Modifier.fillMaxSize().background(GymColors.Canvas).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp).testTag("setup_guide"),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("GYM WIDGET    /    0${step + 1}   OF   03", Modifier.weight(1f), style = EyebrowStyle)
            TextButton(onClick = onSkip) { Text(if (step == 2) "Done" else "Skip") }
        }
        if (step == 0) {
            Surface(color = GymColors.Accent, shape = MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Train more.\nTap less.", Modifier.weight(1f).padding(start = 16.dp),
                        fontSize = 29.sp, lineHeight = 33.sp, color = GymColors.Canvas, fontWeight = FontWeight.Black)
                    WorkoutArt(Modifier.size(132.dp))
                }
            }
            Text("Your first week", style = MaterialTheme.typography.headlineSmall)
            Text("Choose a unit and the first day of your three-day split. You can edit every workout in Plan.", style = TabularBodyStyle)
            Options(listOf("Kilograms", "Pounds"), unit.ordinal) { unit = WeightUnit.entries[it] }
            WeekSelector(day, "guide_day", { day = it })
            Panel {
                listOf("Push", "Pull", "Legs").forEachIndexed { i, name ->
                    Row {
                        Text(day.plus(2L * i).getDisplayName(TextStyle.FULL, Locale.US), Modifier.weight(1f), color = GymColors.Ink)
                        Text(name, color = GymColors.Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Button({ step = 1 }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Choose widget style") }
        } else if (step == 1) {
            Text("Make it yours", style = MaterialTheme.typography.headlineSmall)
            Text("Start and log sets on your home screen. Your plan and history stay on this device.", style = TabularBodyStyle)
            Text("WIDGET PREVIEW", style = EyebrowStyle)
            Surface(color = GymColors.Surface, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(day.name, color = Color(accent.color), style = EyebrowStyle)
                    Text("Push", style = MaterialTheme.typography.headlineSmall)
                    Text(when (detail) {
                        Detail.Compact -> "4 exercises"
                        Detail.Standard -> "Chest, shoulders, triceps\n4 exercises · Bench press first"
                        Detail.Expanded -> "4 exercises · 12 sets\nBench press · Incline dumbbell press · Lateral raise · Triceps pushdown"
                    }, style = TabularBodyStyle)
                    Box(Modifier.fillMaxWidth().background(Color(accent.color), MaterialTheme.shapes.medium)
                        .padding(8.dp), contentAlignment = Alignment.Center) {
                        Text("Start", color = GymColors.Canvas, fontWeight = FontWeight.Bold)
                    }
                }
            }
            StylePicker(style) { detail = it.detail; accent = it.accent }
            Button({
                onApply(unit, day, style)
                step = 2
            }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Save setup") }
            TextButton({ step = 0 }) { Text("Back") }
        } else {
            Text("Add the widget", style = MaterialTheme.typography.headlineSmall)
            Text("Tap Start on a training day. Set your weight, log a set and follow the rest countdown. Pick Do later if a station is busy.", style = TabularBodyStyle)
            Panel {
                Text("On your home screen", style = MaterialTheme.typography.titleMedium)
                Text("Allow a 4 × 3 space. You can resize it by holding the widget.", style = TabularBodyStyle)
                Button({ pin = onPin() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add widget") }
                if (pin != null) {
                    Text(if (pin == WidgetPinOutcome.REQUESTED) "Confirm the launcher prompt to finish."
                        else "Long-press the home screen, choose Widgets, then Gym Workout Widget.", color = GymColors.Rest)
                }
            }
            Button({ onDone(false) }, Modifier.fillMaxWidth()) { Text("Go to Home") }
            TextButton({ onDone(true) }) { Text("Customize my plan") }
        }
    }
}
