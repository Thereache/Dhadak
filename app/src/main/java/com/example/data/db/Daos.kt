package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivityDao {
    @Query("SELECT * FROM activities ORDER BY startTimeMs DESC")
    fun observeAll(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities ORDER BY startTimeMs DESC")
    suspend fun getAll(): List<ActivityEntity>

    @Query("SELECT * FROM activities WHERE id = :id")
    fun observeById(id: Long): Flow<ActivityEntity?>

    @Query("SELECT * FROM activities WHERE id = :id")
    suspend fun getById(id: Long): ActivityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(activity: ActivityEntity): Long

    @Update
    suspend fun update(activity: ActivityEntity)

    @Query("DELETE FROM activities WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM activities")
    suspend fun deleteAll()

    @Query("SELECT * FROM track_points WHERE activityId = :activityId ORDER BY seqIndex ASC")
    fun observeTrackPoints(activityId: Long): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM track_points WHERE activityId = :activityId ORDER BY seqIndex ASC")
    suspend fun getTrackPoints(activityId: Long): List<TrackPointEntity>

    @Query("SELECT * FROM track_points ORDER BY activityId ASC, seqIndex ASC")
    suspend fun getAllTrackPoints(): List<TrackPointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM splits WHERE activityId = :activityId ORDER BY splitNumber ASC")
    fun observeSplits(activityId: Long): Flow<List<SplitEntity>>

    @Query("SELECT * FROM splits ORDER BY activityId ASC, splitNumber ASC")
    suspend fun getAllSplits(): List<SplitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSplits(splits: List<SplitEntity>)

    @Query("DELETE FROM splits WHERE activityId = :activityId")
    suspend fun deleteSplitsForActivity(activityId: Long)
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM saved_routes ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<SavedRouteEntity>>

    @Query("SELECT * FROM saved_routes ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<SavedRouteEntity>

    @Query("SELECT * FROM saved_routes WHERE id = :id")
    suspend fun getById(id: Long): SavedRouteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(route: SavedRouteEntity): Long

    @Delete
    suspend fun delete(route: SavedRouteEntity)

    @Query("DELETE FROM saved_routes")
    suspend fun deleteAll()
}

@Dao
interface SegmentDao {
    @Query("SELECT * FROM local_segments ORDER BY createdAtMs DESC")
    fun observeAllSegments(): Flow<List<LocalSegmentEntity>>

    @Query("SELECT * FROM local_segments ORDER BY createdAtMs DESC")
    suspend fun getAllSegments(): List<LocalSegmentEntity>

    @Query("SELECT * FROM local_segments WHERE id = :id")
    fun observeSegmentById(id: Long): Flow<LocalSegmentEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: LocalSegmentEntity): Long

    @Delete
    suspend fun deleteSegment(segment: LocalSegmentEntity)

    @Query("DELETE FROM local_segments")
    suspend fun deleteAllSegments()

    @Query("SELECT * FROM segment_efforts WHERE segmentId = :segmentId ORDER BY elapsedMillis ASC")
    fun observeEffortsForSegment(segmentId: Long): Flow<List<SegmentEffortEntity>>

    @Query("SELECT * FROM segment_efforts WHERE activityId = :activityId ORDER BY recordedAtMs ASC")
    fun observeEffortsForActivity(activityId: Long): Flow<List<SegmentEffortEntity>>

    @Query("SELECT * FROM segment_efforts ORDER BY elapsedMillis ASC")
    fun observeAllEfforts(): Flow<List<SegmentEffortEntity>>

    @Query("SELECT * FROM segment_efforts")
    suspend fun getAllEfforts(): List<SegmentEffortEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEfforts(efforts: List<SegmentEffortEntity>)

    @Query("DELETE FROM segment_efforts WHERE segmentId = :segmentId")
    suspend fun deleteEffortsForSegment(segmentId: Long)

    @Query("DELETE FROM segment_efforts WHERE activityId = :activityId")
    suspend fun deleteEffortsForActivity(activityId: Long)

    @Query("UPDATE segment_efforts SET isPersonalBest = 0 WHERE segmentId = :segmentId")
    suspend fun clearBestFlags(segmentId: Long)

    @Query("UPDATE segment_efforts SET isPersonalBest = 1 WHERE id = (SELECT id FROM segment_efforts WHERE segmentId = :segmentId ORDER BY elapsedMillis ASC LIMIT 1)")
    suspend fun markBestEffort(segmentId: Long)
}

@Dao
interface PersonalRecordDao {
    @Query("SELECT * FROM personal_records ORDER BY categoryCode ASC")
    fun observeAll(): Flow<List<PersonalRecordEntity>>

    @Query("SELECT * FROM personal_records")
    suspend fun getAll(): List<PersonalRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<PersonalRecordEntity>)

    @Query("DELETE FROM personal_records")
    suspend fun deleteAll()
}

@Dao
interface GearDao {
    @Query("SELECT * FROM gear_items ORDER BY isRetired ASC, isDefaultForSport DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<GearItemEntity>>

    @Query("SELECT * FROM gear_items ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<GearItemEntity>

    @Query("SELECT * FROM gear_items WHERE id = :id")
    suspend fun getById(id: Long): GearItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(gear: GearItemEntity): Long

    @Update
    suspend fun update(gear: GearItemEntity)

    @Delete
    suspend fun delete(gear: GearItemEntity)

    @Query("DELETE FROM gear_items")
    suspend fun deleteAll()

    @Query("UPDATE gear_items SET isDefaultForSport = 0 WHERE categoryCode = :categoryCode")
    suspend fun clearDefaultForCategory(categoryCode: String)

    @Query("UPDATE gear_items SET accumulatedDistanceMeters = :meters WHERE id = :gearId")
    suspend fun setAccumulatedDistance(gearId: Long, meters: Double)
}

@Dao
interface OfflineMapDao {
    @Query("SELECT * FROM offline_map_regions ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<OfflineMapRegionEntity>>

    @Query("SELECT * FROM offline_map_regions ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<OfflineMapRegionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(region: OfflineMapRegionEntity): Long

    @Update
    suspend fun update(region: OfflineMapRegionEntity)

    @Query("DELETE FROM offline_map_regions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ActiveSessionDao {
    @Query("SELECT * FROM active_sessions WHERE id = 1 LIMIT 1")
    fun observeSession(): Flow<ActiveSessionEntity?>

    @Query("SELECT * FROM active_sessions WHERE id = 1 LIMIT 1")
    suspend fun getSession(): ActiveSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ActiveSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<ActiveTrackPointEntity>)

    @Query("SELECT * FROM active_track_points WHERE sessionId = :sessionId ORDER BY seqIndex ASC")
    suspend fun getPoints(sessionId: Long = 1L): List<ActiveTrackPointEntity>

    @Query("DELETE FROM active_sessions")
    suspend fun deleteAll()
}
