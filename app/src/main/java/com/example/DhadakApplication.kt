package com.example

import android.app.Application
import android.os.Build
import com.example.ui.components.ActivityShareCardGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class DhadakApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            MapLibre.getInstance(applicationContext)
        }
        container = AppContainer(this)
        // Clean up any stale share PNG/GPX exports left in cacheDir/shares/.
        appScope.launch {
            ActivityShareCardGenerator.cleanupShareCache(applicationContext)
        }
    }
}
