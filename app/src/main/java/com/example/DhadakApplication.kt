package com.example

import android.app.Application
import android.os.Build
import org.maplibre.android.MapLibre

class DhadakApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            MapLibre.getInstance(applicationContext)
        }
        container = AppContainer(this)
    }
}
