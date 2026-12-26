package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.db.ActiveSessionEntity
import com.example.data.db.ActiveTrackPointEntity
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
import com.example.domain.model.PrCategory
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.GeoMath
import com.example.domain.util.WorkoutAnalyzer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class RecoverableWorkout(
    val session: ActiveSessionEntity,
    val points: List<SimplePoint>
)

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
    private val activeSessionDao = database.activeSessionDao()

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

    suspend fun startNewActiveSession(session: ActiveSessionEntity) = withContext(Dispatchers.IO) {
        database.withTransaction {
            activeSessionDao.deleteAll()
            activeSessionDao.upsertSession(session)
        }
    }

    suspend fun saveActiveSessionBatch(
        session: ActiveSessionEntity,
        newPoints: List<ActiveTrackPointEntity>
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            activeSessionDao.upsertSession(session)
            if (newPoints.isNotEmpty()) {
                activeSessionDao.insertPoints(newPoints)
            }
        }
    }

    suspend fun getRecoverableWorkout(): RecoverableWorkout? = withContext(Dispatchers.IO) {
        val session = activeSessionDao.getSession() ?: return@withContext null
        val points = activeSessionDao.getPoints(session.id).map { p ->
            SimplePoint(
                latitude = p.latitude,
                longitude = p.longitude,
                elevation = p.elevation,
                timestampMs = p.timestampMs,
                accuracy = p.accuracy,
                speedMps = p.speedMps,
                isPausedSegment = p.isPausedSegment
            )
        }
        RecoverableWorkout(session = session, points = points)
    }

    suspend fun recoverWorkout(recoverable: RecoverableWorkout): Long = withContext(Dispatchers.IO) {
        val s = recoverable.session
        val sport = SportType.fromCode(s.sportCode)
        val movingMs = s.movingMillis.coerceAtLeast(1000L)
        val elapsedMs = s.elapsedMillis.coerceAtLeast(movingMs)
        val endMs = s.lastUpdatedAtMs.coerceAtLeast(s.startTimeMs + elapsedMs)
        val avgSpeed = if (s.distanceMeters > 0.0) s.distanceMeters / (movingMs / 1000.0) else 0.0
        val id = saveRecordedActivity(
            title = "Recovered ${sport.label}",
            notes = "Recovered after unexpected stop.",
            sport = sport,
            startTimeMs = s.startTimeMs,
            endTimeMs = endMs,
            elapsedMillis = elapsedMs,
            movingMillis = movingMs,
            distanceMeters = s.distanceMeters,
            elevationGainMeters = s.elevationGainMeters,
            elevationLossMeters = s.elevationLossMeters,
            avgSpeedMps = avgSpeed,
            maxSpeedMps = s.maxSpeedMps,
            effortRating = 5,
            gearId = s.gearId,
            points = recoverable.points,
            source = "RECOVERED"
        )
        activeSessionDao.deleteAll()
        id
    }

    suspend fun clearActiveSession() = withContext(Dispatchers.IO) {
        activeSessionDao.deleteAll()
    }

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

        val savedActivity = database.withTransaction {
            val draft = ActivityEntity(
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
            val id = activityDao.insert(draft)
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
            draft.copy(id = id)
        }

        recalculateGearMileage()
        evaluateSingleActivity(savedActivity, points)
        savedActivity.id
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
        val motion = WorkoutAnalyzer.computeMotionStats(track.points, dist, track.sport)

        return saveRecordedActivity(
            title = track.name,
            notes = track.description,
            sport = track.sport,
            startTimeMs = startMs,
            endTimeMs = endMs,
            elapsedMillis = elapsed,
            movingMillis = motion.movingMillis,
            distanceMeters = dist,
            elevationGainMeters = gain,
            elevationLossMeters = loss,
            avgSpeedMps = motion.avgSpeedMps,
            maxSpeedMps = motion.maxSpeedMps,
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
            SimplePoint(
                latitude = it.latitude,
                longitude = it.longitude,
                elevation = it.elevation,
                timestampMs = it.timestampMs,
                accuracy = it.accuracy,
                speedMps = it.speedMps,
                isPausedSegment = it.isPausedSegment
            )
        }
        val dist = GeoMath.totalDistanceMeters(slice)
        if (dist < 100.0) return@withContext null
        val (gain, loss) = GeoMath.computeElevationStats(slice)
        val segment = LocalSegmentEntity(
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
        val id = segmentDao.insertSegment(segment)
        matchSegmentAcrossAllActivities(segment.copy(id = id))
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
        val existing = if (id == 0L) null else gearDao.getById(id)
        val entity = GearItemEntity(
            id = id,
            name = name.trim(),
            brandModel = brandModel.trim(),
            categoryCode = category.code,
            initialDistanceMeters = initialDistanceMeters.coerceAtLeast(0.0),
            accumulatedDistanceMeters = existing?.accumulatedDistanceMeters ?: 0.0,
            maxDistanceMeters = maxDistanceMeters.coerceAtLeast(1000.0),
            isDefaultForSport = isDefault,
            isRetired = isRetired,
            notes = notes.trim(),
            createdAtMs = existing?.createdAtMs ?: System.currentTimeMillis()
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
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid or unsupported Dhadak backup file"))

        database.withTransaction {
            activityDao.deleteAll()
            routeDao.deleteAll()
            segmentDao.deleteAllSegments()
            prDao.deleteAll()
            gearDao.deleteAll()

            payload.gear.forEach { gearDao.insert(it) }
            payload.activities.forEach { activityDao.insert(it) }
            if (payload.trackPoints.isNotEmpty()) {
                payload.trackPoints.chunked(1000).forEach { chunk ->
                    activityDao.insertTrackPoints(chunk)
                }
            }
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
        val totalsByGear = activities
            .filter { it.gearId != null }
            .groupBy { it.gearId!! }
            .mapValues { (_, list) -> list.sumOf { it.distanceMeters } }
        for (g in gearList) {
            gearDao.setAccumulatedDistance(g.id, totalsByGear[g.id] ?: 0.0)
        }
    }

    /**
     * Fast incremental path when saving a single new workout: loads only existing PR rows
     * and the segments table instead of pulling track points for every historical activity.
     */
    private suspend fun evaluateSingleActivity(
        activity: ActivityEntity,
        points: List<SimplePoint>
    ) = withContext(Dispatchers.IO) {
        val records = mutableMapOf<PrCategory, PersonalRecordEntity>()
        for (existing in prDao.getAll()) {
            val cat = PrCategory.fromCode(existing.categoryCode) ?: continue
            records[cat] = existing
        }
        WorkoutAnalyzer.accumulatePersonalRecords(activity, points, records)
        val newPrs = records.values.toList()
        if (newPrs.isNotEmpty()) {
            prDao.upsertAll(newPrs)
            val myPrCount = newPrs.count { it.activityId == activity.id }
            if (myPrCount > 0) {
                activityDao.update(activity.copy(prCount = myPrCount))
                // Refresh PR counts on any previously held activities whose record was beaten.
                val prCounts = newPrs.groupingBy { it.activityId }.eachCount()
                for (a in activityDao.getAll()) {
                    if (a.id == activity.id) continue
                    val target = prCounts[a.id] ?: 0
                    if (a.prCount != target) activityDao.update(a.copy(prCount = target))
                }
            }
        }

        val segments = segmentDao.getAllSegments()
        val newEfforts = segments.mapNotNull { seg ->
            WorkoutAnalyzer.matchSegmentEffort(seg, activity, points)
        }
        if (newEfforts.isNotEmpty()) {
            segmentDao.insertEfforts(newEfforts)
            newEfforts.map { it.segmentId }.distinct().forEach { segId ->
                segmentDao.clearBestFlags(segId)
                segmentDao.markBestEffort(segId)
            }
        }
    }

    private suspend fun matchSegmentAcrossAllActivities(segment: LocalSegmentEntity) = withContext(Dispatchers.IO) {
        segmentDao.deleteEffortsForSegment(segment.id)
        val activities = activityDao.getAll()
        val efforts = mutableListOf<SegmentEffortEntity>()
        for (act in activities) {
            val pts = activityDao.getTrackPoints(act.id).map {
                SimplePoint(it.latitude, it.longitude, it.elevation, it.timestampMs, it.accuracy, it.speedMps, it.isPausedSegment)
            }
            WorkoutAnalyzer.matchSegmentEffort(segment, act, pts)?.let(efforts::add)
        }
        if (efforts.isNotEmpty()) {
            segmentDao.insertEfforts(efforts)
            segmentDao.clearBestFlags(segment.id)
            segmentDao.markBestEffort(segment.id)
        }
    }

    /**
     * Full streaming recomputation used only on delete, edit, or backup restore.
     * Processes one activity's track points at a time to keep peak memory low.
     */
    suspend fun recalculatePersonalRecordsAndSegments() = withContext(Dispatchers.IO) {
        val activities = activityDao.getAll()
        val segments = segmentDao.getAllSegments()
        val prRecords = mutableMapOf<PrCategory, PersonalRecordEntity>()
        val effortsBySegment = segments.associate { it.id to mutableListOf<SegmentEffortEntity>() }

        for (act in activities) {
            val pts = activityDao.getTrackPoints(act.id).map {
                SimplePoint(it.latitude, it.longitude, it.elevation, it.timestampMs, it.accuracy, it.speedMps, it.isPausedSegment)
            }
            WorkoutAnalyzer.accumulatePersonalRecords(act, pts, prRecords)
            for (seg in segments) {
                WorkoutAnalyzer.matchSegmentEffort(seg, act, pts)?.let { effort ->
                    effortsBySegment[seg.id]?.add(effort)
                }
            }
        }

        val newPrs = prRecords.values.toList()
        database.withTransaction {
            prDao.deleteAll()
            if (newPrs.isNotEmpty()) prDao.upsertAll(newPrs)

            val prCountByAct = newPrs.groupingBy { it.activityId }.eachCount()
            for (act in activities) {
                val newCount = prCountByAct[act.id] ?: 0
                if (act.prCount != newCount) {
                    activityDao.update(act.copy(prCount = newCount))
                }
            }

            for (seg in segments) {
                segmentDao.deleteEffortsForSegment(seg.id)
                val efforts = effortsBySegment[seg.id].orEmpty()
                if (efforts.isNotEmpty()) {
                    segmentDao.insertEfforts(efforts)
                    segmentDao.clearBestFlags(seg.id)
                    segmentDao.markBestEffort(seg.id)
                }
            }
        }
    }
}
