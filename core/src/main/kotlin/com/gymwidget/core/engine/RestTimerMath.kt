package com.gymwidget.core.engine

/**
 * Pure timestamp calculations for rest countdowns and total workout elapsed time.
 */
object RestTimerMath {

    const val DEFAULT_EXTENSION_SECONDS: Int = 30

    /** Computes the epoch millisecond timestamp when a rest period of [restSeconds] finishes. */
    fun restEndEpochMillis(startEpochMillis: Long, restSeconds: Int): Long =
        startEpochMillis + restSeconds.coerceAtLeast(0) * 1000L

    /** Extends an active or recently elapsed rest end timestamp by [deltaSeconds]. */
    fun extendRestEndEpochMillis(
        currentEndEpochMillis: Long,
        nowEpochMillis: Long,
        deltaSeconds: Int = DEFAULT_EXTENSION_SECONDS,
    ): Long {
        val baseline = maxOf(currentEndEpochMillis, nowEpochMillis)
        return (baseline + deltaSeconds * 1000L).coerceAtLeast(nowEpochMillis)
    }

    /** Returns non-negative remaining rest duration in milliseconds. */
    fun remainingMillis(restEndEpochMillis: Long, nowEpochMillis: Long): Long =
        (restEndEpochMillis - nowEpochMillis).coerceAtLeast(0L)

    /** Returns ceiling whole seconds remaining so 0 occurs strictly when rest has completed. */
    fun remainingSeconds(restEndEpochMillis: Long, nowEpochMillis: Long): Long {
        val remaining = remainingMillis(restEndEpochMillis, nowEpochMillis)
        return if (remaining == 0L) 0L else (remaining + 999L) / 1000L
    }

    /** Returns true once [nowEpochMillis] reaches or passes [restEndEpochMillis]. */
    fun isRestComplete(restEndEpochMillis: Long, nowEpochMillis: Long): Boolean =
        nowEpochMillis >= restEndEpochMillis

    /** Returns total non-negative elapsed workout seconds since [startedAtEpochMillis]. */
    fun elapsedSeconds(startedAtEpochMillis: Long, nowEpochMillis: Long): Long =
        (nowEpochMillis - startedAtEpochMillis).coerceAtLeast(0L) / 1000L
}
