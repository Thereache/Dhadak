package com.example

import com.example.data.db.ActivityEntity
import com.example.data.gpx.GpxManager
import com.example.domain.model.PrCategory
import com.example.domain.model.SimplePoint
import com.example.domain.util.AutoResumeDetector
import com.example.domain.util.GeoMath
import com.example.domain.util.StationaryTracker
import com.example.domain.util.WorkoutAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DhadakDomainTest {

    @Test
    fun haversineDistance_isAccurate() {
        // ~111.19 km per degree latitude
        val meters = GeoMath.haversineMeters(23.0, 72.5, 24.0, 72.5)
        assertTrue("Expected ~111km, got $meters", meters in 110_000.0..112_500.0)
    }

    @Test
    fun elevationGainAndLoss_filtersSmallNoise() {
        val points = listOf(
            SimplePoint(0.0, 0.0, elevation = 100.0),
            SimplePoint(0.0, 0.0, elevation = 101.0), // noise < 2m
            SimplePoint(0.0, 0.0, elevation = 106.0), // +6m gain
            SimplePoint(0.0, 0.0, elevation = 102.0)  // -4m loss
        )
        val (gain, loss) = GeoMath.computeElevationStats(points, thresholdMeters = 2.0)
        assertEquals(6.0, gain, 0.01)
        assertEquals(4.0, loss, 0.01)
    }

    @Test
    fun computeSplits_createsKilometerSplits() {
        // ~1.5 km northward run
        val pts = (0..15).map { i ->
            SimplePoint(
                latitude = 23.0 + i * 0.0009, // ~100m per step
                longitude = 72.5,
                elevation = 50.0 + i,
                timestampMs = 1_000_000L + i * 30_000L
            )
        }
        val splits = WorkoutAnalyzer.computeSplits(activityId = 1L, points = pts, splitLengthMeters = 1000.0)
        assertTrue("Expected at least 2 splits, got ${splits.size}", splits.size >= 2)
    }

    @Test
    fun gpxParse_readsTrackPoints() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <trk><name>Sabarmati Morning Run</name><type>running</type><trkseg>
                <trkpt lat="23.0225" lon="72.5714"><ele>53.0</ele><time>2026-01-01T06:00:00Z</time></trkpt>
                <trkpt lat="23.0315" lon="72.5714"><ele>55.0</ele><time>2026-01-01T06:05:00Z</time></trkpt>
              </trkseg></trk>
            </gpx>
        """.trimIndent()
        val parsed = GpxManager.parseString(xml)
        assertNotNull(parsed)
        assertEquals("Sabarmati Morning Run", parsed!!.name)
        assertEquals(2, parsed.points.size)
    }

    @Test
    fun stationaryTracker_opensAndClosesBreak() {
        val tracker = StationaryTracker(minDurationMillis = 20_000L, maxSpeedMps = 0.5)
        assertEquals(StationaryTracker.Event.None, tracker.onSpeed(0.1, 0L))
        assertEquals(StationaryTracker.Event.None, tracker.onSpeed(0.2, 15_000L))
        assertEquals(StationaryTracker.Event.BreakStarted, tracker.onSpeed(0.1, 20_000L))
        assertTrue(tracker.isBreakOpen)
        assertEquals(StationaryTracker.Event.BreakEnded, tracker.onSpeed(1.5, 25_000L))
        assertFalse(tracker.isBreakOpen)
    }

    @Test
    fun autoResumeDetector_ignoresJitterAndResumesOnSustainedMove() {
        val detector = AutoResumeDetector(resumeSpeedMps = 0.5, minDisplacementMeters = 12.0, sustainedMillis = 3_000L)
        // High speed spike with tiny displacement (GPS jitter while standing)
        assertFalse(detector.onSample(speedMps = 1.8, displacementFromAnchorMeters = 4.0, atMillis = 0L))
        assertFalse(detector.onSample(speedMps = 1.8, displacementFromAnchorMeters = 4.0, atMillis = 5_000L))
        // Genuine move >= 12 m sustained for 3 s
        assertFalse(detector.onSample(speedMps = 1.2, displacementFromAnchorMeters = 15.0, atMillis = 6_000L))
        assertFalse(detector.onSample(speedMps = 1.2, displacementFromAnchorMeters = 18.0, atMillis = 8_000L))
        assertTrue(detector.onSample(speedMps = 1.2, displacementFromAnchorMeters = 22.0, atMillis = 9_100L))
    }

    @Test
    fun simplified_removesStationaryJitterAndKeepsBreaks() {
        val pts = listOf(
            SimplePoint(20.0, 70.0, timestampMs = 1L),
            SimplePoint(20.000005, 70.0, timestampMs = 2L), // ~0.55 m jitter
            SimplePoint(20.00001, 70.0, timestampMs = 3L, isPausedSegment = true), // break kept
            SimplePoint(20.0005, 70.0, timestampMs = 4L) // ~55 m away
        )
        val out = GeoMath.simplified(pts, minMoveMeters = 3.0)
        assertEquals(3, out.size)
        assertTrue(out.any { it.isPausedSegment })
    }

    @Test
    fun kmSplitsSeconds_interpolatesFullKilometer() {
        val pts = (0..12).map { i ->
            SimplePoint(
                latitude = 20.0 + i * 0.0009, // ~100 m per step
                longitude = 70.0,
                timestampMs = i * 30_000L
            )
        }
        val splits = GeoMath.kmSplitsSeconds(pts)
        assertEquals(1, splits.size)
        assertTrue("Expected ~300s 1km split, got ${splits[0]}", splits[0] in 295L..305L)
    }

    @Test
    fun bestTimeForDistanceMillis_picksFastestSlidingWindow() {
        // 2 km straight line, roughly constant pace, ~5 min/km -> ~10 min total.
        val pts = (0..20).map { i ->
            SimplePoint(
                latitude = 20.0 + i * 0.0009, // ~100 m per step
                longitude = 70.0,
                timestampMs = i * 30_000L // 30 s per 100 m => 5:00 min/km
            )
        }
        val best1k = WorkoutAnalyzer.bestTimeForDistanceMillis(pts, 1000.0)
        assertNotNull(best1k)
        assertTrue("Expected ~300000ms 1km best, got $best1k", best1k!! in 295_000L..305_000L)

        // Too short a track for the target distance returns null, not a crash or a bogus value.
        val shortPts = pts.take(3)
        assertNull(WorkoutAnalyzer.bestTimeForDistanceMillis(shortPts, 5000.0))
    }

    @Test
    fun evaluatePersonalRecords_tracksLongestRunAndElevationSeparately() {
        val shortRun = ActivityEntity(
            id = 1L, title = "Short", sportCode = "RUN", startTimeMs = 1_000L, endTimeMs = 2_000L,
            elapsedMillis = 1_000L, movingMillis = 1_000L, distanceMeters = 2_000.0,
            elevationGainMeters = 5.0, elevationLossMeters = 5.0, avgSpeedMps = 2.0, maxSpeedMps = 3.0, calories = 100
        )
        val longRun = ActivityEntity(
            id = 2L, title = "Long", sportCode = "RUN", startTimeMs = 2_000L, endTimeMs = 3_000L,
            elapsedMillis = 1_000L, movingMillis = 1_000L, distanceMeters = 10_000.0,
            elevationGainMeters = 150.0, elevationLossMeters = 140.0, avgSpeedMps = 2.0, maxSpeedMps = 3.0, calories = 500
        )
        val ride = ActivityEntity(
            id = 3L, title = "Ride", sportCode = "RIDE", startTimeMs = 3_000L, endTimeMs = 4_000L,
            elapsedMillis = 1_000L, movingMillis = 1_000L, distanceMeters = 30_000.0,
            elevationGainMeters = 20.0, elevationLossMeters = 20.0, avgSpeedMps = 8.0, maxSpeedMps = 12.0, calories = 700
        )

        val records = WorkoutAnalyzer.evaluatePersonalRecords(
            activities = listOf(shortRun, longRun, ride),
            trackPointsByActivity = emptyMap()
        )
        val byCategory = records.associateBy { PrCategory.fromCode(it.categoryCode) }

        // Longest Run PR must come from the run with the greater distance, not the ride.
        assertEquals(10_000.0, byCategory[PrCategory.LONGEST_RUN]?.valueMetric)
        assertEquals(2L, byCategory[PrCategory.LONGEST_RUN]?.activityId)

        // Longest Ride PR is tracked separately from runs.
        assertEquals(30_000.0, byCategory[PrCategory.LONGEST_RIDE]?.valueMetric)

        // Max elevation PR picks the bigger climb among qualifying (>10 m) activities.
        assertEquals(150.0, byCategory[PrCategory.MAX_ELEVATION]?.valueMetric)
        assertEquals(2L, byCategory[PrCategory.MAX_ELEVATION]?.activityId)
    }

    @Test
    fun computeProgressSnapshot_streakBreaksAfterGapDay() {
        val dayMillis = 24L * 3600L * 1000L
        val today = 20_000L * dayMillis // arbitrary reference "today"
        fun activityOnDay(day: Long) = ActivityEntity(
            title = "Run", sportCode = "RUN", startTimeMs = day * dayMillis + 1,
            endTimeMs = day * dayMillis + 2, elapsedMillis = 1_000L, movingMillis = 1_000L,
            distanceMeters = 2_500.0, elevationGainMeters = 0.0, elevationLossMeters = 0.0,
            avgSpeedMps = 2.5, maxSpeedMps = 3.0, calories = 100
        )

        // Last run was 3 days before "now": streak must be 0, not carried over from an old run.
        val staleSnapshot = WorkoutAnalyzer.computeProgressSnapshot(
            activities = listOf(activityOnDay(20_000L - 3)),
            nowMs = today
        )
        assertEquals(0, staleSnapshot.currentStreakDays)

        // Three consecutive days ending today: streak of 3.
        val consecutiveSnapshot = WorkoutAnalyzer.computeProgressSnapshot(
            activities = listOf(
                activityOnDay(20_000L - 2),
                activityOnDay(20_000L - 1),
                activityOnDay(20_000L)
            ),
            nowMs = today
        )
        assertEquals(3, consecutiveSnapshot.currentStreakDays)
    }

    @Test
    fun estimateOsmTiles_handlesAntimeridianCrossing() {
        val count = GeoMath.estimateOsmTiles(
            north = 1.0,
            south = -1.0,
            east = -179.0,
            west = 179.0,
            minZoom = 8,
            maxZoom = 8
        )
        assertTrue("Expected compact antimeridian tile count, got $count", count in 1..50)
    }

    @Test
    fun kmSplitsSeconds_excludesPausedIntervalDuration() {
        val pts = mutableListOf<SimplePoint>()
        // First 600 m: 6 steps x 100 m @ 30 s
        for (i in 0..6) {
            pts += SimplePoint(20.0 + i * 0.0009, 70.0, timestampMs = i * 30_000L)
        }
        // 10-minute pause marker
        pts += SimplePoint(20.0 + 6 * 0.0009, 70.0, timestampMs = 6 * 30_000L + 600_000L, isPausedSegment = true)
        // Remaining 600 m after pause @ 30 s per 100 m
        for (i in 0..6) {
            pts += SimplePoint(20.0 + (6 + i) * 0.0009, 70.0, timestampMs = 6 * 30_000L + 600_000L + (i + 1) * 30_000L)
        }
        val splits = GeoMath.kmSplitsSeconds(pts)
        assertEquals(1, splits.size)
        assertTrue("Expected ~300s excluding pause, got ${splits[0]}", splits[0] in 270L..340L)
    }

    @Test
    fun formatters_guardNaNAndSanitizeFilenames() {
        assertEquals("--:-- /km", com.example.domain.util.Formatters.formatPace(Double.NaN, com.example.data.prefs.UnitSystem.METRIC))
        assertEquals("0.0 km/h", com.example.domain.util.Formatters.formatSpeed(Double.NaN, com.example.data.prefs.UnitSystem.METRIC))
        assertEquals("Morning_Run_1", com.example.domain.util.Formatters.sanitizeFileName("../Morning Run/1.."))
        assertEquals("route", com.example.domain.util.Formatters.sanitizeFileName("///..", "route"))
    }
}
