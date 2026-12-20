package com.omersusin.ruta

import com.omersusin.ruta.data.IntervalEngine
import com.omersusin.ruta.data.IntervalPhase
import com.omersusin.ruta.data.IntervalPlan
import com.omersusin.ruta.data.snapshotAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalWorkoutTest {

    @Test
    fun presetsAreValidAndHaveExpectedTotals() {
        assertTrue(IntervalPlan.PRESETS.isNotEmpty())
        IntervalPlan.PRESETS.forEach { plan ->
            assertTrue(plan.workSeconds in IntervalPlan.MIN_SECONDS..IntervalPlan.MAX_SECONDS)
            assertTrue(plan.restSeconds in IntervalPlan.MIN_SECONDS..IntervalPlan.MAX_SECONDS)
            assertTrue(plan.rounds in IntervalPlan.MIN_ROUNDS..IntervalPlan.MAX_ROUNDS)
            assertEquals((plan.workSeconds + plan.restSeconds) * plan.rounds.toLong(), plan.totalSeconds)
        }
    }

    @Test
    fun customClampsInputIntoValidRange() {
        val low = IntervalPlan.custom(0, -10, 0)
        assertEquals(IntervalPlan.MIN_SECONDS, low.workSeconds)
        assertEquals(IntervalPlan.MIN_SECONDS, low.restSeconds)
        assertEquals(IntervalPlan.MIN_ROUNDS, low.rounds)

        val high = IntervalPlan.custom(99_999, 99_999, 999)
        assertEquals(IntervalPlan.MAX_SECONDS, high.workSeconds)
        assertEquals(IntervalPlan.MAX_SECONDS, high.restSeconds)
        assertEquals(IntervalPlan.MAX_ROUNDS, high.rounds)
    }

    @Test(expected = IllegalArgumentException::class)
    fun planRejectsOutOfRangeWork() {
        IntervalPlan(workSeconds = 4, restSeconds = 60, rounds = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun planRejectsOutOfRangeRest() {
        IntervalPlan(workSeconds = 60, restSeconds = 0, rounds = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun planRejectsOutOfRangeRounds() {
        IntervalPlan(workSeconds = 60, restSeconds = 60, rounds = 100)
    }

    @Test
    fun snapshotStartsInWorkRoundOne() {
        val plan = IntervalPlan(workSeconds = 60, restSeconds = 30, rounds = 3)
        val snapshot = plan.snapshotAt(0)
        assertEquals(IntervalPhase.WORK, snapshot.phase)
        assertEquals(1, snapshot.round)
        assertEquals(60L, snapshot.remainingSeconds)
        assertEquals(60L, snapshot.phaseDurationSeconds)
        assertEquals(0L, snapshot.elapsedSeconds)
        assertEquals(270L, snapshot.totalSeconds)
        assertFalse(snapshot.isComplete)
    }

    @Test
    fun snapshotSwitchesPhasesExactlyAtBoundaries() {
        val plan = IntervalPlan(workSeconds = 60, restSeconds = 30, rounds = 3)

        val lastWorkSecond = plan.snapshotAt(59)
        assertEquals(IntervalPhase.WORK, lastWorkSecond.phase)
        assertEquals(1, lastWorkSecond.round)
        assertEquals(1L, lastWorkSecond.remainingSeconds)

        val restStart = plan.snapshotAt(60)
        assertEquals(IntervalPhase.REST, restStart.phase)
        assertEquals(1, restStart.round)
        assertEquals(30L, restStart.remainingSeconds)
        assertEquals(30L, restStart.phaseDurationSeconds)

        val lastRestSecond = plan.snapshotAt(89)
        assertEquals(IntervalPhase.REST, lastRestSecond.phase)
        assertEquals(1, lastRestSecond.round)
        assertEquals(1L, lastRestSecond.remainingSeconds)

        val roundTwoWork = plan.snapshotAt(90)
        assertEquals(IntervalPhase.WORK, roundTwoWork.phase)
        assertEquals(2, roundTwoWork.round)
        assertEquals(60L, roundTwoWork.remainingSeconds)

        val finalWork = plan.snapshotAt(180)
        assertEquals(IntervalPhase.WORK, finalWork.phase)
        assertEquals(3, finalWork.round)
        assertEquals(60L, finalWork.remainingSeconds)
    }

    @Test
    fun snapshotCompletesAtTotalAndClampsLaterReadings() {
        val plan = IntervalPlan(workSeconds = 60, restSeconds = 30, rounds = 3)
        val exact = plan.snapshotAt(270)
        assertEquals(IntervalPhase.DONE, exact.phase)
        assertTrue(exact.isComplete)
        assertEquals(3, exact.round)
        assertEquals(0L, exact.remainingSeconds)
        assertEquals(0L, exact.phaseDurationSeconds)
        assertEquals(270L, exact.elapsedSeconds)
        assertEquals(1f, exact.overallFraction, 0.0001f)
        assertEquals(1f, exact.phaseFraction, 0.0001f)

        val late = plan.snapshotAt(999)
        assertEquals(IntervalPhase.DONE, late.phase)
        assertEquals(270L, late.elapsedSeconds)
        assertEquals(1f, late.overallFraction, 0.0001f)
    }

    @Test
    fun negativeElapsedClampsToStart() {
        val plan = IntervalPlan(workSeconds = 20, restSeconds = 10, rounds = 2)
        val snapshot = plan.snapshotAt(-50)
        assertEquals(IntervalPhase.WORK, snapshot.phase)
        assertEquals(1, snapshot.round)
        assertEquals(20L, snapshot.remainingSeconds)
        assertEquals(0L, snapshot.elapsedSeconds)
    }

    @Test
    fun progressFractionsTrackPhaseAndOverall() {
        val plan = IntervalPlan(workSeconds = 60, restSeconds = 30, rounds = 2)
        val work = plan.snapshotAt(30)
        assertEquals(0.5f, work.phaseFraction, 0.0001f)
        assertEquals(30f / 180f, work.overallFraction, 0.0001f)

        val rest = plan.snapshotAt(75)
        assertEquals(0.5f, rest.phaseFraction, 0.0001f)
        assertEquals(75f / 180f, rest.overallFraction, 0.0001f)
    }

    @Test
    fun engineReturnsNullBeforeStartAndKeepsFirstOrigin() {
        val engine = IntervalEngine(IntervalPlan(workSeconds = 60, restSeconds = 60, rounds = 2))
        assertFalse(engine.isStarted)
        assertNull(engine.snapshotAt(10))

        engine.start(100)
        engine.start(500)
        assertTrue(engine.isStarted)

        val snapshot = engine.snapshotAt(130)!!
        assertEquals(IntervalPhase.WORK, snapshot.phase)
        assertEquals(1, snapshot.round)
        assertEquals(30L, snapshot.remainingSeconds)
        assertEquals(30L, snapshot.elapsedSeconds)
    }

    @Test
    fun engineClockBeforeOriginClampsToZero() {
        val engine = IntervalEngine(IntervalPlan(workSeconds = 60, restSeconds = 60, rounds = 2))
        engine.start(100)
        val snapshot = engine.snapshotAt(40)!!
        assertEquals(IntervalPhase.WORK, snapshot.phase)
        assertEquals(60L, snapshot.remainingSeconds)
        assertEquals(0L, snapshot.elapsedSeconds)
    }

    @Test
    fun delayedTicksDerivePhaseFromElapsedWithoutDrift() {
        val engine = IntervalEngine(IntervalPlan(workSeconds = 30, restSeconds = 30, rounds = 4))
        engine.start(10)

        // A single late tick lands deep in round 2 rest instead of replaying ticks.
        val snapshot = engine.snapshotAt(10 + 115)!!
        assertEquals(IntervalPhase.REST, snapshot.phase)
        assertEquals(2, snapshot.round)
        assertEquals(5L, snapshot.remainingSeconds)
        assertEquals(115L, snapshot.elapsedSeconds)

        val done = engine.snapshotAt(10 + 500)!!
        assertEquals(IntervalPhase.DONE, done.phase)
        assertEquals(240L, done.elapsedSeconds)
    }
}
