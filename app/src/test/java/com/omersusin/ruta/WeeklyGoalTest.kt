package com.omersusin.ruta

import com.omersusin.ruta.data.WeeklyDistanceGoal
import com.omersusin.ruta.data.db.WorkoutEntity
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyGoalTest {

    private fun millisAt(date: String, hour: Int = 12): Long =
        LocalDate.parse(date)
            .atTime(hour, 0)
            .atZone(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()

    private fun workout(
        startedAtMillis: Long,
        distanceMeters: Double,
        endedAtMillis: Long? = startedAtMillis + 1_800_000L,
        mode: String = "run",
    ) = WorkoutEntity(
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        distanceMeters = distanceMeters,
        durationSeconds = 1_800L,
        steps = 3_000L,
        mode = mode,
    )

    @Test
    fun weekStartsOnMondayForEveryDay() {
        val monday = LocalDate.parse("2026-12-14")
        for (offset in 0..6L) {
            val day = monday.plusDays(offset)
            assertEquals(
                "offset $offset",
                monday.toEpochDay(),
                WeeklyDistanceGoal.weekStartEpochDay(day.toEpochDay()),
            )
        }
        assertEquals(
            LocalDate.parse("2026-12-21").toEpochDay(),
            WeeklyDistanceGoal.weekStartEpochDay(LocalDate.parse("2026-12-21").toEpochDay()),
        )
    }

    @Test
    fun progressSumsOnlyFinishedRunsInsideMondayToSunday() {
        val today = LocalDate.parse("2026-12-16")
        val workouts = listOf(
            // Previous Sunday, just outside the week.
            workout(millisAt("2026-12-13"), 9_000.0),
            // Monday to Sunday inside the week.
            workout(millisAt("2026-12-14"), 5_000.0),
            workout(millisAt("2026-12-16"), 3_000.0),
            workout(millisAt("2026-12-20"), 2_000.0),
            // Next Monday, outside.
            workout(millisAt("2026-12-21"), 8_000.0),
            // Unfinished run.
            workout(millisAt("2026-12-15"), 7_000.0, endedAtMillis = null),
            // Non-run modes do not count.
            workout(millisAt("2026-12-15"), 4_000.0, mode = "walk"),
            workout(millisAt("2026-12-15"), 4_000.0, mode = "indoor"),
            // Negative distance is ignored, not subtracted.
            workout(millisAt("2026-12-17"), -1_000.0),
        )

        val progress = WeeklyDistanceGoal.progress(
            workouts = workouts,
            todayEpochDay = today.toEpochDay(),
            goalKm = 20f,
            zone = ZoneOffset.UTC,
        )
        assertEquals(LocalDate.parse("2026-12-14").toEpochDay(), progress.weekStartEpochDay)
        assertEquals(LocalDate.parse("2026-12-20").toEpochDay(), progress.weekEndEpochDay)
        assertEquals(10_000.0, progress.distanceMeters, 0.001)
        assertEquals(20_000.0, progress.goalMeters, 0.001)
        assertEquals(4, progress.runCount)
        assertTrue(progress.isEnabled)
        assertFalse(progress.isReached)
        assertEquals(10_000.0, progress.remainingMeters, 0.001)
        assertEquals(0.5f, progress.fraction, 0.0001f)
    }

    @Test
    fun goalReachedAtOrAboveTarget() {
        val today = LocalDate.parse("2026-12-16")
        val workouts = listOf(workout(millisAt("2026-12-15"), 25_000.0))
        val progress = WeeklyDistanceGoal.progress(
            workouts = workouts,
            todayEpochDay = today.toEpochDay(),
            goalKm = 20f,
            zone = ZoneOffset.UTC,
        )
        assertTrue(progress.isReached)
        assertEquals(0.0, progress.remainingMeters, 0.001)
        assertEquals(1f, progress.fraction, 0.0001f)
        assertEquals(5_000.0, progress.distanceMeters - progress.goalMeters, 0.001)
    }

    @Test
    fun disabledGoalKeepsDistanceButHidesProgress() {
        val today = LocalDate.parse("2026-12-16")
        val workouts = listOf(workout(millisAt("2026-12-15"), 5_000.0))
        listOf(0f, -10f, Float.NaN).forEach { goal ->
            val progress = WeeklyDistanceGoal.progress(
                workouts = workouts,
                todayEpochDay = today.toEpochDay(),
                goalKm = goal,
                zone = ZoneOffset.UTC,
            )
            assertEquals(5_000.0, progress.distanceMeters, 0.001)
            assertEquals(0.0, progress.goalMeters, 0.001)
            assertFalse(progress.isEnabled)
            assertFalse(progress.isReached)
            assertEquals(0.0, progress.remainingMeters, 0.001)
            assertEquals(0f, progress.fraction, 0.0001f)
        }
    }

    @Test
    fun weekUsesLocalZoneForWorkoutStart() {
        // 2026-12-13 23:30 UTC is Monday 00:30 in Berlin (UTC+1 in December).
        val boundary = LocalDate.parse("2026-12-13")
            .atTime(23, 30)
            .atZone(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val today = LocalDate.parse("2026-12-16")
        val workouts = listOf(
            workout(boundary, 6_000.0),
            workout(millisAt("2026-12-16"), 4_000.0),
        )

        val berlin = WeeklyDistanceGoal.progress(
            workouts = workouts,
            todayEpochDay = today.toEpochDay(),
            goalKm = 10f,
            zone = ZoneId.of("Europe/Berlin"),
        )
        assertEquals(10_000.0, berlin.distanceMeters, 0.001)
        assertEquals(2, berlin.runCount)
        assertTrue(berlin.isReached)

        val utc = WeeklyDistanceGoal.progress(
            workouts = workouts,
            todayEpochDay = today.toEpochDay(),
            goalKm = 10f,
            zone = ZoneOffset.UTC,
        )
        assertEquals(4_000.0, utc.distanceMeters, 0.001)
        assertEquals(1, utc.runCount)
        assertFalse(utc.isReached)
    }
}
