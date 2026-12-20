package com.omersusin.ruta.data

import com.omersusin.ruta.data.db.BreakMarkerEntity
import com.omersusin.ruta.data.db.RoutePointEntity
import com.omersusin.ruta.data.db.WorkoutDao
import com.omersusin.ruta.data.db.WorkoutEntity
import kotlinx.coroutines.flow.Flow

/** Workout records and their GPS route points. */
class WorkoutRepository(private val workoutDao: WorkoutDao) {

    suspend fun startWorkout(
        startedAtMillis: Long,
        mode: String = "run",
    ): Long =
        workoutDao.insertWorkout(
            WorkoutEntity(
                startedAtMillis = startedAtMillis,
                endedAtMillis = null,
                distanceMeters = 0.0,
                durationSeconds = 0L,
                steps = 0L,
                mode = mode,
            ),
        )

    suspend fun addRoutePoint(
        workoutId: Long,
        seq: Int,
        latitude: Double,
        longitude: Double,
        recordedAtMillis: Long,
        accuracyMeters: Float,
    ) {
        workoutDao.insertRoutePoint(
            RoutePointEntity(
                workoutId = workoutId,
                seq = seq,
                latitude = latitude,
                longitude = longitude,
                recordedAtMillis = recordedAtMillis,
                accuracyMeters = accuracyMeters,
            ),
        )
    }

    suspend fun finishWorkout(
        workoutId: Long,
        endedAtMillis: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        totalDurationSeconds: Long,
        steps: Long,
    ) {
        // Finishing closes any still-open break at the finish time.
        workoutDao.closeOpenBreakMarkers(workoutId, endedAtMillis)
        workoutDao.finishWorkout(
            workoutId = workoutId,
            endedAtMillis = endedAtMillis,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            totalDurationSeconds = totalDurationSeconds,
            steps = steps,
        )
    }

    suspend fun setWorkoutWeather(
        workoutId: Long,
        temperatureC: Float?,
        humidityPercent: Int?,
        windKph: Float?,
    ) {
        workoutDao.setWorkoutWeather(workoutId, temperatureC, humidityPercent, windKph)
    }

    /** Deletes a workout with its points/markers (stride calibration walk). */
    suspend fun deleteWorkout(workoutId: Long) {
        workoutDao.deleteWorkout(workoutId)
    }

    /** Manual pin (kind="marker"), optionally with an attached photo path. */
    suspend fun addManualMarker(
        workoutId: Long,
        latitude: Double,
        longitude: Double,
        atMillis: Long,
        photoPath: String? = null,
    ): Long = workoutDao.insertBreakMarker(
        BreakMarkerEntity(
            workoutId = workoutId,
            latitude = latitude,
            longitude = longitude,
            startedAtMillis = atMillis,
            endedAtMillis = atMillis,
            kind = "marker",
            photoPath = photoPath,
        ),
    )

    fun observeManualMarkers(workoutId: Long): Flow<List<BreakMarkerEntity>> =
        workoutDao.observeManualMarkers(workoutId)

    fun observeLatestFinishedManualMarkers(): Flow<List<BreakMarkerEntity>> =
        workoutDao.observeLatestFinishedManualMarkers()

    fun observeLatestFinishedWorkout(): Flow<WorkoutEntity?> =
        workoutDao.observeLatestFinishedWorkout()

    fun observeFinishedWorkouts(): Flow<List<WorkoutEntity>> =
        workoutDao.observeFinishedWorkouts()

    suspend fun updateMarkerNote(markerId: Long, note: String?) {
        workoutDao.updateMarkerNote(markerId, note)
    }

    suspend fun getWorkoutOnce(workoutId: Long): WorkoutEntity? =
        workoutDao.getWorkoutOnce(workoutId)

    suspend fun updateWorkoutJournal(workoutId: Long, title: String?, note: String?) {
        workoutDao.updateWorkoutJournal(workoutId, title, note)
    }

    /** Assigns or clears the shoe for one run. */
    suspend fun setWorkoutGear(workoutId: Long, gearId: String?) {
        workoutDao.setWorkoutGear(workoutId, gearId)
    }

    /** Clears every run pointing at a removed shoe. */
    suspend fun clearGearAssignments(gearId: String) {
        workoutDao.clearGearAssignments(gearId)
    }

    suspend fun addBreakMarker(
        workoutId: Long,
        latitude: Double,
        longitude: Double,
        startedAtMillis: Long,
    ): Long = workoutDao.insertBreakMarker(
        BreakMarkerEntity(
            workoutId = workoutId,
            latitude = latitude,
            longitude = longitude,
            startedAtMillis = startedAtMillis,
            endedAtMillis = null,
        ),
    )

    suspend fun closeBreakMarker(markerId: Long, endedAtMillis: Long) {
        workoutDao.closeBreakMarker(markerId, endedAtMillis)
    }

    fun observeBreakMarkers(workoutId: Long): Flow<List<BreakMarkerEntity>> =
        workoutDao.observeBreakMarkers(workoutId)

    fun observeLatestFinishedBreakMarkers(): Flow<List<BreakMarkerEntity>> =
        workoutDao.observeLatestFinishedBreakMarkers()

    fun observeWorkout(workoutId: Long): Flow<WorkoutEntity?> =
        workoutDao.observeWorkout(workoutId)

    fun observeRoutePoints(workoutId: Long): Flow<List<RoutePointEntity>> =
        workoutDao.observeRoutePoints(workoutId)

    fun observeLatestFinishedRoutePoints(): Flow<List<RoutePointEntity>> =
        workoutDao.observeLatestFinishedRoutePoints()

    // --- Backup import/export support ---

    suspend fun getFinishedOnce(): List<WorkoutEntity> = workoutDao.getFinishedOnce()

    suspend fun getRoutePointsOnce(workoutId: Long): List<RoutePointEntity> =
        workoutDao.getRoutePointsOnce(workoutId)

    suspend fun getAllMarkersOnce(workoutId: Long): List<BreakMarkerEntity> =
        workoutDao.getMarkersOnce(workoutId)

    fun observeAllRoutePoints(): Flow<List<RoutePointEntity>> =
        workoutDao.observeAllRoutePoints()

    /**
     * Inserts backup workouts as NEW rows (fresh ids, points/markers
     * remapped). Photo paths are dropped — photos are not in the backup.
     * Returns how many workouts were inserted.
     */
    suspend fun importWorkouts(
        backups: List<com.omersusin.ruta.data.export.BackupWorkout>,
    ): Int {
        backups.forEach { backup ->
            val newId = workoutDao.insertWorkout(backup.workout.copy(id = 0))
            if (backup.points.isNotEmpty()) {
                workoutDao.insertRoutePoints(
                    backup.points.map { it.copy(id = 0, workoutId = newId) },
                )
            }
            backup.markers.forEach { marker ->
                workoutDao.insertBreakMarker(
                    marker.copy(id = 0, workoutId = newId, photoPath = null),
                )
            }
        }
        return backups.size
    }
}
