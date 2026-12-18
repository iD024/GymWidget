package com.gymwidget.core

import com.gymwidget.core.catalog.StarterCatalog
import com.gymwidget.core.model.*
import com.gymwidget.core.progress.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.*

class TrainingReportTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val routine = StarterCatalog.pushRoutine
    private val bench = routine.exercises.first()
    private fun session(days: Long, weight: Double? = 60.0, unit: WeightUnit = WeightUnit.KG): Session {
        val time = monday.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val logs = (1..3).map {
            SetLog("s$it", "example", bench.id, bench.name, it, 8, weight, if (weight == null) null else unit, time)
        }
        return Session("example", routine, monday.minusDays(1), time, time, SessionStatus.COMPLETED,
            listOf(ExerciseState(bench.id, 0)), draftReps = 8, setLogs = logs)
    }

    @Test
    fun volumeAndRecordsConvertLoadsAndUseTrainingDate() {
        val sessions = listOf(session(0), session(-7, 100.0, WeightUnit.LB), session(0, 50.0), session(-1, null))
        val report = TrainingReport(sessions, monday, WeightUnit.KG, DayOfWeek.MONDAY, ZoneOffset.UTC)
        assertEquals(2640.0, report.volume.last().value)
        assertEquals(1088.621688, report.volume[4].value, .000001)
        assertEquals(2, report.calendar.getValue(monday).size)
        assertEquals(60.0, report.lifts.single().record)
        assertEquals(2, report.lifts.single().peaks.size)
        assertEquals(2, report.streak)
        val shifted = TrainingReport(sessions, monday, WeightUnit.LB, DayOfWeek.SUNDAY, ZoneOffset.ofHours(-1))
        assertEquals(2, shifted.calendar.getValue(monday.minusDays(1)).size)
        assertEquals(60 / .45359237, shifted.lifts.single().record!!, .0001)
    }

    @Test
    fun streakAllowsOpenWeekButStopsAtMissedWeeks() {
        val sessions = listOf(session(-7, null), session(-14, null), session(-28), session(0).copy(setLogs = emptyList()))
        val report = TrainingReport(sessions, monday, WeightUnit.KG, DayOfWeek.MONDAY, ZoneOffset.UTC)
        assertEquals(2, report.streak)
        assertEquals(0.0, report.volume.last().value)
        assertEquals(0, TrainingReport(emptyList(), monday, WeightUnit.KG, DayOfWeek.SUNDAY, ZoneOffset.UTC).streak)
    }

    @Test
    fun hintsRespectTargetsAndNeverConvertPreviousLoads() {
        val full = session(0)
        fun hint(item: Session) = nextLoad(listOf(full, item), bench, WeightUnit.KG)
        assertEquals(LoadHint(62.5, true), hint(full))
        assertEquals(LoadHint(60.0, false), hint(full.copy(status = SessionStatus.PARTIAL)))
        assertEquals(LoadHint(60.0, false), hint(full.copy(setLogs = full.setLogs.dropLast(1))))
        assertEquals(LoadHint(60.0, false), hint(full.copy(setLogs = full.setLogs.map { it.copy(actualReps = 7) })))
        assertNull(hint(full.copy(setLogs = full.setLogs.map { it.copy(weight = it.setNumber.toDouble()) })))
        assertNull(hint(session(0, null)))
        assertNull(hint(session(0, 100.0, WeightUnit.LB)))
        assertEquals(LoadHint(105.0, true), nextLoad(listOf(session(0, 100.0, WeightUnit.LB)), bench, WeightUnit.LB))
    }
}
