package com.omersusin.ruta.data

import kotlin.math.roundToInt

/**
 * Personalized walking-calorie estimate. This is the app's calorie core:
 * body mass is the dominant term, pace and weather are modest multipliers,
 * ascent adds potential-energy cost.
 *
 * Honest limits (also surfaced in UI copy as "estimated"): gross walking cost
 * is roughly 1 kcal per kg per km at a comfortable pace; heat raises
 * cardiovascular strain and sweat rate but only modestly raises metabolic
 * cost (a few percent, capped here). Sweat loss is not the same as fat
 * burned. Height enters indirectly through stride-derived distance.
 */
object CalorieEstimator {

    /**
     * Running gross cost: about 1.0 kcal per kg per km of horizontal work plus
     * a little resting metabolism. Roughly constant across paces, unlike
     * walking, so run mode uses one factor instead of pace bands.
     */
    private const val RUN_KCAL_PER_KG_KM = 1.05

    /**
     * @param paceSecondsPerKm moving pace, or null when unknown.
     * @param temperatureC air temperature at workout start, if fetched.
     * @param humidityPercent relative humidity %, if fetched.
     * @param ascentMeters total climbing, if known (delayed GPS-alt slice).
     * @param running true for run mode: flat [RUN_KCAL_PER_KG_KM] cost per km,
     *   pace bands are skipped because running cost barely depends on pace.
     */
    fun estimateWalkKcal(
        distanceMeters: Double,
        weightKg: Float,
        paceSecondsPerKm: Double?,
        temperatureC: Float?,
        humidityPercent: Int?,
        ascentMeters: Double = 0.0,
        running: Boolean = false,
    ): Int {
        if (distanceMeters <= 0.0 || weightKg <= 0f) return 0
        val distanceKm = distanceMeters / 1000.0
        var kcal = distanceKm * weightKg.toDouble() * (if (running) RUN_KCAL_PER_KG_KM else 1.0)

        val pace = paceSecondsPerKm
        if (!running && pace != null && pace > 0.0) {
            kcal *= when {
                pace < 420.0 -> 1.08 // < 7'00"/km: brisk
                pace < 540.0 -> 1.03 // 7'00"-9'00"
                pace <= 720.0 -> 1.00 // 9'00"-12'00": comfortable
                else -> 0.95 // stroll
            }
        }

        val temp = temperatureC
        if (temp != null) {
            val tempFactor = when {
                temp > 35f -> 1.09
                temp > 20f -> 1.0 + (temp - 20f) * 0.006
                temp < 0f -> minOf(1.03, 1.0 + (-temp) * 0.003)
                else -> 1.0
            }
            kcal *= tempFactor
            if (temp >= 25f && (humidityPercent ?: 0) >= 70) {
                kcal *= 1.03 // humid heat: extra cardiovascular strain
            }
        }

        if (ascentMeters > 0.0) {
            // m·g·h at ~25% muscular efficiency ≈ 0.0094 kcal per kg·m.
            kcal += weightKg.toDouble() * ascentMeters * 0.0094
        }
        return kcal.roundToInt()
    }
}
