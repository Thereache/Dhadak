package com.example.ui.components

import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.prefs.ThemeMode
import com.example.domain.model.SimplePoint
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/**
 * Reusable OpenStreetMap Compose wrapper backed by osmdroid with automatic local caching,
 * dark-mode tile inversion filter, route/segment overlays, and bounding box reporting.
 */
@Composable
fun OsmMapView(
    modifier: Modifier = Modifier,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    primaryPolyline: List<SimplePoint> = emptyList(),
    primaryColorArgb: Int = AndroidColor.parseColor("#FC4C02"),
    secondaryPolyline: List<SimplePoint> = emptyList(),
    secondaryColorArgb: Int = AndroidColor.parseColor("#1E3A5F"),
    highlightPoint: SimplePoint? = null,
    centerPoint: SimplePoint? = null,
    defaultZoom: Double = 14.5,
    followCenter: Boolean = false,
    showMyLocation: Boolean = false,
    fitBoundsOnData: Boolean = false,
    interactive: Boolean = true,
    onBoundsChanged: ((BoundingBox, Double) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Subtle dark filter so bright OSM tiles blend comfortably at night
    val darkMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -0.86f, 0f, 0f, 0f, 232f,
                0f, -0.86f, 0f, 0f, 234f,
                0f, 0f, -0.82f, 0f, 240f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(interactive)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            // Neutral default starting point (Ahmedabad region if no GPS fix yet)
            controller.setZoom(defaultZoom)
            controller.setCenter(GeoPoint(23.0225, 72.5714))
        }
    }

    val locationOverlay = remember(showMyLocation) {
        if (showMyLocation) {
            MyLocationNewOverlay(GpsMyLocationProvider(context), mapView).apply {
                enableMyLocation()
            }
        } else null
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    locationOverlay?.enableMyLocation()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    locationOverlay?.disableMyLocation()
                    mapView.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            locationOverlay?.disableMyLocation()
            mapView.onDetach()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = {
            if (onBoundsChanged != null) {
                mapView.addMapListener(object : MapListener {
                    override fun onScroll(event: ScrollEvent?): Boolean {
                        onBoundsChanged(mapView.boundingBox, mapView.zoomLevelDouble)
                        return false
                    }

                    override fun onZoom(event: ZoomEvent?): Boolean {
                        onBoundsChanged(mapView.boundingBox, mapView.zoomLevelDouble)
                        return false
                    }
                })
            }
            mapView
        },
        update = { mv ->
            mv.setMultiTouchControls(interactive)
            mv.overlayManager.tilesOverlay.setColorFilter(
                if (isDark) ColorMatrixColorFilter(darkMatrix) else null
            )

            mv.overlays.clear()

            if (secondaryPolyline.size >= 2) {
                val secLine = Polyline(mv).apply {
                    setPoints(secondaryPolyline.map { GeoPoint(it.latitude, it.longitude) })
                    outlinePaint.color = secondaryColorArgb
                    outlinePaint.strokeWidth = 9f
                    outlinePaint.isAntiAlias = true
                }
                mv.overlays.add(secLine)
            }

            if (primaryPolyline.size >= 2) {
                // Break polyline cleanly across paused segments
                val segments = mutableListOf<MutableList<GeoPoint>>()
                var current = mutableListOf<GeoPoint>()
                for (pt in primaryPolyline) {
                    if (pt.isPausedSegment) {
                        if (current.size >= 2) segments.add(current)
                        current = mutableListOf()
                    } else {
                        current.add(GeoPoint(pt.latitude, pt.longitude))
                    }
                }
                if (current.size >= 2) segments.add(current)

                for (seg in segments) {
                    val line = Polyline(mv).apply {
                        setPoints(seg)
                        outlinePaint.color = primaryColorArgb
                        outlinePaint.strokeWidth = 11f
                        outlinePaint.isAntiAlias = true
                    }
                    mv.overlays.add(line)
                }

                // Start marker dot
                val startMarker = Marker(mv).apply {
                    position = GeoPoint(primaryPolyline.first().latitude, primaryPolyline.first().longitude)
                    title = "Start"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                }
                mv.overlays.add(startMarker)
            }

            if (highlightPoint != null) {
                val m = Marker(mv).apply {
                    position = GeoPoint(highlightPoint.latitude, highlightPoint.longitude)
                    title = "Selected"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                mv.overlays.add(m)
            }

            if (locationOverlay != null) {
                mv.overlays.add(locationOverlay)
            }

            when {
                fitBoundsOnData && primaryPolyline.size >= 2 -> {
                    val box = BoundingBox.fromGeoPointsSafe(primaryPolyline.map { GeoPoint(it.latitude, it.longitude) })
                    mv.post {
                        runCatching { mv.zoomToBoundingBox(box, true, 64) }
                    }
                }
                fitBoundsOnData && secondaryPolyline.size >= 2 -> {
                    val box = BoundingBox.fromGeoPointsSafe(secondaryPolyline.map { GeoPoint(it.latitude, it.longitude) })
                    mv.post {
                        runCatching { mv.zoomToBoundingBox(box, true, 64) }
                    }
                }
                followCenter && centerPoint != null -> {
                    mv.controller.animateTo(GeoPoint(centerPoint.latitude, centerPoint.longitude))
                }
            }

            mv.invalidate()
        }
    )
}
