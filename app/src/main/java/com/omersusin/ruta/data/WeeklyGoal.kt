package com.omersusin.ruta.data

import com.omersusin.ruta.data.db.WorkoutEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Progress of finished runs toward the current Monday-to-Sunday distance goal. */
data class WeeklyGoalProgress(
    val weekStartEpochDay: Long,
    val weekEndEpochDay: Long,
    val distanceMeters: Double,
    val goalMeters: Double,
    val runCount: Int,
) {
    val isEnabled: Boolean get() = goalMeters > 0.0
    val remainingMeters: Double get() = (goalMeters - distanceMeters).coerceAtLeast(0.0)
    val isReached: Boolean get() = isEnabled && distanceMeters >= goalMeters
    val fraction: Float
        get() = if (!isEnabled) {
            0f
        } else {
            (distanceMeters / goalMeters).toFloat().coerceIn(0f, 1f)
        }
}

object WeeklyDistanceGoal {
    /** Monday of the week containing [epochDay]. */
    fun weekStartEpochDay(epochDay: Long): Long =
        LocalDate.ofEpochDay(epochDay)
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .toEpochDay()

    /**
     * Sums finished run-mode workouts started in the current week. Legacy
     * walk/dog/indoor/wheelchair rows stay out, so the goal reflects runs.
     */
    fun progress(
        workouts: List<WorkoutEntity>,
        todayEpochDay: Long,
        goalKm: Float,
        zone: ZoneId = ZoneId.systemDefault(),
    ): WeeklyGoalProgress {
        val start = weekStartEpochDay(todayEpochDay)
        val end = start + 6L
        var totalMeters = 0.0
        var runCount = 0
        workouts.forEach { workout ->
            if (workout.endedAtMillis == null || workout.mode != "run") return@forEach
            val day = Instant.ofEpochMilli(workout.startedAtMillis)
                .atZone(zone)
                .toLocalDate()
                .toEpochDay()
            if (day !in start..end) return@forEach
            totalMeters += workout.distanceMeters.coerceAtLeast(0.0)
            runCount += 1
        }
        val goalMeters = if (goalKm.isFinite() && goalKm > 0f) {
            goalKm.toDouble() * 1_000.0
        } else {
            0.0
        }
        return WeeklyGoalProgress(
            weekStartEpochDay = start,
            weekEndEpochDay = end,
            distanceMeters = totalMeters,
            goalMeters = goalMeters,
            runCount = runCount,
        )
    }
}
