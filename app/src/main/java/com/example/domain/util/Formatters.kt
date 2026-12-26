package com.example.domain.util

import com.example.data.prefs.UnitSystem
import com.example.domain.model.SportType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Formatters {
    private const val METERS_PER_KM = 1000.0
    private const val METERS_PER_MILE = 1609.344
    private const val FEET_PER_METER = 3.28084

    fun formatDistance(meters: Double, units: UnitSystem, decimals: Int = 2): String {
        val value = if (units == UnitSystem.METRIC) meters / METERS_PER_KM else meters / METERS_PER_MILE
        return "%.${decimals}f %s".format(Locale.US, value, units.distanceUnit)
    }

    fun formatDistanceValue(meters: Double, units: UnitSystem, decimals: Int = 2): String {
        val value = if (units == UnitSystem.METRIC) meters / METERS_PER_KM else meters / METERS_PER_MILE
        return "%.${decimals}f".format(Locale.US, value)
    }

    fun formatElevation(meters: Double, units: UnitSystem): String {
        val value = if (units == UnitSystem.METRIC) meters else meters * FEET_PER_METER
        return "${value.roundToInt()} ${units.elevationUnit}"
    }

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
        } else {
            "%02d:%02d".format(Locale.US, minutes, seconds)
        }
    }

    fun formatPaceOrSpeed(speedMps: Double, sport: SportType, units: UnitSystem): String {
        return if (sport.usesPace) {
            formatPace(speedMps, units)
        } else {
            formatSpeed(speedMps, units)
        }
    }

    fun formatPace(speedMps: Double, units: UnitSystem): String {
        if (!speedMps.isFinite() || speedMps < 0.25) return "--:-- /${units.distanceUnit}"
        val metersPerUnit = if (units == UnitSystem.METRIC) METERS_PER_KM else METERS_PER_MILE
        val secPerUnit = (metersPerUnit / speedMps).roundToInt().coerceAtMost(5999)
        val mins = secPerUnit / 60
        val secs = secPerUnit % 60
        return "%d:%02d /%s".format(Locale.US, mins, secs, units.distanceUnit)
    }

    fun formatPaceCompact(speedMps: Double, units: UnitSystem): String {
        if (!speedMps.isFinite() || speedMps < 0.25) return "--:--"
        val metersPerUnit = if (units == UnitSystem.METRIC) METERS_PER_KM else METERS_PER_MILE
        val secPerUnit = (metersPerUnit / speedMps).roundToInt().coerceAtMost(5999)
        return "%d:%02d".format(Locale.US, secPerUnit / 60, secPerUnit % 60)
    }

    fun formatSpeed(speedMps: Double, units: UnitSystem): String {
        val safeSpeed = if (speedMps.isFinite() && speedMps > 0.0) speedMps else 0.0
        val valSpeed = if (units == UnitSystem.METRIC) safeSpeed * 3.6 else safeSpeed * 2.23694
        return "%.1f %s".format(Locale.US, valSpeed, units.speedUnit)
    }

    fun formatSpeedCompact(speedMps: Double, units: UnitSystem): String {
        val safeSpeed = if (speedMps.isFinite() && speedMps > 0.0) speedMps else 0.0
        val valSpeed = if (units == UnitSystem.METRIC) safeSpeed * 3.6 else safeSpeed * 2.23694
        return "%.1f".format(Locale.US, valSpeed)
    }

    fun formatDateTime(timestampMs: Long): String {
        val fmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.US)
        return fmt.format(Date(timestampMs))
    }

    fun formatShortDate(timestampMs: Long): String {
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return fmt.format(Date(timestampMs))
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "%.1f KB".format(Locale.US, kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return "%.1f MB".format(Locale.US, mb)
        return "%.2f GB".format(Locale.US, mb / 1024.0)
    }

    fun metersToDisplayUnit(meters: Double, units: UnitSystem): Double =
        if (units == UnitSystem.METRIC) meters / METERS_PER_KM else meters / METERS_PER_MILE

    fun displayUnitToMeters(value: Double, units: UnitSystem): Double =
        if (units == UnitSystem.METRIC) value * METERS_PER_KM else value * METERS_PER_MILE

    fun defaultActivityTitle(sport: SportType, timestampMs: Long): String {
        val hour = SimpleDateFormat("H", Locale.US).format(Date(timestampMs)).toIntOrNull() ?: 12
        val partOfDay = when (hour) {
            in 4..11 -> "Morning"
            in 12..16 -> "Afternoon"
            in 17..20 -> "Evening"
            else -> "Night"
        }
        return "$partOfDay ${sport.label}"
    }

    fun sanitizeFileName(raw: String, fallback: String = "dhadak_export"): String {
        val cleaned = raw.trim()
            .replace(Regex("""[^\p{L}\p{N}._-]+"""), "_")
            .trim('_', '.', '-')
            .take(64)
        return cleaned.ifBlank { fallback }
    }
}
