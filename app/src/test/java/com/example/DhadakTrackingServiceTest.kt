package com.example

import com.example.data.db.ActiveTrackPointEntity
import com.example.domain.model.SimplePoint
import com.example.domain.util.GeoMath
import com.example.service.IncrementalElevationTracker
import com.example.service.PersistBatchBuffer
import com.example.service.TrackingService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DhadakTrackingServiceTest {

    private fun trackPoint(seq: Int, lat: Double = 23.0225 + seq * 0.0001, lon: Double = 72.5714) =
        ActiveTrackPointEntity(
            sessionId = 1L,
            seqIndex = seq,
            latitude = lat,
            longitude = lon,
            elevation = 50.0 + seq,
            timestampMs = 1_000_000L + seq * 1_000L,
            accuracy = 6f,
            speedMps = 2.5
        )

    @Test
    fun persistBatchBuffer_retainsFailedBatchAndRetriesInOrderWithoutDuplicates() = runBlocking {
        val buffer = PersistBatchBuffer()
        val committed = mutableListOf<Int>()
        var failNext = true
        var loggedMessage: String? = null

        buffer.enqueue(trackPoint(0))
        buffer.enqueue(trackPoint(1))
        buffer.enqueue(trackPoint(2))
        // Duplicate seqIndex enqueue must be ignored
        buffer.enqueue(trackPoint(1, lat = 99.9999, lon = 88.8888))
        assertEquals(3, buffer.unsentCount())

        val firstOk = buffer.flush(
            persist = { batch ->
                if (failNext) throw IllegalStateException("disk full at 23.0225,72.5714")
                committed += batch.map { it.seqIndex }
            },
            onFailure = { batch, err ->
                loggedMessage = TrackingService.formatPersistFailureMessage("RECORDING", batch, err)
            }
        )
        assertFalse(firstOk)
        assertTrue(buffer.hasPending())
        assertTrue(committed.isEmpty())
        val msg = requireNotNull(loggedMessage) { "Expected failure message to be logged" }
        assertTrue(!msg.contains("23.0225") && !msg.contains("72.5714"))
        assertTrue(msg.contains("points=3") && msg.contains("seq=0..2"))

        // More points arrive before retry
        buffer.enqueue(trackPoint(3))
        buffer.enqueue(trackPoint(4))
        // Out-of-order enqueue still flushes strictly sorted by seqIndex
        buffer.enqueue(trackPoint(6))
        buffer.enqueue(trackPoint(5))
        failNext = false

        val secondOk = buffer.flush(persist = { batch -> committed += batch.map { it.seqIndex } })
        assertTrue(secondOk)
        assertFalse(buffer.hasPending())
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), committed)

        // Subsequent flush does not re-send already committed points
        buffer.enqueue(trackPoint(7))
        val thirdOk = buffer.flush(persist = { batch -> committed += batch.map { it.seqIndex } })
        assertTrue(thirdOk)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), committed)
    }

    @Test
    fun persistBatchBuffer_keepsConcurrentNewPointsWhenFlushSucceeds() = runBlocking {
        val buffer = PersistBatchBuffer()
        val committed = mutableListOf<Int>()

        buffer.enqueue(trackPoint(0))
        buffer.enqueue(trackPoint(1))

        val ok = buffer.flush(persist = { batch ->
            // Simulate a GPS point arriving while saveActiveSessionBatch is in flight
            buffer.enqueue(trackPoint(2))
            committed += batch.map { it.seqIndex }
        })
        assertTrue(ok)
        assertEquals(listOf(0, 1), committed)
        assertTrue(buffer.hasPending())
        assertEquals(1, buffer.unsentCount())

        val ok2 = buffer.flush(persist = { batch -> committed += batch.map { it.seqIndex } })
        assertTrue(ok2)
        assertFalse(buffer.hasPending())
        assertEquals(listOf(0, 1, 2), committed)
    }

    @Test
    fun persistBatchBuffer_handlesMultipleConsecutiveFailuresThenSucceeds() = runBlocking {
        val buffer = PersistBatchBuffer()
        val attempts = mutableListOf<List<Int>>()
        var remainingFailures = 2

        buffer.enqueue(trackPoint(0))
        buffer.enqueue(trackPoint(1))

        repeat(3) { idx ->
            if (idx == 1) buffer.enqueue(trackPoint(2))
            if (idx == 2) buffer.enqueue(trackPoint(3))
            buffer.flush(persist = { batch ->
                attempts += batch.map { it.seqIndex }
                if (remainingFailures > 0) {
                    remainingFailures--
                    throw RuntimeException("busy")
                }
            })
        }

        assertEquals(
            listOf(
                listOf(0, 1),
                listOf(0, 1, 2),
                listOf(0, 1, 2, 3)
            ),
            attempts
        )
        assertFalse(buffer.hasPending())
    }

    @Test
    fun incrementalElevationTracker_matchesGeoMathOnEdgeCases() {
        val sequences = listOf(
            emptyList(),
            listOf(100.0),
            listOf(100.0, 100.5, 101.9, 98.5, 99.0),
            listOf(100.0, 102.0, 100.0, 102.5, 101.0, 99.0), // exact threshold boundaries
            listOf(-10.0, -7.5, -12.0, -9.0, -9.5),          // negative elevations
            listOf(50.0, 50.0, 53.0, 53.0, 50.0, 55.0)       // flat + paused duplicate elevations
        )

        for (seq in sequences) {
            val tracker = IncrementalElevationTracker(thresholdMeters = 2.0)
            var lastIncremental = 0.0 to 0.0
            val points = mutableListOf<SimplePoint>()
            for (ele in seq) {
                points += SimplePoint(0.0, 0.0, elevation = ele)
                lastIncremental = tracker.addElevation(ele)
                val expectedSoFar = GeoMath.computeElevationStats(points, thresholdMeters = 2.0)
                assertEquals(expectedSoFar.first, lastIncremental.first, 1e-9)
                assertEquals(expectedSoFar.second, lastIncremental.second, 1e-9)
            }
            val expectedTotal = GeoMath.computeElevationStats(points, thresholdMeters = 2.0)
            assertEquals(expectedTotal.first, tracker.gainMeters, 1e-9)
            assertEquals(expectedTotal.second, tracker.lossMeters, 1e-9)
        }
    }

    @Test
    fun incrementalElevationTracker_matchesGeoMathOnRandomWalkAndResets() {
        val rng = Random(42)
        val tracker = IncrementalElevationTracker(thresholdMeters = 2.0)
        val points = mutableListOf<SimplePoint>()
        var ele = 120.0

        repeat(250) {
            ele += rng.nextDouble(-4.0, 4.0)
            points += SimplePoint(0.0, 0.0, elevation = ele)
            val inc = tracker.addElevation(ele)
            val expected = GeoMath.computeElevationStats(points, thresholdMeters = 2.0)
            assertEquals(expected.first, inc.first, 1e-9)
            assertEquals(expected.second, inc.second, 1e-9)
        }

        tracker.reset()
        assertEquals(0.0, tracker.gainMeters, 0.0)
        assertEquals(0.0, tracker.lossMeters, 0.0)
        assertEquals(0.0 to 0.0, tracker.addElevation(200.0))
        assertEquals(5.0 to 0.0, tracker.addElevation(205.0))
    }
}
