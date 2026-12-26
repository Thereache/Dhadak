package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.Log
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.map.MapBoundingBox
import com.example.data.map.MapStyle
import com.example.data.map.OfflineMapManager
import com.example.data.prefs.ThemeMode
import com.example.domain.model.SimplePoint
import com.example.domain.util.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val NOW_SOURCE = "dhadak-now"
private const val NOW_ACCURACY_LAYER = "dhadak-now-accuracy"
private const val NOW_CONE_IMAGE = "dhadak-heading-cone"
private const val NOW_CONE_LAYER = "dhadak-now-cone"
private const val NOW_HALO_LAYER = "dhadak-now-halo"
private const val NOW_LAYER = "dhadak-now-dot"

private const val ROUTE_SOURCE = "dhadak-route"
private const val ROUTE_CASING_LAYER = "dhadak-route-casing"
private const val ROUTE_LAYER = "dhadak-route-line"

private const val FOLLOW_SOURCE = "dhadak-follow"
private const val FOLLOW_LAYER = "dhadak-follow-line"

private const val BREAK_SOURCE = "dhadak-breaks"
private const val BREAK_LAYER = "dhadak-breaks-layer"

private const val MARKER_SOURCE = "dhadak-markers"
private const val MARKER_LAYER = "dhadak-markers-layer"

private const val LOCAL_FALLBACK_STYLE_URI = "asset://map_style_dark.json"
private val WORLD_CENTER = LatLng(20.0, 0.0)

private data class RouteFitKey(
    val size: Int,
    val firstLat: Double,
    val firstLon: Double,
    val lastLat: Double,
    val lastLon: Double
)

private fun List<SimplePoint>.fitKey(): RouteFitKey? = if (size >= 2) {
    RouteFitKey(size, first().latitude, first().longitude, last().latitude, last().longitude)
} else null

private fun buildRouteGeometry(points: List<SimplePoint>): Pair<FeatureCollection, FeatureCollection> {
    val displayPoints = GeoMath.simplified(points, minMoveMeters = 2.0)
    val segments = mutableListOf<MutableList<Point>>()
    val breakPoints = mutableListOf<Point>()
    var currentSeg = mutableListOf<Point>()
    for (pt in displayPoints) {
        if (pt.isPausedSegment) {
            if (currentSeg.size >= 2) segments.add(currentSeg)
            breakPoints.add(Point.fromLngLat(pt.longitude, pt.latitude))
            currentSeg = mutableListOf()
        } else {
            currentSeg.add(Point.fromLngLat(pt.longitude, pt.latitude))
        }
    }
    if (currentSeg.size >= 2) segments.add(currentSeg)
    return FeatureCollection.fromFeatures(
        segments.map { Feature.fromGeometry(LineString.fromLngLats(it)) }
    ) to FeatureCollection.fromFeatures(
        breakPoints.map { Feature.fromGeometry(it) }
    )
}

/**
 * Generates an upward-pointing (0° = North) translucent heading cone anchored at the
 * bitmap center so MapLibre's map-aligned SymbolLayer rotates it cleanly with the user dot.
 */
