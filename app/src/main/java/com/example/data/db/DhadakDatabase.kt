package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ActivityEntity::class,
        TrackPointEntity::class,
        SplitEntity::class,
        SavedRouteEntity::class,
        LocalSegmentEntity::class,
        SegmentEffortEntity::class,
        PersonalRecordEntity::class,
        GearItemEntity::class,
        OfflineMapRegionEntity::class,
        ActiveSessionEntity::class,
        ActiveTrackPointEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class DhadakDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun routeDao(): RouteDao
    abstract fun segmentDao(): SegmentDao
    abstract fun personalRecordDao(): PersonalRecordDao
    abstract fun gearDao(): GearDao
    abstract fun offlineMapDao(): OfflineMapDao
    abstract fun activeSessionDao(): ActiveSessionDao

    companion object {
        @Volatile
        private var INSTANCE: DhadakDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `active_sessions` (
                        `id` INTEGER NOT NULL,
                        `sportCode` TEXT NOT NULL,
                        `gearId` INTEGER,
                        `followRouteId` INTEGER,
                        `followRouteName` TEXT,
                        `startTimeMs` INTEGER NOT NULL,
                        `lastUpdatedAtMs` INTEGER NOT NULL,
                        `elapsedMillis` INTEGER NOT NULL,
                        `movingMillis` INTEGER NOT NULL,
                        `autoBreakMillis` INTEGER NOT NULL,
                        `breakCount` INTEGER NOT NULL,
                        `distanceMeters` REAL NOT NULL,
                        `elevationGainMeters` REAL NOT NULL,
                        `elevationLossMeters` REAL NOT NULL,
                        `maxSpeedMps` REAL NOT NULL,
                        `statusCode` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `active_track_points` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `seqIndex` INTEGER NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `elevation` REAL NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `accuracy` REAL NOT NULL,
                        `speedMps` REAL NOT NULL,
                        `isPausedSegment` INTEGER NOT NULL,
                        FOREIGN KEY(`sessionId`) REFERENCES `active_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_active_track_points_sessionId` ON `active_track_points` (`sessionId`)"
                )
            }
        }

        fun getInstance(context: Context): DhadakDatabase {
            return INSTANCE ?: synchronized(this) {
                // Destructive migration fallback intentionally omitted so schema bumps
                // never silently wipe user workouts, routes, segments, PRs, or gear.
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DhadakDatabase::class.java,
                    "dhadak_offline.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
