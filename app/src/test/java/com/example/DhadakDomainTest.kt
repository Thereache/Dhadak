package com.example

import com.example.data.gpx.GpxManager
import com.example.domain.model.SimplePoint
import com.example.domain.util.GeoMath
import com.example.domain.util.WorkoutAnalyzer
import org.junit.Assert.assertEquals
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
}
