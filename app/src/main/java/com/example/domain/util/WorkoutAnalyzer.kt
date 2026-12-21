package com.example.domain.util

import com.example.data.db.ActivityEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.PersonalRecordEntity
import com.example.data.db.SegmentEffortEntity
import com.example.data.db.SplitEntity
import com.example.domain.model.DayActivitySummary
import com.example.domain.model.PrCategory
import com.example.domain.model.ProgressSnapshot
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.model.WeeklyBucket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object WorkoutAnalyzer {

    fun estimateCalories(sport: SportType, movingMillis: Long, weightKg: Double): Int {
        val hours = movingMillis / 3_600_000.0
        return (sport.defaultMet * weightKg * hours).toInt().coerceAtLeast(0)
    }

    fun computeSplits(
        activityId: Long,
        points: List<SimplePoint>,
        splitLengthMeters: Double = 1000.0
    ): List<SplitEntity> {
        if (points.size < 2) return emptyList()
        val splits = mutableListOf<SplitEntity>()
        var splitStartDist = 0.0
        var totalDist = 0.0
        var splitStartTime = points.first().timestampMs
        var splitStartEle = points.first().elevation
        var splitNumber = 1

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            if (prev.isPausedSegment || curr.isPausedSegment) {
                splitStartTime += (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
                continue
            }
            val seg = GeoMath.haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            totalDist += seg
            if (totalDist - splitStartDist >= splitLengthMeters) {
                val dist = totalDist - splitStartDist
                val dur = (curr.timestampMs - splitStartTime).coerceAtLeast(1000L)
                splits.add(
                    SplitEntity(
                        activityId = activityId,
                        splitNumber = splitNumber++,
                        distanceMeters = dist,
                        durationMillis = dur,
                        elevationDeltaMeters = curr.elevation - splitStartEle,
                        avgSpeedMps = dist / (dur / 1000.0)
                    )
                )
                splitStartDist = totalDist
                splitStartTime = curr.timestampMs
                splitStartEle = curr.elevation
            }
        }
        val remainder = totalDist - splitStartDist
        if (remainder >= 50.0) {
            val dur = (points.last().timestampMs - splitStartTime).coerceAtLeast(1000L)
            splits.add(
                SplitEntity(
                    activityId = activityId,
                    splitNumber = splitNumber,
                    distanceMeters = remainder,
                    durationMillis = dur,
                    elevationDeltaMeters = points.last().elevation - splitStartEle,
                    avgSpeedMps = remainder / (dur / 1000.0)
                )
            )
        }
        return splits
    }

    /** Sliding-window best effort time in ms for a target distance inside a point sequence. */
    fun bestTimeForDistanceMillis(points: List<SimplePoint>, targetMeters: Double): Long? {
        if (points.size < 2) return null
        val cumDist = DoubleArray(points.size)
        val cumMoveTime = LongArray(points.size)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val isBreak = prev.isPausedSegment || curr.isPausedSegment
            val d = if (isBreak) 0.0 else GeoMath.haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            val dt = if (isBreak) 0L else (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
            cumDist[i] = cumDist[i - 1] + d
            cumMoveTime[i] = cumMoveTime[i - 1] + dt
        }
        if (cumDist.last() < targetMeters) return null

        var bestMillis: Long? = null
        var left = 0
        for (right in 1 until points.size) {
            while (left < right && cumDist[right] - cumDist[left + 1] >= targetMeters) {
                left++
            }
            val covered = cumDist[right] - cumDist[left]
            if (covered >= targetMeters) {
                val rawTime = cumMoveTime[right] - cumMoveTime[left]
                if (rawTime > 0L) {
                    val normalized = (rawTime * (targetMeters / covered)).toLong()
                    if (bestMillis == null || normalized < bestMillis) {
                        bestMillis = normalized
                    }
                }
            }
        }
        return bestMillis
    }

    fun evaluatePersonalRecords(
        activities: List<ActivityEntity>,
        trackPointsByActivity: Map<Long, List<SimplePoint>>
    ): List<PersonalRecordEntity> {
        val records = mutableMapOf<PrCategory, PersonalRecordEntity>()

        for (act in activities) {
            val pts = trackPointsByActivity[act.id].orEmpty()
            val sport = SportType.fromCode(act.sportCode)

            // Distance-based time PRs (lower ms is better) for running/walking/hiking
            if (sport != SportType.RIDE) {
                for (cat in listOf(
                    PrCategory.BEST_400M,
                    PrCategory.BEST_1K,
                    PrCategory.BEST_5K,
                    PrCategory.BEST_10K,
                    PrCategory.BEST_HALF
                )) {
                    val target = cat.targetMeters ?: continue
                    val bestMs = bestTimeForDistanceMillis(pts, target) ?: continue
                    val existing = records[cat]
                    if (existing == null || bestMs < existing.valueMetric.toLong()) {
                        records[cat] = PersonalRecordEntity(
                            categoryCode = cat.code,
                            valueMetric = bestMs.toDouble(),
                            sportCode = act.sportCode,
                            achievedAtMs = act.startTimeMs,
                            activityId = act.id,
                            activityTitle = act.title
                        )
                    }
                }
            }

            if (sport == SportType.RUN) {
                val cur = records[PrCategory.LONGEST_RUN]
                if (cur == null || act.distanceMeters > cur.valueMetric) {
                    records[PrCategory.LONGEST_RUN] = PersonalRecordEntity(
                        categoryCode = PrCategory.LONGEST_RUN.code,
                        valueMetric = act.distanceMeters,
                        sportCode = act.sportCode,
                        achievedAtMs = act.startTimeMs,
                        activityId = act.id,
                        activityTitle = act.title
                    )
                }
            }

            if (sport == SportType.RIDE) {
                val cur = records[PrCategory.LONGEST_RIDE]
                if (cur == null || act.distanceMeters > cur.valueMetric) {
                    records[PrCategory.LONGEST_RIDE] = PersonalRecordEntity(
                        categoryCode = PrCategory.LONGEST_RIDE.code,
                        valueMetric = act.distanceMeters,
                        sportCode = act.sportCode,
                        achievedAtMs = act.startTimeMs,
                        activityId = act.id,
                        activityTitle = act.title
                    )
                }
            }

            if (act.elevationGainMeters > 10.0) {
                val cur = records[PrCategory.MAX_ELEVATION]
                if (cur == null || act.elevationGainMeters > cur.valueMetric) {
                    records[PrCategory.MAX_ELEVATION] = PersonalRecordEntity(
                        categoryCode = PrCategory.MAX_ELEVATION.code,
                        valueMetric = act.elevationGainMeters,
                        sportCode = act.sportCode,
                        achievedAtMs = act.startTimeMs,
                        activityId = act.id,
                        activityTitle = act.title
                    )
                }
            }
        }
        return records.values.toList()
    }

    /** Matches an activity against a local segment using start/end proximity and distance tolerance. */
    fun matchSegmentEffort(
        segment: LocalSegmentEntity,
        activity: ActivityEntity,
        activityPoints: List<SimplePoint>,
        proximityMeters: Double = 60.0
    ): SegmentEffortEntity? {
        if (activityPoints.size < 2) return null
        if (!segment.sportCode.equals(activity.sportCode, ignoreCase = true) && segment.sportCode != "ALL") {
            return null
        }

        val startCandidates = mutableListOf<Int>()
        for (i in activityPoints.indices) {
            val d = GeoMath.haversineMeters(
                activityPoints[i].latitude,
                activityPoints[i].longitude,
                segment.startLat,
                segment.startLon
            )
            if (d <= proximityMeters) startCandidates.add(i)
        }
        if (startCandidates.isEmpty()) return null

        var bestStart = -1
        var bestEnd = -1
        var bestDuration = Long.MAX_VALUE

        for (startIdx in startCandidates) {
            var distAlong = 0.0
            for (j in (startIdx + 1) until activityPoints.size) {
                distAlong += GeoMath.haversineMeters(
                    activityPoints[j - 1].latitude,
                    activityPoints[j - 1].longitude,
                    activityPoints[j].latitude,
                    activityPoints[j].longitude
                )
                val endDist = GeoMath.haversineMeters(
                    activityPoints[j].latitude,
                    activityPoints[j].longitude,
                    segment.endLat,
                    segment.endLon
                )
                val ratioOk = segment.distanceMeters < 50.0 ||
                    abs(distAlong - segment.distanceMeters) / segment.distanceMeters <= 0.35
                if (endDist <= proximityMeters && ratioOk) {
                    val dur = activityPoints[j].timestampMs - activityPoints[startIdx].timestampMs
                    if (dur in 10_000L until bestDuration) {
                        bestDuration = dur
                        bestStart = startIdx
                        bestEnd = j
                    }
                    break
                }
            }
        }

        if (bestStart == -1 || bestEnd == -1 || bestDuration == Long.MAX_VALUE) return null
        val speed = if (segment.distanceMeters > 0) segment.distanceMeters / (bestDuration / 1000.0) else 0.0
        return SegmentEffortEntity(
            segmentId = segment.id,
            activityId = activity.id,
            activityTitle = activity.title,
            elapsedMillis = bestDuration,
            avgSpeedMps = speed,
            recordedAtMs = activity.startTimeMs
        )
    }

    /** Ruta-inspired concise route cue calculator for live smart-band notifications & HUD. */
    fun computeRouteCue(
        current: SimplePoint,
        routePoints: List<SimplePoint>
    ): Pair<String, Double>? {
        if (routePoints.size < 3) return null
        var closestIdx = 0
        var minDist = Double.MAX_VALUE
        for (i in routePoints.indices) {
            val d = GeoMath.haversineMeters(
                current.latitude,
                current.longitude,
                routePoints[i].latitude,
                routePoints[i].longitude
            )
            if (d < minDist) {
                minDist = d
                closestIdx = i
            }
        }
        if (minDist > 120.0) {
            return "Off route · ${minDist.toInt()} m away" to minDist
        }
        val remaining = routePoints.size - 1 - closestIdx
        if (remaining <= 2) {
            val toFinish = GeoMath.haversineMeters(
                current.latitude,
                current.longitude,
                routePoints.last().latitude,
                routePoints.last().longitude
            )
            return "Finish in ${toFinish.toInt()} m" to minDist
        }
        // Scan forward up to 350 m for a significant turn (> 35°)
        var distAhead = 0.0
        for (i in closestIdx until routePoints.size - 2) {
            distAhead += GeoMath.haversineMeters(
                routePoints[i].latitude,
                routePoints[i].longitude,
                routePoints[i + 1].latitude,
                routePoints[i + 1].longitude
            )
            val b1 = GeoMath.bearingDegrees(
                routePoints[i].latitude,
                routePoints[i].longitude,
                routePoints[i + 1].latitude,
                routePoints[i + 1].longitude
            )
            val b2 = GeoMath.bearingDegrees(
                routePoints[i + 1].latitude,
                routePoints[i + 1].longitude,
                routePoints[i + 2].latitude,
                routePoints[i + 2].longitude
            )
            val turn = GeoMath.turnAngleDegrees(b1, b2)
            if (abs(turn) >= 38.0 && distAhead >= 25.0) {
                val direction = when {
                    turn > 110.0 -> "Sharp right"
                    turn > 38.0 -> "Turn right"
                    turn < -110.0 -> "Sharp left"
                    else -> "Turn left"
                }
                return "$direction in ${distAhead.toInt()} m" to minDist
            }
            if (distAhead > 350.0) break
        }
        return "Stay on route" to minDist
    }

    fun computeProgressSnapshot(activities: List<ActivityEntity>, nowMs: Long = System.currentTimeMillis()): ProgressSnapshot {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentWeekStart = cal.timeInMillis
        val weekMillis = 7L * 24L * 3600L * 1000L

        val weekLabelFmt = SimpleDateFormat("MMM d", Locale.US)
        val buckets = (11 downTo 0).map { weeksAgo ->
            val start = currentWeekStart - weeksAgo * weekMillis
            val end = start + weekMillis
            val weekActs = activities.filter { it.startTimeMs in start until end }
            WeeklyBucket(
                label = weekLabelFmt.format(Date(start)),
                weekStartMs = start,
                distanceMeters = weekActs.sumOf { it.distanceMeters },
                movingMillis = weekActs.sumOf { it.movingMillis },
                elevationGainMeters = weekActs.sumOf { it.elevationGainMeters },
                activityCount = weekActs.size
            )
        }

        val currentWeekActs = activities.filter { it.startTimeMs >= currentWeekStart }
        val dayMillis = 24L * 3600L * 1000L
        val activeDays = activities.map { it.startTimeMs / dayMillis }.toSortedSet()

        // Current streak (allowing today or yesterday as latest active day)
        val today = nowMs / dayMillis
        var currentStreak = 0
        var probeDay = if (activeDays.contains(today)) today else today - 1
        while (activeDays.contains(probeDay)) {
            currentStreak++
            probeDay--
        }

        var longestStreak = 0
        var runningStreak = 0
        var prevDay: Long? = null
        for (day in activeDays) {
            runningStreak = if (prevDay != null && day == prevDay + 1) runningStreak + 1 else 1
            if (runningStreak > longestStreak) longestStreak = runningStreak
            prevDay = day
        }

        val recentDays = (27 downTo 0).map { offset ->
            val d = today - offset
            val dayActs = activities.filter { it.startTimeMs / dayMillis == d }
            DayActivitySummary(
                epochDay = d,
                distanceMeters = dayActs.sumOf { it.distanceMeters },
                activityCount = dayActs.size
            )
        }

        val breakdown = activities
            .groupBy { SportType.fromCode(it.sportCode) }
            .mapValues { (_, list) -> list.sumOf { it.distanceMeters } }

        return ProgressSnapshot(
            weeklyDistanceMeters = currentWeekActs.sumOf { it.distanceMeters },
            weeklyMovingMillis = currentWeekActs.sumOf { it.movingMillis },
            weeklyElevationMeters = currentWeekActs.sumOf { it.elevationGainMeters },
            weeklyCount = currentWeekActs.size,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            totalDistanceMeters = activities.sumOf { it.distanceMeters },
            totalMovingMillis = activities.sumOf { it.movingMillis },
            totalActivities = activities.size,
            totalElevationMeters = activities.sumOf { it.elevationGainMeters },
            weeklyBuckets = buckets,
            recentMonthDays = recentDays,
            sportDistanceBreakdown = breakdown
        )
    }
}
