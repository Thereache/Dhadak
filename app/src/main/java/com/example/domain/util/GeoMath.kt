package com.example.domain.util

import com.example.domain.model.SimplePoint
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0).pow(2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Returns signed turn angle in degrees (-180..180); positive = right, negative = left. */
    fun turnAngleDegrees(b1: Double, b2: Double): Double {
        var diff = b2 - b1
        while (diff > 180.0) diff -= 360.0
        while (diff < -180.0) diff += 360.0
        return diff
    }

    fun totalDistanceMeters(points: List<SimplePoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            if (!curr.isPausedSegment && !prev.isPausedSegment) {
                total += haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
            }
        }
        return total
    }

    /** Returns Pair(gainMeters, lossMeters) with light dead-band noise filtering. */
    fun computeElevationStats(points: List<SimplePoint>, thresholdMeters: Double = 2.0): Pair<Double, Double> {
        if (points.size < 2) return 0.0 to 0.0
        var gain = 0.0
        var loss = 0.0
        var anchor = points.first().elevation
        for (i in 1 until points.size) {
            val ele = points[i].elevation
            val delta = ele - anchor
            if (delta >= thresholdMeters) {
                gain += delta
                anchor = ele
            } else if (delta <= -thresholdMeters) {
                loss += -delta
                anchor = ele
            }
        }
        return gain to loss
    }

    /**
     * Display simplification: keep the first/last point and any point
     * at least [minMoveMeters] from the last kept one so stationary GPS jitter
     * does not draw scribbles on route previews. Stored points are never modified.
     */
    fun simplified(
        points: List<SimplePoint>,
        minMoveMeters: Double = 3.0
    ): List<SimplePoint> {
        if (points.size < 3) return points
        val kept = mutableListOf(points.first())
        for (index in 1 until points.size) {
            val last = kept.last()
            val point = points[index]
            if (point.isPausedSegment ||
                haversineMeters(last.latitude, last.longitude, point.latitude, point.longitude) >= minMoveMeters
            ) {
                kept += point
            }
        }
        if (kept.last() != points.last()) kept += points.last()
        return kept
    }

    /**
     * Per-kilometre split durations (seconds) with linear crossing interpolation.
     * Trailing partial kilometres produce no split.
     */
    fun kmSplitsSeconds(points: List<SimplePoint>): List<Long> {
        if (points.size < 2) return emptyList()
        val cumulative = ArrayList<Double>(points.size)
        val cumulativeMovingMs = ArrayList<Long>(points.size)
        var total = 0.0
        var totalMovingMs = 0L
        cumulative += 0.0
        cumulativeMovingMs += 0L
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            if (!curr.isPausedSegment && !prev.isPausedSegment) {
                total += haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
                totalMovingMs += (curr.timestampMs - prev.timestampMs).coerceAtLeast(0L)
            }
            cumulative += total
            cumulativeMovingMs += totalMovingMs
        }
        val fullKilometers = ((total + 0.01) / 1000.0).toInt()
        if (fullKilometers < 1) return emptyList()
        val splits = ArrayList<Long>(fullKilometers)
        var previousSplitMovingMs = 0L
        for (km in 1..fullKilometers) {
            val target = km * 1000.0
            var index = 1
            while (index < cumulative.size && cumulative[index] < target - 0.01) index++
            if (index >= cumulative.size) {
                if (cumulative.last() < target - 0.01) break
                val crossingMovingMs = cumulativeMovingMs.last()
                splits += ((crossingMovingMs - previousSplitMovingMs) / 1000L).coerceAtLeast(0L)
                previousSplitMovingMs = crossingMovingMs
                continue
            }
            val segmentMeters = cumulative[index] - cumulative[index - 1]
            val fraction = if (segmentMeters > 0.0) (target - cumulative[index - 1]) / segmentMeters else 0.0
            val m0 = cumulativeMovingMs[index - 1]
            val m1 = cumulativeMovingMs[index]
            val crossingMovingMs = m0 + kotlin.math.round((m1 - m0) * fraction).toLong()
            splits += ((crossingMovingMs - previousSplitMovingMs) / 1000L).coerceAtLeast(0L)
            previousSplitMovingMs = crossingMovingMs
        }
        return splits
    }

    fun encodePreviewPath(points: List<SimplePoint>, maxPoints: Int = 64): String {
        if (points.size < 2) return ""
        val step = (points.size.toDouble() / maxPoints.toDouble()).coerceAtLeast(1.0)
        val sampled = mutableListOf<SimplePoint>()
        var idx = 0.0
        while (idx < points.size) {
            sampled.add(points[idx.toInt()])
            idx += step
        }
        if (sampled.last() != points.last()) sampled.add(points.last())
        return sampled.joinToString(";") { p ->
            "%.5f,%.5f".format(java.util.Locale.US, p.latitude, p.longitude)
        }
    }

    fun decodePreviewPath(encoded: String): List<Pair<Double, Double>> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { token ->
            val parts = token.split(",")
            if (parts.size == 2) {
                val lat = parts[0].toDoubleOrNull()
                val lon = parts[1].toDoubleOrNull()
                if (lat != null && lon != null) lat to lon else null
            } else null
        }
    }

    fun pointsToJson(points: List<SimplePoint>): String {
        val sb = StringBuilder("[")
        points.forEachIndexed { idx, p ->
            if (idx > 0) sb.append(",")
            sb.append("{\"la\":").append(p.latitude)
                .append(",\"lo\":").append(p.longitude)
                .append(",\"el\":").append(p.elevation)
                .append(",\"ts\":").append(p.timestampMs)
                .append("}")
        }
        sb.append("]")
        return sb.toString()
    }

    fun jsonToPoints(json: String): List<SimplePoint> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        SimplePoint(
                            latitude = obj.optDouble("la"),
                            longitude = obj.optDouble("lo"),
                            elevation = obj.optDouble("el", 0.0),
                            timestampMs = obj.optLong("ts", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun estimateOsmTiles(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        minZoom: Int,
        maxZoom: Int
    ): Int {
        val n = maxOf(north, south).coerceIn(-85.0, 85.0)
        val s = minOf(north, south).coerceIn(-85.0, 85.0)
        val e = east.coerceIn(-180.0, 180.0)
        val w = west.coerceIn(-180.0, 180.0)
        val lonRanges = if (e < w) {
            listOf(w to 180.0, -180.0 to e)
        } else {
            listOf(w to e)
        }
        var total = 0L
        for (z in minZoom.coerceAtLeast(1)..maxZoom.coerceAtMost(19)) {
            val y1 = latToTileY(n, z).toLong()
            val y2 = latToTileY(s, z).toLong()
            val height = (y2 - y1 + 1L).coerceAtLeast(1L)
            for ((rangeWest, rangeEast) in lonRanges) {
                val x1 = lonToTileX(rangeWest, z).toLong()
                val x2 = lonToTileX(rangeEast, z).toLong()
                val width = (x2 - x1 + 1L).coerceAtLeast(1L)
                total += width * height
                if (total > 50_000L) return 50_001
            }
        }
        return total.toInt()
    }

    private fun lonToTileX(lon: Double, zoom: Int): Int {
        val n = 1 shl zoom
        return (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
    }

    private fun latToTileY(lat: Double, zoom: Int): Int {
        val latRad = Math.toRadians(lat)
        val n = 1 shl zoom
        val y = ((1.0 - kotlin.math.ln(kotlin.math.tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n
        return y.toInt().coerceIn(0, n - 1)
    }
}
