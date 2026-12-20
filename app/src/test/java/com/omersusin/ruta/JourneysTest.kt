package com.omersusin.ruta

import com.omersusin.ruta.data.Journeys
import com.omersusin.ruta.data.MonthlyChallenge
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneysTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val istanbul: ZoneId = ZoneId.of("Europe/Istanbul")
    private val december2026: YearMonth = YearMonth.of(2026, 12)

    private fun journey(id: String): Journeys.JourneyDefinition =
        Journeys.catalog.first { it.id == id }

    private fun walkKm(isoInstant: String, km: Double) = MonthlyChallenge.WalkInput(
        startedAtMillis = Instant.parse(isoInstant).toEpochMilli(),
        distanceMeters = km * 1000.0,
    )

    @Test
    fun catalogMatchesSpecInOrder() {
        assertEquals(4, Journeys.catalog.size)
        assertEquals(
            listOf("sehir_turu", "maraton_yolu", "kapadokya_yolu", "turkiye_turu"),
            Journeys.catalog.map { it.id },
        )
        assertEquals(
            listOf("City loop", "Marathon route", "Cappadocia route", "Turkey tour"),
            Journeys.catalog.map { it.title },
        )
        assertEquals(listOf(10.0, 42.2, 100.0, 1000.0), Journeys.catalog.map { it.totalKm })
        assertTrue(Journeys.catalog.all { it.description.isNotBlank() })
    }

    @Test
    fun catalogMilestonesIncreaseAndEndAtTotal() {
        Journeys.catalog.forEach { definition ->
            assertTrue(definition.id, definition.milestones.isNotEmpty())
            assertEquals(
                definition.id,
                definition.totalKm,
                definition.milestones.last().km,
                0.0001,
            )
            val kms = definition.milestones.map { it.km }
            assertEquals(definition.id, kms.sorted(), kms)
            assertEquals(definition.id, kms.distinct().size, kms.size)
        }
        val halfMarathon = journey("maraton_yolu").milestones.first { it.km == 21.1 }
        assertEquals("Half marathon", halfMarathon.name)
    }

    @Test
    fun journeyByIdFindsCatalogAndMissesUnknown() {
        assertEquals("Marathon route", Journeys.journeyById("maraton_yolu")?.title)
        assertNull(Journeys.journeyById("no_such_route"))
    }

    @Test
    fun zeroMetersGivesNoProgress() {
        val definition = journey("sehir_turu")
        val progress = Journeys.progress(definition, cumulativeMeters = 0.0)
        assertEquals(0.0, progress.coveredKm, 0.0001)
        assertEquals(0.0, progress.fraction, 0.0001)
        assertEquals(0, progress.reachedMilestoneCount)
        assertNull(progress.lastReachedMilestone)
        assertEquals("Park corner", progress.nextMilestone?.name)
        assertEquals(2.5, progress.nextMilestoneKmRemaining ?: -1.0, 0.0001)
        assertEquals(10.0, progress.remainingKm, 0.0001)
        assertFalse(progress.completed)
    }

    @Test
    fun negativeAndNanMetersGiveNoProgress() {
        val definition = journey("kapadokya_yolu")
        val negative = Journeys.progress(definition, cumulativeMeters = -5_000.0)
        assertEquals(0.0, negative.coveredKm, 0.0001)
        assertFalse(negative.completed)

        val nan = Journeys.progress(definition, cumulativeMeters = Double.NaN)
        assertEquals(0.0, nan.coveredKm, 0.0001)
        assertEquals(0.0, nan.fraction, 0.0001)
        assertFalse(nan.completed)
    }

    @Test
    fun halfwayMarathonProgress() {
        val progress = Journeys.progress(
            journey("maraton_yolu"),
            cumulativeMeters = 21_100.0,
        )
        assertEquals(21.1, progress.coveredKm, 0.0001)
        assertEquals(0.5, progress.fraction, 0.0001)
        assertEquals(2, progress.reachedMilestoneCount)
        assertEquals("Half marathon", progress.lastReachedMilestone?.name)
        assertEquals(30.0, progress.nextMilestone?.km ?: -1.0, 0.0001)
        assertEquals(8.9, progress.nextMilestoneKmRemaining ?: -1.0, 0.0001)
        assertEquals(21.1, progress.remainingKm, 0.0001)
        assertFalse(progress.completed)
    }

    @Test
    fun milestoneCrossingHappensInOrder() {
        val definition = journey("sehir_turu")

        val beforeHalf = Journeys.progress(definition, cumulativeMeters = 4_900.0)
        assertEquals(1, beforeHalf.reachedMilestoneCount)
        assertEquals("Park corner", beforeHalf.lastReachedMilestone?.name)
        assertEquals("Halfway", beforeHalf.nextMilestone?.name)
        assertEquals(0.1, beforeHalf.nextMilestoneKmRemaining ?: -1.0, 0.0001)

        val atHalf = Journeys.progress(definition, cumulativeMeters = 5_000.0)
        assertEquals(2, atHalf.reachedMilestoneCount)
        assertEquals("Halfway", atHalf.lastReachedMilestone?.name)
        assertEquals("Last corner", atHalf.nextMilestone?.name)
    }

    @Test
    fun exactCompletionCompletesJourney() {
        val definition = journey("sehir_turu")
        val progress = Journeys.progress(definition, cumulativeMeters = 10_000.0)
        assertTrue(progress.completed)
        assertEquals(10.0, progress.coveredKm, 0.0001)
        assertEquals(1.0, progress.fraction, 0.0001)
        assertEquals(definition.milestones.size, progress.reachedMilestoneCount)
        assertEquals("City loop complete", progress.lastReachedMilestone?.name)
        assertNull(progress.nextMilestone)
        assertNull(progress.nextMilestoneKmRemaining)
        assertEquals(0.0, progress.remainingKm, 0.0001)
    }

    @Test
    fun overCompletionIsClampedToJourneyLength() {
        val progress = Journeys.progress(
            journey("kapadokya_yolu"),
            cumulativeMeters = 150_000.0,
        )
        assertTrue(progress.completed)
        assertEquals(100.0, progress.coveredKm, 0.0001)
        assertEquals(1.0, progress.fraction, 0.0001)
        assertEquals(0.0, progress.remainingKm, 0.0001)
        assertNull(progress.nextMilestone)
    }

    @Test
    fun progressAllFollowsCatalogOrder() {
        val all = Journeys.progressAll(cumulativeMeters = 10_000.0)
        assertEquals(
            Journeys.catalog.map { it.id },
            all.map { it.journey.id },
        )
        assertTrue(all.first().completed)
        assertFalse(all[1].completed)
        assertEquals(1.0, all.first().fraction, 0.0001)
    }

    @Test
    fun stepsEstimateProgressUsesStride() {
        // 10,000 steps at 0.75 m is 7.5 km on the 10 km city loop.
        val progress = Journeys.progressForSteps(
            journey = journey("sehir_turu"),
            totalSteps = 10_000L,
            strideMeters = 0.75f,
        )
        assertEquals(7.5, progress.coveredKm, 0.0001)
        assertEquals(0.75, progress.fraction, 0.0001)
        assertEquals(3, progress.reachedMilestoneCount)
        assertEquals("Last corner", progress.lastReachedMilestone?.name)
        assertEquals(2.5, progress.nextMilestoneKmRemaining ?: -1.0, 0.0001)
    }

    @Test
    fun stepsEstimateGuardsInvalidInput() {
        val definition = journey("sehir_turu")
        val negativeSteps = Journeys.progressForSteps(definition, -100L, 0.74f)
        assertEquals(0.0, negativeSteps.coveredKm, 0.0001)

        val zeroStride = Journeys.progressForSteps(definition, 10_000L, 0f)
        assertEquals(0.0, zeroStride.coveredKm, 0.0001)

        val nanStride = Journeys.progressForSteps(definition, 10_000L, Float.NaN)
        assertEquals(0.0, nanStride.coveredKm, 0.0001)
    }

    @Test
    fun customJourneyBuildsQuarterMilestones() {
        val custom = Journeys.createCustomJourney(name = "  Morning loop ", totalKm = 40.0)
        assertEquals("Morning loop", custom.title)
        assertEquals("custom_morning_loop", custom.id)
        assertEquals(40.0, custom.totalKm, 0.0001)
        assertEquals(
            listOf(10.0, 20.0, 30.0, 40.0),
            custom.milestones.map { it.km },
        )
        assertEquals(
            listOf("First quarter", "Halfway", "Last quarter", "Finish"),
            custom.milestones.map { it.name },
        )

        val progress = Journeys.progressFromKm(custom, cumulativeKm = 20.0)
        assertEquals(0.5, progress.fraction, 0.0001)
        assertEquals("Halfway", progress.lastReachedMilestone?.name)
    }

    @Test
    fun customJourneyBlankNameFallsBack() {
        val custom = Journeys.createCustomJourney(name = "   ", totalKm = 20.0)
        assertEquals("Custom journey", custom.title)
        assertEquals("custom_custom_journey", custom.id)
        assertNotNull(custom.id)
    }

    @Test
    fun customJourneyRejectsInvalidTotal() {
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.createCustomJourney(name = "Loop", totalKm = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.createCustomJourney(name = "Loop", totalKm = -5.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.createCustomJourney(name = "Loop", totalKm = Double.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.createCustomJourney(name = "Loop", totalKm = Double.POSITIVE_INFINITY)
        }
    }

    @Test
    fun journeyDefinitionRejectsUnorderedMilestones() {
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.JourneyDefinition(
                id = "broken_route",
                title = "Broken route",
                description = "Unordered kilometers are rejected.",
                totalKm = 10.0,
                milestones = listOf(
                    Journeys.Milestone("First 5 km", 5.0),
                    Journeys.Milestone("Then 2 km", 2.0),
                ),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            Journeys.JourneyDefinition(
                id = "overflow_route",
                title = "Overflow route",
                description = "The finish cannot exceed the total.",
                totalKm = 10.0,
                milestones = listOf(Journeys.Milestone("Far stop", 11.0)),
            )
        }
    }

    @Test
    fun monthDistanceCountsOnlyWalksInMonth() {
        val walks = listOf(
            walkKm("2026-11-30T23:59:59Z", 99.0), // last second of November in UTC
            walkKm("2026-12-01T00:00:00Z", 10.0), // first second of December in UTC
            walkKm("2026-12-15T12:00:00Z", 5.0),
            walkKm("2026-12-31T23:59:59Z", 20.0), // last second of December in UTC
            walkKm("2027-01-01T00:00:00Z", 99.0), // first second of January in UTC
        )
        val km = MonthlyChallenge.monthDistanceKm(walks, december2026, zone = utc)
        assertEquals(35.0, km, 0.0001)
    }

    @Test
    fun monthDistanceRespectsZoneParameter() {
        // 22:30 UTC on Nov 30 is 01:30 on Dec 1 in Istanbul.
        val walks = listOf(walkKm("2026-11-30T22:30:00Z", 10.0))
        assertEquals(
            0.0,
            MonthlyChallenge.monthDistanceKm(walks, december2026, zone = utc),
            0.0001,
        )
        assertEquals(
            10.0,
            MonthlyChallenge.monthDistanceKm(walks, december2026, zone = istanbul),
            0.0001,
        )
    }

    @Test
    fun monthlyProgressAtHalfTarget() {
        val walks = listOf(
            walkKm("2026-12-03T10:00:00Z", 20.0),
            walkKm("2026-12-20T10:00:00Z", 30.0),
        )
        val progress = MonthlyChallenge.progressForMonth(
            yearMonth = december2026,
            walks = walks,
            zone = utc,
        )
        assertEquals(december2026, progress.yearMonth)
        assertEquals(50.0, progress.coveredKm, 0.0001)
        assertEquals(100.0, progress.targetKm, 0.0001)
        assertEquals(0.5, progress.fraction, 0.0001)
        assertEquals(50.0, progress.remainingKm, 0.0001)
        assertFalse(progress.completed)
    }

    @Test
    fun monthlyProgressOverTargetCompletesAndKeepsActualKm() {
        val walks = listOf(walkKm("2026-12-10T10:00:00Z", 120.0))
        val progress = MonthlyChallenge.progressForMonth(december2026, walks, zone = utc)
        assertEquals(120.0, progress.coveredKm, 0.0001)
        assertEquals(1.0, progress.fraction, 0.0001)
        assertEquals(0.0, progress.remainingKm, 0.0001)
        assertTrue(progress.completed)
    }

    @Test
    fun monthlyProgressWithEmptyWalksIsZero() {
        val progress = MonthlyChallenge.progressForMonth(
            yearMonth = december2026,
            walks = emptyList(),
            zone = utc,
        )
        assertEquals(0.0, progress.coveredKm, 0.0001)
        assertEquals(0.0, progress.fraction, 0.0001)
        assertEquals(100.0, progress.remainingKm, 0.0001)
        assertFalse(progress.completed)
        assertEquals(
            0.0,
            MonthlyChallenge.monthDistanceKm(emptyList(), december2026, zone = utc),
            0.0001,
        )
    }

    @Test
    fun monthlyProgressCustomTargetAndInvalidTargetFallback() {
        val walks = listOf(walkKm("2026-12-10T10:00:00Z", 20.0))

        val customTarget = MonthlyChallenge.progressForMonth(
            yearMonth = december2026,
            walks = walks,
            zone = utc,
            targetKm = 40.0,
        )
        assertEquals(40.0, customTarget.targetKm, 0.0001)
        assertEquals(0.5, customTarget.fraction, 0.0001)

        val invalidTarget = MonthlyChallenge.progressForMonth(
            yearMonth = december2026,
            walks = walks,
            zone = utc,
            targetKm = 0.0,
        )
        assertEquals(100.0, invalidTarget.targetKm, 0.0001)
        assertEquals(0.2, invalidTarget.fraction, 0.0001)
    }

    @Test
    fun monthlyStepsEstimateCountsOnlyMonthDays() {
        val stepsByDay = mapOf(
            LocalDate.of(2026, 11, 30).toEpochDay() to 50_000L,
            LocalDate.of(2026, 12, 1).toEpochDay() to 10_000L,
            LocalDate.of(2026, 12, 31).toEpochDay() to 10_000L,
            LocalDate.of(2027, 1, 1).toEpochDay() to 50_000L,
        )
        // 20,000 steps at 0.75 m is 15 km in December 2026.
        assertEquals(
            15.0,
            MonthlyChallenge.monthStepsDistanceKm(stepsByDay, december2026, 0.75f),
            0.0001,
        )
        val progress = MonthlyChallenge.progressForMonthFromSteps(
            yearMonth = december2026,
            stepsByEpochDay = stepsByDay,
            strideMeters = 0.75f,
        )
        assertEquals(15.0, progress.coveredKm, 0.0001)
        assertEquals(0.15, progress.fraction, 0.0001)
        assertEquals(85.0, progress.remainingKm, 0.0001)
        assertFalse(progress.completed)
    }

    @Test
    fun monthlyIgnoresNegativeAndNanDistances() {
        val walks = listOf(
            MonthlyChallenge.WalkInput(
                startedAtMillis = Instant.parse("2026-12-05T10:00:00Z").toEpochMilli(),
                distanceMeters = -1_000.0,
            ),
            MonthlyChallenge.WalkInput(
                startedAtMillis = Instant.parse("2026-12-06T10:00:00Z").toEpochMilli(),
                distanceMeters = Double.NaN,
            ),
            walkKm("2026-12-07T10:00:00Z", 4.0),
        )
        assertEquals(
            4.0,
            MonthlyChallenge.monthDistanceKm(walks, december2026, zone = utc),
            0.0001,
        )
    }
}
