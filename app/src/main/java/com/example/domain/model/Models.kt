package com.example.domain.model

enum class SportType(
    val code: String,
    val label: String,
    val usesPace: Boolean,
    val defaultMet: Double,
    val defaultGearCategory: GearCategory
) {
    RUN("RUN", "Run", true, 9.8, GearCategory.SHOES),
    RIDE("RIDE", "Ride", false, 7.5, GearCategory.BIKE),
    WALK("WALK", "Walk", true, 3.8, GearCategory.SHOES),
    HIKE("HIKE", "Hike", true, 6.0, GearCategory.SHOES);

    companion object {
        fun fromCode(code: String): SportType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: RUN
    }
}

enum class GearCategory(val code: String, val label: String, val defaultMaxKm: Double) {
    SHOES("SHOES", "Shoes", 600.0),
    BIKE("BIKE", "Bike", 5000.0);

    companion object {
        fun fromCode(code: String): GearCategory =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SHOES
    }
}

enum class PrCategory(val code: String, val label: String, val targetMeters: Double?) {
    BEST_400M("BEST_400M", "400 m", 400.0),
    BEST_1K("BEST_1K", "1 km", 1000.0),
    BEST_5K("BEST_5K", "5 km", 5000.0),
    BEST_10K("BEST_10K", "10 km", 10000.0),
    BEST_HALF("BEST_HALF", "Half Marathon", 21097.5),
    LONGEST_RUN("LONGEST_RUN", "Longest Run", null),
    LONGEST_RIDE("LONGEST_RIDE", "Longest Ride", null),
    MAX_ELEVATION("MAX_ELEVATION", "Biggest Climb", null);

    companion object {
        fun fromCode(code: String): PrCategory? =
            entries.firstOrNull { it.code == code }
    }
}

data class SimplePoint(
    val latitude: Double,
    val longitude: Double,
    val elevation: Double = 0.0,
    val timestampMs: Long = 0L,
    val accuracy: Float = 0f,
    val speedMps: Double = 0.0,
    val isPausedSegment: Boolean = false,
    val bearingDegrees: Float? = null
)

enum class TrackingStatus {
    IDLE,
    RECORDING,
    PAUSED,
    AUTO_PAUSED
}

enum class GpsSignalQuality {
    SEARCHING,
    STRONG,
    FAIR,
    WEAK
}

data class LiveTrackingState(
    val status: TrackingStatus = TrackingStatus.IDLE,
    val sport: SportType = SportType.RUN,
    val gearId: Long? = null,
    val followRouteId: Long? = null,
    val followRouteName: String? = null,
    val followRoutePoints: List<SimplePoint> = emptyList(),
    val startTimeMs: Long = 0L,
    val elapsedMillis: Long = 0L,
    val movingMillis: Long = 0L,
    val autoBreakMillis: Long = 0L,
    val breakCount: Int = 0,
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val elevationLossMeters: Double = 0.0,
    val currentSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val gpsAccuracyMeters: Float? = null,
    val isGpsLocked: Boolean = false,
    val isGpsFallbackAccuracy: Boolean = false,
    val lastPoint: SimplePoint? = null,
    val trackPoints: List<SimplePoint> = emptyList(),
    val nextCueText: String? = null,
    val distanceToRouteMeters: Double? = null
) {
    val averageSpeedMps: Double
        get() = if (movingMillis > 1000L && distanceMeters > 0.0) {
            distanceMeters / (movingMillis / 1000.0)
        } else 0.0

    val signalQuality: GpsSignalQuality
        get() = when (val acc = gpsAccuracyMeters) {
            null -> GpsSignalQuality.SEARCHING
            else -> when {
                !isGpsLocked -> GpsSignalQuality.WEAK
                acc <= 10f -> GpsSignalQuality.STRONG
                acc <= 25f -> GpsSignalQuality.FAIR
                else -> GpsSignalQuality.WEAK
            }
        }
}

data class WeeklyBucket(
    val label: String,
    val weekStartMs: Long,
    val distanceMeters: Double,
    val movingMillis: Long,
    val elevationGainMeters: Double,
    val activityCount: Int
)

data class DayActivitySummary(
    val epochDay: Long,
    val distanceMeters: Double,
    val activityCount: Int
)

data class ProgressSnapshot(
    val weeklyDistanceMeters: Double = 0.0,
    val weeklyMovingMillis: Long = 0L,
    val weeklyElevationMeters: Double = 0.0,
    val weeklyCount: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val totalDistanceMeters: Double = 0.0,
    val totalMovingMillis: Long = 0L,
    val totalActivities: Int = 0,
    val totalElevationMeters: Double = 0.0,
    val weeklyBuckets: List<WeeklyBucket> = emptyList(),
    val recentMonthDays: List<DayActivitySummary> = emptyList(),
    val sportDistanceBreakdown: Map<SportType, Double> = emptyMap()
)
