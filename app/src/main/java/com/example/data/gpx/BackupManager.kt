package com.example.data.gpx

import com.example.data.db.ActivityEntity
import com.example.data.db.GearItemEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.SavedRouteEntity
import com.example.data.db.SplitEntity
import com.example.data.db.TrackPointEntity
import com.example.data.map.MapStyle
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.data.prefs.UserPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

data class FullBackupPayload(
    val preferences: UserPreferences,
    val gear: List<GearItemEntity>,
    val activities: List<ActivityEntity>,
    val trackPoints: List<TrackPointEntity>,
    val splits: List<SplitEntity>,
    val routes: List<SavedRouteEntity>,
    val segments: List<LocalSegmentEntity>
)

object BackupManager {
    private const val BACKUP_VERSION = 1
    const val MAX_BACKUP_BYTES = 50 * 1024 * 1024 // 50 MB safety cap against OOM

    /** Reads at most [maxBytes] from [input]; returns null if the stream exceeds the cap. */
    fun readBoundedUtf8(input: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun serialize(payload: FullBackupPayload): String {
        val root = JSONObject()
        root.put("app", "Dhadak")
        root.put("version", BACKUP_VERSION)
        root.put("exportedAtMs", System.currentTimeMillis())

        root.put("preferences", JSONObject().apply {
            put("athleteName", payload.preferences.athleteName)
            put("themeMode", payload.preferences.themeMode.name)
            put("unitSystem", payload.preferences.unitSystem.name)
            put("autoPauseEnabled", payload.preferences.autoPauseEnabled)
            put("autoPauseSpeedMps", payload.preferences.autoPauseSpeedMps)
            put("voiceCuesEnabled", payload.preferences.voiceCuesEnabled)
            put("voiceCueIntervalKm", payload.preferences.voiceCueIntervalKm)
            put("bandAlertsEnabled", payload.preferences.bandAlertsEnabled)
            put("offRouteAlertsEnabled", payload.preferences.offRouteAlertsEnabled)
            put("showOnLockScreenEnabled", payload.preferences.showOnLockScreenEnabled)
            put("minGpsAccuracyMeters", payload.preferences.minGpsAccuracyMeters.toDouble())
            put("weeklyDistanceGoalKm", payload.preferences.weeklyDistanceGoalKm)
            put("weeklyTimeGoalMinutes", payload.preferences.weeklyTimeGoalMinutes)
            put("defaultSport", payload.preferences.defaultSport)
            put("bodyWeightKg", payload.preferences.bodyWeightKg)
            put("mapStyle", payload.preferences.mapStyle.name)
        })

        root.put("gear", JSONArray().apply {
            payload.gear.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("brandModel", g.brandModel)
                    put("categoryCode", g.categoryCode)
                    put("initialDistanceMeters", g.initialDistanceMeters)
                    put("accumulatedDistanceMeters", g.accumulatedDistanceMeters)
                    put("maxDistanceMeters", g.maxDistanceMeters)
                    put("isDefaultForSport", g.isDefaultForSport)
                    put("isRetired", g.isRetired)
                    put("notes", g.notes)
                    put("createdAtMs", g.createdAtMs)
                })
            }
        })

        root.put("activities", JSONArray().apply {
            payload.activities.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("title", a.title)
                    put("notes", a.notes)
                    put("sportCode", a.sportCode)
                    put("startTimeMs", a.startTimeMs)
                    put("endTimeMs", a.endTimeMs)
                    put("elapsedMillis", a.elapsedMillis)
                    put("movingMillis", a.movingMillis)
                    put("distanceMeters", a.distanceMeters)
                    put("elevationGainMeters", a.elevationGainMeters)
                    put("elevationLossMeters", a.elevationLossMeters)
                    put("avgSpeedMps", a.avgSpeedMps)
                    put("maxSpeedMps", a.maxSpeedMps)
                    put("calories", a.calories)
                    put("effortRating", a.effortRating)
                    if (a.gearId != null) put("gearId", a.gearId)
                    put("source", a.source)
                    put("previewPathEncoded", a.previewPathEncoded)
                    put("prCount", a.prCount)
                })
            }
        })

        root.put("trackPoints", JSONArray().apply {
            payload.trackPoints.forEach { p ->
                put(JSONObject().apply {
                    put("activityId", p.activityId)
                    put("seqIndex", p.seqIndex)
                    put("latitude", p.latitude)
                    put("longitude", p.longitude)
                    put("elevation", p.elevation)
                    put("timestampMs", p.timestampMs)
                    put("accuracy", p.accuracy.toDouble())
                    put("speedMps", p.speedMps)
                    put("isPausedSegment", p.isPausedSegment)
                })
            }
        })

        root.put("splits", JSONArray().apply {
            payload.splits.forEach { s ->
                put(JSONObject().apply {
                    put("activityId", s.activityId)
                    put("splitNumber", s.splitNumber)
                    put("distanceMeters", s.distanceMeters)
                    put("durationMillis", s.durationMillis)
                    put("elevationDeltaMeters", s.elevationDeltaMeters)
                    put("avgSpeedMps", s.avgSpeedMps)
                })
            }
        })

        root.put("routes", JSONArray().apply {
            payload.routes.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("description", r.description)
                    put("sportCode", r.sportCode)
                    put("distanceMeters", r.distanceMeters)
                    put("elevationGainMeters", r.elevationGainMeters)
                    put("pointsJson", r.pointsJson)
                    put("createdAtMs", r.createdAtMs)
                })
            }
        })

        root.put("segments", JSONArray().apply {
            payload.segments.forEach { seg ->
                put(JSONObject().apply {
                    put("id", seg.id)
                    put("name", seg.name)
                    put("sportCode", seg.sportCode)
                    put("startLat", seg.startLat)
                    put("startLon", seg.startLon)
                    put("endLat", seg.endLat)
                    put("endLon", seg.endLon)
                    put("distanceMeters", seg.distanceMeters)
                    put("elevationDeltaMeters", seg.elevationDeltaMeters)
                    put("pointsJson", seg.pointsJson)
                    put("createdAtMs", seg.createdAtMs)
                    if (seg.sourceActivityId != null) put("sourceActivityId", seg.sourceActivityId)
                })
            }
        })

        return root.toString()
    }

    fun deserialize(json: String): FullBackupPayload? {
        return runCatching {
            if (json.length > MAX_BACKUP_BYTES) return null
            val root = JSONObject(json)
            if (root.optString("app") != "Dhadak") return null
            val version = root.optInt("version", 1)
            if (version < 1 || version > BACKUP_VERSION) return null

            val prefObj = root.optJSONObject("preferences") ?: JSONObject()
            val prefs = UserPreferences(
                athleteName = prefObj.optString("athleteName", "Athlete").take(80).ifBlank { "Athlete" },
                themeMode = runCatching { ThemeMode.valueOf(prefObj.optString("themeMode", "SYSTEM")) }
                    .getOrDefault(ThemeMode.SYSTEM),
                unitSystem = runCatching { UnitSystem.valueOf(prefObj.optString("unitSystem", "METRIC")) }
                    .getOrDefault(UnitSystem.METRIC),
                autoPauseEnabled = prefObj.optBoolean("autoPauseEnabled", true),
                autoPauseSpeedMps = finiteDouble(prefObj, "autoPauseSpeedMps", 0.6).coerceIn(0.2, 2.5),
                voiceCuesEnabled = prefObj.optBoolean("voiceCuesEnabled", true),
                voiceCueIntervalKm = finiteDouble(prefObj, "voiceCueIntervalKm", 1.0).coerceIn(0.25, 10.0),
                bandAlertsEnabled = prefObj.optBoolean("bandAlertsEnabled", true),
                offRouteAlertsEnabled = prefObj.optBoolean("offRouteAlertsEnabled", true),
                showOnLockScreenEnabled = prefObj.optBoolean("showOnLockScreenEnabled", false),
                minGpsAccuracyMeters = finiteDouble(prefObj, "minGpsAccuracyMeters", 25.0).toFloat().coerceIn(5f, 100f),
                weeklyDistanceGoalKm = finiteDouble(prefObj, "weeklyDistanceGoalKm", 25.0).coerceAtLeast(1.0),
                weeklyTimeGoalMinutes = finiteDouble(prefObj, "weeklyTimeGoalMinutes", 180.0).coerceAtLeast(15.0),
                defaultSport = prefObj.optString("defaultSport", "RUN"),
                bodyWeightKg = finiteDouble(prefObj, "bodyWeightKg", 70.0).coerceIn(25.0, 250.0),
                mapStyle = MapStyle.fromName(prefObj.optString("mapStyle", MapStyle.AUTO.name))
            )

            val gearArr = root.optJSONArray("gear") ?: JSONArray()
            val gear = buildList(gearArr.length()) {
                for (i in 0 until gearArr.length()) {
                    val o = gearArr.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim()
                    if (name.isEmpty()) continue
                    add(
                        GearItemEntity(
                            id = o.optLong("id", 0L),
                            name = name,
                            brandModel = o.optString("brandModel", ""),
                            categoryCode = o.optString("categoryCode", "SHOES"),
                            initialDistanceMeters = finiteDouble(o, "initialDistanceMeters", 0.0).coerceAtLeast(0.0),
                            accumulatedDistanceMeters = finiteDouble(o, "accumulatedDistanceMeters", 0.0).coerceAtLeast(0.0),
                            maxDistanceMeters = finiteDouble(o, "maxDistanceMeters", 600_000.0).coerceAtLeast(1000.0),
                            isDefaultForSport = o.optBoolean("isDefaultForSport", false),
                            isRetired = o.optBoolean("isRetired", false),
                            notes = o.optString("notes", ""),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
                        )
                    )
                }
            }

            val validGearIds = gear.map { it.id }.filter { it > 0L }.toSet()

            val actArr = root.optJSONArray("activities") ?: JSONArray()
            val activities = buildList(actArr.length()) {
                for (i in 0 until actArr.length()) {
                    val o = actArr.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    val startMs = o.optLong("startTimeMs", -1L)
                    if (title.isEmpty() || startMs < 0L) continue
                    val rawGearId = optNullableLong(o, "gearId")
                    add(
                        ActivityEntity(
                            id = o.optLong("id", 0L),
                            title = title,
                            notes = o.optString("notes", ""),
                            sportCode = o.optString("sportCode", "RUN"),
                            startTimeMs = startMs,
                            endTimeMs = o.optLong("endTimeMs", startMs).coerceAtLeast(startMs),
                            elapsedMillis = o.optLong("elapsedMillis", 0L).coerceAtLeast(0L),
                            movingMillis = o.optLong("movingMillis", 0L).coerceAtLeast(0L),
                            distanceMeters = finiteDouble(o, "distanceMeters", 0.0).coerceAtLeast(0.0),
                            elevationGainMeters = finiteDouble(o, "elevationGainMeters", 0.0).coerceAtLeast(0.0),
                            elevationLossMeters = finiteDouble(o, "elevationLossMeters", 0.0).coerceAtLeast(0.0),
                            avgSpeedMps = finiteDouble(o, "avgSpeedMps", 0.0).coerceAtLeast(0.0),
                            maxSpeedMps = finiteDouble(o, "maxSpeedMps", 0.0).coerceAtLeast(0.0),
                            calories = o.optInt("calories", 0).coerceAtLeast(0),
                            effortRating = o.optInt("effortRating", 5).coerceIn(1, 10),
                            gearId = rawGearId?.takeIf { it in validGearIds },
                            source = o.optString("source", "RECORDED"),
                            previewPathEncoded = o.optString("previewPathEncoded", ""),
                            prCount = o.optInt("prCount", 0).coerceAtLeast(0)
                        )
                    )
                }
            }

            val validActivityIds = activities.map { it.id }.filter { it > 0L }.toSet()

            val tpArr = root.optJSONArray("trackPoints") ?: JSONArray()
            val trackPoints = buildList(tpArr.length()) {
                for (i in 0 until tpArr.length()) {
                    val o = tpArr.optJSONObject(i) ?: continue
                    val activityId = o.optLong("activityId", -1L)
                    // Skip orphaned track points so a foreign-key violation cannot abort the whole restore.
                    if (activityId !in validActivityIds) continue
                    val lat = finiteDouble(o, "latitude", Double.NaN)
                    val lon = finiteDouble(o, "longitude", Double.NaN)
                    if (!isValidCoord(lat, lon)) continue
                    add(
                        TrackPointEntity(
                            activityId = activityId,
                            seqIndex = o.optInt("seqIndex", i).coerceAtLeast(0),
                            latitude = lat,
                            longitude = lon,
                            elevation = finiteDouble(o, "elevation", 0.0),
                            timestampMs = o.optLong("timestampMs", 0L).coerceAtLeast(0L),
                            accuracy = finiteDouble(o, "accuracy", 0.0).toFloat().coerceAtLeast(0f),
                            speedMps = finiteDouble(o, "speedMps", 0.0).coerceAtLeast(0.0),
                            isPausedSegment = o.optBoolean("isPausedSegment", false)
                        )
                    )
                }
            }

            val splitArr = root.optJSONArray("splits") ?: JSONArray()
            val splits = buildList(splitArr.length()) {
                for (i in 0 until splitArr.length()) {
                    val o = splitArr.optJSONObject(i) ?: continue
                    val activityId = o.optLong("activityId", -1L)
                    if (activityId !in validActivityIds) continue
                    add(
                        SplitEntity(
                            activityId = activityId,
                            splitNumber = o.optInt("splitNumber", i + 1).coerceAtLeast(1),
                            distanceMeters = finiteDouble(o, "distanceMeters", 0.0).coerceAtLeast(0.0),
                            durationMillis = o.optLong("durationMillis", 0L).coerceAtLeast(0L),
                            elevationDeltaMeters = finiteDouble(o, "elevationDeltaMeters", 0.0),
                            avgSpeedMps = finiteDouble(o, "avgSpeedMps", 0.0).coerceAtLeast(0.0)
                        )
                    )
                }
            }

            val routeArr = root.optJSONArray("routes") ?: JSONArray()
            val routes = buildList(routeArr.length()) {
                for (i in 0 until routeArr.length()) {
                    val o = routeArr.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim()
                    if (name.isEmpty()) continue
                    add(
                        SavedRouteEntity(
                            id = o.optLong("id", 0L),
                            name = name,
                            description = o.optString("description", ""),
                            sportCode = o.optString("sportCode", "RUN"),
                            distanceMeters = finiteDouble(o, "distanceMeters", 0.0).coerceAtLeast(0.0),
                            elevationGainMeters = finiteDouble(o, "elevationGainMeters", 0.0).coerceAtLeast(0.0),
                            pointsJson = o.optString("pointsJson", "[]"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()).coerceAtLeast(0L)
                        )
                    )
                }
            }

            val segArr = root.optJSONArray("segments") ?: JSONArray()
            val segments = buildList(segArr.length()) {
                for (i in 0 until segArr.length()) {
                    val o = segArr.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim()
                    val startLat = finiteDouble(o, "startLat", Double.NaN)
                    val startLon = finiteDouble(o, "startLon", Double.NaN)
                    val endLat = finiteDouble(o, "endLat", Double.NaN)
                    val endLon = finiteDouble(o, "endLon", Double.NaN)
                    if (name.isEmpty() || !isValidCoord(startLat, startLon) || !isValidCoord(endLat, endLon)) continue
                    val srcActId = optNullableLong(o, "sourceActivityId")?.takeIf { it in validActivityIds }
                    add(
                        LocalSegmentEntity(
                            id = o.optLong("id", 0L),
                            name = name,
                            sportCode = o.optString("sportCode", "RUN"),
                            startLat = startLat,
                            startLon = startLon,
                            endLat = endLat,
                            endLon = endLon,
                            distanceMeters = finiteDouble(o, "distanceMeters", 0.0).coerceAtLeast(0.0),
                            elevationDeltaMeters = finiteDouble(o, "elevationDeltaMeters", 0.0),
                            pointsJson = o.optString("pointsJson", "[]"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()).coerceAtLeast(0L),
                            sourceActivityId = srcActId
                        )
                    )
                }
            }

            FullBackupPayload(
                preferences = prefs,
                gear = gear,
                activities = activities,
                trackPoints = trackPoints,
                splits = splits,
                routes = routes,
                segments = segments
            )
        }.getOrNull()
    }

    private fun optNullableLong(o: JSONObject, key: String): Long? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optLong(key, Long.MIN_VALUE)
        return if (v == Long.MIN_VALUE || v <= 0L) null else v
    }

    private fun finiteDouble(o: JSONObject, key: String, fallback: Double): Double {
        if (!o.has(key) || o.isNull(key)) return fallback
        val v = o.optDouble(key, fallback)
        return if (v.isFinite()) v else fallback
    }

    private fun isValidCoord(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0
}
