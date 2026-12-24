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
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

data class TrackMotionStats(
    val movingMillis: Long,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double
)

object WorkoutAnalyzer {

    private const val DAY_MILLIS = 24L * 3600L * 1000L

    fun estimateCalories(sport: SportType, movingMillis: Long, weightKg: Double): Int {
        val hours = movingMillis / 3_600_000.0
        return (sport.defaultMet * weightKg * hours).toInt().coerceAtLeast(0)
    }

    /**
     * Derives realistic moving time, average speed, and capped max speed from raw GPX points
     * instead of assuming movingMillis == elapsed and maxSpeed == avgSpeed * 1.25.
     */
    fun computeMotionStats(points: List<SimplePoint>, totalDistanceMeters: Double, sport: SportType): TrackMotionStats {
        if (points.size < 2) {
            return TrackMotionStats(movingMillis = 1000L, avgSpeedMps = 0.0, maxSpeedMps = 0.0)
        }
        val maxRealisticSpeed = when (sport) {
            SportType.RIDE -> 30.0
            SportType.RUN -> 12.0
            SportType.WALK, SportType.HIKE -> 8.0
        }
        var movingMs = 0L
        var maxSpeed = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            if (prev.isPausedSegment || curr.isPausedSegment) continue
            val dtMs = (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
            if (dtMs <= 0L) continue
            val d = GeoMath.haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            val instSpeed = d / (dtMs / 1000.0)
            if (instSpeed >= 0.3 && instSpeed <= maxRealisticSpeed) {
                movingMs += dtMs
                if (instSpeed > maxSpeed) maxSpeed = instSpeed
            } else if (instSpeed < 0.3 && dtMs <= 5_000L) {
                // Keep brief slow segments so short GPS dropouts do not deflate moving time.
                movingMs += dtMs
            }
        }
        val elapsedMs = (points.last().timestampMs - points.first().timestampMs).coerceAtLeast(1000L)
        val safeMoving = if (movingMs > 0L) movingMs else elapsedMs
        val avgSpeed = totalDistanceMeters / (safeMoving / 1000.0)
        return TrackMotionStats(
            movingMillis = safeMoving,
            avgSpeedMps = avgSpeed,
            maxSpeedMps = maxOf(maxSpeed, avgSpeed)
        )
    }

