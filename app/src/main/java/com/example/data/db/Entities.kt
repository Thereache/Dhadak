package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "activities")
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val notes: String = "",
    val sportCode: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val elapsedMillis: Long,
    val movingMillis: Long,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val calories: Int,
    val effortRating: Int = 5,
    val gearId: Long? = null,
    val source: String = "RECORDED",
    val previewPathEncoded: String = "",
    val prCount: Int = 0
)

@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("activityId")]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val activityId: Long,
    val seqIndex: Int,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double,
    val timestampMs: Long,
    val accuracy: Float,
    val speedMps: Double,
    val isPausedSegment: Boolean = false
)

@Entity(
    tableName = "splits",
    foreignKeys = [
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("activityId")]
)
data class SplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val activityId: Long,
    val splitNumber: Int,
    val distanceMeters: Double,
    val durationMillis: Long,
    val elevationDeltaMeters: Double,
    val avgSpeedMps: Double
)

@Entity(tableName = "saved_routes")
data class SavedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val sportCode: String,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val pointsJson: String,
    val createdAtMs: Long
)

@Entity(tableName = "local_segments")
data class LocalSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sportCode: String,
    val startLat: Double,
    val startLon: Double,
    val endLat: Double,
    val endLon: Double,
    val distanceMeters: Double,
    val elevationDeltaMeters: Double,
    val pointsJson: String,
    val createdAtMs: Long,
    val sourceActivityId: Long? = null
)

@Entity(
    tableName = "segment_efforts",
    foreignKeys = [
        ForeignKey(
            entity = LocalSegmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["segmentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("segmentId"), Index("activityId")]
)
data class SegmentEffortEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val segmentId: Long,
    val activityId: Long,
    val activityTitle: String,
    val elapsedMillis: Long,
    val avgSpeedMps: Double,
    val recordedAtMs: Long,
    val isPersonalBest: Boolean = false
)

@Entity(tableName = "personal_records")
data class PersonalRecordEntity(
    @PrimaryKey val categoryCode: String,
    val valueMetric: Double,
    val sportCode: String,
    val achievedAtMs: Long,
    val activityId: Long,
    val activityTitle: String
)

@Entity(tableName = "gear_items")
data class GearItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val brandModel: String = "",
    val categoryCode: String,
    val initialDistanceMeters: Double = 0.0,
    val accumulatedDistanceMeters: Double = 0.0,
    val maxDistanceMeters: Double,
    val isDefaultForSport: Boolean = false,
    val isRetired: Boolean = false,
    val notes: String = "",
    val createdAtMs: Long
)

@Entity(tableName = "offline_map_regions")
data class OfflineMapRegionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double,
    val minZoom: Int,
    val maxZoom: Int,
    val estimatedTiles: Int,
    val downloadedBytes: Long,
    val status: String,
    val createdAtMs: Long
)

@Entity(tableName = "active_sessions")
data class ActiveSessionEntity(
    @PrimaryKey val id: Long = 1L,
    val sportCode: String,
    val gearId: Long? = null,
    val followRouteId: Long? = null,
    val followRouteName: String? = null,
    val startTimeMs: Long,
    val lastUpdatedAtMs: Long,
    val elapsedMillis: Long,
    val movingMillis: Long,
    val autoBreakMillis: Long,
    val breakCount: Int,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val maxSpeedMps: Double,
    val statusCode: String
)

@Entity(
    tableName = "active_track_points",
    foreignKeys = [
        ForeignKey(
            entity = ActiveSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ActiveTrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long = 1L,
    val seqIndex: Int,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double,
    val timestampMs: Long,
    val accuracy: Float,
    val speedMps: Double,
    val isPausedSegment: Boolean = false
)
