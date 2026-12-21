package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.ActivityEntity
import com.example.data.db.DhadakDatabase
import com.example.data.db.GearItemEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.OfflineMapRegionEntity
import com.example.data.db.PersonalRecordEntity
import com.example.data.db.SavedRouteEntity
import com.example.data.db.SegmentEffortEntity
import com.example.data.db.SplitEntity
import com.example.data.db.TrackPointEntity
import com.example.data.gpx.BackupManager
import com.example.data.gpx.FullBackupPayload
import com.example.data.gpx.GpxManager
import com.example.data.gpx.ParsedGpxTrack
import com.example.data.prefs.PreferencesRepository
import com.example.domain.model.GearCategory
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.GeoMath
import com.example.domain.util.WorkoutAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class DhadakRepository(
    private val database: DhadakDatabase,
    val preferencesRepository: PreferencesRepository
) {
    private val activityDao = database.activityDao()
    private val routeDao = database.routeDao()
    private val segmentDao = database.segmentDao()
    private val prDao = database.personalRecordDao()
    private val gearDao = database.gearDao()
    private val mapDao = database.offlineMapDao()

    val activities: Flow<List<ActivityEntity>> = activityDao.observeAll()
    val routes: Flow<List<SavedRouteEntity>> = routeDao.observeAll()
    val segments: Flow<List<LocalSegmentEntity>> = segmentDao.observeAllSegments()
    val allSegmentEfforts: Flow<List<SegmentEffortEntity>> = segmentDao.observeAllEfforts()
    val personalRecords: Flow<List<PersonalRecordEntity>> = prDao.observeAll()
    val gearItems: Flow<List<GearItemEntity>> = gearDao.observeAll()
    val offlineRegions: Flow<List<OfflineMapRegionEntity>> = mapDao.observeAll()

    fun observeActivity(id: Long): Flow<ActivityEntity?> = activityDao.observeById(id)
    fun observeTrackPoints(activityId: Long): Flow<List<TrackPointEntity>> = activityDao.observeTrackPoints(activityId)
    fun observeSplits(activityId: Long): Flow<List<SplitEntity>> = activityDao.observeSplits(activityId)
    fun observeSegmentEffortsForActivity(activityId: Long): Flow<List<SegmentEffortEntity>> =
        segmentDao.observeEffortsForActivity(activityId)
    fun observeEffortsForSegment(segmentId: Long): Flow<List<SegmentEffortEntity>> =
        segmentDao.observeEffortsForSegment(segmentId)

    suspend fun getRouteById(id: Long): SavedRouteEntity? = routeDao.getById(id)
    suspend fun getActivityById(id: Long): ActivityEntity? = activityDao.getById(id)
    suspend fun getTrackPoints(activityId: Long): List<TrackPointEntity> = activityDao.getTrackPoints(activityId)

    suspend fun saveRecordedActivity(
        title: String,
        notes: String,
        sport: SportType,
        startTimeMs: Long,
        endTimeMs: Long,
        elapsedMillis: Long,
        movingMillis: Long,
        distanceMeters: Double,
        elevationGainMeters: Double,
        elevationLossMeters: Double,
        avgSpeedMps: Double,
        maxSpeedMps: Double,
        effortRating: Int,
        gearId: Long?,
        points: List<SimplePoint>,
        source: String = "RECORDED"
    ): Long = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        val calories = WorkoutAnalyzer.estimateCalories(sport, movingMillis, prefs.bodyWeightKg)
        val preview = GeoMath.encodePreviewPath(points)

        val newActivityId = database.withTransaction {
            val id = activityDao.insert(
                ActivityEntity(
                    title = title.trim().ifEmpty { "Workout" },
                    notes = notes.trim(),
                    sportCode = sport.code,
                    startTimeMs = startTimeMs,
                    endTimeMs = endTimeMs,
                    elapsedMillis = elapsedMillis,
                    movingMillis = movingMillis,
                    distanceMeters = distanceMeters,
                    elevationGainMeters = elevationGainMeters,
                    elevationLossMeters = elevationLossMeters,
                    avgSpeedMps = avgSpeedMps,
                    maxSpeedMps = maxSpeedMps,
                    calories = calories,
                    effortRating = effortRating.coerceIn(1, 10),
                    gearId = gearId,
                    source = source,
                    previewPathEncoded = preview
                )
            )

            val trackEntities = points.mapIndexed { idx, p ->
                TrackPointEntity(
                    activityId = id,
                    seqIndex = idx,
                    latitude = p.latitude,
                    longitude = p.longitude,
                    elevation = p.elevation,
                    timestampMs = p.timestampMs,
                    accuracy = p.accuracy,
                    speedMps = p.speedMps,
                    isPausedSegment = p.isPausedSegment
                )
            }
            if (trackEntities.isNotEmpty()) {
                activityDao.insertTrackPoints(trackEntities)
            }
            val splits = WorkoutAnalyzer.computeSplits(id, points, splitLengthMeters = 1000.0)
            if (splits.isNotEmpty()) {
                activityDao.insertSplits(splits)
            }
            id
        }

        recalculateGearMileage()
        recalculatePersonalRecordsAndSegments()
        newActivityId
    }

    suspend fun updateActivity(activity: ActivityEntity) = withContext(Dispatchers.IO) {
        activityDao.update(activity)
        recalculateGearMileage()
        recalculatePersonalRecordsAndSegments()
    }

    suspend fun deleteActivity(id: Long) = withContext(Dispatchers.IO) {
        activityDao.deleteById(id)
        recalculateGearMileage()
        recalculatePersonalRecordsAndSegments()
    }

    suspend fun saveImportedGpxAsActivity(track: ParsedGpxTrack, gearId: Long? = null): Long {
        val dist = GeoMath.totalDistanceMeters(track.points)
        val (gain, loss) = GeoMath.computeElevationStats(track.points)
        val startMs = track.points.first().timestampMs
        val endMs = track.points.last().timestampMs
        val elapsed = (endMs - startMs).coerceAtLeast(1000L)
        val avgSpeed = dist / (elapsed / 1000.0)
        return saveRecordedActivity(
            title = track.name,
            notes = track.description,
            sport = track.sport,
            startTimeMs = startMs,
            endTimeMs = endMs,
            elapsedMillis = elapsed,
            movingMillis = elapsed,
            distanceMeters = dist,
            elevationGainMeters = gain,
            elevationLossMeters = loss,
            avgSpeedMps = avgSpeed,
            maxSpeedMps = avgSpeed * 1.25,
            effortRating = 6,
            gearId = gearId,
            points = track.points,
            source = "GPX_IMPORT"
        )
    }

    suspend fun saveImportedGpxAsRoute(track: ParsedGpxTrack): Long = withContext(Dispatchers.IO) {
        val dist = GeoMath.totalDistanceMeters(track.points)
        val (gain, _) = GeoMath.computeElevationStats(track.points)
        routeDao.insert(
            SavedRouteEntity(
                name = track.name,
                description = track.description,
                sportCode = track.sport.code,
                distanceMeters = dist,
                elevationGainMeters = gain,
                pointsJson = GeoMath.pointsToJson(track.points),
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveActivityAsRoute(activity: ActivityEntity): Long = withContext(Dispatchers.IO) {
        val points = activityDao.getTrackPoints(activity.id).map {
            SimplePoint(it.latitude, it.longitude, it.elevation, it.timestampMs)
        }
        routeDao.insert(
            SavedRouteEntity(
                name = "${activity.title} Route",
                description = activity.notes,
                sportCode = activity.sportCode,
                distanceMeters = activity.distanceMeters,
                elevationGainMeters = activity.elevationGainMeters,
                pointsJson = GeoMath.pointsToJson(points),
                createdAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteRoute(route: SavedRouteEntity) = withContext(Dispatchers.IO) {
        routeDao.delete(route)
    }

    suspend fun createSegmentFromActivity(
        name: String,
        activity: ActivityEntity,
        startFraction: Float,
        endFraction: Float
    ): Long? = withContext(Dispatchers.IO) {
        val raw = activityDao.getTrackPoints(activity.id)
        if (raw.size < 4) return@withContext null
        val startIdx = (startFraction * (raw.size - 1)).toInt().coerceIn(0, raw.size - 2)
        val endIdx = (endFraction * (raw.size - 1)).toInt().coerceIn(startIdx + 1, raw.size - 1)
        val slice = raw.subList(startIdx, endIdx + 1).map {
            SimplePoint(it.latitude, it.longitude, it.elevation, it.timestampMs, it.accuracy, it.speedMps)
        }
        val dist = GeoMath.totalDistanceMeters(slice)
        if (dist < 100.0) return@withContext null
        val (gain, loss) = GeoMath.computeElevationStats(slice)
        val id = segmentDao.insertSegment(
            LocalSegmentEntity(
                name = name.trim().ifEmpty { "Local Segment" },
                sportCode = activity.sportCode,
                startLat = slice.first().latitude,
                startLon = slice.first().longitude,
                endLat = slice.last().latitude,
                endLon = slice.last().longitude,
                distanceMeters = dist,
                elevationDeltaMeters = gain - loss,
                pointsJson = GeoMath.pointsToJson(slice),
                createdAtMs = System.currentTimeMillis(),
                sourceActivityId = activity.id
            )
        )
        recalculatePersonalRecordsAndSegments()
        id
    }

    suspend fun deleteSegment(segment: LocalSegmentEntity) = withContext(Dispatchers.IO) {
        segmentDao.deleteSegment(segment)
    }

    suspend fun saveGear(
        id: Long = 0L,
        name: String,
        brandModel: String,
        category: GearCategory,
        initialDistanceMeters: Double,
        maxDistanceMeters: Double,
        isDefault: Boolean,
        isRetired: Boolean,
        notes: String
    ) = withContext(Dispatchers.IO) {
        if (isDefault) {
            gearDao.clearDefaultForCategory(category.code)
        }
        val entity = GearItemEntity(
            id = id,
            name = name.trim(),
            brandModel = brandModel.trim(),
            categoryCode = category.code,
            initialDistanceMeters = initialDistanceMeters.coerceAtLeast(0.0),
            accumulatedDistanceMeters = if (id == 0L) 0.0 else (gearDao.getById(id)?.accumulatedDistanceMeters ?: 0.0),
            maxDistanceMeters = maxDistanceMeters.coerceAtLeast(1000.0),
            isDefaultForSport = isDefault,
            isRetired = isRetired,
            notes = notes.trim(),
            createdAtMs = if (id == 0L) System.currentTimeMillis() else (gearDao.getById(id)?.createdAtMs ?: System.currentTimeMillis())
        )
        if (id == 0L) gearDao.insert(entity) else gearDao.update(entity)
        recalculateGearMileage()
    }

    suspend fun deleteGear(gear: GearItemEntity) = withContext(Dispatchers.IO) {
        gearDao.delete(gear)
    }

    suspend fun saveOfflineRegion(region: OfflineMapRegionEntity): Long = withContext(Dispatchers.IO) {
        mapDao.insert(region)
    }

    suspend fun deleteOfflineRegion(id: Long) = withContext(Dispatchers.IO) {
        mapDao.deleteById(id)
    }

    suspend fun exportActivityGpx(activityId: Long): String? = withContext(Dispatchers.IO) {
        val act = activityDao.getById(activityId) ?: return@withContext null
        val pts = activityDao.getTrackPoints(activityId)
        GpxManager.exportActivity(act, pts)
    }

    suspend fun exportRouteGpx(route: SavedRouteEntity): String = withContext(Dispatchers.IO) {
        val pts = GeoMath.jsonToPoints(route.pointsJson)
        GpxManager.exportRoute(route.name, route.sportCode, pts)
    }

    suspend fun createFullBackupJson(): String = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferences.first()
        val payload = FullBackupPayload(
            preferences = prefs,
            gear = gearDao.getAll(),
            activities = activityDao.getAll(),
            trackPoints = activityDao.getAllTrackPoints(),
            splits = activityDao.getAllSplits(),
            routes = routeDao.getAll(),
            segments = segmentDao.getAllSegments()
        )
        BackupManager.serialize(payload)
    }

    suspend fun restoreFullBackupJson(json: String): Result<Int> = withContext(Dispatchers.IO) {
        val payload = BackupManager.deserialize(json)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Dhadak backup file"))

        database.withTransaction {
            activityDao.deleteAll()
            routeDao.deleteAll()
            segmentDao.deleteAllSegments()
            prDao.deleteAll()
            gearDao.deleteAll()

            payload.gear.forEach { gearDao.insert(it) }
            payload.activities.forEach { activityDao.insert(it) }
            if (payload.trackPoints.isNotEmpty()) activityDao.insertTrackPoints(payload.trackPoints)
            if (payload.splits.isNotEmpty()) activityDao.insertSplits(payload.splits)
            payload.routes.forEach { routeDao.insert(it) }
            payload.segments.forEach { segmentDao.insertSegment(it) }
        }
        preferencesRepository.restoreAll(payload.preferences)
        recalculateGearMileage()
        recalculatePersonalRecordsAndSegments()
        Result.success(payload.activities.size)
    }

    suspend fun recalculateGearMileage() = withContext(Dispatchers.IO) {
        val activities = activityDao.getAll()
        val gearList = gearDao.getAll()
        for (g in gearList) {
            val total = activities.filter { it.gearId == g.id }.sumOf { it.distanceMeters }
            gearDao.setAccumulatedDistance(g.id, total)
        }
    }

    suspend fun recalculatePersonalRecordsAndSegments() = withContext(Dispatchers.IO) {
        val activities = activityDao.getAll()
        val pointsByActivity = activities.associate { act ->
            act.id to activityDao.getTrackPoints(act.id).map {
                SimplePoint(it.latitude, it.longitude, it.elevation, it.timestampMs, it.accuracy, it.speedMps, it.isPausedSegment)
            }
        }

        // PRs
        val newPrs = WorkoutAnalyzer.evaluatePersonalRecords(activities, pointsByActivity)
        prDao.deleteAll()
        if (newPrs.isNotEmpty()) prDao.upsertAll(newPrs)

        val prCountByAct = newPrs.groupingBy { it.activityId }.eachCount()
        for (act in activities) {
            val newCount = prCountByAct[act.id] ?: 0
            if (act.prCount != newCount) {
                activityDao.update(act.copy(prCount = newCount))
            }
        }

        // Segment efforts
        val segments = segmentDao.getAllSegments()
        for (seg in segments) {
            segmentDao.deleteEffortsForSegment(seg.id)
            val efforts = activities.mapNotNull { act ->
                val pts = pointsByActivity[act.id].orEmpty()
                WorkoutAnalyzer.matchSegmentEffort(seg, act, pts)
            }
            if (efforts.isNotEmpty()) {
                segmentDao.insertEfforts(efforts)
                segmentDao.clearBestFlags(seg.id)
                segmentDao.markBestEffort(seg.id)
            }
        }
    }
}
