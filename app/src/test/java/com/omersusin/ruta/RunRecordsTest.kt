package com.omersusin.ruta

import com.omersusin.ruta.data.GeoMath
import com.omersusin.ruta.data.RunRecords
import com.omersusin.ruta.data.RunRecords.Effort
import com.omersusin.ruta.data.RunRecords.RunInput
import com.omersusin.ruta.data.db.RoutePointEntity
import kotlin.math.min
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunRecordsTest {

    /** 2 * pi * 6371000 / 360: one degree of latitude in metres. */
    private val metersPerDegree = 111_194.9266

    /** A straight run north along a meridian: legs of (meters, metersPerSecond). */
    private fun track(legs: List<Pair<Double, Double>>): List<RoutePointEntity> {
        val points = mutableListOf<RoutePointEntity>()
        var meters = 0.0
        var millis = 0.0
        fun add() {
            points += RoutePointEntity(
                id = points.size.toLong() + 1,
                workoutId = 1,
                seq = points.size,
                latitude = meters / metersPerDegree,
                longitude = 0.0,
                recordedAtMillis = millis.roundToLong(),
                accuracyMeters = 5f,
            )
        }
        add()
        for ((length, speed) in legs) {
            var done = 0.0
            while (done < length - 1e-9) {
                val step = min(10.0, length - done)
                done += step
                meters += step
                millis += step / speed * 1000.0
                add()
            }
        }
        return points
    }

    private fun seconds(points: List<RoutePointEntity>, meters: Double): Long? =
        RunRecords.fastestMillis(points, meters)?.let { (it / 1000.0).roundToLong() }

    @Test
    fun steadyPaceGivesExactTime() {
        val points = track(listOf(3_000.0 to 5.0))
        assertEquals(200L, seconds(points, 1_000.0))
        assertEquals(322L, seconds(points, 1_609.344)) // 321.87 s
        assertNull(seconds(points, 5_000.0))
    }

    @Test
    fun fasterSecondKilometreIsFound() {
        val points = track(listOf(1_000.0 to 4.0, 1_000.0 to 5.0))
        assertEquals(200L, seconds(points, 1_000.0))
    }

    @Test
    fun windowNeedNotStartOnAKilometreBoundary() {
        // 600 m at 6 m/s sits between slow stretches: the best 1 km is the
        // whole fast part plus 400 m of slow, 100 s + 100 s.
        val points = track(listOf(800.0 to 4.0, 600.0 to 6.0, 800.0 to 4.0))
        assertEquals(200L, seconds(points, 1_000.0))
        // Fixed km splits cannot see it.
        assertTrue(GeoMath.kmSplitsSeconds(points).min() > 200L)
    }

    @Test
    fun pointOrderComesFromSeqNotListOrder() {
        val points = track(listOf(2_000.0 to 5.0))
        assertEquals(200L, seconds(points.reversed(), 1_000.0))
    }

    @Test
    fun tooShortRouteHasNoEffort() {
        val points = track(listOf(800.0 to 4.0))
        assertNull(seconds(points, 1_000.0))
    }

    @Test
    fun implausibleSpeedIsNotARecord() {
        // 12 m/s is a bike or a GPS glitch, never a run.
        val points = track(listOf(2_000.0 to 12.0))
        assertNull(seconds(points, 1_000.0))
    }

    @Test
    fun summaryPicksBestEffortAcrossRuns() {
        val longRun = RunInput(10L, 6_000.0, track(listOf(6_000.0 to 5.0)))
        val shortRun = RunInput(11L, 3_000.0, track(listOf(3_000.0 to 4.0)))
        val summary = RunRecords.summarize(listOf(shortRun, longRun))

        assertEquals(2, summary.runCount)
        assertEquals(9_000.0, summary.totalMeters, 0.001)
        assertEquals(6_000.0, summary.longestRunMeters, 0.001)
        assertEquals(10L, summary.longestRunWorkoutId)
        assertEquals(
            listOf(Effort.ONE_KM, Effort.ONE_MILE, Effort.FIVE_KM),
            summary.bestEfforts.map { it.effort },
        )
        val oneKm = summary.bestEfforts.first { it.effort == Effort.ONE_KM }
        assertEquals(200L, oneKm.seconds)
        assertEquals(10L, oneKm.workoutId)
        val fiveKm = summary.bestEfforts.first { it.effort == Effort.FIVE_KM }
        assertEquals(1_000L, fiveKm.seconds)
    }

    @Test
    fun noRunsGivesEmptySummary() {
        val summary = RunRecords.summarize(emptyList())
        assertEquals(0, summary.runCount)
        assertNull(summary.longestRunWorkoutId)
        assertTrue(summary.bestEfforts.isEmpty())
    }

    @Test
    fun cachedEffortsGiveTheSameSummary() {
        val runs = listOf(
            RunInput(10L, 6_000.0, track(listOf(6_000.0 to 5.0))),
            RunInput(11L, 3_000.0, track(listOf(3_000.0 to 4.0))),
        )
        val direct = RunRecords.summarize(runs)
        val cached = RunRecords.summarizeEfforts(runs.map(RunRecords::effortsOf))
        assertEquals(direct, cached)
    }

    @Test
    fun effortsOfListsOnlyReachedDistances() {
        val efforts = RunRecords.effortsOf(RunInput(1L, 1_700.0, track(listOf(1_700.0 to 5.0))))
        assertEquals(setOf(Effort.ONE_KM, Effort.ONE_MILE), efforts.millisByEffort.keys)
    }

    @Test
    fun clockFormatsMinutesAndHours() {
        assertEquals("0:59", RunRecords.formatClock(59L))
        assertEquals("3:20", RunRecords.formatClock(200L))
        assertEquals("1:02:05", RunRecords.formatClock(3_725L))
        assertEquals("0:00", RunRecords.formatClock(-5L))
    }
}
