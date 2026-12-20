package com.omersusin.ruta.data.export

import com.omersusin.ruta.data.db.BreakMarkerEntity
import com.omersusin.ruta.data.db.DailyStepsEntity
import com.omersusin.ruta.data.db.RoutePointEntity
import com.omersusin.ruta.data.db.WorkoutEntity
import java.time.Instant
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** One workout with its points and markers, as carried by a backup. */
data class BackupWorkout(
    val workout: WorkoutEntity,
    val points: List<RoutePointEntity>,
    val markers: List<BreakMarkerEntity>,
)

/** Parsed Ruta JSON backup (format "ruta-backup" v1). */
data class BackupData(
    val days: List<DailyStepsEntity>,
    val workouts: List<BackupWorkout>,
)

/**
 * Human-readable exports + full backup. CSV/GPX are deliberately plain
 * so they stay useful in a spreadsheet/map tool years later; the JSON
 * backup carries no photo paths (photos stay on the device).
 * TODO(export): hourly buckets could join the JSON (format v2).
 */
object RutaExporter {

    fun dailyStepsCsv(days: List<DailyStepsEntity>): String {
        val lines = mutableListOf("date,epochDay,steps")
        days.sortedBy { it.epochDay }.forEach { day ->
            lines += "${LocalDate.ofEpochDay(day.epochDay)},${day.epochDay},${day.steps}"
        }
        return lines.joinToString("\n") + "\n"
    }

