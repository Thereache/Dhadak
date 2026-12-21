package com.example.ui.components

import android.graphics.Color as AndroidColor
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.example.data.prefs.ThemeMode
import com.example.domain.model.SimplePoint
import com.example.domain.util.GeoMath
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val NOW_SOURCE = "dhadak-now"
private const val NOW_ACCURACY_LAYER = "dhadak-now-accuracy"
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

private val WORLD_CENTER = LatLng(20.0, 0.0)

/**
 * MapLibre vector OpenStreetMap view adapted from Ruta (com.omersusin.ruta).
 * Uses OpenFreeMap Positron in light mode and bundled map_style_dark.json in dark mode
 * with zero API key and zero "Access blocked" tile issues.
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
    val styleUri = mapStyle.resolveStyleUri(isDark)
    val casingColorArgb = if (isDark) AndroidColor.parseColor("#121316") else AndroidColor.WHITE
    val breakColorArgb = AndroidColor.parseColor("#EAB308")

    var retryKey by remember { mutableIntStateOf(0) }
    val mapView = remember(retryKey) {
        MapLibre.getInstance(context.applicationContext)
        MapView(context).apply { onCreate(null) }
    }

    var libreMap by remember(mapView) { mutableStateOf<MapLibreMap?>(null) }
    var styleLoaded by remember(mapView, styleUri) { mutableStateOf(false) }
    var showLoadError by remember(mapView, styleUri) { mutableStateOf(false) }
    var centeredOnce by remember(mapView) { mutableStateOf(false) }
    var lastFittedCount by remember(mapView) { mutableIntStateOf(-1) }

    var nowSource by remember(mapView, styleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var routeSource by remember(mapView, styleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var followSource by remember(mapView, styleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var breakSource by remember(mapView, styleUri) { mutableStateOf<GeoJsonSource?>(null) }
    var markerSource by remember(mapView, styleUri) { mutableStateOf<GeoJsonSource?>(null) }

    val currentBoundsCallback by rememberUpdatedState(onBoundsChanged)
    val currentUserPannedCallback by rememberUpdatedState(onUserPanned)
    val currentCenterPoint by rememberUpdatedState(centerPoint)
    val currentFollowCenter by rememberUpdatedState(followCenter)

    DisposableEffect(lifecycleOwner, mapView) {
        var started = false
        var resumed = false
        var destroyed = false

        fun syncStart() {
            if (!started && !destroyed) {
                mapView.onStart()
                started = true
            }
        }
        fun syncResume() {
            syncStart()
            if (!resumed && !destroyed) {
                mapView.onResume()
                resumed = true
            }
        }
        fun syncPause() {
            if (resumed && !destroyed) {
                mapView.onPause()
                resumed = false
            }
        }
        fun syncStop() {
            syncPause()
            if (started && !destroyed) {
                mapView.onStop()
                started = false
            }
        }
        fun syncDestroy() {
            if (!destroyed) {
                syncStop()
                mapView.onDestroy()
                destroyed = true
            }
        }

        val currentState = lifecycleOwner.lifecycle.currentState
        if (currentState.isAtLeast(Lifecycle.State.STARTED)) syncStart()
        if (currentState.isAtLeast(Lifecycle.State.RESUMED)) syncResume()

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
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            syncDestroy()
        }
    }

    LaunchedEffect(mapView, styleUri) {
        showLoadError = false
        styleLoaded = false
        mapView.getMapAsync { map ->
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

            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    currentUserPannedCallback?.invoke()
                }
            }

            map.addOnCameraIdleListener {
                val region = map.projection.visibleRegion.latLngBounds
                currentBoundsCallback?.invoke(
                    MapBoundingBox(
                        north = region.latitudeNorth,
                        south = region.latitudeSouth,
                        east = region.longitudeEast,
                        west = region.longitudeWest
                    ),
                    map.cameraPosition.zoom
                )
            }

            map.setStyle(styleUri) { style ->
                val fSrc = GeoJsonSource(FOLLOW_SOURCE, FeatureCollection.fromFeatures(emptyList()))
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

                val rSrc = GeoJsonSource(ROUTE_SOURCE, FeatureCollection.fromFeatures(emptyList()))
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

                val bSrc = GeoJsonSource(BREAK_SOURCE, FeatureCollection.fromFeatures(emptyList()))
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

                val mSrc = GeoJsonSource(MARKER_SOURCE, FeatureCollection.fromFeatures(emptyList()))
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

                styleLoaded = true
                showLoadError = false
            }
        }
    }

    // Ruta-style 12-second load watchdog with retry action
    LaunchedEffect(mapView, styleUri) {
        delay(12_000L)
        if (!styleLoaded) showLoadError = true
    }

    // Guarantee live dot, accuracy ring, and auto-follow camera always update immediately on fix or style load
    LaunchedEffect(styleLoaded, centerPoint, followCenter) {
        if (!styleLoaded) return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        val pt = centerPoint
        if (pt != null) {
            nowSource?.setGeoJson(
                FeatureCollection.fromFeatures(
                    listOf(Feature.fromGeometry(Point.fromLngLat(pt.longitude, pt.latitude)))
                )
            )
            // Scale translucent accuracy circle to real GPS accuracy meters
            if (pt.accuracy > 0f) {
                val mpp = map.projection.getMetersPerPixelAtLatitude(pt.latitude).coerceAtLeast(0.1)
                val radiusPx = (pt.accuracy / mpp).toFloat().coerceIn(14f, 92f)
                map.style?.getLayerAs<CircleLayer>(NOW_ACCURACY_LAYER)
                    ?.setProperties(PropertyFactory.circleRadius(radiusPx))
            }
            if (currentFollowCenter || !centeredOnce) {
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
    LaunchedEffect(recenterSignal, styleLoaded) {
        if (recenterSignal == 0 || !styleLoaded) return@LaunchedEffect
        val pt = currentCenterPoint ?: return@LaunchedEffect
        val map = libreMap ?: return@LaunchedEffect
        nowSource?.setGeoJson(
            FeatureCollection.fromFeatures(
                listOf(Feature.fromGeometry(Point.fromLngLat(pt.longitude, pt.latitude)))
            )
        )
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(
                LatLng(pt.latitude, pt.longitude),
                maxOf(map.cameraPosition.zoom, defaultZoom)
            ),
            320
        )
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = {
                val map = libreMap ?: return@AndroidView
                if (!styleLoaded) return@AndroidView

                // Split primary route cleanly across paused breaks (display-simplified against jitter)
                val displayPoints = GeoMath.simplified(primaryPolyline, minMoveMeters = 2.0)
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

                routeSource?.setGeoJson(
                    FeatureCollection.fromFeatures(
                        segments.map { Feature.fromGeometry(LineString.fromLngLats(it)) }
                    )
                )
                breakSource?.setGeoJson(
                    FeatureCollection.fromFeatures(
                        breakPoints.map { Feature.fromGeometry(it) }
                    )
                )

                if (secondaryPolyline.size >= 2) {
                    followSource?.setGeoJson(
                        FeatureCollection.fromFeatures(
                            listOf(
                                Feature.fromGeometry(
                                    LineString.fromLngLats(secondaryPolyline.map { Point.fromLngLat(it.longitude, it.latitude) })
                                )
                            )
                        )
                    )
                } else {
                    followSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                }

                val markers = buildList {
                    if (primaryPolyline.size >= 2) {
                        add(Point.fromLngLat(primaryPolyline.first().longitude, primaryPolyline.first().latitude))
                    }
                    highlightPoint?.let {
                        add(Point.fromLngLat(it.longitude, it.latitude))
                    }
                }
                markerSource?.setGeoJson(
                    FeatureCollection.fromFeatures(markers.map { Feature.fromGeometry(it) })
                )

                if (centerPoint != null) {
                    nowSource?.setGeoJson(
                        FeatureCollection.fromFeatures(
                            listOf(Feature.fromGeometry(Point.fromLngLat(centerPoint.longitude, centerPoint.latitude)))
                        )
                    )
                } else if (showMyLocation) {
                    nowSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                }

                val dataToFit = when {
                    fitBoundsOnData && primaryPolyline.size >= 2 -> primaryPolyline
                    fitBoundsOnData && secondaryPolyline.size >= 2 -> secondaryPolyline
                    else -> emptyList()
                }
                if (dataToFit.size >= 2 && dataToFit.size != lastFittedCount) {
                    lastFittedCount = dataToFit.size
                    val builder = LatLngBounds.Builder()
                    dataToFit.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
                    runCatching {
                        map.moveCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 64))
                    }
                }
            }
        )

        // Ruta-style minimal OSM attribution chip (48.dp touch target)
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
                    Button(onClick = { retryKey++ }) {
                        Text("Try again")
                    }
                }
            }
        }
    }
}
