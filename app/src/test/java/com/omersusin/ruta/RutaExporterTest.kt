package com.omersusin.ruta

import com.omersusin.ruta.data.db.BreakMarkerEntity
import com.omersusin.ruta.data.db.DailyStepsEntity
import com.omersusin.ruta.data.db.RoutePointEntity
import com.omersusin.ruta.data.db.WorkoutEntity
import com.omersusin.ruta.data.export.BackupWorkout
import com.omersusin.ruta.data.export.RutaExporter
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RutaExporterTest {

    private val workout = WorkoutEntity(
        id = 7,
        startedAtMillis = 1_700_000_000_000L,
        endedAtMillis = 1_700_003_600_000L,
        distanceMeters = 4200.0,
        durationSeconds = 3600,
        totalDurationSeconds = 3720,
        steps = 5680,
        temperatureC = 12f,
        humidityPercent = 55,
        windKph = null,
    )
    private val points = listOf(
        RoutePointEntity(1, 7, 0, 41.0082, 28.9784, 1_700_000_000_000L, 8f),
        RoutePointEntity(2, 7, 1, 41.0120, 28.9850, 1_700_001_800_000L, 12f),
    )
    private val markers = listOf(
        BreakMarkerEntity(
            id = 3, workoutId = 7, latitude = 41.01, longitude = 28.98,
            startedAtMillis = 1_700_001_000_000L, endedAtMillis = 1_700_001_600_000L,
            kind = "marker", photoPath = "/secret/photo.jpg", note = "seaside",
        ),
    )

    @Test
    fun csvIsHumanReadableAndSorted() {
        val day = LocalDate.of(2026, 12, 14).toEpochDay()
        val csv = RutaExporter.dailyStepsCsv(
            listOf(
                DailyStepsEntity(day + 1, 100, 0),
                DailyStepsEntity(day, 8412, 0),
            ),
        )
        val lines = csv.trim().lines()
        assertEquals("date,epochDay,steps", lines[0])
        assertEquals("2026-12-14,$day,8412", lines[1])
        assertEquals(3, lines.size)
    }

    @Test
    fun gpxMarksRunModeAsRunning() {
        val gpx = RutaExporter.workoutGpx(workout.copy(mode = "run"), points)
        assertTrue(gpx.contains("<type>running</type>"))
        assertTrue(gpx.contains("Ruta run "))
    }

    @Test
    fun gpxKeepsWalkingTypeForWalks() {
        val gpx = RutaExporter.workoutGpx(workout, points)
        assertTrue(gpx.contains("<type>walking</type>"))
    }

    @Test
    fun gpxContainsTrackPointsInOrder() {
        val gpx = RutaExporter.workoutGpx(workout, points.reversed())
        assertTrue(gpx.contains("<gpx version=\"1.1\""))
        assertTrue(gpx.indexOf("41.0082") < gpx.indexOf("41.012"))
        assertTrue(gpx.contains("</trkpt>"))
    }

    @Test
    fun kmlUsesLongitudeLatitudeOrder() {
        val kml = RutaExporter.workoutKml(workout, points)
        assertTrue(kml.contains("<LineString>"))
        // KML coordinates are lon,lat,alt — reversed vs GPX attributes.
        assertTrue(kml.contains("28.9784,41.0082,0"))
        assertTrue(kml.indexOf("28.9784") < kml.indexOf("28.985"))
    }

    @Test
    fun backupJsonRoundTripsWithoutPhotoPaths() {
        val day = LocalDate.of(2026, 12, 14).toEpochDay()
        val json = RutaExporter.backupJson(
            days = listOf(DailyStepsEntity(day, 8412, 123L)),
            workouts = listOf(BackupWorkout(workout, points, markers)),
            exportedAtMillis = 999L,
        )
        // Photos must never leave the device inside a backup.
        assertTrue(!json.contains("photo.jpg"))

        val parsed = RutaExporter.parseBackupJson(json)
        assertEquals(1, parsed.days.size)
        assertEquals(8412L, parsed.days[0].steps)
        assertEquals(1, parsed.workouts.size)
        assertEquals(0L, parsed.workouts[0].workout.id)
        assertEquals(4200.0, parsed.workouts[0].workout.distanceMeters, 0.001)
        assertEquals(12f, parsed.workouts[0].workout.temperatureC)
        assertNull(parsed.workouts[0].workout.windKph)
        assertEquals(2, parsed.workouts[0].points.size)
        assertEquals("41.0082", parsed.workouts[0].points[0].latitude.toString().take(7))
        assertEquals("seaside", parsed.workouts[0].markers[0].note)
        assertNull(parsed.workouts[0].markers[0].photoPath)
    }

    @Test
    fun backupJsonRoundTripsGearId() {
        val json = RutaExporter.backupJson(
            days = emptyList(),
            workouts = listOf(
                BackupWorkout(workout.copy(mode = "run", gearId = "shoe-123"), points, markers),
            ),
            exportedAtMillis = 999L,
        )
        val parsed = RutaExporter.parseBackupJson(json)
        assertEquals("shoe-123", parsed.workouts[0].workout.gearId)
    }

    @Test
    fun backupJsonKeepsNullGearIdForUnassignedRuns() {
        val json = RutaExporter.backupJson(
            days = emptyList(),
            workouts = listOf(BackupWorkout(workout.copy(mode = "run"), points, markers)),
            exportedAtMillis = 999L,
        )
        assertNull(RutaExporter.parseBackupJson(json).workouts[0].workout.gearId)
    }

    @Test
    fun legacyBackupWithoutGearIdParsesWithNull() {
        val json = RutaExporter.backupJson(
            days = emptyList(),
            workouts = listOf(
                BackupWorkout(workout.copy(mode = "run", gearId = "shoe-123"), points, markers),
            ),
            exportedAtMillis = 999L,
        )
        // Simulate a v1 backup written before the optional gearId field existed.
        val root = JSONObject(json)
        val legacyWorkout = root.getJSONArray("workouts").getJSONObject(0)
        legacyWorkout.remove("gearId")
        assertTrue(!legacyWorkout.has("gearId"))
        val parsed = RutaExporter.parseBackupJson(root.toString())
        assertNull(parsed.workouts[0].workout.gearId)
        assertEquals(4200.0, parsed.workouts[0].workout.distanceMeters, 0.001)
    }

    @Test
    fun blankGearIdParsesAsNull() {
        val json = RutaExporter.backupJson(
            days = emptyList(),
            workouts = listOf(
                BackupWorkout(workout.copy(mode = "run", gearId = "   "), points, markers),
            ),
            exportedAtMillis = 999L,
        )
        assertNull(RutaExporter.parseBackupJson(json).workouts[0].workout.gearId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseRejectsForeignJson() {
        RutaExporter.parseBackupJson("""{"hello": "world"}""")
    }
}
