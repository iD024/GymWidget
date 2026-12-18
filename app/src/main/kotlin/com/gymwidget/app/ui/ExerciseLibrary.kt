package com.gymwidget.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gymwidget.app.ui.theme.*

private data class Movement(val name: String, val muscle: String, val equipment: String)
private val movements = listOf(
    Movement("Bench press", "Chest", "Barbell"),
    Movement("Incline dumbbell press", "Chest", "Dumbbells"),
    Movement("Push-up", "Chest", "Bodyweight"),
    Movement("Cable fly", "Chest", "Cable"),
    Movement("Lat pulldown", "Back", "Cable"),
    Movement("Seated cable row", "Back", "Cable"),
    Movement("Pull-up", "Back", "Bodyweight"),
    Movement("Bent-over row", "Back", "Barbell"),
    Movement("Lateral raise", "Shoulders", "Dumbbells"),
    Movement("Face pull", "Shoulders", "Cable"),
    Movement("Overhead press", "Shoulders", "Barbell"),
    Movement("Reverse fly", "Shoulders", "Dumbbells"),
    Movement("Dumbbell curl", "Biceps", "Dumbbells"),
    Movement("Hammer curl", "Biceps", "Dumbbells"),
    Movement("Barbell curl", "Biceps", "Barbell"),
    Movement("Triceps pushdown", "Triceps", "Cable"),
    Movement("Overhead extension", "Triceps", "Dumbbell"),
    Movement("Bench dip", "Triceps", "Bodyweight"),
    Movement("Squat", "Quads", "Barbell"),
    Movement("Goblet squat", "Quads", "Dumbbell"),
    Movement("Leg press", "Quads", "Machine"),
    Movement("Leg extension", "Quads", "Machine"),
    Movement("Romanian deadlift", "Hamstrings", "Barbell"),
    Movement("Leg curl", "Hamstrings", "Machine"),
    Movement("Hip thrust", "Glutes", "Barbell"),
    Movement("Glute bridge", "Glutes", "Bodyweight"),
    Movement("Calf raise", "Calves", "Machine"),
    Movement("Seated calf raise", "Calves", "Machine"),
    Movement("Crunch", "Core", "Bodyweight"),
    Movement("Hanging knee raise", "Core", "Bodyweight"),
).sortedBy { it.name }

@Composable
private fun MuscleMap(muscle: String) {
    Canvas(Modifier.size(56.dp, 76.dp).background(GymColors.SurfaceRecessed, RoundedCornerShape(12.dp))) {
        val rear = muscle in listOf("Back", "Triceps", "Glutes", "Hamstrings", "Calves")
        scale(size.height / 110f, pivot = Offset.Zero) {
            drawCircle(GymColors.Muted, 7f, Offset(40f, 12f))
            for (side in listOf(-1f, 1f)) {
                scale(side, 1f, Offset(40f, 0f)) {
                    fun region(label: String, vararg xy: Int) {
                        val path = Path().apply {
                            moveTo(xy[0].toFloat(), xy[1].toFloat())
                            for (i in 2 until xy.size step 2) lineTo(xy[i].toFloat(), xy[i + 1].toFloat())
                            close()
                        }
                        drawPath(path, if (label == muscle) GymColors.Accent else GymColors.Subtle)
                    }
                    region("Shoulders", 50,22, 58,24, 61,31, 53,32)
                    region(if (rear) "Back" else "Chest", 41,20, 49,22, 52,33, 47,37, 41,36)
                    region(if (rear) "Back" else "Core", 41,38, 48,39, 51,36, 48,51, 41,54)
                    region(if (rear) "Triceps" else "Biceps", 54,34, 61,33, 63,45, 57,46)
                    region("", 58,48, 64,47, 67,64, 64,65)
                    region("Glutes", 41,56, 49,53, 51,60, 42,62)
                    region(if (rear) "Hamstrings" else "Quads", 42,64, 52,62, 51,71, 48,80, 44,80)
                    region("Calves", 44,82, 49,82, 50,88, 47,101, 44,101)
                }
            }
        }
    }
}

@Composable
internal fun ExerciseLibrary(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val terms = query.trim().split(' ')
    val results = movements.filter { item ->
        terms.all { "${item.name} ${item.muscle} ${item.equipment}".contains(it, ignoreCase = true) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.94f).fillMaxHeight(.9f).imePadding(), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Exercise library", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("exercise_search"),
                    singleLine = true, label = { Text("Name, muscle or equipment") })
                if (results.isEmpty()) Text("No matches. Try a muscle group or add a custom exercise in Plan.")
                LazyColumn {
                    items(results, key = { it.name }) { item ->
                        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Add ${item.name}") { onAdd(item.name) }
                            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MuscleMap(item.muscle)
                            Column(Modifier.weight(1f)) {
                                Text(item.name, fontWeight = FontWeight.Bold)
                                Text("${item.muscle} · ${item.equipment}", style = TabularBodyStyle)
                            }
                            Text("+", style = TabularMetricStyle, color = GymColors.Accent)
                        }
                    }
                }
            }
        }
    }
}
