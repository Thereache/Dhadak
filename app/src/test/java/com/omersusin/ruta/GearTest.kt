package com.omersusin.ruta

import com.omersusin.ruta.data.Shoe
import com.omersusin.ruta.data.ShoeCodec
import com.omersusin.ruta.data.ShoeUsage
import com.omersusin.ruta.data.db.WorkoutEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GearTest {

    private fun workout(
        id: Long,
        endedAtMillis: Long? = 2_000L,
        distanceMeters: Double = 1_000.0,
        gearId: String? = null,
        mode: String = "run",
    ) = WorkoutEntity(
        id = id,
        startedAtMillis = 1_000L,
        endedAtMillis = endedAtMillis,
        distanceMeters = distanceMeters,
        durationSeconds = 300L,
        steps = 500L,
        mode = mode,
        gearId = gearId,
    )

    @Test
    fun summarizeAggregatesOnlyFinishedAssignedWorkouts() {
        val shoes = listOf(
            Shoe(id = "a", name = "Daily", startingKm = 100.0, limitKm = 500.0),
            Shoe(id = "b", name = "Race", startingKm = 0.0, limitKm = 0.0),
        )
        val workouts = listOf(
            workout(1, distanceMeters = 5_000.0, gearId = "a"),
            workout(2, distanceMeters = 3_000.0, gearId = "a"),
            workout(3, endedAtMillis = null, distanceMeters = 7_000.0, gearId = "a"),
            workout(4, distanceMeters = 2_000.0, gearId = "b"),
            workout(5, distanceMeters = 9_000.0, gearId = null),
            workout(6, distanceMeters = 9_000.0, gearId = "   "),
            workout(7, distanceMeters = 9_000.0, gearId = "ghost"),
        )

        val summaries = ShoeUsage.summarize(workouts, shoes)
        assertEquals(listOf("a", "b"), summaries.map { it.shoe.id })

        val daily = summaries[0]
        assertEquals(2, daily.runCount)
        assertEquals(8_000.0, daily.distanceMeters, 0.001)
        assertEquals(108_000.0, daily.totalMeters, 0.001)
        assertEquals(108.0, daily.totalKm, 0.001)
        assertEquals(392.0, daily.remainingKm, 0.001)
        assertFalse(daily.isOverLimit)
        assertEquals(108f / 500f, daily.fraction, 0.0001f)

        val race = summaries[1]
        assertEquals(1, race.runCount)
        assertEquals(2_000.0, race.distanceMeters, 0.001)
        assertEquals(2.0, race.totalKm, 0.001)
        assertFalse(race.isOverLimit)
        assertEquals(0f, race.fraction, 0.0001f)
    }

    @Test
    fun summaryFlagsShoesAtOrOverLimit() {
        val shoe = Shoe(id = "a", name = "Trainer", startingKm = 50.0, limitKm = 100.0)
        val over = ShoeUsage.summarize(
            listOf(workout(1, distanceMeters = 60_000.0, gearId = "a")),
            listOf(shoe),
        ).single()
        assertEquals(110.0, over.totalKm, 0.001)
        assertTrue(over.isOverLimit)
        assertEquals(0.0, over.remainingKm, 0.001)
        assertEquals(1f, over.fraction, 0.0001f)

        val exact = ShoeUsage.summarize(
            listOf(workout(1, distanceMeters = 50_000.0, gearId = "a")),
            listOf(shoe),
        ).single()
        assertEquals(100.0, exact.totalKm, 0.001)
        assertTrue(exact.isOverLimit)
    }

    @Test
    fun noLimitShoeNeverCrossesLimit() {
        val shoe = Shoe(id = "a", name = "Long run", limitKm = 0.0)
        val summary = ShoeUsage.summarize(
            listOf(workout(1, distanceMeters = 250_000.0, gearId = "a")),
            listOf(shoe),
        ).single()
        assertEquals(250.0, summary.totalKm, 0.001)
        assertEquals(0.0, summary.limitKm, 0.001)
        assertEquals(0.0, summary.remainingKm, 0.001)
        assertFalse(summary.isOverLimit)
        assertEquals(0f, summary.fraction, 0.0001f)
    }

    @Test
    fun negativeDistanceDoesNotReduceMileage() {
        val shoe = Shoe(id = "a", name = "Trainer", startingKm = 10.0, limitKm = 100.0)
        val summary = ShoeUsage.summarize(
            listOf(workout(1, distanceMeters = -5_000.0, gearId = "a")),
            listOf(shoe),
        ).single()
        assertEquals(1, summary.runCount)
        assertEquals(10_000.0, summary.totalMeters, 0.001)
        assertEquals(10.0, summary.totalKm, 0.001)
    }

    @Test
    fun codecRoundTripsAllFields() {
        val shoes = listOf(
            Shoe(id = "a", name = "Daily trainer", startingKm = 123.4, limitKm = 800.0, retired = false),
            Shoe(id = "b", name = "Race day", startingKm = 0.0, limitKm = 0.0, retired = true),
        )
        val encoded = ShoeCodec.encode(shoes)
        val decoded = ShoeCodec.decode(encoded)
        assertEquals(shoes, decoded)
    }

    @Test
    fun codecReadsMalformedInputAsEmpty() {
        assertTrue(ShoeCodec.decode(null).isEmpty())
        assertTrue(ShoeCodec.decode("").isEmpty())
        assertTrue(ShoeCodec.decode("not json").isEmpty())
        assertTrue(ShoeCodec.decode("{}").isEmpty())
    }

    @Test
    fun codecSkipsInvalidEntriesDeduplicatesAndClamps() {
        val raw = """
            [
              {"id":"a","name":"Good","startingKm":-5,"limitKm":9999999,"retired":false},
              {"id":"","name":"No id"},
              {"id":"b","name":"   "},
              {"id":"a","name":"Duplicate"},
              {"id":"c","name":"Weird","startingKm":null,"limitKm":"oops"},
              "not an object"
            ]
        """.trimIndent()
        val decoded = ShoeCodec.decode(raw)
        assertEquals(listOf("a", "c"), decoded.map { it.id })
        assertEquals("Good", decoded[0].name)
        assertEquals(0.0, decoded[0].startingKm, 0.0001)
        assertEquals(100_000.0, decoded[0].limitKm, 0.0001)
        assertEquals(800.0, decoded[1].limitKm, 0.0001)
        assertEquals(0.0, decoded[1].startingKm, 0.0001)
    }
}