private fun createHeadingConeBitmap(colorArgb: Int): Bitmap {
    val sizePx = 128
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val radius = sizePx * 0.46f
    val r = AndroidColor.red(colorArgb)
    val g = AndroidColor.green(colorArgb)
    val b = AndroidColor.blue(colorArgb)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(
                AndroidColor.argb(140, r, g, b),
                AndroidColor.argb(56, r, g, b),
                AndroidColor.argb(0, r, g, b)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
    // -90° is straight up (North); draw a 64° wide sector centered on straight up.
    canvas.drawArc(rect, -90f - 32f, 64f, true, paint)
    return bitmap
}

/**
 * MapLibre vector OpenStreetMap view using OpenFreeMap Positron in light mode and
 * bundled map_style_dark.json in dark mode (with local fallback when offline).
 */
@Composable
fun OsmMapView(
    modifier: Modifier = Modifier,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    mapStyle: MapStyle = MapStyle.AUTO,
    primaryPolyline: List<SimplePoint> = emptyList(),
    primaryColorArgb: Int = AndroidColor.parseColor("#FC4C02"),
    secondaryPolyline: List<SimplePoint> = emptyList(),
    secondaryColorArgb: Int = AndroidColor.parseColor("#1E3A5F"),
    highlightPoint: SimplePoint? = null,
    centerPoint: SimplePoint? = null,
    defaultZoom: Double = 16.5,
    followCenter: Boolean = false,
    recenterSignal: Int = 0,
    showMyLocation: Boolean = false,
    fitBoundsOnData: Boolean = false,
    interactive: Boolean = true,
    tiltDegrees: Double = 0.0,
    compassBearingDegrees: Double? = null,
    headingDegrees: Double? = null,
    bearingResetSignal: Int = 0,
    showAttributionChip: Boolean = true,
    onBearingChanged: ((Double) -> Unit)? = null,
    onUserPanned: (() -> Unit)? = null,
    onBoundsChanged: ((MapBoundingBox, Double) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uriHandler = LocalUriHandler.current
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val requestedStyleUri = mapStyle.resolveStyleUri(isDark)
    var useLocalFallback by remember(requestedStyleUri) { mutableStateOf(false) }
    val activeStyleUri = if (useLocalFallback) LOCAL_FALLBACK_STYLE_URI else requestedStyleUri

    val casingColorArgb = if (isDark || useLocalFallback) AndroidColor.parseColor("#121316") else AndroidColor.WHITE
    val breakColorArgb = AndroidColor.parseColor("#EAB308")

    var retryKey by remember { mutableIntStateOf(0) }
    val mapView = remember(retryKey) {
        MapLibre.getInstance(context.applicationContext)
        OfflineMapManager.ensureHttpClientConfigured()
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)
        MapView(context, options).apply { onCreate(null) }
    }

    var libreMap by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    var isMapDestroyed by remember(mapView) { mutableStateOf(false) }
    var moveStartedListener by remember(mapView) {
        mutableStateOf<MapLibreMap.OnCameraMoveStartedListener?>(null)
    }
    var cameraMoveListener by remember(mapView) {
        mutableStateOf<MapLibreMap.OnCameraMoveListener?>(null)
    }
    var cameraIdleListener by remember(mapView) {
        mutableStateOf<MapLibreMap.OnCameraIdleListener?>(null)
    }
    var lastReportedBearing by remember(mapView) { mutableStateOf(0.0) }
    var styleLoaded by remember(mapView, activeStyleUri) { mutableStateOf(false) }
    var showLoadError by remember(mapView, activeStyleUri) { mutableStateOf(false) }
    var centeredOnce by remember(mapView) { mutableStateOf(false) }
    var lastFittedKey by remember(mapView) { mutableStateOf<RouteFitKey?>(null) }
    val styleLoadGeneration = remember(mapView) { java.util.concurrent.atomic.AtomicInteger(0) }

    var nowSource by remember(mapView, activeStyleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var routeSource by remember(mapView, activeStyleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var followSource by remember(mapView, activeStyleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var breakSource by remember(mapView, activeStyleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var markerSource by remember(mapView, activeStyleUri) { mutableStateOf<GeoJsonSource?>(null) }

    val currentBoundsCallback by rememberUpdatedState(onBoundsChanged)
    val currentUserPannedCallback by rememberUpdatedState(onUserPanned)
    val currentBearingCallback by rememberUpdatedState(onBearingChanged)
    val currentCenterPoint by rememberUpdatedState(centerPoint)
    val currentFollowCenter by rememberUpdatedState(followCenter)
    val currentTiltDegrees by rememberUpdatedState(tiltDegrees)
    val currentHeadingDegrees by rememberUpdatedState(headingDegrees)
    val currentActiveStyleUri by rememberUpdatedState(activeStyleUri)
    val currentStyleLoaded by rememberUpdatedState(styleLoaded)
    val currentOnMapLoadFailed by rememberUpdatedState { styleUri: String ->
        if (!currentStyleLoaded) {
            if (!useLocalFallback && styleUri != LOCAL_FALLBACK_STYLE_URI) {
                useLocalFallback = true
            } else {
                showLoadError = true
            }
        }
    }

    // Simplify/convert route geometry off-thread for large tracks and avoid eager main-thread work per recomposition.
    val routeGeometry by produceState(
        initialValue = FeatureCollection.fromFeatures(emptyList()) to FeatureCollection.fromFeatures(emptyList()),
        key1 = primaryPolyline
    ) {
        value = if (primaryPolyline.size <= 150) {
            buildRouteGeometry(primaryPolyline)
        } else {
            withContext(Dispatchers.Default) { buildRouteGeometry(primaryPolyline) }
        }
    }

    val followGeometry = remember(secondaryPolyline) {
        if (secondaryPolyline.size >= 2) {
            FeatureCollection.fromFeatures(
                listOf(
                    Feature.fromGeometry(
                        LineString.fromLngLats(secondaryPolyline.map { Point.fromLngLat(it.longitude, it.latitude) })
                    )
                )
            )
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }
    }

    val markerGeometry = remember(primaryPolyline, highlightPoint) {
        val markers = buildList {
            if (primaryPolyline.size >= 2) {
                add(Point.fromLngLat(primaryPolyline.first().longitude, primaryPolyline.first().latitude))
            }
            highlightPoint?.let {
                add(Point.fromLngLat(it.longitude, it.latitude))
            }
        }
        FeatureCollection.fromFeatures(markers.map { Feature.fromGeometry(it) })
    }

    fun isMapAlive(view: MapView = mapView): Boolean = !isMapDestroyed && !view.isDestroyed
    fun isMapRenderingSafe(view: MapView = mapView): Boolean =
        isMapAlive(view) && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    fun updateAccuracyRadius(map: MapLibreMap, pt: SimplePoint?) {
        if (!isMapAlive() || pt == null || !pt.accuracy.isFinite() || pt.accuracy <= 0f) return
        val mpp = map.projection.getMetersPerPixelAtLatitude(pt.latitude).coerceAtLeast(0.1)
        val rawRadiusPx = (pt.accuracy / mpp).toFloat()
        if (!rawRadiusPx.isFinite()) return
        val radiusPx = rawRadiusPx.coerceIn(14f, 92f)
        map.style?.getLayerAs<CircleLayer>(NOW_ACCURACY_LAYER)
            ?.setProperties(PropertyFactory.circleRadius(radiusPx))
    }

    LaunchedEffect(libreMap, interactive, isMapDestroyed) {
        if (!isMapAlive()) return@LaunchedEffect
        libreMap?.uiSettings?.apply {
            isScrollGesturesEnabled = interactive
            isZoomGesturesEnabled = interactive
            isRotateGesturesEnabled = interactive
            isTiltGesturesEnabled = false
        }
    }

    LaunchedEffect(mapView, activeStyleUri, isMapDestroyed) {
        if (!isMapAlive()) return@LaunchedEffect
        val generation = styleLoadGeneration.incrementAndGet()
        showLoadError = false
        styleLoaded = false
        mapView.getMapAsync { map ->
            if (!isMapAlive() || styleLoadGeneration.get() != generation) return@getMapAsync
            libreMap = map
            map.uiSettings.apply {
                isAttributionEnabled = false
                isLogoEnabled = false
                isCompassEnabled = false
                isScrollGesturesEnabled = interactive
                isZoomGesturesEnabled = interactive
                isRotateGesturesEnabled = interactive
                isTiltGesturesEnabled = false
            }

            // Attach camera listeners once per MapView so style switches never duplicate callbacks.
            if (moveStartedListener == null) {
                val listener = MapLibreMap.OnCameraMoveStartedListener { reason ->
                    if (!isMapAlive()) return@OnCameraMoveStartedListener
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        currentUserPannedCallback?.invoke()
                    }
                }
                moveStartedListener = listener
                map.addOnCameraMoveStartedListener(listener)
            }
            if (cameraMoveListener == null) {
                val listener = MapLibreMap.OnCameraMoveListener {
                    if (!isMapAlive()) return@OnCameraMoveListener
                    val bearing = map.cameraPosition.bearing
                    if (kotlin.math.abs(shortestAngleDelta(lastReportedBearing, bearing)) >= 0.5) {
                        lastReportedBearing = bearing
                        currentBearingCallback?.invoke(bearing)
                    }
                }
                cameraMoveListener = listener
                map.addOnCameraMoveListener(listener)
            }
            if (cameraIdleListener == null) {
                val listener = MapLibreMap.OnCameraIdleListener {
                    if (!isMapAlive()) return@OnCameraIdleListener
                    val region = map.projection.visibleRegion.latLngBounds
                    updateAccuracyRadius(map, currentCenterPoint)
                    currentBoundsCallback?.invoke(
                        MapBoundingBox(
                            north = region.latitudeNorth,
                            south = region.latitudeSouth,
                            east = region.longitudeEast,
                            west = region.longitudeWest
                        ),
                        map.cameraPosition.zoom
                    )
                    val bearing = map.cameraPosition.bearing
                    lastReportedBearing = bearing
                    currentBearingCallback?.invoke(bearing)
                }
                cameraIdleListener = listener
                map.addOnCameraIdleListener(listener)
            }

            map.setStyle(activeStyleUri) { style ->
                if (!isMapAlive() || styleLoadGeneration.get() != generation) return@setStyle
                val fSrc = GeoJsonSource(FOLLOW_SOURCE, followGeometry)
                style.addSource(fSrc)
                followSource = fSrc
                style.addLayer(
                    LineLayer(FOLLOW_LAYER, FOLLOW_SOURCE).withProperties(
                        PropertyFactory.lineColor(secondaryColorArgb),
                        PropertyFactory.lineWidth(5f),
                        PropertyFactory.lineOpacity(0.75f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )

                val rSrc = GeoJsonSource(ROUTE_SOURCE, routeGeometry.first)
                style.addSource(rSrc)
                routeSource = rSrc
                style.addLayer(
                    LineLayer(ROUTE_CASING_LAYER, ROUTE_SOURCE).withProperties(
                        PropertyFactory.lineColor(casingColorArgb),
                        PropertyFactory.lineWidth(9f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
                style.addLayer(
                    LineLayer(ROUTE_LAYER, ROUTE_SOURCE).withProperties(
                        PropertyFactory.lineColor(primaryColorArgb),
                        PropertyFactory.lineWidth(4.5f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )

                val bSrc = GeoJsonSource(BREAK_SOURCE, routeGeometry.second)
                style.addSource(bSrc)
                breakSource = bSrc
                style.addLayer(
                    CircleLayer(BREAK_LAYER, BREAK_SOURCE).withProperties(
                        PropertyFactory.circleRadius(6.5f),
                        PropertyFactory.circleColor(breakColorArgb),
                        PropertyFactory.circleStrokeColor(casingColorArgb),
                        PropertyFactory.circleStrokeWidth(2f)
                    )
                )

                val mSrc = GeoJsonSource(MARKER_SOURCE, markerGeometry)
                style.addSource(mSrc)
                markerSource = mSrc
                style.addLayer(
                    CircleLayer(MARKER_LAYER, MARKER_SOURCE).withProperties(
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleColor(primaryColorArgb),
                        PropertyFactory.circleStrokeColor(casingColorArgb),
                        PropertyFactory.circleStrokeWidth(2.5f)
                    )
                )

                val initialNowFeatures = currentCenterPoint?.let {
                    listOf(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
                } ?: emptyList()
                val nSrc = GeoJsonSource(NOW_SOURCE, FeatureCollection.fromFeatures(initialNowFeatures))
                style.addSource(nSrc)
                nowSource = nSrc
                style.addLayer(
                    CircleLayer(NOW_ACCURACY_LAYER, NOW_SOURCE).withProperties(
                        PropertyFactory.circleRadius(18f),
                        PropertyFactory.circleColor(primaryColorArgb),
                        PropertyFactory.circleOpacity(0.11f),
                        PropertyFactory.circleStrokeColor(primaryColorArgb),
                        PropertyFactory.circleStrokeOpacity(0.32f),
                        PropertyFactory.circleStrokeWidth(1.5f)
                    )
                )
                val coneBitmap = createHeadingConeBitmap(primaryColorArgb)
                try {
                    style.addImage(NOW_CONE_IMAGE, coneBitmap)
                } finally {
                    if (!coneBitmap.isRecycled) coneBitmap.recycle()
                }
                val initialHeading = currentHeadingDegrees
                style.addLayer(
                    SymbolLayer(NOW_CONE_LAYER, NOW_SOURCE).withProperties(
                        PropertyFactory.iconImage(NOW_CONE_IMAGE),
                        PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                        PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconRotate((initialHeading ?: 0.0).toFloat()),
                        PropertyFactory.iconOpacity(if (initialHeading != null) 1f else 0f)
                    )
                )
                style.addLayer(
                    CircleLayer(NOW_HALO_LAYER, NOW_SOURCE).withProperties(
                        PropertyFactory.circleRadius(14f),
                        PropertyFactory.circleColor(primaryColorArgb),
                        PropertyFactory.circleOpacity(0.24f)
                    )
                )
                style.addLayer(
                    CircleLayer(NOW_LAYER, NOW_SOURCE).withProperties(
                        PropertyFactory.circleRadius(7.5f),
                        PropertyFactory.circleColor(primaryColorArgb),
                        PropertyFactory.circleStrokeColor(casingColorArgb),
                        PropertyFactory.circleStrokeWidth(2.8f)
                    )
                )

                val initialPt = currentCenterPoint
                if (!centeredOnce) {
                    val target = initialPt?.let { LatLng(it.latitude, it.longitude) } ?: WORLD_CENTER
                    val zoom = if (initialPt != null) defaultZoom else 2.0
                    map.cameraPosition = CameraPosition.Builder()
                        .target(target)
                        .zoom(zoom)
                        .build()
                    if (initialPt != null) centeredOnce = true
                }
                updateAccuracyRadius(map, initialPt)

                styleLoaded = true
                showLoadError = false
                Log.d("OsmMapView", "Style loaded: $activeStyleUri")
                if (isMapRenderingSafe()) map.triggerRepaint()
            }
        }
    }

    // 12-second load watchdog: automatically fall back to bundled offline dark style when remote
    // styles cannot load, and only surface the retry card if even the local style fails.
    LaunchedEffect(mapView, activeStyleUri, isMapDestroyed) {
        if (!isMapAlive()) return@LaunchedEffect
        delay(12_000L)
        if (isMapAlive() && !styleLoaded) {
            if (!useLocalFallback && activeStyleUri != LOCAL_FALLBACK_STYLE_URI) {
                useLocalFallback = true
            } else {
                showLoadError = true
            }
        }
    }

    // Push each GeoJSON source only when its corresponding memoized data changes.
    LaunchedEffect(styleLoaded, routeGeometry, isMapDestroyed) {
        if (!isMapAlive() || !styleLoaded) return@LaunchedEffect
        routeSource?.setGeoJson(routeGeometry.first)
        breakSource?.setGeoJson(routeGeometry.second)
    }

    LaunchedEffect(styleLoaded, followGeometry, isMapDestroyed) {
        if (!isMapAlive() || !styleLoaded) return@LaunchedEffect
        followSource?.setGeoJson(followGeometry)
    }

    LaunchedEffect(styleLoaded, markerGeometry, isMapDestroyed) {
        if (!isMapAlive() || !styleLoaded) return@LaunchedEffect
        markerSource?.setGeoJson(markerGeometry)
    }

    LaunchedEffect(styleLoaded, fitBoundsOnData, primaryPolyline, secondaryPolyline, isMapDestroyed) {
        if (!isMapRenderingSafe() || !styleLoaded || !fitBoundsOnData) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val dataToFit = when {
            primaryPolyline.size >= 2 -> primaryPolyline
            secondaryPolyline.size >= 2 -> secondaryPolyline
            else -> emptyList()
        }
        val key = dataToFit.fitKey() ?: return@LaunchedEffect
        if (key != lastFittedKey) {
            val builder = LatLngBounds.Builder()
            dataToFit.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
            val fitted = runCatching {
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 64))
                true
            }.getOrDefault(false)
            if (fitted) {
                lastFittedKey = key
            }
        }
    }

    // Guarantee live dot, accuracy ring, and auto-follow camera update immediately on fix or style load.
    LaunchedEffect(styleLoaded, centerPoint, followCenter, isMapDestroyed) {
        if (!isMapAlive() || !styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val pt = centerPoint
        if (pt != null) {
            nowSource?.setGeoJson(
                FeatureCollection.fromFeatures(
                    listOf(Feature.fromGeometry(Point.fromLngLat(pt.longitude, pt.latitude)))
                )
            )
            updateAccuracyRadius(map, pt)
            if (isMapRenderingSafe() && (currentFollowCenter || !centeredOnce)) {
                val isFirstSnap = !centeredOnce
                centeredOnce = true
                val targetLatLng = LatLng(pt.latitude, pt.longitude)
                val targetZoom = if (map.cameraPosition.zoom < 14.0) defaultZoom else maxOf(map.cameraPosition.zoom, defaultZoom)
                if (isFirstSnap) {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(targetLatLng, targetZoom))
                } else {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(targetLatLng, targetZoom), 320)
                }
            }
        } else if (showMyLocation) {
            nowSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }
    }

    // Explicit recenter button snap
    LaunchedEffect(recenterSignal, styleLoaded, isMapDestroyed) {
        if (recenterSignal == 0 || !isMapRenderingSafe() || !styleLoaded) return@LaunchedEffect
        val pt = currentCenterPoint ?: return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        nowSource?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOf(Feature.fromGeometry(Point.fromLngLat(pt.longitude, pt.latitude)))
            )
        )
        updateAccuracyRadius(map, pt)
        val keepBearing = compassBearingDegrees?.takeIf { it.isFinite() } ?: map.cameraPosition.bearing
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(pt.latitude, pt.longitude))
                    .zoom(maxOf(map.cameraPosition.zoom, defaultZoom))
                    .tilt(currentTiltDegrees)
                    .bearing(keepBearing)
                    .build()
            ),
            360
        )
    }

    // Smooth 2D/3D camera tilt transition
    LaunchedEffect(tiltDegrees, styleLoaded, isMapDestroyed) {
        if (!isMapRenderingSafe() || !styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val currentCam = map.cameraPosition
        if (kotlin.math.abs(currentCam.tilt - tiltDegrees) < 0.5) return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(currentCam)
                    .tilt(tiltDegrees)
                    .build()
            ),
            380
        )
    }

    // Rotate and show/hide the heading direction cone on the user location dot.
    LaunchedEffect(headingDegrees, styleLoaded, isMapDestroyed) {
        if (!isMapAlive() || !styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val coneLayer = map.style?.getLayerAs<SymbolLayer>(NOW_CONE_LAYER) ?: return@LaunchedEffect
        val targetHeading = headingDegrees?.takeIf { it.isFinite() }?.let(::normalizeDegrees)
        if (targetHeading != null) {
            coneLayer.setProperties(
                PropertyFactory.iconRotate(targetHeading.toFloat()),
                PropertyFactory.iconOpacity(1f)
            )
        } else {
            coneLayer.setProperties(PropertyFactory.iconOpacity(0f))
        }
    }

    // Live Heading-Up rotation synced with the smoothed heading source while keeping the dot centered.
    LaunchedEffect(compassBearingDegrees, styleLoaded, isMapDestroyed) {
        val targetBearing = compassBearingDegrees?.takeIf { it.isFinite() }?.let(::normalizeDegrees)
            ?: return@LaunchedEffect
        if (!isMapRenderingSafe() || !styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val currentCam = map.cameraPosition
        if (kotlin.math.abs(shortestAngleDelta(currentCam.bearing, targetBearing)) < HEADING_DEADBAND_DEGREES) {
            return@LaunchedEffect
        }
        val builder = CameraPosition.Builder(currentCam)
            .bearing(targetBearing)
        if (currentFollowCenter) {
            currentCenterPoint?.let { pt ->
                builder.target(LatLng(pt.latitude, pt.longitude))
            }
        }
        map.moveCamera(CameraUpdateFactory.newCameraPosition(builder.build()))
    }

    // Smooth compass reset to North
    LaunchedEffect(bearingResetSignal, styleLoaded, isMapDestroyed) {
        if (bearingResetSignal == 0 || !isMapRenderingSafe() || !styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val currentCam = map.cameraPosition
        val builder = CameraPosition.Builder(currentCam)
            .bearing(0.0)
            .tilt(currentTiltDegrees)
        if (currentFollowCenter) {
            currentCenterPoint?.let { pt ->
                builder.target(LatLng(pt.latitude, pt.longitude))
                builder.zoom(maxOf(currentCam.zoom, defaultZoom))
            }
        }
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(builder.build()),
            300
        )
        currentBearingCallback?.invoke(0.0)
    }

    Box(modifier = modifier) {
        if (!isMapDestroyed) {
            key(mapView) {
                AndroidView(
                    factory = { mapView },
                    onRelease = { view ->
                        if (view.isDestroyed) view.visibility = View.GONE
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (showAttributionChip) {
            // Minimal OSM attribution chip (48.dp touch target)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .minimumInteractiveComponentSize()
                    .clickable {
                        runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                    }
                    .padding(8.dp),
                contentAlignment = Alignment.TopStart
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = mapStyle.attribution,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (showLoadError && !styleLoaded) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Map could not load",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Check your connection or switch map style and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        useLocalFallback = false
                        retryKey++
                    }) {
                        Text("Try again")
                    }
                }
            }
        }
    }

    // Placed after AndroidView so Compose invokes onDispose before detaching the MapView surface,
    // letting MapLibre stop its GL thread cleanly before the underlying Surface is destroyed.
    DisposableEffect(lifecycleOwner, mapView) {
        var started = false
        var resumed = false
        var destroyed = isMapDestroyed || mapView.isDestroyed

        fun syncStart() {
            if (!started && !destroyed && !mapView.isDestroyed) {
                mapView.onStart()
                started = true
            }
        }

        fun syncResume() {
            syncStart()
            if (!resumed && !destroyed && !mapView.isDestroyed) {
                mapView.onResume()
                resumed = true
            }
        }

        fun syncPause() {
            if (resumed && !destroyed && !mapView.isDestroyed) {
                libreMap?.let { runCatching { it.cancelTransitions() } }
                runCatching { mapView.onPause() }
                resumed = false
            }
        }

        fun syncStop() {
            syncPause()
            if (started && !destroyed && !mapView.isDestroyed) {
                runCatching { mapView.onStop() }
                started = false
            }
        }

        val failListener = MapView.OnDidFailLoadingMapListener { errorMessage ->
            val styleUri = currentActiveStyleUri
            Log.w("OsmMapView", "Failed to load map ($styleUri): $errorMessage")
            if (!destroyed && !isMapDestroyed) {
                currentOnMapLoadFailed(styleUri)
            }
        }
        val finishMapListener = MapView.OnDidFinishLoadingMapListener {
            Log.d("OsmMapView", "Finished loading map ($currentActiveStyleUri)")
        }
        mapView.addOnDidFailLoadingMapListener(failListener)
        mapView.addOnDidFinishLoadingMapListener(finishMapListener)

        fun syncDestroy() {
            if (!destroyed) {
                destroyed = true
                isMapDestroyed = true
                styleLoaded = false
                val existingMap = libreMap
                libreMap = null
                nowSource = null
                routeSource = null
                followSource = null
                breakSource = null
                markerSource = null
                runCatching { mapView.removeOnDidFailLoadingMapListener(failListener) }
                runCatching { mapView.removeOnDidFinishLoadingMapListener(finishMapListener) }
                if (existingMap != null && !mapView.isDestroyed) {
                    runCatching { existingMap.cancelTransitions() }
                    moveStartedListener?.let { existingMap.removeOnCameraMoveStartedListener(it) }
                    cameraMoveListener?.let { existingMap.removeOnCameraMoveListener(it) }
                    cameraIdleListener?.let { existingMap.removeOnCameraIdleListener(it) }
                }
                moveStartedListener = null
                cameraMoveListener = null
                cameraIdleListener = null
                if (!mapView.isDestroyed) {
                    if (resumed) {
                        runCatching { mapView.onPause() }
                        resumed = false
                    }
                    if (started) {
                        runCatching { mapView.onStop() }
                        started = false
                    }
                    // Destroy MapLibre before hiding/detaching so TextureViewRenderThread drains
                    // and releases its EGL surface while the SurfaceTexture is still valid.
                    runCatching { mapView.onDestroy() }
                    mapView.visibility = View.GONE
                }
            }
        }

        val currentState = lifecycleOwner.lifecycle.currentState
        if (currentState == Lifecycle.State.DESTROYED) {
            syncDestroy()
        } else {
            if (currentState.isAtLeast(Lifecycle.State.STARTED)) syncStart()
            if (currentState.isAtLeast(Lifecycle.State.RESUMED)) syncResume()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> syncStart()
                Lifecycle.Event.ON_RESUME -> syncResume()
                Lifecycle.Event.ON_PAUSE -> syncPause()
                Lifecycle.Event.ON_STOP -> syncStop()
                Lifecycle.Event.ON_DESTROY -> syncDestroy()
                else -> Unit
            }
        }
        val memoryCallbacks = object : android.content.ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit
            @Deprecated("Deprecated in Android API 34")
            override fun onLowMemory() {
                if (!destroyed && !mapView.isDestroyed) {
                    runCatching { mapView.onLowMemory() }
                }
            }
            override fun onTrimMemory(level: Int) {
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && !destroyed && !mapView.isDestroyed) {
                    runCatching { mapView.onLowMemory() }
                }
            }
        }
        val appContext = context.applicationContext
        runCatching { appContext.registerComponentCallbacks(memoryCallbacks) }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            runCatching { appContext.unregisterComponentCallbacks(memoryCallbacks) }
            lifecycleOwner.lifecycle.removeObserver(observer)
            syncDestroy()
        }
    }
}
