package com.example

import com.example.domain.util.OffRouteDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhadakOffRouteTest {

    @Test
    fun staysSilentWithinThreshold() {
        val detector = OffRouteDetector(baseThresholdMeters = 40.0, sustainedMillis = 10_000L)
        assertEquals(OffRouteDetector.Event.None, detector.onSample(10.0, 5f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(40.0, 10f, 15_000L))
        assertFalse(detector.isOffRoute)
    }

    @Test
    fun alertsOnceAfterSustainedTenSecondsOffRoute() {
        val detector = OffRouteDetector(baseThresholdMeters = 40.0, sustainedMillis = 10_000L)
        assertEquals(OffRouteDetector.Event.None, detector.onSample(45.0, 8f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 8f, 9_999L))
        val event = detector.onSample(52.0, 8f, 10_000L)
        assertTrue("Expected OffRoute event, got $event", event is OffRouteDetector.Event.OffRoute)
        assertEquals(52.0, (event as OffRouteDetector.Event.OffRoute).distanceMeters, 0.01)
        assertEquals(40.0, event.thresholdMeters, 0.01)
        assertTrue(detector.isOffRoute)

        // Remains off route -> must not repeat
        assertEquals(OffRouteDetector.Event.None, detector.onSample(60.0, 8f, 25_000L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(80.0, 8f, 60_000L))
    }

    @Test
    fun widensThresholdWhenGpsAccuracyIsPoor() {
        val detector = OffRouteDetector(
            baseThresholdMeters = 40.0,
            sustainedMillis = 10_000L,
            goodAccuracyCutoffMeters = 15f
        )
        // 35 m accuracy adds 20 m -> 60 m effective threshold
        assertEquals(60.0, detector.effectiveThresholdMeters(35f), 0.01)
        assertEquals(40.0, detector.effectiveThresholdMeters(null), 0.01)
        assertEquals(40.0, detector.effectiveThresholdMeters(10f), 0.01)
        assertEquals(40.0, detector.effectiveThresholdMeters(Float.NaN), 0.01)

        // 50 m off route with 35 m accuracy stays inside the widened threshold
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 35f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(55.0, 35f, 20_000L))
        assertFalse(detector.isOffRoute)

        // 65 m off route with 35 m accuracy triggers after 10 s
        assertEquals(OffRouteDetector.Event.None, detector.onSample(65.0, 35f, 21_000L))
        val event = detector.onSample(65.0, 35f, 31_000L)
        assertTrue(event is OffRouteDetector.Event.OffRoute)
        assertEquals(60.0, (event as OffRouteDetector.Event.OffRoute).thresholdMeters, 0.01)
    }

    @Test
    fun alertsOnceOnReturnWithHysteresisAndAllowsFutureAlert() {
        val detector = OffRouteDetector(
            baseThresholdMeters = 40.0,
            sustainedMillis = 10_000L,
            returnHysteresisMeters = 10.0
        )
        assertEquals(OffRouteDetector.Event.None, detector.onSample(55.0, 8f, 0L))
        assertTrue(detector.onSample(55.0, 8f, 10_000L) is OffRouteDetector.Event.OffRoute)

        // 35 m is inside hysteresis band (30..40 m) -> still off route
        assertEquals(OffRouteDetector.Event.None, detector.onSample(35.0, 8f, 15_000L))
        assertTrue(detector.isOffRoute)

        // Dropping to <= 30 m triggers BackOnRoute once
        val back = detector.onSample(28.0, 8f, 20_000L)
        assertTrue(back is OffRouteDetector.Event.BackOnRoute)
        assertEquals(28.0, (back as OffRouteDetector.Event.BackOnRoute).distanceMeters, 0.01)
        assertFalse(detector.isOffRoute)

        // Subsequent on-route samples must not repeat
        assertEquals(OffRouteDetector.Event.None, detector.onSample(12.0, 8f, 25_000L))

        // Going off route again starts a new episode
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 8f, 30_000L))
        assertTrue(detector.onSample(50.0, 8f, 40_000L) is OffRouteDetector.Event.OffRoute)
    }

    @Test
    fun briefDipBackWithinThresholdResetsTimer() {
        val detector = OffRouteDetector(baseThresholdMeters = 40.0, sustainedMillis = 10_000L)
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 5f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 5f, 8_000L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(35.0, 5f, 9_000L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 5f, 10_000L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(50.0, 5f, 19_000L))
        assertTrue(detector.onSample(50.0, 5f, 20_000L) is OffRouteDetector.Event.OffRoute)
    }

    @Test
    fun ignoresWhilePausedAndResetsCandidateTimer() {
        val detector = OffRouteDetector(baseThresholdMeters = 40.0, sustainedMillis = 10_000L)
        assertEquals(OffRouteDetector.Event.None, detector.onSample(55.0, 5f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(55.0, 5f, 7_000L))

        // Pause clears pending candidate timer and emits nothing
        assertEquals(OffRouteDetector.Event.None, detector.onSample(70.0, 5f, 8_000L, isPaused = true))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(70.0, 5f, 25_000L, isPaused = true))

        // Resuming starts a fresh 10 s countdown
        assertEquals(OffRouteDetector.Event.None, detector.onSample(70.0, 5f, 26_000L, isPaused = false))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(70.0, 5f, 35_000L, isPaused = false))
        assertTrue(detector.onSample(70.0, 5f, 36_000L, isPaused = false) is OffRouteDetector.Event.OffRoute)
    }

    @Test
    fun disabledStateClearsOffRouteAndIgnoresInvalidDistances() {
        val detector = OffRouteDetector(baseThresholdMeters = 40.0, sustainedMillis = 10_000L)
        assertEquals(OffRouteDetector.Event.None, detector.onSample(null, 5f, 0L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(-5.0, 5f, 1_000L))
        assertEquals(OffRouteDetector.Event.None, detector.onSample(Double.NaN, 5f, 2_000L))

        assertEquals(OffRouteDetector.Event.None, detector.onSample(60.0, 5f, 5_000L))
        assertTrue(detector.onSample(60.0, 5f, 15_000L) is OffRouteDetector.Event.OffRoute)
        assertTrue(detector.isOffRoute)

        // Turning off clears state and suppresses alerts
        assertEquals(OffRouteDetector.Event.None, detector.onSample(10.0, 5f, 16_000L, enabled = false))
        assertFalse(detector.isOffRoute)
    }
}
