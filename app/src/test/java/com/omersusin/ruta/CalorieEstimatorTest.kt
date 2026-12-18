package com.omersusin.ruta

import com.omersusin.ruta.data.CalorieEstimator
import org.junit.Assert.assertEquals
import org.junit.Test

class CalorieEstimatorTest {

    @Test
    fun neutralWalk_isOneKcalPerKiloPerKm() {
        // 70 kg * 10 km at a comfortable pace, no weather data.
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 600.0,
            temperatureC = null,
            humidityPercent = null,
        )
        assertEquals(700, kcal)
    }

    @Test
    fun heatIncreasesEstimateModestly() {
        // 35°C caps the heat factor at +9%: 700 * 1.09 = 763.
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 600.0,
            temperatureC = 35f,
            humidityPercent = null,
        )
        assertEquals(763, kcal)
    }

    @Test
    fun humidHeatAddsStrainFactor() {
        // 30°C (+6%) and humidity 80% (+3%): 700 * 1.06 * 1.03 = 764.
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 600.0,
            temperatureC = 30f,
            humidityPercent = 80,
        )
        assertEquals(764, kcal)
    }

    @Test
    fun heavierWalkerBurnsMore() {
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 5_000.0,
            weightKg = 100f,
            paceSecondsPerKm = null,
            temperatureC = null,
            humidityPercent = null,
        )
        assertEquals(500, kcal)
    }

    @Test
    fun ascentAddsPotentialEnergyCost() {
        // 1 km flat (70) + 100 m climb (70 * 100 * 0.0094 ≈ 66) = 136.
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 1_000.0,
            weightKg = 70f,
            paceSecondsPerKm = null,
            temperatureC = null,
            humidityPercent = null,
            ascentMeters = 100.0,
        )
        assertEquals(136, kcal)
    }

    @Test
    fun noDistanceOrWeightIsZero() {
        assertEquals(
            0,
            CalorieEstimator.estimateWalkKcal(0.0, 70f, null, null, null),
        )
        assertEquals(
            0,
            CalorieEstimator.estimateWalkKcal(1000.0, 0f, null, null, null),
        )
    }

    @Test
    fun runningUsesFlatFactorWithoutPaceBands() {
        // 70 kg * 10 km * 1.05 = 735, at a fast and at a slow running pace.
        val fast = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 300.0,
            temperatureC = null,
            humidityPercent = null,
            running = true,
        )
        val slow = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 420.0,
            temperatureC = null,
            humidityPercent = null,
            running = true,
        )
        assertEquals(735, fast)
        assertEquals(735, slow)
    }

    @Test
    fun runningStillGetsHeatFactor() {
        // 735 * 1.09 = 801.15 at 35°C.
        val kcal = CalorieEstimator.estimateWalkKcal(
            distanceMeters = 10_000.0,
            weightKg = 70f,
            paceSecondsPerKm = 330.0,
            temperatureC = 35f,
            humidityPercent = null,
            running = true,
        )
        assertEquals(801, kcal)
    }
}
