package com.omersusin.ruta.data

import com.omersusin.ruta.data.db.WorkoutEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * One pair of running shoes kept on device. Distances are stored in
 * kilometres; a run points at the shoe by [id] through `workouts.gearId`.
 */
data class Shoe(
    val id: String,
    val name: String,
    /** Kilometres already on the shoes before Ruta started tracking them. */
    val startingKm: Double = 0.0,
    /** Retirement target in kilometres; 0 means no limit. */
    val limitKm: Double = 800.0,
    val retired: Boolean = false,
) {
    val startingMeters: Double get() = (startingKm.coerceAtLeast(0.0)) * 1_000.0
    val limitMeters: Double get() = (limitKm.coerceAtLeast(0.0)) * 1_000.0
}

/** Mileage for one shoe across finished workouts. */
data class ShoeSummary(
    val shoe: Shoe,
    val runCount: Int,
    val distanceMeters: Double,
) {
    val totalMeters: Double get() = shoe.startingMeters + distanceMeters.coerceAtLeast(0.0)
    val totalKm: Double get() = totalMeters / 1_000.0
    val limitKm: Double get() = shoe.limitKm.coerceAtLeast(0.0)
    val remainingKm: Double get() = (limitKm - totalKm).coerceAtLeast(0.0)
    val isOverLimit: Boolean get() = limitKm > 0.0 && totalKm >= limitKm
    val fraction: Float
        get() = if (limitKm <= 0.0) {
            0f
        } else {
            (totalKm / limitKm).toFloat().coerceIn(0f, 1f)
        }
}

object ShoeUsage {
    /** Mileage per shoe, in the same order as [shoes]. */
    fun summarize(workouts: List<WorkoutEntity>, shoes: List<Shoe>): List<ShoeSummary> {
        val finished = workouts.filter { it.endedAtMillis != null && !it.gearId.isNullOrBlank() }
        return shoes.map { shoe ->
            val assigned = finished.filter { it.gearId == shoe.id }
            ShoeSummary(
                shoe = shoe,
                runCount = assigned.size,
                distanceMeters = assigned.sumOf { it.distanceMeters },
            )
        }
    }
}

/** DataStore-friendly JSON for the shoe list; malformed input reads as empty. */
object ShoeCodec {
    fun encode(shoes: List<Shoe>): String {
        val array = JSONArray()
        shoes.forEach { shoe ->
            array.put(
                JSONObject()
                    .put("id", shoe.id)
                    .put("name", shoe.name)
                    .put("startingKm", shoe.startingKm)
                    .put("limitKm", shoe.limitKm)
                    .put("retired", shoe.retired),
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<Shoe> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isEmpty() || name.isEmpty()) continue
                    add(
                        Shoe(
                            id = id,
                            name = name,
                            startingKm = nonNegativeKm(obj.optDouble("startingKm", 0.0), 0.0),
                            limitKm = nonNegativeKm(obj.optDouble("limitKm", 800.0), 800.0),
                            retired = obj.optBoolean("retired", false),
                        ),
                    )
                }
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private fun nonNegativeKm(value: Double, fallback: Double): Double =
        if (value.isFinite()) value.coerceIn(0.0, MAX_KM) else fallback

    private const val MAX_KM = 100_000.0
}
