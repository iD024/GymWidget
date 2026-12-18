package com.gymwidget.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymwidget.app.ui.theme.CodeInputStyle
import com.gymwidget.app.ui.theme.GymColors
import com.gymwidget.app.ui.theme.TabularBodyStyle
import com.gymwidget.core.model.AppState
import com.gymwidget.core.model.CustomDayPlan
import com.gymwidget.core.model.CustomExerciseInput
import com.gymwidget.core.model.CustomPlan
import com.gymwidget.core.storage.CustomPlanCodec
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

private data class EditableExercise(
    val key: Long,
    val id: String?,
    val name: String,
    val sets: String,
    val reps: String,
    val restSeconds: String,
)

private data class EditableDay(
    val isWorkout: Boolean,
    val name: String,
    val description: String,
    val exercises: List<EditableExercise>,
)

@Composable
internal fun PlanTab(
    state: AppState,
    externalPlanMessage: String?,
    onLaunchImportPlan: () -> Unit,
    onApplyState: (AppState) -> Unit,
    onClearExternalPlanMessage: () -> Unit,
) {
    var nextKey by remember { mutableLongStateOf(1L) }
    fun buildDraftFromState(source: AppState): Map<DayOfWeek, EditableDay> {
        var keyCounter = nextKey
        val map = linkedMapOf<DayOfWeek, EditableDay>()
        DayOfWeek.entries.forEach { day ->
            val routine = source.routineForDay(day)
            map[day] = if (routine == null) {
                EditableDay(
                    isWorkout = false,
                    name = "",
                    description = "",
                    exercises = emptyList(),
                )
            } else {
                EditableDay(
                    isWorkout = true,
                    name = routine.name,
                    description = routine.description,
                    exercises = routine.exercises.map { ex ->
                        EditableExercise(
                            key = keyCounter++,
                            id = ex.id,
                            name = ex.name,
                            sets = ex.targetSets.toString(),
                            reps = ex.targetReps.toString(),
                            restSeconds = ex.restSeconds.toString(),
                        )
                    },
                )
            }
        }
        nextKey = keyCounter
        return map
    }

    var selectedDay by remember { mutableStateOf(DayOfWeek.MONDAY) }
    var draftDays by remember(state.weeklyRoutines, state.routines, state.schedule.weeklyPlan) {
        mutableStateOf(buildDraftFromState(state))
    }
    var jsonText by remember { mutableStateOf("") }
    var localStatus by remember { mutableStateOf<String?>(null) }
    val statusToShow = localStatus ?: externalPlanMessage
    val currentDay = draftDays.getValue(selectedDay)
    var libraryOpen by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = GymColors.Accent,
        unfocusedBorderColor = GymColors.BorderStrong,
        focusedLabelColor = GymColors.Accent,
        unfocusedLabelColor = GymColors.Muted,
        focusedTextColor = GymColors.Ink,
        unfocusedTextColor = GymColors.Ink,
    )

    fun updateDay(day: DayOfWeek, transform: (EditableDay) -> EditableDay) {
        draftDays = draftDays.toMutableMap().apply {
            put(day, transform(getValue(day)))
        }
    }

    if (libraryOpen) {
        ExerciseLibrary(onDismiss = { libraryOpen = false }) { name ->
            updateDay(selectedDay) { day ->
                val movement = EditableExercise(nextKey++, null, name, "3", "10", "90")
                val blank = day.exercises.indexOfFirst { it.name.isBlank() }
                val items = day.exercises.toMutableList()
                if (blank < 0) items.add(movement) else items[blank] = movement
                day.copy(exercises = items)
            }
            libraryOpen = false
        }
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(statusToShow) {
        if (statusToShow != null) scrollState.animateScrollTo(0)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.activeSession?.status?.isOngoing == true) {
            Surface(
                color = GymColors.RestSurface,
                border = BorderStroke(1.dp, GymColors.Rest),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = "Active workout keeps its snapshot. Plan changes apply to upcoming workouts.",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    fontSize = 13.sp,
                    color = GymColors.Rest,
                )
            }
        }

        if (statusToShow != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("plan_status_message"),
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

        // Weekly split builder
        Surface(
            color = GymColors.Surface,
            border = BorderStroke(1.dp, GymColors.Border),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your week", style = MaterialTheme.typography.titleMedium)
                WeekSelector(selectedDay, "plan_day", { selectedDay = it }) { day ->
                    draftDays.getValue(day).takeIf { it.isWorkout }?.name?.ifBlank { "Workout" }
                }

                HorizontalDivider(thickness = 1.dp, color = GymColors.Border)

                val dayLabel = selectedDay.getDisplayName(TextStyle.FULL, Locale.US)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = dayLabel,
                        modifier = Modifier.weight(1f),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = GymColors.Ink,
                    )
                    Row(
                        modifier = Modifier
                            .background(GymColors.SurfaceRecessed, MaterialTheme.shapes.small)
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .testTag("plan_toggle_workout")
                                .clickable {
                                    updateDay(selectedDay) { existing ->
                                        if (existing.isWorkout) existing
                                        else existing.copy(
                                            isWorkout = true,
                                            name = existing.name.ifBlank { "Workout" },
                                            exercises = existing.exercises.ifEmpty {
                                                listOf(
                                                    EditableExercise(
                                                        key = nextKey++,
                                                        id = null,
                                                        name = "",
                                                        sets = "3",
                                                        reps = "10",
                                                        restSeconds = "90",
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = if (currentDay.isWorkout) GymColors.Accent else GymColors.SurfaceRecessed,
                        ) {
                            Text(
                                text = "WORKOUT",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = if (currentDay.isWorkout) GymColors.OnAccent else GymColors.Muted,
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .testTag("plan_toggle_rest")
                                .clickable {
                                    updateDay(selectedDay) { it.copy(isWorkout = false) }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = if (!currentDay.isWorkout) GymColors.Accent else GymColors.SurfaceRecessed,
                        ) {
                            Text(
                                text = "REST",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = if (!currentDay.isWorkout) GymColors.Canvas else GymColors.Muted,
                            )
                        }
                    }
                }

                if (currentDay.isWorkout) {
                    OutlinedTextField(
                        value = currentDay.name,
                        onValueChange = { value ->
                            updateDay(selectedDay) { it.copy(name = value) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plan_day_name_input"),
                        label = { Text("Workout name", fontSize = 13.sp) },
                        singleLine = true,
                        colors = fieldColors,
                    )
                    OutlinedTextField(
                        value = currentDay.description,
                        onValueChange = { value ->
                            updateDay(selectedDay) { it.copy(description = value) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plan_day_desc_input"),
                        label = { Text("Focus (optional)", fontSize = 13.sp) },
                        singleLine = true,
                        colors = fieldColors,
                    )

                    OutlinedButton(onClick = { libraryOpen = true },
                        modifier = Modifier.fillMaxWidth().testTag("open_library")) {
                        Text("Browse exercise library")
                    }
                    Text("Exercises · ${currentDay.exercises.size}", style = MaterialTheme.typography.titleMedium)

                    currentDay.exercises.forEachIndexed { idx, exercise ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GymColors.SurfaceRecessed, MaterialTheme.shapes.small)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = exercise.name,
                                    onValueChange = { value ->
                                        updateDay(selectedDay) { day ->
                                            day.copy(
                                                exercises = day.exercises.toMutableList().apply {
                                                    this[idx] = exercise.copy(name = value)
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    label = { Text("Exercise #${idx + 1}", fontSize = 12.sp) },
                                    singleLine = true,
                                    colors = fieldColors,
                                )
                                TextButton(
                                    onClick = {
                                        updateDay(selectedDay) { day ->
                                            day.copy(exercises = day.exercises.filterIndexed { i, _ -> i != idx })
                                        }
                                    },
                                ) {
                                    Text("Remove", fontSize = 13.sp, color = GymColors.DangerText)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = exercise.sets,
                                    onValueChange = { value ->
                                        updateDay(selectedDay) { day ->
                                            day.copy(
                                                exercises = day.exercises.toMutableList().apply {
                                                    this[idx] = exercise.copy(sets = value.filter { c -> c.isDigit() })
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    textStyle = TabularBodyStyle.copy(color = GymColors.Ink),
                                    label = { Text("Sets", fontSize = 12.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    colors = fieldColors,
                                )
                                OutlinedTextField(
                                    value = exercise.reps,
                                    onValueChange = { value ->
                                        updateDay(selectedDay) { day ->
                                            day.copy(
                                                exercises = day.exercises.toMutableList().apply {
                                                    this[idx] = exercise.copy(reps = value.filter { c -> c.isDigit() })
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    textStyle = TabularBodyStyle.copy(color = GymColors.Ink),
                                    label = { Text("Reps", fontSize = 12.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    colors = fieldColors,
                                )
                                OutlinedTextField(
                                    value = exercise.restSeconds,
                                    onValueChange = { value ->
                                        updateDay(selectedDay) { day ->
                                            day.copy(
                                                exercises = day.exercises.toMutableList().apply {
                                                    this[idx] = exercise.copy(restSeconds = value.filter { c -> c.isDigit() })
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    textStyle = TabularBodyStyle.copy(color = GymColors.Ink),
                                    label = { Text("Rest (s)", fontSize = 12.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    colors = fieldColors,
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            updateDay(selectedDay) { day ->
                                day.copy(
                                    exercises = day.exercises + EditableExercise(
                                        key = nextKey++,
                                        id = null,
                                        name = "",
                                        sets = "3",
                                        reps = "10",
                                        restSeconds = "90",
                                    ),
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_add_exercise"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("+ Add Exercise", fontSize = 14.sp, color = GymColors.Ink)
                    }
                } else {
                    Text(
                        text = "$dayLabel is scheduled as a recovery day.",
                        fontSize = 14.sp,
                        color = GymColors.Muted,
                    )
                }

                Button(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    onClick = {
                        onClearExternalPlanMessage()
                        runCatching {
                            val plan = buildCustomPlanFromDraft(draftDays, state)
                            CustomPlanCodec.applyToState(plan, state)
                        }.onSuccess { updated ->
                            onApplyState(updated)
                            localStatus = "Saved custom weekly plan (${updated.weeklyRoutines.size} workout days)."
                        }.onFailure { err ->
                            localStatus = "Could not save plan: ${err.message ?: "invalid fields"}"
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_plan"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GymColors.Accent,
                        contentColor = GymColors.OnAccent,
                    ),
                ) {
                    Text("Save Plan", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // JSON Import / Export
        Surface(
            color = GymColors.Surface,
            border = BorderStroke(1.dp, GymColors.Border),
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Plan files", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            onClearExternalPlanMessage()
                            onLaunchImportPlan()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_open_plan_file"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Open .json", fontSize = 13.sp, color = GymColors.Ink)
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            jsonText = CustomPlanCodec.templateJson()
                            localStatus = "Loaded example JSON template."
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_load_plan_template"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Template", fontSize = 13.sp, color = GymColors.Ink)
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            jsonText = CustomPlanCodec.encode(CustomPlanCodec.fromAppState(state))
                            localStatus = "Exported current plan to JSON."
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_export_plan_json"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Export", fontSize = 13.sp, color = GymColors.Ink)
                    }
                }

                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .testTag("plan_json_input"),
                    textStyle = CodeInputStyle,
                    label = { Text("Custom plan JSON", fontSize = 13.sp) },
                    colors = fieldColors,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            onClearExternalPlanMessage()
                            runCatching {
                                val plan = CustomPlanCodec.decode(jsonText)
                                val updated = CustomPlanCodec.applyToState(plan, state)
                                plan to updated
                            }.onSuccess { (plan, updated) ->
                                onApplyState(updated)
                                localStatus = "Imported '${plan.name}' (${updated.weeklyRoutines.size} workout days)."
                            }.onFailure { err ->
                                localStatus = "Import failed: ${err.message ?: "invalid plan JSON"}"
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_apply_plan_json"),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GymColors.Accent,
                            contentColor = GymColors.OnAccent,
                        ),
                    ) {
                        Text("Apply JSON", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = {
                            onClearExternalPlanMessage()
                            val reset = CustomPlanCodec.resetToStarter(state)
                            onApplyState(reset)
                            localStatus = "Reset to starter Push / Pull / Legs plan."
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_reset_starter_plan"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, GymColors.BorderStrong),
                    ) {
                        Text("Reset to PPL", fontSize = 14.sp, color = GymColors.Ink)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun buildCustomPlanFromDraft(
    draftDays: Map<DayOfWeek, EditableDay>,
    currentState: AppState,
): CustomPlan {
    val days = linkedMapOf<String, CustomDayPlan?>()
    DayOfWeek.entries.forEach { day ->
        val draft = draftDays.getValue(day)
        if (!draft.isWorkout) {
            days[day.name] = null
        } else {
            val exercises = draft.exercises.mapIndexed { index, ex ->
                val sets = ex.sets.toIntOrNull()
                    ?: throw IllegalArgumentException("${day.name} exercise #${index + 1} sets must be a number.")
                val reps = ex.reps.toIntOrNull()
                    ?: throw IllegalArgumentException("${day.name} exercise #${index + 1} reps must be a number.")
                val rest = ex.restSeconds.toIntOrNull() ?: 90
                CustomExerciseInput(
                    name = ex.name,
                    sets = sets,
                    reps = reps,
                    restSeconds = rest,
                    id = ex.id,
                )
            }
            days[day.name] = CustomDayPlan(
                name = draft.name,
                description = draft.description,
                exercises = exercises,
            )
        }
    }
    return CustomPlan(
        name = "Custom Plan",
        weightUnit = currentState.schedule.weightUnit,
        startingDay = currentState.schedule.startingDay,
        days = days,
    )
}
