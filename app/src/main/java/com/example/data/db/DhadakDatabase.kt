package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        OfflineMapRegionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DhadakDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun routeDao(): RouteDao
    abstract fun segmentDao(): SegmentDao
    abstract fun personalRecordDao(): PersonalRecordDao
    abstract fun gearDao(): GearDao
    abstract fun offlineMapDao(): OfflineMapDao

    companion object {
        @Volatile
        private var INSTANCE: DhadakDatabase? = null

        fun getInstance(context: Context): DhadakDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DhadakDatabase::class.java,
                    "dhadak_offline.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
