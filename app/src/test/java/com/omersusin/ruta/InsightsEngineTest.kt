package com.omersusin.ruta

import com.omersusin.ruta.data.InsightsEngine
import com.omersusin.ruta.data.StreakCalculator
import com.omersusin.ruta.data.db.DailyStepsEntity
import com.omersusin.ruta.data.db.WorkoutEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsEngineTest {

    private val today = LocalDate.of(2026, 12, 14) // Monday

    private fun days(stepsByOffset: Map<Long, Long>): List<DailyStepsEntity> =
        stepsByOffset.map { (offset, steps) ->
            DailyStepsEntity(today.minusDays(offset).toEpochDay(), steps, 0L)
        }

    @Test
    fun emptyDataHasNoInsights() {
        val insights = InsightsEngine.build(emptyList(), emptyList(), 10_000, today)
        assertTrue(insights.isEmpty())
    }

    @Test
    fun trendUpIsReportedWithPercent() {
        // Prev 28d: 5,000/day, last 28d: 6,250/day => +25%.
        val data = mutableMapOf<Long, Long>()
        for (offset in 28L..55L) data[offset] = 5_000L
        for (offset in 0L..27L) data[offset] = 6_250L
        val insights = InsightsEngine.build(days(data), emptyList(), 10_000, today)
        val trend = insights.first { it.title == "Trend" }
        assertTrue(trend.body.contains("25%"))
        assertTrue(trend.body.contains("6,250"))
    }

    @Test
    fun loadBandHighWhenAcuteSpikes() {
        val data = mutableMapOf<Long, Long>()
        for (offset in 7L..27L) data[offset] = 5_000L
        for (offset in 0L..6L) data[offset] = 10_000L
        val insights = InsightsEngine.build(days(data), emptyList(), 10_000, today)
        val load = insights.first { it.title == "Load status" }
        assertTrue(load.body.contains("high"))
    }

    @Test
    fun paceTrendNeedsFourComparableWalks() {
        fun walk(index: Int, offsetDays: Long, km: Double, seconds: Long) =
            WorkoutEntity(
                startedAtMillis = today.minusDays(offsetDays).toEpochDay() * 86_400_000L + index,
                endedAtMillis = null,
                distanceMeters = km * 1000.0,
                durationSeconds = seconds,
                steps = 1000,
            )
        // First two walks 12'00"/km, last two 11'00"/km => faster trend.
        val workouts = listOf(
            walk(0, 40, 5.0, 3600),
            walk(1, 30, 5.0, 3600),
            walk(2, 10, 5.0, 3300),
            walk(3, 2, 5.0, 3300),
        )
        val insights = InsightsEngine.build(emptyList(), workouts, 10_000, today)
        val pace = insights.first { it.title == "Pace" }
        assertTrue(pace.body.contains("picking up"))
    }

    @Test
    fun restDaysBridgeStreakWithoutConsumingFreeze() {
        val todayEpoch = today.toEpochDay()
        val steps = mapOf(
            todayEpoch - 3 to 12_000L,
            todayEpoch - 2 to 12_000L,
            todayEpoch - 1 to 0L, // sick day
            todayEpoch to 0L,
        )
        val withRest = StreakCalculator.currentStreak(
            stepsByDay = steps,
            todayEpochDay = todayEpoch,
            goalSteps = 10_000,
            restDays = setOf(todayEpoch - 1),
        )
        assertEquals(2, withRest)
    }
}
