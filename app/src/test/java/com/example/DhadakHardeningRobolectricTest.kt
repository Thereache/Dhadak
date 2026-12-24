package com.example

import com.example.data.db.ActivityEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.TrackPointEntity
import com.example.data.gpx.BackupManager
import com.example.data.gpx.FullBackupPayload
import com.example.data.gpx.GpxManager
import com.example.data.map.MapStyle
import com.example.data.prefs.UserPreferences
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.WorkoutAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DhadakHardeningRobolectricTest {

    @Test
    fun backupRoundTrip_preservesMapStyleAndHandlesNullGearAndOrphans() {
        val act = ActivityEntity(
            id = 42L,
            title = "Morning Run",
            sportCode = "RUN",
            startTimeMs = 1_700_000_000_000L,
            endTimeMs = 1_700_000_600_000L,
            elapsedMillis = 600_000L,
            movingMillis = 600_000L,
            distanceMeters = 2000.0,
            elevationGainMeters = 10.0,
            elevationLossMeters = 10.0,
            avgSpeedMps = 3.3,
            maxSpeedMps = 4.0,
            calories = 150,
            gearId = null
        )
        val orphanPoint = TrackPointEntity(
            activityId = 999L,
            seqIndex = 0,
            latitude = 23.0,
            longitude = 72.5,
            elevation = 50.0,
            timestampMs = 1_700_000_000_000L,
            accuracy = 5f,
            speedMps = 3.0
        )
        val validPoint = orphanPoint.copy(activityId = 42L)
        val json = BackupManager.serialize(
            FullBackupPayload(
                preferences = UserPreferences(mapStyle = MapStyle.BRIGHT),
                gear = emptyList(),
                activities = listOf(act),
                trackPoints = listOf(validPoint, orphanPoint),
                splits = emptyList(),
                routes = emptyList(),
                segments = emptyList()
            )
        )
        val restored = BackupManager.deserialize(json)
        assertNotNull(restored)
        assertEquals(MapStyle.BRIGHT, restored!!.preferences.mapStyle)
        assertNull(restored.activities.first().gearId)
        assertEquals(1, restored.trackPoints.size)
        assertEquals(42L, restored.trackPoints.first().activityId)

        val explicitNullJson = json.replace("\"title\":\"Morning Run\"", "\"gearId\":null,\"title\":\"Morning Run\"")
        val restoredExplicitNull = BackupManager.deserialize(explicitNullJson)
        assertNotNull(restoredExplicitNull)
        assertNull(restoredExplicitNull!!.activities.first().gearId)

        val badVersionJson = json.replace("\"version\":1", "\"version\":99")
        assertNull(BackupManager.deserialize(badVersionJson))
    }

    @Test
    fun gpxParse_prefersTrackNameAndDropsInvalidCoordinates() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <wpt lat="23.0" lon="72.5"><name>Coffee Shop</name></wpt>
              <trk><name>Riverfront 5K</name><type>running</type><trkseg>
                <trkpt lat="999.0" lon="72.5"><ele>50.0</ele><time>2026-01-01T06:00:00Z</time></trkpt>
                <trkpt lat="23.0225" lon="72.5714"><ele>53.0</ele><time>2026-01-01T06:00:00Z</time></trkpt>
                <trkpt lat="23.0315" lon="72.5714"><ele>55.0</ele><time>2026-01-01T06:05:00Z</time></trkpt>
              </trkseg></trk>
            </gpx>
        """.trimIndent()
        val parsed = GpxManager.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        assertNotNull(parsed)
        assertEquals("Riverfront 5K", parsed!!.name)
        assertEquals(2, parsed.points.size)

        val xxe = """
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <gpx version="1.1"><trk><name>&xxe;</name><trkseg>
              <trkpt lat="23.0" lon="72.5"/>
              <trkpt lat="23.01" lon="72.5"/>
            </trkseg></trk></gpx>
        """.trimIndent()
        assertNull(GpxManager.parseString(xxe))
    }

    @Test
    fun progressSnapshot_bucketsEarlyMorningRunInLocalTimezone() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val cal = Calendar.getInstance(ist).apply {
            set(2026, Calendar.DECEMBER, 24, 3, 30, 0) // 03:30 IST = 22:00 UTC previous day!
            set(Calendar.MILLISECOND, 0)
        }
        val runMs = cal.timeInMillis
        val nowMs = runMs + 6 * 3600_000L // 09:30 IST same local day
        val act = ActivityEntity(
            id = 1L, title = "Early Run", sportCode = "RUN",
            startTimeMs = runMs, endTimeMs = runMs + 1800_000L,
            elapsedMillis = 1800_000L, movingMillis = 1800_000L,
            distanceMeters = 5000.0, elevationGainMeters = 0.0, elevationLossMeters = 0.0,
            avgSpeedMps = 2.77, maxSpeedMps = 3.5, calories = 300
        )
        val snap = WorkoutAnalyzer.computeProgressSnapshot(listOf(act), nowMs = nowMs, timeZone = ist)
        assertEquals(1, snap.currentStreakDays)
        assertEquals(1, snap.recentMonthDays.last().activityCount)
    }

    @Test
    fun matchSegmentEffort_excludesPausedTimeAndComputeSplitsInterpolates() {
        val pts = (0..12).map { i ->
            val pauseGap = if (i >= 6) 120_000L else 0L
            SimplePoint(
                latitude = 23.0 + i * 0.0009,
                longitude = 72.5,
                elevation = 50.0,
                timestampMs = 1_000_000L + i * 30_000L + pauseGap,
                isPausedSegment = (i == 5)
            )
        }
        val splits = WorkoutAnalyzer.computeSplits(1L, pts, 1000.0)
        assertTrue(splits.isNotEmpty())
        assertTrue("First split duration should exclude pause gap: ${splits[0].durationMillis}", splits[0].durationMillis < 360_000L)

        val seg = LocalSegmentEntity(
            id = 10L, name = "Straight", sportCode = "RUN",
            startLat = pts.first().latitude, startLon = pts.first().longitude,
            endLat = pts.last().latitude, endLon = pts.last().longitude,
            distanceMeters = 1000.0, elevationDeltaMeters = 0.0,
            pointsJson = "[]", createdAtMs = 1L
        )
        val act = ActivityEntity(
            id = 1L, title = "Run", sportCode = "RUN",
            startTimeMs = 1_000_000L, endTimeMs = 1_600_000L,
            elapsedMillis = 600_000L, movingMillis = 360_000L,
            distanceMeters = 1200.0, elevationGainMeters = 0.0, elevationLossMeters = 0.0,
            avgSpeedMps = 3.0, maxSpeedMps = 4.0, calories = 100
        )
        val effort = WorkoutAnalyzer.matchSegmentEffort(seg, act, pts)
        assertNotNull(effort)
        assertTrue("Segment effort should exclude pause gap: ${effort!!.elapsedMillis}", effort.elapsedMillis < 400_000L)

        val motion = WorkoutAnalyzer.computeMotionStats(pts, 1000.0, SportType.RUN)
        assertTrue(motion.movingMillis < 400_000L)
        assertTrue(motion.maxSpeedMps > 0.0)
    }
}
