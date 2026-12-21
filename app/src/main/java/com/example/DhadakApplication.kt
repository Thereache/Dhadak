package com.example

import android.app.Application
import org.osmdroid.config.Configuration
import java.io.File

class DhadakApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        configureOsmdroid()
        container = AppContainer(this)
    }

    private fun configureOsmdroid() {
        val osmdroidBase = File(filesDir, "osmdroid").apply { mkdirs() }
        val tileCache = File(osmdroidBase, "tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            userAgentValue = "DhadakOfflineFitness/1.0 ($packageName)"
            osmdroidBasePath = osmdroidBase
            osmdroidTileCache = tileCache
            // Keep tile cache generous for offline use without needing storage permissions
            tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        }
    }
}
