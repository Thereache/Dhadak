package com.omersusin.ruta.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Schema JSONs are exported to app/schemas and committed with every version.
@Database(
    entities = [
        DailyStepsEntity::class,
        HourlyStepsEntity::class,
        SensorStateEntity::class,
        WorkoutEntity::class,
        RoutePointEntity::class,
        BreakMarkerEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class RutaDatabase : RoomDatabase() {
    abstract fun dailyStepsDao(): DailyStepsDao
    abstract fun workoutDao(): WorkoutDao

    companion object {
        /** v1 -> v2: workout recording tables (see WorkoutEntity.kt). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `workouts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`startedAtMillis` INTEGER NOT NULL, `endedAtMillis` INTEGER, " +
                        "`distanceMeters` REAL NOT NULL, `durationSeconds` INTEGER NOT NULL, " +
                        "`steps` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `route_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`workoutId` INTEGER NOT NULL, `seq` INTEGER NOT NULL, " +
                        "`latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`recordedAtMillis` INTEGER NOT NULL, `accuracyMeters` REAL NOT NULL, " +
                        "FOREIGN KEY(`workoutId`) REFERENCES `workouts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_route_points_workoutId` ON `route_points` (`workoutId`)",
                )
            }
        }

        /** v2 -> v3: break markers dropped where a walk stopped. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `break_markers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`workoutId` INTEGER NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, " +
                        "`startedAtMillis` INTEGER NOT NULL, `endedAtMillis` INTEGER, " +
                        "FOREIGN KEY(`workoutId`) REFERENCES `workouts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_break_markers_workoutId` ON `break_markers` (`workoutId`)",
                )
            }
        }

        /** v3 -> v4: total duration + weather snapshot on workouts; kind/photo/note on markers. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `totalDurationSeconds` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `temperatureC` REAL")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `humidityPercent` INTEGER")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `windKph` REAL")
                db.execSQL("ALTER TABLE `break_markers` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'break'")
                db.execSQL("ALTER TABLE `break_markers` ADD COLUMN `photoPath` TEXT")
                db.execSQL("ALTER TABLE `break_markers` ADD COLUMN `note` TEXT")
            }
        }

        /** v5 -> v6: workout intent mode (walk/dog/indoor/wheelchair). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `mode` TEXT NOT NULL DEFAULT 'walk'")
            }
        }

        /** v6 -> v7: a finished walk can carry its own title and journal note. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `title` TEXT")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `note` TEXT")
            }
        }

        /** v7 -> v8: optional shoe assignment; existing runs keep null gearId. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `gearId` TEXT")
            }
        }

        /** v4 -> v5: manual day-step corrections are flagged so UI can say "corrected". */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `daily_steps` ADD COLUMN `manuallyCorrected` INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
