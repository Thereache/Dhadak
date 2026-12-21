package com.example.data.map

import android.content.Context
import com.example.data.db.OfflineMapRegionEntity
import com.example.domain.util.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.ArchiveFileFactory
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.MapTileIndex
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

data class TileDownloadProgress(
    val isDownloading: Boolean = false,
    val regionName: String = "",
    val completedTiles: Int = 0,
    val totalTiles: Int = 0,
    val bytesDownloaded: Long = 0L,
    val lastError: String? = null
)

/**
 * Downloads OpenStreetMap raster tiles directly into osmdroid's app-private SQLite cache
 * so zero storage permissions are needed and tiles work seamlessly offline.
 */
class OfflineMapManager(private val context: Context) {

    private val _downloadProgress = MutableStateFlow(TileDownloadProgress())
    val downloadProgress: StateFlow<TileDownloadProgress> = _downloadProgress.asStateFlow()

    @Volatile
    private var cancelRequested = false

    fun cancelDownload() {
        cancelRequested = true
    }

    fun getCacheSizeBytes(): Long {
        val dir = Configuration.getInstance().osmdroidTileCache ?: return 0L
        return folderSize(dir)
    }

    suspend fun clearTileCache() = withContext(Dispatchers.IO) {
        val dir = Configuration.getInstance().osmdroidTileCache ?: return@withContext
        dir.walkBottomUp().forEach { file ->
            if (file != dir) runCatching { file.delete() }
        }
    }

    suspend fun downloadRegion(
        name: String,
        boundingBox: BoundingBox,
        minZoom: Int,
        maxZoom: Int,
        maxTilesCap: Int = 600
    ): Result<OfflineMapRegionEntity> = withContext(Dispatchers.IO) {
        cancelRequested = false
        val safeMin = minZoom.coerceIn(10, 17)
        val safeMax = maxZoom.coerceIn(safeMin, 17)

        val tileCoords = buildTileList(
            north = boundingBox.latNorth,
            south = boundingBox.latSouth,
            east = boundingBox.lonEast,
            west = boundingBox.lonWest,
            minZoom = safeMin,
            maxZoom = safeMax,
            cap = maxTilesCap
        )

        if (tileCoords.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No tiles found in selected area"))
        }

        _downloadProgress.value = TileDownloadProgress(
            isDownloading = true,
            regionName = name,
            completedTiles = 0,
            totalTiles = tileCoords.size,
            bytesDownloaded = 0L
        )

        val tileWriter = SqlTileWriter()
        val tileSource = TileSourceFactory.MAPNIK
        var completed = 0
        var downloadedBytes = 0L
        var failures = 0

        try {
            for ((z, x, y) in tileCoords) {
                if (cancelRequested) break
                val tileIndex = MapTileIndex.getTileIndex(z, x, y)
                if (!tileWriter.exists(tileSource, tileIndex)) {
                    val urlStr = "https://tile.openstreetmap.org/$z/$x/$y.png"
                    val bytes = fetchTileBytes(urlStr)
                    if (bytes != null) {
                        val expiry = System.currentTimeMillis() + 30L * 24L * 3600L * 1000L
                        bytes.inputStream().use { stream ->
                            tileWriter.saveFile(tileSource, tileIndex, stream, expiry)
                        }
                        downloadedBytes += bytes.size
                    } else {
                        failures++
                    }
                }
                completed++
                if (completed % 4 == 0 || completed == tileCoords.size) {
                    _downloadProgress.value = TileDownloadProgress(
                        isDownloading = true,
                        regionName = name,
                        completedTiles = completed,
                        totalTiles = tileCoords.size,
                        bytesDownloaded = downloadedBytes
                    )
                }
            }
        } finally {
            runCatching { tileWriter.onDetach() }
        }

        val finalStatus = when {
            cancelRequested -> "CANCELLED"
            failures == tileCoords.size -> "FAILED"
            else -> "READY"
        }

        _downloadProgress.value = TileDownloadProgress(
            isDownloading = false,
            regionName = name,
            completedTiles = completed,
            totalTiles = tileCoords.size,
            bytesDownloaded = downloadedBytes,
            lastError = if (finalStatus == "FAILED") "Network unavailable. Tiles could not be downloaded." else null
        )

        if (finalStatus == "FAILED") {
            Result.failure(IllegalStateException("Unable to download tiles while offline"))
        } else {
            Result.success(
                OfflineMapRegionEntity(
                    name = name,
                    north = boundingBox.latNorth,
                    south = boundingBox.latSouth,
                    east = boundingBox.lonEast,
                    west = boundingBox.lonWest,
                    minZoom = safeMin,
                    maxZoom = safeMax,
                    estimatedTiles = GeoMath.estimateOsmTiles(
                        boundingBox.latNorth,
                        boundingBox.latSouth,
                        boundingBox.lonEast,
                        boundingBox.lonWest,
                        safeMin,
                        safeMax
                    ),
                    downloadedBytes = downloadedBytes,
                    status = finalStatus,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun fetchTileBytes(urlStr: String): ByteArray? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("User-Agent", "DhadakOfflineFitness/1.0 (${context.packageName})")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { it.readBytes() }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun buildTileList(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        minZoom: Int,
        maxZoom: Int,
        cap: Int
    ): List<Triple<Int, Int, Int>> {
        val result = ArrayList<Triple<Int, Int, Int>>()
        val n = north.coerceIn(-85.0, 85.0)
        val s = south.coerceIn(-85.0, 85.0)
        val e = east.coerceIn(-180.0, 180.0)
        val w = west.coerceIn(-180.0, 180.0)
        for (z in minZoom..maxZoom) {
            val x1 = lonToTileX(minOf(w, e), z)
            val x2 = lonToTileX(maxOf(w, e), z)
            val y1 = latToTileY(maxOf(n, s), z)
            val y2 = latToTileY(minOf(n, s), z)
            for (x in x1..x2) {
                for (y in y1..y2) {
                    result.add(Triple(z, x, y))
                    if (result.size >= cap) return result
                }
            }
        }
        return result
    }

    private fun lonToTileX(lon: Double, zoom: Int): Int {
        val n = 1 shl zoom
        return (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
    }

    private fun latToTileY(lat: Double, zoom: Int): Int {
        val latRad = Math.toRadians(lat)
        val n = 1 shl zoom
        val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n
        return y.toInt().coerceIn(0, n - 1)
    }

    private fun folderSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { folderSize(it) } ?: 0L
    }
}
