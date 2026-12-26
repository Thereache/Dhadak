package com.example

import android.app.Application
import android.os.Build
import android.os.Looper
import com.example.data.logging.LocalErrorLogger
import com.example.data.map.OfflineMapManager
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
        LocalErrorLogger.init(applicationContext)
        container = AppContainer(this)
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            // Defer native MapLibre init until the main thread finishes rendering the first frame.
            Looper.myQueue().addIdleHandler {
                runCatching {
                    MapLibre.getInstance(applicationContext)
                    OfflineMapManager.ensureHttpClientConfigured()
                }
                false
            }
        }
        // Clean up any stale share PNG/GPX exports left in cacheDir/shares/.
        appScope.launch {
            ActivityShareCardGenerator.cleanupShareCache(applicationContext)
        }
    }
}
