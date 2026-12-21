package com.example

import com.example.data.gpx.GpxManager
import com.example.domain.model.SimplePoint
import com.example.domain.util.AutoResumeDetector
import com.example.domain.util.GeoMath
import com.example.domain.util.StationaryTracker
import com.example.domain.util.WorkoutAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
}
