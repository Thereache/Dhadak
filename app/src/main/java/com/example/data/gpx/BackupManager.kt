package com.example.data.gpx

import com.example.data.db.ActivityEntity
import com.example.data.db.GearItemEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.SavedRouteEntity
import com.example.data.db.SplitEntity
import com.example.data.db.TrackPointEntity
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.data.prefs.UserPreferences
import org.json.JSONArray
import org.json.JSONObject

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
            put("minGpsAccuracyMeters", payload.preferences.minGpsAccuracyMeters.toDouble())
            put("weeklyDistanceGoalKm", payload.preferences.weeklyDistanceGoalKm)
            put("weeklyTimeGoalMinutes", payload.preferences.weeklyTimeGoalMinutes)
            put("defaultSport", payload.preferences.defaultSport)
            put("bodyWeightKg", payload.preferences.bodyWeightKg)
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
            val root = JSONObject(json)
            if (root.optString("app") != "Dhadak") return null

            val prefObj = root.optJSONObject("preferences") ?: JSONObject()
            val prefs = UserPreferences(
                athleteName = prefObj.optString("athleteName", "Athlete"),
                themeMode = runCatching { ThemeMode.valueOf(prefObj.optString("themeMode", "SYSTEM")) }
                    .getOrDefault(ThemeMode.SYSTEM),
                unitSystem = runCatching { UnitSystem.valueOf(prefObj.optString("unitSystem", "METRIC")) }
                    .getOrDefault(UnitSystem.METRIC),
                autoPauseEnabled = prefObj.optBoolean("autoPauseEnabled", true),
                autoPauseSpeedMps = prefObj.optDouble("autoPauseSpeedMps", 0.6),
                voiceCuesEnabled = prefObj.optBoolean("voiceCuesEnabled", true),
                voiceCueIntervalKm = prefObj.optDouble("voiceCueIntervalKm", 1.0),
                bandAlertsEnabled = prefObj.optBoolean("bandAlertsEnabled", true),
                minGpsAccuracyMeters = prefObj.optDouble("minGpsAccuracyMeters", 25.0).toFloat(),
                weeklyDistanceGoalKm = prefObj.optDouble("weeklyDistanceGoalKm", 25.0),
                weeklyTimeGoalMinutes = prefObj.optDouble("weeklyTimeGoalMinutes", 180.0),
                defaultSport = prefObj.optString("defaultSport", "RUN"),
                bodyWeightKg = prefObj.optDouble("bodyWeightKg", 70.0)
            )

            val gearArr = root.optJSONArray("gear") ?: JSONArray()
            val gear = buildList(gearArr.length()) {
                for (i in 0 until gearArr.length()) {
                    val o = gearArr.getJSONObject(i)
                    add(
                        GearItemEntity(
                            id = o.optLong("id", 0L),
                            name = o.getString("name"),
                            brandModel = o.optString("brandModel", ""),
                            categoryCode = o.optString("categoryCode", "SHOES"),
                            initialDistanceMeters = o.optDouble("initialDistanceMeters", 0.0),
                            accumulatedDistanceMeters = o.optDouble("accumulatedDistanceMeters", 0.0),
                            maxDistanceMeters = o.optDouble("maxDistanceMeters", 600_000.0),
                            isDefaultForSport = o.optBoolean("isDefaultForSport", false),
                            isRetired = o.optBoolean("isRetired", false),
                            notes = o.optString("notes", ""),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }

            val actArr = root.optJSONArray("activities") ?: JSONArray()
            val activities = buildList(actArr.length()) {
                for (i in 0 until actArr.length()) {
                    val o = actArr.getJSONObject(i)
                    add(
                        ActivityEntity(
                            id = o.optLong("id", 0L),
                            title = o.getString("title"),
                            notes = o.optString("notes", ""),
                            sportCode = o.optString("sportCode", "RUN"),
                            startTimeMs = o.getLong("startTimeMs"),
                            endTimeMs = o.optLong("endTimeMs", o.getLong("startTimeMs")),
                            elapsedMillis = o.optLong("elapsedMillis", 0L),
                            movingMillis = o.optLong("movingMillis", 0L),
                            distanceMeters = o.optDouble("distanceMeters", 0.0),
                            elevationGainMeters = o.optDouble("elevationGainMeters", 0.0),
                            elevationLossMeters = o.optDouble("elevationLossMeters", 0.0),
                            avgSpeedMps = o.optDouble("avgSpeedMps", 0.0),
                            maxSpeedMps = o.optDouble("maxSpeedMps", 0.0),
                            calories = o.optInt("calories", 0),
                            effortRating = o.optInt("effortRating", 5),
                            gearId = if (o.has("gearId")) o.optLong("gearId") else null,
                            source = o.optString("source", "RECORDED"),
                            previewPathEncoded = o.optString("previewPathEncoded", ""),
                            prCount = o.optInt("prCount", 0)
                        )
                    )
                }
            }

            val tpArr = root.optJSONArray("trackPoints") ?: JSONArray()
            val trackPoints = buildList(tpArr.length()) {
                for (i in 0 until tpArr.length()) {
                    val o = tpArr.getJSONObject(i)
                    add(
                        TrackPointEntity(
                            activityId = o.getLong("activityId"),
                            seqIndex = o.optInt("seqIndex", i),
                            latitude = o.getDouble("latitude"),
                            longitude = o.getDouble("longitude"),
                            elevation = o.optDouble("elevation", 0.0),
                            timestampMs = o.optLong("timestampMs", 0L),
                            accuracy = o.optDouble("accuracy", 0.0).toFloat(),
                            speedMps = o.optDouble("speedMps", 0.0),
                            isPausedSegment = o.optBoolean("isPausedSegment", false)
                        )
                    )
                }
            }

            val splitArr = root.optJSONArray("splits") ?: JSONArray()
            val splits = buildList(splitArr.length()) {
                for (i in 0 until splitArr.length()) {
                    val o = splitArr.getJSONObject(i)
                    add(
                        SplitEntity(
                            activityId = o.getLong("activityId"),
                            splitNumber = o.optInt("splitNumber", i + 1),
                            distanceMeters = o.optDouble("distanceMeters", 0.0),
                            durationMillis = o.optLong("durationMillis", 0L),
                            elevationDeltaMeters = o.optDouble("elevationDeltaMeters", 0.0),
                            avgSpeedMps = o.optDouble("avgSpeedMps", 0.0)
                        )
                    )
                }
            }

            val routeArr = root.optJSONArray("routes") ?: JSONArray()
            val routes = buildList(routeArr.length()) {
                for (i in 0 until routeArr.length()) {
                    val o = routeArr.getJSONObject(i)
                    add(
                        SavedRouteEntity(
                            id = o.optLong("id", 0L),
                            name = o.getString("name"),
                            description = o.optString("description", ""),
                            sportCode = o.optString("sportCode", "RUN"),
                            distanceMeters = o.optDouble("distanceMeters", 0.0),
                            elevationGainMeters = o.optDouble("elevationGainMeters", 0.0),
                            pointsJson = o.optString("pointsJson", "[]"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }

            val segArr = root.optJSONArray("segments") ?: JSONArray()
            val segments = buildList(segArr.length()) {
                for (i in 0 until segArr.length()) {
                    val o = segArr.getJSONObject(i)
                    add(
                        LocalSegmentEntity(
                            id = o.optLong("id", 0L),
                            name = o.getString("name"),
                            sportCode = o.optString("sportCode", "RUN"),
                            startLat = o.getDouble("startLat"),
                            startLon = o.getDouble("startLon"),
                            endLat = o.getDouble("endLat"),
                            endLon = o.getDouble("endLon"),
                            distanceMeters = o.optDouble("distanceMeters", 0.0),
                            elevationDeltaMeters = o.optDouble("elevationDeltaMeters", 0.0),
                            pointsJson = o.optString("pointsJson", "[]"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                            sourceActivityId = if (o.has("sourceActivityId")) o.optLong("sourceActivityId") else null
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
}
