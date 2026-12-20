package com.omersusin.ruta.di

import android.content.Context
import androidx.room.Room
import com.omersusin.ruta.data.SettingsRepository
import com.omersusin.ruta.data.StatsRepository
import com.omersusin.ruta.data.StepRepository
import com.omersusin.ruta.data.WorkoutRepository
import com.omersusin.ruta.data.db.RutaDatabase

/** Manual dependency container; created once in [com.omersusin.ruta.RutaApp]. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: RutaDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            RutaDatabase::class.java,
            "ruta.db",
        )
            .addMigrations(
                RutaDatabase.MIGRATION_1_2,
                RutaDatabase.MIGRATION_2_3,
                RutaDatabase.MIGRATION_3_4,
                RutaDatabase.MIGRATION_4_5,
                RutaDatabase.MIGRATION_5_6,
                RutaDatabase.MIGRATION_6_7,
                RutaDatabase.MIGRATION_7_8,
            )
            .build()
    }

    val stepRepository: StepRepository by lazy {
        StepRepository(database)
    }

    val workoutRepository: WorkoutRepository by lazy {
        WorkoutRepository(database.workoutDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext)
    }

    val statsRepository: StatsRepository by lazy {
        StatsRepository(database)
    }
}
