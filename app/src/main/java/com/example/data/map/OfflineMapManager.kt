package com.example.data.map

import android.content.Context
import com.example.data.db.OfflineMapRegionEntity
import com.example.domain.util.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.io.File
import kotlin.coroutines.resume

data class TileDownloadProgress(
    val isDownloading: Boolean = false,
    val regionName: String = "",
    val completedTiles: Int = 0,
    val totalTiles: Int = 0,
    val bytesDownloaded: Long = 0L,
    val lastError: String? = null
)

/**
 * Offline vector map downloader powered by MapLibre's native OfflineManager.
 * Stores crisp OpenFreeMap/OpenStreetMap vector tiles privately inside mbgl-offline.db
 * with zero storage permissions required.
 */
class OfflineMapManager(private val context: Context) {

    private val _downloadProgress = MutableStateFlow(TileDownloadProgress())
    val downloadProgress: StateFlow<TileDownloadProgress> = _downloadProgress.asStateFlow()

    @Volatile
    private var activeRegion: OfflineRegion? = null

    fun cancelDownload() {
        runCatching {
            activeRegion?.setObserver(null)
            activeRegion?.setDownloadState(OfflineRegion.STATE_INACTIVE)
        }
        activeRegion = null
        _downloadProgress.value = _downloadProgress.value.copy(isDownloading = false)
    }

    fun getCacheSizeBytes(): Long {
        val db = File(context.filesDir, "mbgl-offline.db")
        val wal = File(context.filesDir, "mbgl-offline.db-wal")
        val shm = File(context.filesDir, "mbgl-offline.db-shm")
        return listOf(db, wal, shm).filter { it.exists() }.sumOf { it.length() }
    }

    suspend fun clearTileCache() = withContext(Dispatchers.Main) {
        MapLibre.getInstance(context.applicationContext)
        suspendCancellableCoroutine<Unit> { cont ->
            OfflineManager.getInstance(context).clearAmbientCache(object : OfflineManager.FileSourceCallback {
                override fun onSuccess() {
                    if (cont.isActive) cont.resume(Unit)
                }

                override fun onError(message: String) {
                    if (cont.isActive) cont.resume(Unit)
                }
            })
        }
    }

    /**
     * Deletes the matching native MapLibre OfflineRegion from mbgl-offline.db so
     * disk space is actually reclaimed when the user removes a downloaded area.
     */
    suspend fun deleteNativeRegion(region: OfflineMapRegionEntity) = withContext(Dispatchers.Main) {
        MapLibre.getInstance(context.applicationContext)
        suspendCancellableCoroutine<Unit> { cont ->
            val offlineManager = OfflineManager.getInstance(context)
            offlineManager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(offlineRegions: Array<OfflineRegion>?) {
                    val targets = offlineRegions.orEmpty().filter { r ->
                        val metaName = runCatching {
                            JSONObject(String(r.metadata, Charsets.UTF_8)).optString("name")
                        }.getOrNull()
                        metaName == region.name
                    }
                    if (targets.isEmpty()) {
                        if (cont.isActive) cont.resume(Unit)
                        return
                    }
                    var remaining = targets.size
                    targets.forEach { target ->
                        target.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                            override fun onDelete() {
                                remaining--
                                if (remaining <= 0 && cont.isActive) cont.resume(Unit)
                            }

                            override fun onError(error: String) {
                                remaining--
                                if (remaining <= 0 && cont.isActive) cont.resume(Unit)
                            }
                        })
                    }
                }

