package com.gymwidget.core.engine

import com.gymwidget.core.model.DayType
import com.gymwidget.core.model.MissedWorkoutOffer
import com.gymwidget.core.model.Routine
import com.gymwidget.core.model.ScheduleConfig
import com.gymwidget.core.model.ScheduledWorkoutInfo
import com.gymwidget.core.model.Session
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Resolved training plan for a single calendar date.
 */
data class ScheduledDayInfo(
    val date: LocalDate,
    val dayOfWeek: DayOfWeek,
    val dayType: DayType,
    val routine: Routine?,
    val isRestDay: Boolean,
)

/**
 * Calendar-preserving lookup for today's routine, next scheduled workout, and missed-day offers.
 */
object ScheduleLookup {

    const val DEFAULT_MISSED_LOOKBACK_DAYS: Int = 6

    /** Resolves the schedule entry and routine for [date]. */
    fun daySchedule(
        date: LocalDate,
        schedule: ScheduleConfig,
        routines: Map<DayType, Routine>,
        weeklyRoutines: Map<DayOfWeek, Routine> = emptyMap(),
    ): ScheduledDayInfo {
        if (weeklyRoutines.isNotEmpty()) {
            val routine = weeklyRoutines[date.dayOfWeek]
            return ScheduledDayInfo(
                date = date,
                dayOfWeek = date.dayOfWeek,
                dayType = routine?.dayType ?: DayType.REST,
                routine = routine,
                isRestDay = routine == null,
            )
        }
        val dayType = schedule.dayTypeFor(date.dayOfWeek)
        val routine = if (dayType.isWorkoutDay) routines[dayType] else null
        return ScheduledDayInfo(
            date = date,
            dayOfWeek = date.dayOfWeek,
            dayType = dayType,
            routine = routine,
            isRestDay = !dayType.isWorkoutDay || routine == null,
        )
    }

    /** Finds the next scheduled workout strictly after [afterDate], preserving calendar dates. */
    fun nextScheduledWorkout(
        afterDate: LocalDate,
        schedule: ScheduleConfig,
        routines: Map<DayType, Routine>,
        weeklyRoutines: Map<DayOfWeek, Routine> = emptyMap(),
    ): ScheduledWorkoutInfo? {
        for (offset in 1..7) {
            val candidateDate = afterDate.plusDays(offset.toLong())
            val dayInfo = daySchedule(candidateDate, schedule, routines, weeklyRoutines)
            val routine = dayInfo.routine
            if (!dayInfo.isRestDay && routine != null) {
                return ScheduledWorkoutInfo(
                    dayType = dayInfo.dayType,
                    dayOfWeek = dayInfo.dayOfWeek,
                    scheduledDate = candidateDate,
                    routineName = routine.name,
                )
            }
        }
        return null
    }

    /**
     * Looks backward from [todayDate] for the most recent uncompleted workout day,
     * stopping at any completed date or the user's [ScheduleConfig.startingDay] on a fresh install.
     */
    fun findMissedWorkout(
        todayDate: LocalDate,
        schedule: ScheduleConfig,
        routines: Map<DayType, Routine>,
        completedSessions: List<Session>,
        lookbackDays: Int = DEFAULT_MISSED_LOOKBACK_DAYS,
        weeklyRoutines: Map<DayOfWeek, Routine> = emptyMap(),
    ): MissedWorkoutOffer? {
        val completedScheduledDates = completedSessions.mapTo(HashSet()) { it.scheduledDate }
        if (todayDate in completedScheduledDates) return null
        if (completedSessions.isEmpty() && todayDate.dayOfWeek == schedule.startingDay) return null

        val maxLookback = lookbackDays.coerceIn(1, 7)
        for (offset in 1..maxLookback) {
            val candidateDate = todayDate.minusDays(offset.toLong())
            if (candidateDate in completedScheduledDates) return null

            val dayInfo = daySchedule(candidateDate, schedule, routines, weeklyRoutines)
            val routine = dayInfo.routine
            if (!dayInfo.isRestDay && routine != null) {
                return MissedWorkoutOffer(
                    scheduledDate = candidateDate,
                    dayOfWeek = dayInfo.dayOfWeek,
                    dayType = dayInfo.dayType,
                    routineName = routine.name,
                    exerciseCount = routine.exercises.size,
                )
            }

            if (completedSessions.isEmpty() && candidateDate.dayOfWeek == schedule.startingDay) {
                return null
            }
        }
        return null
    }

    /** Returns the most recent session completed on or scheduled for [todayDate]. */
    fun findCompletedToday(
        completedSessions: List<Session>,
        todayDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Session? = completedSessions.lastOrNull { session ->
        val finishedDate = session.finishedAtEpochMillis?.let {
            Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
        }
        finishedDate == todayDate || session.scheduledDate == todayDate
    }
}
