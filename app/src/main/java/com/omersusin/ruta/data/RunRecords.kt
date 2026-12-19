package com.omersusin.ruta.data

import com.omersusin.ruta.data.db.RoutePointEntity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Best efforts for runs, the Strava "best efforts" idea on local data.
 * The fastest 1 km, mile, 5 km and so on is found with a sliding window
 * over the recorded route, so a best effort does not have to start on a
 * kilometre boundary the way a fixed split does. Window ends are linearly
 * interpolated between the two points that bracket them.
 *
 * Pure and Android-free. Distance uses [GeoMath.distanceMeters], the same
 * truth as [GeoMath.kmSplitsSeconds], so a record never disagrees with the
 * splits shown for the same run. Stored data is never modified.
 */
object RunRecords {

    /** Distances tracked as best efforts, in display order. */
    enum class Effort(val meters: Double) {
        ONE_KM(1_000.0),
        ONE_MILE(1_609.344),
        FIVE_KM(5_000.0),
        TEN_KM(10_000.0),
        HALF_MARATHON(21_097.5),
        MARATHON(42_195.0),
    }

    /** One finished run and its route, in the order it was recorded. */
    data class RunInput(
        val workoutId: Long,
        val distanceMeters: Double,
        val points: List<RoutePointEntity>,
    )

    /**
     * Per-run result that can be cached: finished runs never change, so the
     * costly route scan runs once per run, not once per screen refresh.
     */
    data class RunEfforts(
        val workoutId: Long,
        val distanceMeters: Double,
        /** Fastest milliseconds per effort this run reached. */
        val millisByEffort: Map<Effort, Double>,
    )

    data class BestEffort(val effort: Effort, val seconds: Long, val workoutId: Long)

    data class Summary(
        val runCount: Int,
        val totalMeters: Double,
        val longestRunMeters: Double,
        val longestRunWorkoutId: Long?,
        /** Only efforts that exist, in [Effort] order. */
        val bestEfforts: List<BestEffort>,
    )

    /**
     * Safety net against GPS glitches and wrong modes: an effort faster
     * than 9 m/s (32 km/h, well past the 1 km world record pace of about
     * 7.6 m/s) is never reported as a personal best.
     */
    private const val MAX_PLAUSIBLE_SPEED_MPS = 9.0

    /** 1 cm, so ending a hair short of a boundary still counts it. */
    private const val TOLERANCE_METERS = 0.01

    /**
     * Fastest time in milliseconds to cover [targetMeters] anywhere inside
     * [points], or null when the route is shorter or no window is plausible.
     */
    fun fastestMillis(points: List<RoutePointEntity>, targetMeters: Double): Double? {
        if (points.size < 2 || targetMeters <= 0.0) return null
        return fastest(Track(points.sortedBy { it.seq }), targetMeters)
    }

    /** Every effort [run] reached, from one pass over its route. */
    fun effortsOf(run: RunInput): RunEfforts {
        val millisByEffort = LinkedHashMap<Effort, Double>()
        if (run.points.size >= 2) {
            val track = Track(run.points.sortedBy { it.seq })
            for (effort in Effort.values()) {
                fastest(track, effort.meters)?.let { millisByEffort[effort] = it }
            }
        }
        return RunEfforts(run.workoutId, run.distanceMeters, millisByEffort)
    }

    private fun fastest(track: Track, targetMeters: Double): Double? {
        if (targetMeters <= 0.0 || track.total + TOLERANCE_METERS < targetMeters) return null

        var best = Double.POSITIVE_INFINITY
        fun consider(millis: Double) {
            if (millis <= 0.0) return
            if (targetMeters / (millis / 1000.0) > MAX_PLAUSIBLE_SPEED_MPS) return
            if (millis < best) best = millis
        }
        for (index in track.cumulative.indices) {
            val here = track.cumulative[index]
            // Window ending at this point.
            if (here + TOLERANCE_METERS >= targetMeters) {
                val start = max(0.0, here - targetMeters)
                consider(track.millis[index] - track.timeAt(start))
            }
            // Window starting at this point.
            if (here + targetMeters <= track.total + TOLERANCE_METERS) {
                val end = min(track.total, here + targetMeters)
                consider(track.timeAt(end) - track.millis[index])
            }
        }
        return if (best.isFinite()) best else null
    }

    /** "3:20" under an hour, "1:02:05" from one hour on. */
    fun formatClock(totalSeconds: Long): String {
        val seconds = totalSeconds.coerceAtLeast(0L)
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val rest = seconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, rest)
        } else {
            "%d:%02d".format(minutes, rest)
        }
    }

    /** Lifetime summary over [runs]: totals, longest run, best efforts. */
    fun summarize(runs: List<RunInput>): Summary = summarizeEfforts(runs.map(::effortsOf))

    /** Same as [summarize] for runs whose efforts are already computed. */
    fun summarizeEfforts(runs: List<RunEfforts>): Summary {
        val longest = runs.maxByOrNull { it.distanceMeters }
        val efforts = Effort.values().mapNotNull { effort ->
            var bestMillis = Double.POSITIVE_INFINITY
            var bestWorkout = 0L
            for (run in runs) {
                val millis = run.millisByEffort[effort] ?: continue
                if (millis < bestMillis) {
                    bestMillis = millis
                    bestWorkout = run.workoutId
                }
            }
            if (bestMillis.isFinite()) {
                BestEffort(effort, (bestMillis / 1000.0).roundToLong(), bestWorkout)
            } else {
                null
            }
        }
        return Summary(
            runCount = runs.size,
            totalMeters = runs.sumOf { it.distanceMeters },
            longestRunMeters = longest?.distanceMeters ?: 0.0,
            longestRunWorkoutId = longest?.workoutId,
            bestEfforts = efforts,
        )
    }

    /** Cumulative distance and timestamps for a route, with interpolation. */
    private class Track(points: List<RoutePointEntity>) {
        val cumulative = DoubleArray(points.size)
        val millis = DoubleArray(points.size)
        val total: Double

        init {
            val origin = points.first().recordedAtMillis
            for (i in points.indices) {
                millis[i] = (points[i].recordedAtMillis - origin).toDouble()
                if (i > 0) {
                    cumulative[i] = cumulative[i - 1] + GeoMath.distanceMeters(
                        points[i - 1].latitude,
                        points[i - 1].longitude,
                        points[i].latitude,
                        points[i].longitude,
                    )
                }
            }
            total = cumulative.last()
        }

        /** Time in milliseconds at which the runner had covered [meters]. */
        fun timeAt(meters: Double): Double {
            val d = meters.coerceIn(0.0, total)
            var lo = 1
            var hi = cumulative.size - 1
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (cumulative[mid] >= d) hi = mid else lo = mid + 1
            }
            val segment = cumulative[lo] - cumulative[lo - 1]
            if (segment <= 0.0) return millis[lo - 1]
            val fraction = (d - cumulative[lo - 1]) / segment
            return millis[lo - 1] + (millis[lo] - millis[lo - 1]) * fraction
        }
    }
}
