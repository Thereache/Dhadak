package com.omersusin.ruta.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instruments the Room schema upgrade path on a real SQLite database.
 * v7 is recreated from the committed baseline schema, rows are inserted
 * through raw SQL, then MIGRATION_7_8 runs and Room validates the result
 * against 8.json. Every pre-existing column and related row must survive.
 */
@RunWith(AndroidJUnit4::class)
class RutaMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        RutaDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate7To8KeepsWorkoutAndRelatedRows() {
        val dbName = "migration-7-8-full.db"
        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL(
                "INSERT INTO daily_steps (epochDay, steps, updatedAtMillis, manuallyCorrected) " +
                    "VALUES (20000, 8412, 1234, 1)",
            )
            db.execSQL(
                "INSERT INTO workouts (id, startedAtMillis, endedAtMillis, distanceMeters, " +
                    "durationSeconds, totalDurationSeconds, steps, temperatureC, humidityPercent, " +
                    "windKph, mode, title, note) VALUES " +
                    "(7, 1700000000000, 1700003600000, 4200.5, 3500, 3720, 5680, 12.5, 55, NULL, " +
                    "'run', 'Morning run', 'felt good')",
            )
            db.execSQL(
                "INSERT INTO route_points (id, workoutId, seq, latitude, longitude, " +
                    "recordedAtMillis, accuracyMeters) VALUES " +
                    "(1, 7, 0, 41.0082, 28.9784, 1700000000000, 8.5)",
            )
            db.execSQL(
                "INSERT INTO break_markers (id, workoutId, latitude, longitude, " +
                    "startedAtMillis, endedAtMillis, kind, photoPath, note) VALUES " +
                    "(3, 7, 41.01, 28.98, 1700001000000, 1700001060000, 'marker', " +
                    "'/secret/photo.jpg', 'seaside')",
            )
        }

        helper.runMigrationsAndValidate(dbName, 8, true, RutaDatabase.MIGRATION_7_8).use { db ->
            db.query(
                "SELECT id, startedAtMillis, endedAtMillis, distanceMeters, durationSeconds, " +
                    "totalDurationSeconds, steps, temperatureC, humidityPercent, windKph, " +
                    "mode, title, note, gearId FROM workouts WHERE id = 7",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.count)
                assertEquals(7L, cursor.getLong(0))
                assertEquals(1_700_000_000_000L, cursor.getLong(1))
                assertEquals(1_700_003_600_000L, cursor.getLong(2))
                assertEquals(4200.5, cursor.getDouble(3), 0.0001)
                assertEquals(3500L, cursor.getLong(4))
                assertEquals(3720L, cursor.getLong(5))
                assertEquals(5680L, cursor.getLong(6))
                assertEquals(12.5, cursor.getDouble(7), 0.001)
                assertEquals(55, cursor.getInt(8))
                assertTrue(cursor.isNull(9))
                assertEquals("run", cursor.getString(10))
                assertEquals("Morning run", cursor.getString(11))
                assertEquals("felt good", cursor.getString(12))
                assertTrue(cursor.isNull(13))
            }

            db.query(
                "SELECT workoutId, seq, latitude, longitude, recordedAtMillis, accuracyMeters " +
                    "FROM route_points WHERE id = 1",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(7L, cursor.getLong(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals(41.0082, cursor.getDouble(2), 0.0001)
                assertEquals(28.9784, cursor.getDouble(3), 0.0001)
                assertEquals(1_700_000_000_000L, cursor.getLong(4))
                assertEquals(8.5, cursor.getDouble(5), 0.001)
            }

            db.query(
                "SELECT workoutId, kind, photoPath, note FROM break_markers WHERE id = 3",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(7L, cursor.getLong(0))
                assertEquals("marker", cursor.getString(1))
                assertEquals("/secret/photo.jpg", cursor.getString(2))
                assertEquals("seaside", cursor.getString(3))
            }

            db.query(
                "SELECT steps, updatedAtMillis, manuallyCorrected FROM daily_steps WHERE epochDay = 20000",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(8412L, cursor.getLong(0))
                assertEquals(1234L, cursor.getLong(1))
                assertEquals(1, cursor.getInt(2))
            }

            // The nullable column accepts a shoe id after the upgrade.
            db.execSQL("UPDATE workouts SET gearId = 'shoe-1' WHERE id = 7")
            db.query("SELECT gearId FROM workouts WHERE id = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("shoe-1", cursor.getString(0))
            }
        }
    }

    @Test
    fun migrate7To8KeepsLegacyRowsWithNullWeatherAndOpenEndedWorkout() {
        val dbName = "migration-7-8-legacy.db"
        helper.createDatabase(dbName, 7).use { db ->
            db.execSQL(
                "INSERT INTO workouts (id, startedAtMillis, endedAtMillis, distanceMeters, " +
                    "durationSeconds, totalDurationSeconds, steps, temperatureC, humidityPercent, " +
                    "windKph, mode, title, note) VALUES " +
                    "(1, 1600000000000, NULL, 1200.25, 900, 900, 1500, NULL, NULL, NULL, " +
                    "'walk', NULL, NULL)",
            )
            db.execSQL(
                "INSERT INTO workouts (id, startedAtMillis, endedAtMillis, distanceMeters, " +
                    "durationSeconds, totalDurationSeconds, steps, temperatureC, humidityPercent, " +
                    "windKph, mode, title, note) VALUES " +
                    "(2, 1600003600000, 1600007200000, 10000.0, 2400, 2500, 9000, 18.0, 40, 9.5, " +
                    "'run', 'Tempo', 'strong')",
            )
        }

        helper.runMigrationsAndValidate(dbName, 8, true, RutaDatabase.MIGRATION_7_8).use { db ->
            db.query(
                "SELECT id, endedAtMillis, distanceMeters, mode, title, gearId " +
                    "FROM workouts ORDER BY id",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2, cursor.count)

                assertEquals(1L, cursor.getLong(0))
                assertTrue(cursor.isNull(1))
                assertEquals(1200.25, cursor.getDouble(2), 0.0001)
                assertEquals("walk", cursor.getString(3))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))

                assertTrue(cursor.moveToNext())
                assertEquals(2L, cursor.getLong(0))
                assertEquals(1_600_007_200_000L, cursor.getLong(1))
                assertEquals(10000.0, cursor.getDouble(2), 0.0001)
                assertEquals("run", cursor.getString(3))
                assertEquals("Tempo", cursor.getString(4))
                assertTrue(cursor.isNull(5))
            }
        }
    }
}
