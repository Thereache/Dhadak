package com.example.data.map

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import com.example.data.logging.LocalErrorLogger
import com.example.data.db.OfflineMapRegionEntity
import com.example.domain.util.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _downloadProgress = MutableStateFlow(TileDownloadProgress())
    val downloadProgress: StateFlow<TileDownloadProgress> = _downloadProgress.asStateFlow()

    @Volatile
    private var activeRegion: OfflineRegion? = null

    fun clearDownloadError() {
        if (!_downloadProgress.value.isDownloading && _downloadProgress.value.lastError != null) {
            _downloadProgress.value = _downloadProgress.value.copy(lastError = null)
        }
    }

    /**
     * Stops observing and deletes a failed or cancelled region on deferred main-thread ticks.
     * Deleting an OfflineRegion synchronously inside its own OfflineRegionObserver callback
     * triggers a native SIGSEGV/use-after-free in libmaplibre.
     */
    private fun cleanupRegionDeferred(region: OfflineRegion?) {
        if (region == null) return
        mainHandler.post {
            runCatching {
                region.setObserver(null)
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            }
            mainHandler.post {
                runCatching {
                    region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                        override fun onDelete() = Unit
                        override fun onError(error: String) {
                            Log.w(TAG, "Deferred offline region delete error: $error")
                            LocalErrorLogger.warn(TAG, "Deferred offline region delete error: $error")
                        }
                    })
                }
            }
        }
    }

    fun cancelDownload() {
        val region = activeRegion
        activeRegion = null
        cleanupRegionDeferred(region)
        _downloadProgress.value = _downloadProgress.value.copy(isDownloading = false, lastError = null)
    }

    companion object {
        private const val TAG = "OfflineMapManager"
        const val MAX_RECOMMENDED_TILES = 2500
        private const val MAPLIBRE_TILE_LIMIT = 3000L

        @Volatile
        private var httpConfigured = false

        /**
         * Configures MapLibre's OkHttp client with an app-identifying User-Agent and
         * at most 4 parallel requests per host as required by OpenFreeMap's offline policy.
         * Must be called on the main thread after MapLibre.getInstance(...).
         */
        fun ensureHttpClientConfigured() {
            if (httpConfigured) return
            synchronized(this) {
                if (httpConfigured) return
                runCatching {
                    val dispatcher = Dispatcher().apply {
                        maxRequests = 4
                        maxRequestsPerHost = 4
                    }
                    val userAgent = "Dhadak/${BuildConfig.VERSION_NAME} (Android; ${BuildConfig.APPLICATION_ID})"
                    val client = OkHttpClient.Builder()
                        .dispatcher(dispatcher)
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(30, TimeUnit.SECONDS)
                        .addInterceptor { chain ->
                            val req = chain.request().newBuilder()
                                .header("User-Agent", userAgent)
                                .build()
                            chain.proceed(req)
                        }
                        .build()
                    HttpRequestUtil.setOkHttpClient(client)
                    httpConfigured = true
                }.onFailure { err ->
                    Log.w(TAG, "Could not configure custom MapLibre OkHttpClient", err)
                    LocalErrorLogger.warn(TAG, "Could not configure custom MapLibre OkHttpClient", err)
                }
            }
        }

        fun hasInternetConnection(context: Context): Boolean = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching false
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.onFailure { err ->
            Log.w(TAG, "Internet connectivity check failed", err)
        }.getOrDefault(false)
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
            val started = runCatching {
                OfflineManager.getInstance(context).clearAmbientCache(object : OfflineManager.FileSourceCallback {
                    override fun onSuccess() {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(message: String) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                })
            }.isSuccess
            if (!started && cont.isActive) cont.resume(Unit)
        }
    }

    /**
     * Deletes the matching native MapLibre OfflineRegion from mbgl-offline.db so
     * disk space is actually reclaimed when the user removes a downloaded area.
     */
    suspend fun deleteNativeRegion(region: OfflineMapRegionEntity) = withContext(Dispatchers.Main) {
        MapLibre.getInstance(context.applicationContext)
        suspendCancellableCoroutine<Unit> { cont ->
            val started = runCatching {
                val offlineManager = OfflineManager.getInstance(context)
                offlineManager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                    override fun onList(offlineRegions: Array<OfflineRegion>?) {
                        val allRegions = offlineRegions.orEmpty()
                        val exactMatches = allRegions.filter { r ->
                            val meta = runCatching { JSONObject(String(r.metadata, Charsets.UTF_8)) }.getOrNull()
                                ?: return@filter false
                            if (meta.optString("name") != region.name) return@filter false
                            if (!meta.has("north") || !meta.has("south") || !meta.has("east") || !meta.has("west")) {
                                return@filter false
                            }
                            kotlin.math.abs(meta.optDouble("north") - region.north) < 1e-4 &&
                                kotlin.math.abs(meta.optDouble("south") - region.south) < 1e-4 &&
                                kotlin.math.abs(meta.optDouble("east") - region.east) < 1e-4 &&
                                kotlin.math.abs(meta.optDouble("west") - region.west) < 1e-4 &&
                                meta.optInt("minZoom", region.minZoom) == region.minZoom &&
                                meta.optInt("maxZoom", region.maxZoom) == region.maxZoom
                        }
                        val targets = if (exactMatches.isNotEmpty()) {
                            exactMatches.take(1)
                        } else {
                            // Legacy regions without bounds metadata: match name only once so
                            // deleting one duplicate-named entry doesn't wipe the others.
                            allRegions.filter { r ->
                                val metaName = runCatching {
                                    JSONObject(String(r.metadata, Charsets.UTF_8)).optString("name")
                                }.getOrNull()
                                metaName == region.name
                            }.take(1)
                        }
                        if (targets.isEmpty()) {
                            if (cont.isActive) cont.resume(Unit)
                            return
                        }
                        var remaining = targets.size
                        targets.forEach { target ->
                            mainHandler.post {
                                val deleteStarted = runCatching {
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
                                }.isSuccess
                                if (!deleteStarted) {
                                    remaining--
                                    if (remaining <= 0 && cont.isActive) cont.resume(Unit)
                                }
                            }
                        }
                    }

                    override fun onError(error: String) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                })
            }.isSuccess
            if (!started && cont.isActive) cont.resume(Unit)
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
        if (!hasInternetConnection(context)) {
            val msg = "No internet connection. Connect to Wi-Fi or mobile data to download offline maps."
            _downloadProgress.value = TileDownloadProgress(
                isDownloading = false,
                regionName = name,
                lastError = msg
            )
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val south = minOf(boundingBox.south, boundingBox.north).coerceIn(-85.0, 85.0)
        val north = maxOf(boundingBox.south, boundingBox.north).coerceIn(-85.0, 85.0)
        val west = minOf(boundingBox.west, boundingBox.east).coerceIn(-180.0, 180.0)
        val east = maxOf(boundingBox.west, boundingBox.east).coerceIn(-180.0, 180.0)
        val safeNorth = if (north - south < 0.002) (south + 0.002).coerceAtMost(85.0) else north
        val safeEast = if (east - west < 0.002) (west + 0.002).coerceAtMost(180.0) else east

        val safeMin = minZoom.coerceIn(8, 14)
        val safeMax = maxZoom.coerceIn(safeMin, 14)
        val estimatedTiles = GeoMath.estimateOsmTiles(
            safeNorth, south, safeEast, west, safeMin, safeMax
        ).coerceAtLeast(1)

        if (estimatedTiles > MAX_RECOMMENDED_TILES) {
            val msg = "Selected area is too large ($estimatedTiles tiles). Zoom in or lower max zoom to under $MAX_RECOMMENDED_TILES tiles."
            _downloadProgress.value = TileDownloadProgress(
                isDownloading = false,
                regionName = name,
                lastError = msg
            )
            return@withContext Result.failure(IllegalStateException(msg))
        }

        runCatching {
            MapLibre.getInstance(context.applicationContext)
            ensureHttpClientConfigured()
        }.onFailure { err ->
            val msg = err.message?.takeIf { it.isNotBlank() } ?: "Could not initialize offline map engine."
            _downloadProgress.value = TileDownloadProgress(
                isDownloading = false,
                regionName = name,
                lastError = msg
            )
            return@withContext Result.failure(err)
        }

        if (activeRegion != null || _downloadProgress.value.isDownloading) {
            val msg = "Another offline map download is already in progress."
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val styleUri = mapStyle.resolveOfflineStyleUri(isDark)
        val bounds = LatLngBounds.Builder()
            .include(LatLng(safeNorth, safeEast))
            .include(LatLng(south, west))
            .build()
        val pixelRatio = context.resources.displayMetrics.density.coerceAtLeast(1f)
        // Skip ideograph/CJK glyph ranges to avoid thousands of unnecessary font PBF downloads.
        val definition = OfflineTilePyramidRegionDefinition(
            styleUri,
            bounds,
            safeMin.toDouble(),
            safeMax.toDouble(),
            pixelRatio,
            false
        )
        val metadata = JSONObject().apply {
            put("name", name)
            put("north", safeNorth)
            put("south", south)
            put("east", safeEast)
            put("west", west)
            put("minZoom", safeMin)
            put("maxZoom", safeMax)
            put("createdAt", System.currentTimeMillis())
        }.toString().toByteArray(Charsets.UTF_8)

        _downloadProgress.value = TileDownloadProgress(
            isDownloading = true,
            regionName = name,
            completedTiles = 0,
            totalTiles = estimatedTiles,
            lastError = null
        )

        suspendCancellableCoroutine { cont ->
            val finished = AtomicBoolean(false)
            cont.invokeOnCancellation {
                finished.set(true)
                cancelDownload()
            }
            val startResult = runCatching {
                val offlineManager = OfflineManager.getInstance(context)
                runCatching { offlineManager.setOfflineMapboxTileCountLimit(MAPLIBRE_TILE_LIMIT) }
                Log.d(TAG, "Starting offline download '$name' style=$styleUri z=$safeMin..$safeMax est=$estimatedTiles")
                offlineManager.createOfflineRegion(
                    definition,
                    metadata,
                    object : OfflineManager.CreateOfflineRegionCallback {
                        override fun onCreate(offlineRegion: OfflineRegion) {
                            if (!cont.isActive || finished.get()) {
                                cleanupRegionDeferred(offlineRegion)
                                return
                            }
                            activeRegion = offlineRegion
                            var transientErrors = 0
                            offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                                override fun onStatusChanged(status: OfflineRegionStatus) {
                                    if (finished.get()) return
                                    val required = status.requiredResourceCount.toInt().coerceAtLeast(1)
                                    val completed = status.completedResourceCount.toInt()
                                    val bytes = status.completedResourceSize
                                    if (completed > 0) transientErrors = 0
                                    _downloadProgress.value = TileDownloadProgress(
                                        isDownloading = !status.isComplete,
                                        regionName = name,
                                        completedTiles = completed,
                                        totalTiles = required,
                                        bytesDownloaded = bytes,
                                        lastError = null
                                    )
                                    if (status.isComplete && finished.compareAndSet(false, true)) {
                                        activeRegion = null
                                        mainHandler.post {
                                            runCatching {
                                                offlineRegion.setObserver(null)
                                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                            }
                                        }
                                        if (cont.isActive) {
                                            cont.resume(
                                                Result.success(
                                                    OfflineMapRegionEntity(
                                                        name = name,
                                                        north = safeNorth,
                                                        south = south,
                                                        east = safeEast,
                                                        west = west,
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
                                    if (finished.get()) return
                                    Log.w(TAG, "Offline region error reason=${error.reason} msg=${error.message}")
                                    LocalErrorLogger.warn(TAG, "Offline region error reason=${error.reason} msg=${error.message}")
                                    val isConnectionError = error.reason == OfflineRegionError.REASON_CONNECTION ||
                                        !hasInternetConnection(context)
                                    transientErrors++
                                    // Abort immediately on lost connection or after repeated errors so
                                    // one missing optional tile/glyph doesn't cancel an entire area.
                                    if (!isConnectionError && transientErrors < 3) {
                                        return
                                    }
                                    if (!finished.compareAndSet(false, true)) return
                                    activeRegion = null
                                    cleanupRegionDeferred(offlineRegion)
                                    val friendlyMsg = when {
                                        isConnectionError -> "No internet connection or tile server unreachable. Check your connection and try again."
                                        error.reason == OfflineRegionError.REASON_SERVER -> "Map tile server error (${error.message.ifBlank { "HTTP error" }}). Please try again."
                                        else -> error.message.ifBlank { "Offline map download failed." }
                                    }
                                    _downloadProgress.value = TileDownloadProgress(
                                        isDownloading = false,
                                        regionName = name,
                                        lastError = friendlyMsg
                                    )
                                    if (cont.isActive) {
                                        cont.resume(Result.failure(IllegalStateException(friendlyMsg)))
                                    }
                                }

                                override fun mapboxTileCountLimitExceeded(limit: Long) {
                                    if (!finished.compareAndSet(false, true)) return
                                    activeRegion = null
                                    cleanupRegionDeferred(offlineRegion)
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
                            runCatching {
                                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                            }.onFailure { err ->
                                if (!finished.compareAndSet(false, true)) return@onFailure
                                activeRegion = null
                                cleanupRegionDeferred(offlineRegion)
                                val msg = err.message?.takeIf { it.isNotBlank() } ?: "Could not start offline download."
                                _downloadProgress.value = TileDownloadProgress(
                                    isDownloading = false,
                                    regionName = name,
                                    lastError = msg
                                )
                                if (cont.isActive) {
                                    cont.resume(Result.failure(IllegalStateException(msg)))
                                }
                            }
                        }

                        override fun onError(error: String) {
                            if (!finished.compareAndSet(false, true)) return
                            val friendlyMsg = if (!hasInternetConnection(context)) {
                                "No internet connection. Connect to Wi-Fi or mobile data to download offline maps."
                            } else {
                                error.ifBlank { "Could not start offline map download." }
                            }
                            _downloadProgress.value = TileDownloadProgress(
                                isDownloading = false,
                                regionName = name,
                                lastError = friendlyMsg
                            )
                            if (cont.isActive) {
                                cont.resume(Result.failure(IllegalStateException(friendlyMsg)))
                            }
                        }
                    }
                )
            }
            startResult.onFailure { err ->
                if (!finished.compareAndSet(false, true)) return@onFailure
                Log.w(TAG, "Failed to create offline region", err)
                LocalErrorLogger.error(TAG, "Failed to create offline region", err)
                val msg = err.message?.takeIf { it.isNotBlank() } ?: "Could not start offline map download."
                _downloadProgress.value = TileDownloadProgress(
                    isDownloading = false,
                    regionName = name,
                    lastError = msg
                )
                if (cont.isActive) {
                    cont.resume(Result.failure(IllegalStateException(msg)))
                }
            }
        }
    }
}
