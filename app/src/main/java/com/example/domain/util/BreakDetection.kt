package com.example.domain.util

/**
 * Pure state machines adapted from Ruta (com.omersusin.ruta.data.BreakDetection).
 *
 * [StationaryTracker] opens a break marker after a sustained stop and closes it
 * once movement resumes. Manual pauses bypass detection via [markBreakOpenManually].
 */
class StationaryTracker(
    private val minDurationMillis: Long = 20_000L,
    private val maxSpeedMps: Double = 0.5
) {
    sealed interface Event {
        data object None : Event
        data object BreakStarted : Event
        data object BreakEnded : Event
    }

    var stationarySinceMillis: Long? = null
        private set

    var isBreakOpen: Boolean = false
        private set

    fun onSpeed(speedMps: Double, atMillis: Long): Event {
        return if (speedMps < maxSpeedMps) {
            val since = stationarySinceMillis ?: atMillis.also { stationarySinceMillis = it }
            if (!isBreakOpen && atMillis - since >= minDurationMillis) {
                isBreakOpen = true
                Event.BreakStarted
            } else {
                Event.None
            }
        } else {
            stationarySinceMillis = null
            if (isBreakOpen) {
                isBreakOpen = false
                Event.BreakEnded
            } else {
                Event.None
            }
        }
    }

    /** Manual pause dropped a marker outside detection; sync the state. */
    fun markBreakOpenManually() {
        isBreakOpen = true
        stationarySinceMillis = null
    }

    fun reset() {
        stationarySinceMillis = null
        isBreakOpen = false
    }
}

/**
 * Decides when a manually paused workout should auto-resume because the user
 * started moving away again. Both speed AND displacement from the pause anchor
 * must hold continuously for [sustainedMillis], preventing GPS wander while
 * standing from falsely resuming a paused workout.
 */
class AutoResumeDetector(
    private val resumeSpeedMps: Double = 0.5,
    private val minDisplacementMeters: Double = 12.0,
    private val sustainedMillis: Long = 3_000L
) {
    private var candidateSinceMillis: Long? = null

    fun onSample(
        speedMps: Double,
        displacementFromAnchorMeters: Double,
        atMillis: Long
    ): Boolean {
        val movingAway = speedMps >= resumeSpeedMps &&
            displacementFromAnchorMeters >= minDisplacementMeters
        if (!movingAway) {
            candidateSinceMillis = null
            return false
        }
        val since = candidateSinceMillis ?: atMillis.also { candidateSinceMillis = it }
        return if (atMillis - since >= sustainedMillis) {
            candidateSinceMillis = null
            true
        } else {
            false
        }
    }

    fun reset() {
        candidateSinceMillis = null
    }
}