    fun workoutGpx(workout: WorkoutEntity, points: List<RoutePointEntity>): String {
        val startDate = Instant.ofEpochMilli(workout.startedAtMillis).toString()
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        builder.append("<gpx version=\"1.1\" creator=\"Ruta\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        val isRun = workout.mode == "run"
        builder.append(" <trk><name>Ruta ").append(if (isRun) "run " else "walk ").append(startDate)
            .append("</name><type>").append(if (isRun) "running" else "walking").append("</type>\n")
        builder.append("  <trkseg>\n")
        points.sortedBy { it.seq }.forEach { point ->
            builder.append("   <trkpt lat=\"").append(point.latitude)
                .append("\" lon=\"").append(point.longitude).append("\">")
                .append("<time>").append(Instant.ofEpochMilli(point.recordedAtMillis))
                .append("</time></trkpt>\n")
        }
        builder.append("  </trkseg>\n </trk>\n</gpx>\n")
        return builder.toString()
    }

    /**
     * KML for Google My Maps / Earth (Google Maps itself imports KML,
     * not GPX). Coordinates are "longitude,latitude,altitude".
     */
    fun workoutKml(workout: WorkoutEntity, points: List<RoutePointEntity>): String {
        val startDate = Instant.ofEpochMilli(workout.startedAtMillis).toString()
        val coordinates = points.sortedBy { it.seq }.joinToString(" ") { point ->
            "${point.longitude},${point.latitude},0"
        }
        return """
<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
 <Document>
  <name>Ruta walk $startDate</name>
  <Placemark>
   <name>Ruta walk $startDate</name>
   <LineString>
    <tessellate>1</tessellate>
    <coordinates>$coordinates</coordinates>
   </LineString>
  </Placemark>
 </Document>
</kml>
""".trimIndent() + "\n"
    }

    fun backupJson(
        days: List<DailyStepsEntity>,
        workouts: List<BackupWorkout>,
        exportedAtMillis: Long,
    ): String {
        val root = JSONObject()
        root.put("format", "ruta-backup")
        root.put("version", 1)
        root.put("exportedAtMillis", exportedAtMillis)

        val daysArray = JSONArray()
        days.sortedBy { it.epochDay }.forEach { day ->
            daysArray.put(
                JSONObject()
                    .put("epochDay", day.epochDay)
                    .put("steps", day.steps)
                    .put("updatedAtMillis", day.updatedAtMillis),
            )
        }
        root.put("dailySteps", daysArray)

        val workoutsArray = JSONArray()
        workouts.forEach { backup ->
            val w = backup.workout
            val workoutObject = JSONObject()
                .put("startedAtMillis", w.startedAtMillis)
                .put("endedAtMillis", w.endedAtMillis ?: JSONObject.NULL)
                .put("distanceMeters", w.distanceMeters)
                .put("durationSeconds", w.durationSeconds)
                .put("totalDurationSeconds", w.totalDurationSeconds)
                .put("steps", w.steps)
                .put("temperatureC", w.temperatureC?.toDouble() ?: JSONObject.NULL)
                .put("humidityPercent", w.humidityPercent ?: JSONObject.NULL)
                .put("windKph", w.windKph?.toDouble() ?: JSONObject.NULL)
                .put("mode", w.mode)
                .put("gearId", w.gearId ?: JSONObject.NULL)

            val pointsArray = JSONArray()
            backup.points.sortedBy { it.seq }.forEach { point ->
                pointsArray.put(
                    JSONObject()
                        .put("seq", point.seq)
                        .put("latitude", point.latitude)
                        .put("longitude", point.longitude)
                        .put("recordedAtMillis", point.recordedAtMillis)
                        .put("accuracyMeters", point.accuracyMeters.toDouble()),
                )
            }
            workoutObject.put("points", pointsArray)

            val markersArray = JSONArray()
            backup.markers.forEach { marker ->
                markersArray.put(
                    JSONObject()
                        .put("kind", marker.kind)
                        .put("latitude", marker.latitude)
                        .put("longitude", marker.longitude)
                        .put("startedAtMillis", marker.startedAtMillis)
                        .put("endedAtMillis", marker.endedAtMillis ?: JSONObject.NULL)
                        .put("note", marker.note ?: JSONObject.NULL),
                )
            }
            workoutObject.put("markers", markersArray)
            workoutsArray.put(workoutObject)
        }
        root.put("workouts", workoutsArray)
        return root.toString()
    }

    /**
     * Parses a v1 backup. Entities come back with id/workoutId zeroed —
     * import assigns fresh ids. @throws IllegalArgumentException on any
     * malformed or unsupported input (callers show a friendly message).
     */
    fun parseBackupJson(text: String): BackupData {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid Ruta backup", e)
        }
        if (root.optString("format") != "ruta-backup" || root.optInt("version", 0) != 1) {
            throw IllegalArgumentException("Unsupported backup format")
        }
        val days = mutableListOf<DailyStepsEntity>()
        val daysArray = root.optJSONArray("dailySteps") ?: JSONArray()
        for (i in 0 until daysArray.length()) {
            val day = daysArray.getJSONObject(i)
            days += DailyStepsEntity(
                epochDay = day.getLong("epochDay"),
                steps = day.getLong("steps"),
                updatedAtMillis = day.optLong("updatedAtMillis", 0L),
            )
        }
        val workouts = mutableListOf<BackupWorkout>()
        val workoutsArray = root.optJSONArray("workouts") ?: JSONArray()
        for (i in 0 until workoutsArray.length()) {
            val w = workoutsArray.getJSONObject(i)
            val workout = WorkoutEntity(
                id = 0,
                startedAtMillis = w.getLong("startedAtMillis"),
                endedAtMillis = if (w.isNull("endedAtMillis")) null else w.getLong("endedAtMillis"),
                distanceMeters = w.optDouble("distanceMeters", 0.0),
                durationSeconds = w.optLong("durationSeconds", 0L),
                totalDurationSeconds = w.optLong("totalDurationSeconds", 0L),
                steps = w.optLong("steps", 0L),
                temperatureC = if (w.isNull("temperatureC")) null else w.optDouble("temperatureC").toFloat(),
                humidityPercent = if (w.isNull("humidityPercent")) null else w.optInt("humidityPercent"),
                windKph = if (w.isNull("windKph")) null else w.optDouble("windKph").toFloat(),
                mode = w.optString("mode", "walk"),
                gearId = if (w.isNull("gearId")) null else w.optString("gearId").takeIf { it.isNotBlank() },
            )
            val points = mutableListOf<RoutePointEntity>()
            val pointsArray = w.optJSONArray("points") ?: JSONArray()
            for (j in 0 until pointsArray.length()) {
                val p = pointsArray.getJSONObject(j)
                points += RoutePointEntity(
                    id = 0,
                    workoutId = 0,
                    seq = p.optInt("seq", j),
                    latitude = p.getDouble("latitude"),
                    longitude = p.getDouble("longitude"),
                    recordedAtMillis = p.optLong("recordedAtMillis", 0L),
                    accuracyMeters = p.optDouble("accuracyMeters", 0.0).toFloat(),
                )
            }
            val markers = mutableListOf<BreakMarkerEntity>()
            val markersArray = w.optJSONArray("markers") ?: JSONArray()
            for (j in 0 until markersArray.length()) {
                val m = markersArray.getJSONObject(j)
                markers += BreakMarkerEntity(
                    id = 0,
                    workoutId = 0,
                    latitude = m.getDouble("latitude"),
                    longitude = m.getDouble("longitude"),
                    startedAtMillis = m.optLong("startedAtMillis", 0L),
                    endedAtMillis = if (m.isNull("endedAtMillis")) null else m.getLong("endedAtMillis"),
                    kind = m.optString("kind", "break"),
                    photoPath = null,
                    note = if (m.isNull("note")) null else m.optString("note"),
                )
            }
            workouts += BackupWorkout(workout, points, markers)
        }
        return BackupData(days, workouts)
    }
}
