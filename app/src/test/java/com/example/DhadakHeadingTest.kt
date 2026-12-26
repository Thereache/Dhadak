package com.example

import com.example.ui.components.HEADING_DEADBAND_DEGREES
import com.example.ui.components.HeadingSmoother
import com.example.ui.components.normalizeDegrees
import com.example.ui.components.selectHeadingDegrees
import com.example.ui.components.shortestAngleDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DhadakHeadingTest {

    @Test
    fun normalizeAndShortestDeltaHandleWrapAround() {
        assertEquals(359.0, normalizeDegrees(-1.0), 1e-6)
        assertEquals(5.0, normalizeDegrees(365.0), 1e-6)
        assertEquals(2.0, shortestAngleDelta(359.0, 1.0), 1e-6)
        assertEquals(-2.0, shortestAngleDelta(1.0, 359.0), 1e-6)
    }

    @Test
    fun smootherHandlesNorthWrapWithoutSpinningBackward() {
        val smoother = HeadingSmoother(alpha = 0.5, deadbandDegrees = HEADING_DEADBAND_DEGREES)
        assertEquals(358.0, smoother.update(358.0)!!, 1e-6)

        // Crossing 359 -> 4 should move clockwise through 0/1, never through 180.
        val next = smoother.update(4.0)
        assertNotNull(next)
        val deltaFrom358 = shortestAngleDelta(358.0, next!!)
        assertTrue("Expected small clockwise step across north, got $deltaFrom358", deltaFrom358 in 2.5..6.0)
    }

    @Test
    fun smootherIgnoresJitterUnderDeadband() {
        val smoother = HeadingSmoother(alpha = 1.0, deadbandDegrees = HEADING_DEADBAND_DEGREES)
        assertEquals(90.0, smoother.update(90.0)!!, 1e-6)
        assertNull(smoother.update(91.0))
        assertNull(smoother.update(92.4))
        assertEquals(92.6, smoother.update(92.6)!!, 1e-6)
        assertNull(smoother.update(90.2))
    }

    @Test
    fun smootherResetSnapsToNextHeading() {
        val smoother = HeadingSmoother(alpha = 0.18, deadbandDegrees = HEADING_DEADBAND_DEGREES)
        assertEquals(10.0, smoother.update(10.0)!!, 1e-6)
        smoother.reset()
        assertEquals(200.0, smoother.update(200.0)!!, 1e-6)
    }

    @Test
    fun selectHeadingUsesGpsWhenMovingAndSensorWhenSlow() {
        // Still / slow -> prefer compass sensor over stale GPS bearing
        assertEquals(
            45.0,
            selectHeadingDegrees(sensorTrueHeadingDegrees = 45.0, gpsBearingDegrees = 180.0, gpsSpeedMps = 0.4)!!,
            1e-6
        )
        // Moving above threshold -> prefer GPS bearing
        assertEquals(
            180.0,
            selectHeadingDegrees(sensorTrueHeadingDegrees = 45.0, gpsBearingDegrees = 180.0, gpsSpeedMps = 2.0)!!,
            1e-6
        )
        // No compass sensor -> fallback to GPS bearing even when slow
        assertEquals(
            270.0,
            selectHeadingDegrees(sensorTrueHeadingDegrees = null, gpsBearingDegrees = 270.0, gpsSpeedMps = 0.0)!!,
            1e-6
        )
        // Neither available -> null
        assertNull(
            selectHeadingDegrees(sensorTrueHeadingDegrees = null, gpsBearingDegrees = null, gpsSpeedMps = 0.0)
        )
        // Non-finite values ignored
        assertEquals(
            12.0,
            selectHeadingDegrees(sensorTrueHeadingDegrees = 12.0, gpsBearingDegrees = Double.NaN, gpsSpeedMps = 5.0)!!,
            1e-6
        )
        assertTrue(abs(shortestAngleDelta(355.0, selectHeadingDegrees(355.0, null, 0.0)!!)) < 1e-6)
    }
}
