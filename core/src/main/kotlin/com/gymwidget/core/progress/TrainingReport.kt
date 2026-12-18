package com.gymwidget.core.progress

import com.gymwidget.core.model.ExerciseSpec
import com.gymwidget.core.model.Session
import com.gymwidget.core.model.SessionStatus
import com.gymwidget.core.model.SetLog
import com.gymwidget.core.model.WeightUnit
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters.previousOrSame

data class TrainingDay(val date: LocalDate, val session: Session)
data class Measurement(val date: LocalDate, val value: Double)
data class LiftHistory(val name: String, val bestReps: Int, val peaks: List<Measurement>) {
    val record = peaks.maxOfOrNull { it.value }
}

private fun SetLog.load(unit: WeightUnit): Double {
    val amount = weight ?: return 0.0
    return when {
        weightUnit == unit -> amount
        unit == WeightUnit.LB -> amount / 0.45359237
        else -> amount * 0.45359237
    }
}

private fun String.liftKey() = trim().lowercase()

/** Group by the local day the workout started, even for a catch-up workout. */
class TrainingReport(
    sessions: List<Session>,
    val today: LocalDate,
    val unit: WeightUnit,
    weekStarts: DayOfWeek,
    zone: ZoneId,
) {
    private val work = sessions.filter { it.setLogs.isNotEmpty() }
        .sortedBy { it.startedAtEpochMillis }.map {
            TrainingDay(Instant.ofEpochMilli(it.startedAtEpochMillis).atZone(zone).toLocalDate(), it)
        }
    val calendar = work.groupBy({ it.date }, { it.session })
    private val weekStart = previousOrSame(weekStarts)
    private val current = today.with(weekStart)
    private val weeks = work.groupBy { it.date.with(weekStart) }

    // An unfinished current week doesn't break the previous run.
    val streak = generateSequence(if (current in weeks) current else current.minusWeeks(1)) {
        it.minusWeeks(1)
    }.takeWhile { it in weeks }.count()

    val volume = (5 downTo 0).map { offset ->
        val date = current.minusWeeks(offset.toLong())
        Measurement(date, weeks[date].orEmpty().sumOf { day ->
            day.session.setLogs.sumOf { it.load(unit) * it.actualReps }
        })
    }

    val lifts = work.flatMap { day -> day.session.setLogs.map { day.date to it } }
        .groupBy { it.second.exerciseName.liftKey() }.values.map { entries ->
            val peaks = entries.filter { it.second.actualReps > 0 && (it.second.weight ?: 0.0) > 0 }
                .groupBy({ it.first }, { it.second.load(unit) })
                .map { (date, loads) -> Measurement(date, loads.max()) }
            LiftHistory(entries.last().second.exerciseName, entries.maxOf { it.second.actualReps }, peaks)
        }.sortedBy { it.name.liftKey() }
}

data class LoadHint(val weight: Double, val increased: Boolean)

/** Never silently change the draft. Avoid comparisons across units, prescriptions or mixed loads. */
fun nextLoad(sessions: List<Session>, spec: ExerciseSpec, unit: WeightUnit): LoadHint? {
    val previous = sessions.asReversed().firstOrNull { session ->
        session.setLogs.any { it.exerciseName.liftKey() == spec.name.liftKey() }
    } ?: return null
    val logs = previous.setLogs.filter { it.exerciseName.liftKey() == spec.name.liftKey() }
    val last = logs.last()
    val weight = last.weight?.takeIf { it > 0 && last.weightUnit == unit } ?: return null
    if (logs.any { it.exerciseId != last.exerciseId || it.weight != weight || it.weightUnit != unit }) return null
    val completed = previous.status == SessionStatus.COMPLETED &&
        logs.size == spec.targetSets && logs.all { it.actualReps >= spec.targetReps } &&
        logs.map { it.setNumber }.toSet().size == spec.targetSets
    val increment = if (unit == WeightUnit.KG) 2.5 else 5.0
    return LoadHint(if (completed) weight + increment else weight, completed)
}
