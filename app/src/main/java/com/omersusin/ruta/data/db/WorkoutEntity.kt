package com.omersusin.ruta.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One recorded walk. While recording, [endedAtMillis] is null and the
 * totals are only finalized on finish (TODO(checkpoint): persist progress
 * periodically so a process death mid-workout loses less).
 */
@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMillis: Long,
    val endedAtMillis: Long?,
    val distanceMeters: Double,
    /** Moving time when auto-pause is on, otherwise wall time minus manual pauses. */
    val durationSeconds: Long,
    /** Wall time minus manual pauses, breaks included. */
    val totalDurationSeconds: Long = 0,
    val steps: Long,
    /** Weather snapshot at workout start (nulls when unavailable). */
    val temperatureC: Float? = null,
    val humidityPercent: Int? = null,
    val windKph: Float? = null,
    /** Intent mode: walk / dog / indoor / wheelchair (P4b). */
    val mode: String = "walk",
    /** User title; null falls back to the hour and mode auto title. */
    val title: String? = null,
    /** One line journal note for the finished walk. */
    val note: String? = null,
    /** Shoe id assigned to this run; null when no shoe is selected. */
    val gearId: String? = null,
)

/**
 * A break marker dropped where the walk stopped (auto-detected after
 * 30 s stationary, or by manual pause). [endedAtMillis] stays null while
 * the break is open; duration = ended - started.
 */
@Entity(
    tableName = "break_markers",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["workoutId"])],
)
data class BreakMarkerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val latitude: Double,
    val longitude: Double,
    val startedAtMillis: Long,
    val endedAtMillis: Long?,
    /** "break" (stopped spot, has duration) or "marker" (manual pin, optional photo). */
    val kind: String = "break",
    /** Absolute path of an attached photo (manual markers), null when none. */
    val photoPath: String? = null,
    /** Free-form journal note, edited later in History detail. */
    val note: String? = null,
)

/** One accepted GPS fix during a workout, in recording order ([seq]). */
@Entity(
    tableName = "route_points",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["workoutId"])],
)
data class RoutePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val seq: Int,
    val latitude: Double,
    val longitude: Double,
    val recordedAtMillis: Long,
    val accuracyMeters: Float,
)