    /**
     * Computes splits with linear crossing interpolation at each [splitLengthMeters] boundary
     * and cleanly excludes paused intervals from split duration.
     */
    fun computeSplits(
        activityId: Long,
        points: List<SimplePoint>,
        splitLengthMeters: Double = 1000.0
    ): List<SplitEntity> {
        if (points.size < 2 || splitLengthMeters <= 0.0) return emptyList()
        val splits = mutableListOf<SplitEntity>()

        var cumDist = 0.0
        var cumMovingMs = 0L
        var splitStartDist = 0.0
        var splitStartMovingMs = 0L
        var splitStartEle = points.first().elevation
        var nextBoundary = splitLengthMeters
        var splitNumber = 1

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            if (prev.isPausedSegment || curr.isPausedSegment) continue

            val segDist = GeoMath.haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            val segMs = (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
            val prevDist = cumDist
            val prevMovingMs = cumMovingMs
            cumDist += segDist
            cumMovingMs += segMs

            while (cumDist >= nextBoundary && segDist > 0.0) {
                val fraction = ((nextBoundary - prevDist) / segDist).coerceIn(0.0, 1.0)
                val crossingMovingMs = prevMovingMs + (segMs * fraction).roundToLong()
                val crossingEle = prev.elevation + (curr.elevation - prev.elevation) * fraction
                val dist = nextBoundary - splitStartDist
                val dur = (crossingMovingMs - splitStartMovingMs).coerceAtLeast(1000L)
                splits.add(
                    SplitEntity(
                        activityId = activityId,
                        splitNumber = splitNumber++,
                        distanceMeters = dist,
                        durationMillis = dur,
                        elevationDeltaMeters = crossingEle - splitStartEle,
                        avgSpeedMps = dist / (dur / 1000.0)
                    )
                )
                splitStartDist = nextBoundary
                splitStartMovingMs = crossingMovingMs
                splitStartEle = crossingEle
                nextBoundary += splitLengthMeters
            }
        }

        val remainder = cumDist - splitStartDist
        if (remainder >= 50.0) {
            val dur = (cumMovingMs - splitStartMovingMs).coerceAtLeast(1000L)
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

    /**
     * Evaluates PR candidates for a single activity against an existing mutable map.
     * Lets repository callers stream activities one at a time without loading all track points into memory.
     */
    fun accumulatePersonalRecords(
        act: ActivityEntity,
        pts: List<SimplePoint>,
        records: MutableMap<PrCategory, PersonalRecordEntity>
    ) {
        val sport = SportType.fromCode(act.sportCode)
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

    fun evaluatePersonalRecords(
        activities: List<ActivityEntity>,
        trackPointsByActivity: Map<Long, List<SimplePoint>>
    ): List<PersonalRecordEntity> {
        val records = mutableMapOf<PrCategory, PersonalRecordEntity>()
        for (act in activities) {
            accumulatePersonalRecords(act, trackPointsByActivity[act.id].orEmpty(), records)
        }
        return records.values.toList()
    }

    /**
     * Matches an activity against a local segment using start/end proximity,
     * moving-only distance/duration (ignoring paused segments), and closest exit matching.
     */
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
            if (activityPoints[i].isPausedSegment) continue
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
            var movingAlongMs = 0L
            var candidateEnd = -1
            var candidateEndDist = Double.MAX_VALUE
            var candidateDuration = Long.MAX_VALUE

            for (j in (startIdx + 1) until activityPoints.size) {
                val prev = activityPoints[j - 1]
                val curr = activityPoints[j]
                if (!prev.isPausedSegment && !curr.isPausedSegment) {
                    distAlong += GeoMath.haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
                    movingAlongMs += (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
                }
                if (curr.isPausedSegment) continue

                val endDist = GeoMath.haversineMeters(
                    curr.latitude,
                    curr.longitude,
                    segment.endLat,
                    segment.endLon
                )
                val ratioOk = segment.distanceMeters < 50.0 ||
                    abs(distAlong - segment.distanceMeters) / segment.distanceMeters <= 0.35

                if (endDist <= proximityMeters && ratioOk && movingAlongMs >= 10_000L) {
                    if (endDist < candidateEndDist) {
                        candidateEndDist = endDist
                        candidateEnd = j
                        candidateDuration = movingAlongMs
                    }
                } else if (candidateEnd != -1 && endDist > proximityMeters) {
                    // Exited the end zone after finding the closest pass; stop scanning this start candidate.
                    break
                }
            }

            if (candidateEnd != -1 && candidateDuration < bestDuration) {
                bestDuration = candidateDuration
                bestStart = startIdx
                bestEnd = candidateEnd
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

    /**
     * Route cue calculator with monotonic [startHintIndex] progress tracking so
     * overlapping loops and out-and-back routes don't snap to the wrong leg.
     */
    fun computeRouteCue(
        current: SimplePoint,
        routePoints: List<SimplePoint>,
        startHintIndex: Int = 0
    ): Pair<String, Double>? = computeRouteCueWithIndex(current, routePoints, startHintIndex)?.let {
        it.first to it.second
    }

    fun computeRouteCueWithIndex(
        current: SimplePoint,
        routePoints: List<SimplePoint>,
        startHintIndex: Int = 0
    ): Triple<String, Double, Int>? {
        if (routePoints.size < 3) return null
        val searchFrom = startHintIndex.coerceIn(0, routePoints.lastIndex)
        val searchTo = minOf(routePoints.lastIndex, searchFrom + 40)

        var closestIdx = searchFrom
        var minDist = Double.MAX_VALUE
        for (i in searchFrom..searchTo) {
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
        // Fallback full scan only when far off the local progress window (e.g., joined mid-route).
        if (minDist > 120.0 && searchFrom > 0 || (minDist > 120.0 && searchTo < routePoints.lastIndex)) {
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
        }

        if (minDist > 120.0) {
            return Triple("Off route · ${minDist.toInt()} m away", minDist, closestIdx)
        }

        val remaining = routePoints.size - 1 - closestIdx
        if (remaining <= 2) {
            val toFinish = GeoMath.haversineMeters(
                current.latitude,
                current.longitude,
                routePoints.last().latitude,
                routePoints.last().longitude
            )
            return Triple("Finish in ${toFinish.toInt()} m", minDist, closestIdx)
        }

        // Scan forward up to 350 m for a significant turn (> 38°) between non-jittery legs.
        var distAhead = 0.0
        for (i in closestIdx until routePoints.size - 2) {
            val leg1 = GeoMath.haversineMeters(
                routePoints[i].latitude,
                routePoints[i].longitude,
                routePoints[i + 1].latitude,
                routePoints[i + 1].longitude
            )
            val leg2 = GeoMath.haversineMeters(
                routePoints[i + 1].latitude,
                routePoints[i + 1].longitude,
                routePoints[i + 2].latitude,
                routePoints[i + 2].longitude
            )
            distAhead += leg1
            if (leg1 < 8.0 || leg2 < 8.0) continue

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
                return Triple("$direction in ${distAhead.toInt()} m", minDist, closestIdx)
            }
            if (distAhead > 350.0) break
        }
        return Triple("Stay on route", minDist, closestIdx)
    }

    /**
     * Converts an epoch timestamp into a DST-safe local calendar day integer
     * (measured as days since 1970-01-01 using the device's local year/month/day).
     */
    fun toLocalEpochDay(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val localCal = Calendar.getInstance(timeZone).apply { timeInMillis = timestampMs }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH)
            )
        }
        return utcCal.timeInMillis / DAY_MILLIS
    }

    fun computeProgressSnapshot(
        activities: List<ActivityEntity>,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ProgressSnapshot {
        val weekCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentWeekStart = weekCal.timeInMillis
        val weekLabelFmt = SimpleDateFormat("MMM d", Locale.US).apply { this.timeZone = timeZone }

        val buckets = (11 downTo 0).map { weeksAgo ->
            val startCal = (weekCal.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR, -weeksAgo) }
            val endCal = (startCal.clone() as Calendar).apply { add(Calendar.WEEK_OF_YEAR, 1) }
            val start = startCal.timeInMillis
            val end = endCal.timeInMillis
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
        val activitiesByLocalDay = activities.groupBy { toLocalEpochDay(it.startTimeMs, timeZone) }
        val activeDays = activitiesByLocalDay.keys.toSortedSet()

        // Current streak (allowing today or yesterday as latest active day)
        val today = toLocalEpochDay(nowMs, timeZone)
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
            val dayActs = activitiesByLocalDay[d].orEmpty()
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
