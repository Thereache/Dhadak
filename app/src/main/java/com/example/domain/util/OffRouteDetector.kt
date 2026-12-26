package com.example.domain.util

/**
 * Pure state machine for off-route alerts while following a saved route.
 *
 * Uses [baseThresholdMeters] (default 40 m) and widens it when GPS accuracy is poor
 * so positioning drift does not cause false alerts. Uses hysteresis on return so
 * hovering near the boundary does not oscillate between off-route and back-on-route.
 */
class OffRouteDetector(
    private val baseThresholdMeters: Double = 40.0,
    private val sustainedMillis: Long = 10_000L,
    private val returnHysteresisMeters: Double = 10.0,
    private val goodAccuracyCutoffMeters: Float = 15f
) {
    sealed interface Event {
        data object None : Event
        data class OffRoute(val distanceMeters: Double, val thresholdMeters: Double) : Event
        data class BackOnRoute(val distanceMeters: Double) : Event
    }

    private var offRouteCandidateSinceMs: Long? = null

    var isOffRoute: Boolean = false
        private set

    fun effectiveThresholdMeters(gpsAccuracyMeters: Float?): Double {
        val acc = gpsAccuracyMeters
            ?.takeIf { it.isFinite() && it > goodAccuracyCutoffMeters }
            ?: return baseThresholdMeters
        return baseThresholdMeters + (acc - goodAccuracyCutoffMeters)
    }

    fun onSample(
        distanceToRouteMeters: Double?,
        gpsAccuracyMeters: Float?,
        atMillis: Long,
        enabled: Boolean = true,
        isPaused: Boolean = false
    ): Event {
        if (!enabled) {
            reset()
            return Event.None
        }
        if (isPaused) {
            offRouteCandidateSinceMs = null
            return Event.None
        }
        val dist = distanceToRouteMeters?.takeIf { it.isFinite() && it >= 0.0 } ?: return Event.None
        val threshold = effectiveThresholdMeters(gpsAccuracyMeters)
        val returnThreshold = (threshold - returnHysteresisMeters).coerceAtLeast(baseThresholdMeters * 0.5)

        return if (!isOffRoute) {
            if (dist > threshold) {
                val since = offRouteCandidateSinceMs ?: atMillis.also { offRouteCandidateSinceMs = it }
                if (atMillis - since >= sustainedMillis) {
                    isOffRoute = true
                    offRouteCandidateSinceMs = null
                    Event.OffRoute(distanceMeters = dist, thresholdMeters = threshold)
                } else {
                    Event.None
                }
            } else {
                offRouteCandidateSinceMs = null
                Event.None
            }
        } else {
            if (dist <= returnThreshold) {
                isOffRoute = false
                offRouteCandidateSinceMs = null
                Event.BackOnRoute(distanceMeters = dist)
            } else {
                Event.None
            }
        }
    }

    fun onPaused() {
        offRouteCandidateSinceMs = null
    }

    fun reset() {
        offRouteCandidateSinceMs = null
        isOffRoute = false
    }
}
