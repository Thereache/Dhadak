package com.example

import android.content.Context
import com.example.data.db.DhadakDatabase
import com.example.data.map.OfflineMapManager
import com.example.data.prefs.PreferencesRepository
import com.example.data.repository.DhadakRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: DhadakDatabase = DhadakDatabase.getInstance(appContext)
    val preferencesRepository: PreferencesRepository = PreferencesRepository(appContext)
    val repository: DhadakRepository = DhadakRepository(database, preferencesRepository)
    val offlineMapManager: OfflineMapManager = OfflineMapManager(appContext)
}