                override fun onError(error: String) {
                    if (cont.isActive) cont.resume(Unit)
                }
            })
        }
    }

    suspend fun downloadRegion(
        name: String,
        boundingBox: MapBoundingBox,
        minZoom: Int,
        maxZoom: Int,
        mapStyle: MapStyle = MapStyle.AUTO,
        isDark: Boolean = false
    ): Result<OfflineMapRegionEntity> = withContext(Dispatchers.Main) {
        MapLibre.getInstance(context.applicationContext)
        val safeMin = minZoom.coerceIn(8, 16)
        val safeMax = maxZoom.coerceIn(safeMin, 17)
        val styleUri = mapStyle.resolveStyleUri(isDark)
        val bounds = LatLngBounds.Builder()
            .include(LatLng(boundingBox.north.coerceIn(-85.0, 85.0), boundingBox.east.coerceIn(-180.0, 180.0)))
            .include(LatLng(boundingBox.south.coerceIn(-85.0, 85.0), boundingBox.west.coerceIn(-180.0, 180.0)))
            .build()
        val pixelRatio = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val definition = OfflineTilePyramidRegionDefinition(
            styleUri,
            bounds,
            safeMin.toDouble(),
            safeMax.toDouble(),
            pixelRatio
        )
        val metadata = JSONObject().apply {
            put("name", name)
            put("createdAt", System.currentTimeMillis())
        }.toString().toByteArray(Charsets.UTF_8)

        _downloadProgress.value = TileDownloadProgress(
            isDownloading = true,
            regionName = name,
            completedTiles = 0,
            totalTiles = GeoMath.estimateOsmTiles(
                boundingBox.north, boundingBox.south, boundingBox.east, boundingBox.west, safeMin, safeMax
            ).coerceAtLeast(1)
        )

        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                cancelDownload()
            }
            val offlineManager = OfflineManager.getInstance(context)
            offlineManager.createOfflineRegion(
                definition,
                metadata,
                object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) {
                        if (!cont.isActive) {
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            return
                        }
                        activeRegion = offlineRegion
                        offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: OfflineRegionStatus) {
                                val required = status.requiredResourceCount.toInt().coerceAtLeast(1)
                                val completed = status.completedResourceCount.toInt()
                                val bytes = status.completedResourceSize
                                _downloadProgress.value = TileDownloadProgress(
                                    isDownloading = !status.isComplete,
                                    regionName = name,
                                    completedTiles = completed,
                                    totalTiles = required,
                                    bytesDownloaded = bytes
                                )
                                if (status.isComplete) {
                                    offlineRegion.setObserver(null)
                                    activeRegion = null
                                    if (cont.isActive) {
                                        cont.resume(
                                            Result.success(
                                                OfflineMapRegionEntity(
                                                    name = name,
                                                    north = boundingBox.north,
                                                    south = boundingBox.south,
                                                    east = boundingBox.east,
                                                    west = boundingBox.west,
                                                    minZoom = safeMin,
                                                    maxZoom = safeMax,
                                                    estimatedTiles = required,
                                                    downloadedBytes = bytes,
                                                    status = "READY",
                                                    createdAtMs = System.currentTimeMillis()
                                                )
                                            )
                                        )
                                    }
                                }
                            }

                            override fun onError(error: OfflineRegionError) {
                                offlineRegion.setObserver(null)
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                activeRegion = null
                                _downloadProgress.value = TileDownloadProgress(
                                    isDownloading = false,
                                    regionName = name,
                                    lastError = error.message
                                )
                                if (cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException(error.message)))
                                }
                            }

                            override fun mapboxTileCountLimitExceeded(limit: Long) {
                                offlineRegion.setObserver(null)
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                activeRegion = null
                                val msg = "Offline tile limit ($limit) exceeded. Zoom in or pick a smaller area."
                                _downloadProgress.value = TileDownloadProgress(
                                    isDownloading = false,
                                    regionName = name,
                                    lastError = msg
                                )
                                if (cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException(msg)))
                                }
                            }
                        })
                        offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    }

                    override fun onError(error: String) {
                        _downloadProgress.value = TileDownloadProgress(
                            isDownloading = false,
                            regionName = name,
                            lastError = error
                        )
                        if (cont.isActive) {
                            cont.resume(Result.failure(IllegalStateException(error)))
                        }
                    }
                }
            )
        }
    }
}
