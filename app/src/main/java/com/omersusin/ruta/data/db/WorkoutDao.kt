package com.omersusin.ruta.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {

    @Insert
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Query(
        """
        UPDATE workouts
        SET endedAtMillis = :endedAtMillis,
            distanceMeters = :distanceMeters,
            durationSeconds = :durationSeconds,
            totalDurationSeconds = :totalDurationSeconds,
            steps = :steps
        WHERE id = :workoutId
        """,
    )
    suspend fun finishWorkout(
        workoutId: Long,
        endedAtMillis: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        totalDurationSeconds: Long,
        steps: Long,
    )

    @Query(
        """
        UPDATE workouts
        SET temperatureC = :temperatureC,
            humidityPercent = :humidityPercent,
            windKph = :windKph
        WHERE id = :workoutId
        """,
    )
    suspend fun setWorkoutWeather(
        workoutId: Long,
        temperatureC: Float?,
        humidityPercent: Int?,
        windKph: Float?,
    )

    @Query(
        """
        UPDATE workouts
        SET title = :title,
            note = :note
        WHERE id = :workoutId
        """,
    )
    suspend fun updateWorkoutJournal(workoutId: Long, title: String?, note: String?)

    @Query("UPDATE workouts SET gearId = :gearId WHERE id = :workoutId")
    suspend fun setWorkoutGear(workoutId: Long, gearId: String?)

    @Query("UPDATE workouts SET gearId = NULL WHERE gearId = :gearId")
    suspend fun clearGearAssignments(gearId: String)

    @Query("SELECT * FROM workouts WHERE id = :workoutId")
    suspend fun getWorkoutOnce(workoutId: Long): WorkoutEntity?

    @Query("DELETE FROM workouts WHERE id = :workoutId")
    suspend fun deleteWorkout(workoutId: Long)

    @Query("SELECT * FROM workouts WHERE id = :workoutId")
    fun observeWorkout(workoutId: Long): Flow<WorkoutEntity?>

    @Query(
        """
        SELECT * FROM workouts
        WHERE endedAtMillis IS NOT NULL
        ORDER BY startedAtMillis DESC
        """,
    )
    fun observeFinishedWorkouts(): Flow<List<WorkoutEntity>>

    @Query(
        """
        SELECT * FROM workouts
        WHERE endedAtMillis IS NOT NULL
        ORDER BY startedAtMillis DESC
        LIMIT 1
        """,
    )
    fun observeLatestFinishedWorkout(): Flow<WorkoutEntity?>

    @Query("UPDATE break_markers SET note = :note WHERE id = :markerId")
    suspend fun updateMarkerNote(markerId: Long, note: String?)

    @Query("SELECT COUNT(*) FROM break_markers WHERE kind = 'break'")
    fun observeBreakCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM break_markers WHERE kind = 'marker' AND photoPath IS NOT NULL")
    fun observePhotoMarkerCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM workouts
        WHERE endedAtMillis IS NOT NULL
        ORDER BY startedAtMillis ASC
        """,
    )
    suspend fun getFinishedOnce(): List<WorkoutEntity>

    @Query("SELECT * FROM route_points WHERE workoutId = :workoutId ORDER BY seq ASC")
    suspend fun getRoutePointsOnce(workoutId: Long): List<RoutePointEntity>

    @Query("SELECT * FROM break_markers WHERE workoutId = :workoutId ORDER BY startedAtMillis ASC")
    suspend fun getMarkersOnce(workoutId: Long): List<BreakMarkerEntity>

    @Query("SELECT * FROM route_points ORDER BY recordedAtMillis ASC")
    fun observeAllRoutePoints(): Flow<List<RoutePointEntity>>

    @Insert
    suspend fun insertRoutePoints(points: List<RoutePointEntity>)

    @Insert
    suspend fun insertRoutePoint(point: RoutePointEntity)

    @Query("SELECT * FROM route_points WHERE workoutId = :workoutId ORDER BY seq ASC")
    fun observeRoutePoints(workoutId: Long): Flow<List<RoutePointEntity>>

    /**
     * Points of the most recently finished workout — drawn on the home map
     * as "today's / last route" until a newer workout replaces it.
     */
    @Query(
        """
        SELECT * FROM route_points
        WHERE workoutId = (
            SELECT id FROM workouts
            WHERE endedAtMillis IS NOT NULL
            ORDER BY startedAtMillis DESC
            LIMIT 1
        )
        ORDER BY seq ASC
        """,
    )
    fun observeLatestFinishedRoutePoints(): Flow<List<RoutePointEntity>>

    @Insert
    suspend fun insertBreakMarker(marker: BreakMarkerEntity): Long

    @Query("UPDATE break_markers SET endedAtMillis = :endedAtMillis WHERE id = :markerId")
    suspend fun closeBreakMarker(markerId: Long, endedAtMillis: Long)

    @Query(
        """
        UPDATE break_markers SET endedAtMillis = :endedAtMillis
        WHERE workoutId = :workoutId AND endedAtMillis IS NULL
        """,
    )
    suspend fun closeOpenBreakMarkers(workoutId: Long, endedAtMillis: Long)

    @Query(
        """
        SELECT * FROM break_markers
        WHERE workoutId = :workoutId AND kind = 'break'
        ORDER BY startedAtMillis ASC
        """,
    )
    fun observeBreakMarkers(workoutId: Long): Flow<List<BreakMarkerEntity>>

    @Query(
        """
        SELECT * FROM break_markers
        WHERE workoutId = (
            SELECT id FROM workouts
            WHERE endedAtMillis IS NOT NULL
            ORDER BY startedAtMillis DESC
            LIMIT 1
        ) AND kind = 'break'
        ORDER BY startedAtMillis ASC
        """,
    )
    fun observeLatestFinishedBreakMarkers(): Flow<List<BreakMarkerEntity>>

    @Query(
        """
        SELECT * FROM break_markers
        WHERE workoutId = :workoutId AND kind = 'marker'
        ORDER BY startedAtMillis ASC
        """,
    )
    fun observeManualMarkers(workoutId: Long): Flow<List<BreakMarkerEntity>>

    @Query(
        """
        SELECT * FROM break_markers
        WHERE workoutId = (
            SELECT id FROM workouts
            WHERE endedAtMillis IS NOT NULL
            ORDER BY startedAtMillis DESC
            LIMIT 1
        ) AND kind = 'marker'
        ORDER BY startedAtMillis ASC
        """,
    )
    fun observeLatestFinishedManualMarkers(): Flow<List<BreakMarkerEntity>>
}
