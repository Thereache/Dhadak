package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.core.content.ContextCompat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.SavedRouteEntity
import com.example.data.map.MapBoundingBox
import com.example.data.map.OfflineMapManager
import com.example.data.prefs.ThemeMode
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.service.TrackingService
import com.example.ui.components.FloatingMapControlStack
import com.example.ui.components.MapAttributionIconButton
import com.example.ui.components.MapCameraMode
import com.example.ui.components.MapCompassBadge
import com.example.ui.components.MapLayersBottomSheet
import com.example.ui.components.OsmMapView
import com.example.ui.components.RouteThumbnail
import com.example.ui.components.hasDeviceCompassSensor
import com.example.ui.components.rememberNavigationHeadingDegrees
import com.example.ui.components.sportAccent
import com.example.ui.components.sportIcon
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.DataLoadState
import com.example.ui.viewmodel.MainViewModel
import kotlin.math.abs

@Composable
fun MapsScreen(
    viewModel: MainViewModel,
    initialTab: Int = 0,
    initialTabNonce: Int = 0,
    onInitialTabConsumed: () -> Unit = {},
    onFollowRoute: (SavedRouteEntity) -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val routesState by viewModel.routesState.collectAsStateWithLifecycle()
    val isRoutesLoading = routesState is DataLoadState.Loading
    val routes = (routesState as? DataLoadState.Loaded)?.data.orEmpty()
    val regionsState by viewModel.offlineRegionsState.collectAsStateWithLifecycle()
    val isRegionsLoading = regionsState is DataLoadState.Loading
    val regions = (regionsState as? DataLoadState.Loaded)?.data.orEmpty()
    val downloadProgress by viewModel.tileDownloadProgress.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var sportFilter by remember { mutableStateOf<SportType?>(null) }
    var currentBox by remember { mutableStateOf<MapBoundingBox?>(null) }
    var currentZoom by remember { mutableDoubleStateOf(13.5) }
    var mapBearing by remember { mutableDoubleStateOf(0.0) }
    var bearingResetSignal by remember { mutableIntStateOf(0) }
    var cameraMode by remember { mutableStateOf(MapCameraMode.NONE) }
    var pendingFollowAfterPermission by remember { mutableStateOf(false) }
    var is3DEnabled by remember { mutableStateOf(false) }
    var recenterSignal by remember { mutableIntStateOf(0) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var sheetExpanded by remember { mutableStateOf(initialTab == 1) }

    LaunchedEffect(initialTabNonce) {
        if (initialTabNonce > 0) {
            selectedTab = initialTab
            sheetExpanded = (initialTab == 1)
            onInitialTabConsumed()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    var locationGranted by remember { mutableStateOf(hasLocationPermission()) }
    var userLocation by remember { mutableStateOf<SimplePoint?>(null) }

    fun toSimplePoint(loc: Location): SimplePoint = SimplePoint(
        latitude = loc.latitude,
        longitude = loc.longitude,
        elevation = if (loc.hasAltitude()) loc.altitude else 0.0,
        timestampMs = if (loc.time > 0L) loc.time else System.currentTimeMillis(),
        accuracy = if (loc.hasAccuracy()) loc.accuracy else 0f,
        speedMps = if (loc.hasSpeed()) loc.speed.toDouble() else 0.0,
        bearingDegrees = if (loc.hasBearing()) loc.bearing else null
    )

    @SuppressLint("MissingPermission")
    fun refreshUserLocation(recenter: Boolean) {
        if (!hasLocationPermission()) return
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        TrackingService.findBestLastKnownLocation(lm)?.let { loc ->
            userLocation = toSimplePoint(loc)
            if (recenter) recenterSignal++
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        locationGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            if (pendingFollowAfterPermission) {
                cameraMode = MapCameraMode.FOLLOW
                pendingFollowAfterPermission = false
            }
            refreshUserLocation(recenter = true)
        } else {
            pendingFollowAfterPermission = false
        }
    }

    LaunchedEffect(locationGranted) {
        if (locationGranted) {
            refreshUserLocation(recenter = false)
        }
    }

    // Stream live GPS updates (speed + bearing) only while Follow or Compass mode is active and screen is resumed.
    @SuppressLint("MissingPermission")
    DisposableEffect(context, lifecycleOwner, locationGranted, cameraMode) {
        if (!locationGranted || cameraMode == MapCameraMode.NONE) {
            return@DisposableEffect onDispose {}
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var registered = false

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                userLocation = toSimplePoint(location)
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        fun registerUpdates() {
            if (registered) return
            runCatching {
                var anyRegistered = false
                val hasGps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                if (hasGps) {
                    lm.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                    anyRegistered = true
                }
                val hasFused = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    lm.allProviders.contains(LocationManager.FUSED_PROVIDER)
                if (!hasGps && hasFused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val request = LocationRequest.Builder(1000L)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                        .setMinUpdateIntervalMillis(500L)
                        .setMinUpdateDistanceMeters(0f)
                        .build()
                    lm.requestLocationUpdates(
                        LocationManager.FUSED_PROVIDER,
                        request,
                        context.mainExecutor,
                        listener
                    )
                    anyRegistered = true
                }
                if (!hasGps && !hasFused && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        2500L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                    anyRegistered = true
                }
                registered = anyRegistered
            }
        }

        fun unregisterUpdates() {
            if (!registered) return
            runCatching { lm.removeUpdates(listener) }
            registered = false
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerUpdates()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val grantedNow = hasLocationPermission()
                    if (grantedNow != locationGranted) locationGranted = grantedNow
                    if (grantedNow) registerUpdates() else unregisterUpdates()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> unregisterUpdates()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterUpdates()
        }
    }

    val isDark = when (prefs.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    var previewRoute by remember { mutableStateOf<SavedRouteEntity?>(null) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var pendingDeleteRoute by remember { mutableStateOf<SavedRouteEntity?>(null) }
    var pendingDeleteRegion by remember { mutableStateOf<com.example.data.db.OfflineMapRegionEntity?>(null) }
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var exportRouteId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }

    val importRouteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importGpxUri(context, uri, saveAsRouteOnly = true)
        }
    }

    val exportRouteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val targetId = exportRouteId
        val target = targetId?.let { id -> routes.firstOrNull { it.id == id } }
        if (uri != null && target != null) {
            viewModel.exportRouteGpx(context, target, uri)
        } else if (uri != null && targetId != null) {
            viewModel.emitMessage("Could not find selected route to export.")
        }
        exportRouteId = null
    }

    val filteredRoutes by remember(routes, searchQuery, sportFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            routes.filter { route ->
                val matchesSport = sportFilter == null || SportType.fromCode(route.sportCode) == sportFilter
                val matchesQuery = q.isEmpty() || route.name.lowercase().contains(q)
                matchesSport && matchesQuery
            }
        }
    }

    // Decode polyline JSON off the main thread so switching to Maps stays instant and smooth.
    val decodedRoutes by produceState(
        initialValue = emptyMap<Long, List<SimplePoint>>(),
        key1 = routes
    ) {
        value = if (routes.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.Default) {
                routes.associate { it.id to GeoMath.jsonToPoints(it.pointsJson) }
            }
        }
    }
    val previewPoints = remember(previewRoute, decodedRoutes) {
        previewRoute?.let { decodedRoutes[it.id] }.orEmpty()
    }

    val density = LocalDensity.current
    val isCompactEmpty = !sheetExpanded && !(selectedTab == 0 && filteredRoutes.isNotEmpty())
    val isExpandedEmpty = sheetExpanded && (
        (selectedTab == 0 && !isRoutesLoading && filteredRoutes.isEmpty()) ||
            (selectedTab == 1 && !isRegionsLoading && regions.isEmpty())
        )
    val shouldWrapSheetHeight = isCompactEmpty || isExpandedEmpty

    val sheetTargetHeight by animateDpAsState(
        targetValue = if (sheetExpanded) 430.dp else 184.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "maps_sheet_height"
    )
    var measuredSheetHeightDp by remember { mutableStateOf(184.dp) }
    val controlsBottomOffset = if (shouldWrapSheetHeight) measuredSheetHeightDp else sheetTargetHeight

    val isCompassMode = cameraMode == MapCameraMode.COMPASS
    val navHeading = rememberNavigationHeadingDegrees(
        enabled = isCompassMode,
        location = userLocation
    )
    val dotHeading = if (isCompassMode) {
        navHeading
    } else {
        userLocation?.takeIf { it.speedMps >= 1.2 && it.bearingDegrees != null }
            ?.bearingDegrees?.toDouble()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed interactive OpenStreetMap canvas
        OsmMapView(
            modifier = Modifier.fillMaxSize(),
            themeMode = prefs.themeMode,
            mapStyle = prefs.mapStyle,
            primaryPolyline = previewPoints,
            centerPoint = userLocation,
            showMyLocation = true,
            followCenter = cameraMode != MapCameraMode.NONE,
            fitBoundsOnData = previewPoints.size >= 2,
            tiltDegrees = if (is3DEnabled) 48.0 else 0.0,
            compassBearingDegrees = if (isCompassMode) navHeading else null,
            headingDegrees = dotHeading,
            bearingResetSignal = bearingResetSignal,
            recenterSignal = recenterSignal,
            showAttributionChip = false,
            onBearingChanged = { mapBearing = it },
            onUserPanned = { cameraMode = MapCameraMode.NONE },
            onBoundsChanged = { box, zoom ->
                currentBox = box
                currentZoom = zoom
            }
        )

        // Floating top search bar & horizontal filter chips
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = sportFilter?.let { sportIcon(it) } ?: Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search saved routes...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("maps_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    onClick = {
                        selectedTab = 0
                        sheetExpanded = !sheetExpanded
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = if (sheetExpanded && selectedTab == 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(
                        1.dp,
                        if (sheetExpanded && selectedTab == 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                    ),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("maps_saved_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bookmark,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (sheetExpanded && selectedTab == 0) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Saved",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sheetExpanded && selectedTab == 0) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Floating filter chips row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapPillChip(
                    label = "Routes",
                    selected = selectedTab == 0 && sportFilter == null,
                    onClick = {
                        selectedTab = 0
                        sportFilter = null
                    },
                    testTag = "maps_chip_routes"
                )
                SportType.entries.forEach { sport ->
                    MapPillChip(
                        label = sport.label,
                        selected = selectedTab == 0 && sportFilter == sport,
                        onClick = {
                            selectedTab = 0
                            sportFilter = if (sportFilter == sport) null else sport
                        },
                        testTag = "maps_chip_${sport.code.lowercase()}"
                    )
                }
                MapPillChip(
                    label = if (isRegionsLoading) "Offline" else "Offline (${regions.size})",
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        sheetExpanded = true
                    },
                    testTag = "maps_chip_offline"
                )
            }

            // Active offline tile download banner
            AnimatedVisibility(
                visible = downloadProgress.isDownloading,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading ${downloadProgress.regionName}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TextButton(onClick = { viewModel.cancelOfflineDownload() }) {
                                Text("Cancel")
                            }
                        }
                        val fraction = if (downloadProgress.totalTiles > 0) {
                            downloadProgress.completedTiles.toFloat() / downloadProgress.totalTiles
                        } else 0f
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${downloadProgress.completedTiles}/${downloadProgress.totalTiles} tiles · ${Formatters.formatBytes(downloadProgress.bytesDownloaded)}",
                            style = TelemetryStyleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Clear inline error banner when an offline download fails
            val downloadError = downloadProgress.lastError
            AnimatedVisibility(
                visible = !downloadProgress.isDownloading && !downloadError.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.96f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = downloadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.dismissOfflineDownloadError() }) {
                            Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
        }

        // Always-visible live compass dial (tap to reset North and exit compass mode)
        val isMapRotated = abs(mapBearing) > 2.0
        val compassHeading = when {
            isCompassMode && navHeading != null -> navHeading
            else -> mapBearing
        }
        MapCompassBadge(
            bearingDegrees = compassHeading,
            isMapRotated = isMapRotated,
            isCompassModeActive = isCompassMode,
            onResetNorth = {
                when {
                    isCompassMode -> {
                        cameraMode = MapCameraMode.FOLLOW
                        bearingResetSignal++
                        viewModel.emitMessage("Map locked north")
                    }
                    isMapRotated -> {
                        bearingResetSignal++
                        viewModel.emitMessage("Map reset north")
                    }
                    else -> {
                        bearingResetSignal++
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 128.dp, end = 12.dp)
        )

        // Bottom-left OSM attribution icon sitting right above the bottom sheet
        MapAttributionIconButton(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, bottom = controlsBottomOffset + 8.dp)
        )

        // Right-side floating controls + action pill stack sitting above the sheet
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = controlsBottomOffset + 10.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FloatingMapControlStack(
                is3DEnabled = is3DEnabled,
                isFollowingUser = cameraMode != MapCameraMode.NONE,
                cameraMode = cameraMode,
                showRecenter = true,
                onOpenLayers = { showLayersSheet = true },
                onToggle3D = { is3DEnabled = !is3DEnabled },
                onRecenter = {
                    if (!hasLocationPermission()) {
                        pendingFollowAfterPermission = true
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    } else {
                        locationGranted = true
                        when (cameraMode) {
                            MapCameraMode.NONE -> {
                                cameraMode = MapCameraMode.FOLLOW
                                refreshUserLocation(recenter = true)
                                if (abs(mapBearing) > 2.0) bearingResetSignal++
                            }
                            MapCameraMode.FOLLOW -> {
                                cameraMode = MapCameraMode.COMPASS
                                refreshUserLocation(recenter = true)
                                if (!hasDeviceCompassSensor(context)) {
                                    viewModel.emitMessage("No compass sensor — using GPS bearing while moving")
                                } else {
                                    viewModel.emitMessage("Compass heading-up on")
                                }
                            }
                            MapCameraMode.COMPASS -> {
                                cameraMode = MapCameraMode.FOLLOW
                                refreshUserLocation(recenter = true)
                                bearingResetSignal++
                                viewModel.emitMessage("Follow mode (North up)")
                            }
                        }
                    }
                },
                activeStyleCount = 1
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = { importRouteLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("maps_import_gpx_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("GPX", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }

                Surface(
                    onClick = { showDownloadDialog = true },
                    enabled = !downloadProgress.isDownloading,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("save_offline_area_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Save Area", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Smooth expandable bottom sheet overlaying the lower edge of the map
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (shouldWrapSheetHeight) Modifier.wrapContentHeight()
                    else Modifier.height(sheetTargetHeight)
                )
                .onSizeChanged { size ->
                    measuredSheetHeightDp = with(density) { size.height.toDp() }
                }
                .align(Alignment.BottomCenter),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = if (shouldWrapSheetHeight) {
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                } else {
                    Modifier.fillMaxSize()
                }
            ) {
                // Drag / tap handle bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            var accumulated = 0f
                            val dragThresholdPx = with(density) { 12.dp.toPx() }
                            detectVerticalDragGestures(
                                onDragStart = { accumulated = 0f },
                                onVerticalDrag = { _, dragAmount -> accumulated += dragAmount },
                                onDragEnd = {
                                    if (accumulated < -dragThresholdPx) sheetExpanded = true
                                    else if (accumulated > dragThresholdPx) sheetExpanded = false
                                }
                            )
                        }
                        .clickable { sheetExpanded = !sheetExpanded }
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                    ) {}
                }

                if (!sheetExpanded) {
                    // Compact horizontal preview carousel (matches the smooth bottom peek in the video)
                    if (selectedTab == 0 && filteredRoutes.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filteredRoutes, key = { it.id }) { route ->
                                val sport = SportType.fromCode(route.sportCode)
                                val pts = decodedRoutes[route.id].orEmpty()
                                val isSelected = previewRoute?.id == route.id
                                CompactRoutePreviewCard(
                                    route = route,
                                    sport = sport,
                                    points = pts,
                                    unitSystem = prefs.unitSystem,
                                    isSelected = isSelected,
                                    onSelect = {
                                        cameraMode = MapCameraMode.NONE
                                        previewRoute = route
                                    },
                                    onFollow = { onFollowRoute(route) }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { sheetExpanded = true }
                                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (selectedTab == 1) {
                                    val countPart = if (isRegionsLoading) "" else " (${regions.size})"
                                    "Offline Areas$countPart · Cache ${Formatters.formatBytes(cacheSizeBytes)}"
                                } else {
                                    "Zoom %.1f · Ready for offline routes".format(java.util.Locale.US, currentZoom)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = when {
                                    selectedTab == 1 && isRegionsLoading -> stringResource(R.string.loading_offline_areas)
                                    selectedTab == 1 && regions.isEmpty() -> "Pan and zoom the map, then tap \"Save Area\" to download offline tiles."
                                    selectedTab == 1 -> "Swipe up to manage ${regions.size} downloaded offline area(s) and tile cache."
                                    selectedTab == 0 && isRoutesLoading -> stringResource(R.string.loading_routes)
                                    routes.isEmpty() -> "Tap GPX to import a route or swipe up to manage offline maps."
                                    else -> "Swipe up to view ${filteredRoutes.size} matching route(s) and offline regions."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text(if (isRoutesLoading) "Saved Routes" else "Saved Routes (${filteredRoutes.size})") },
                            modifier = Modifier.testTag("maps_tab_routes")
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text(if (isRegionsLoading) "Offline" else "Offline (${regions.size})") },
                            modifier = Modifier.testTag("maps_tab_offline")
                        )
                    }

                    if (selectedTab == 0) {
                        if (!isRoutesLoading && filteredRoutes.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            Icons.Default.Route,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            if (routes.isEmpty()) "No saved routes yet" else "No matching routes",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            if (routes.isEmpty()) "Import a GPX file or convert any past workout into a followable route."
                                            else "Try clearing your search or sport filter.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isRoutesLoading) {
                                    item {
                                        Card(
                                            shape = MaterialTheme.shapes.large,
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("maps_routes_loading")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(20.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = stringResource(R.string.loading_routes),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                } else {
                                items(filteredRoutes, key = { it.id }) { route ->
                                    val sport = SportType.fromCode(route.sportCode)
                                    val pts = decodedRoutes[route.id].orEmpty()
                                    Card(
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        onClick = {
                                            previewRoute = route
                                            sheetExpanded = false
                                        }
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RouteThumbnail(
                                                    points = pts,
                                                    strokeColor = sportAccent(sport),
                                                    modifier = Modifier.size(58.dp)
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        route.name,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        "${Formatters.formatDistance(route.distanceMeters, prefs.unitSystem)} · ${Formatters.formatElevation(route.elevationGainMeters, prefs.unitSystem)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(onClick = {
                                                    exportRouteId = route.id
                                                    exportRouteLauncher.launch("${Formatters.sanitizeFileName(route.name, "route")}.gpx")
                                                }) {
                                                    Icon(Icons.Default.FileDownload, contentDescription = "Export route GPX")
                                                }
                                                IconButton(onClick = { pendingDeleteRoute = route }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Delete route")
                                                }
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            Button(
                                                onClick = { onFollowRoute(route) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("follow_route_${route.id}"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Follow Route", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                                }
                            }
                        }
                    } else {
                        if (!isRegionsLoading && regions.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showClearCacheDialog = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("clear_tile_cache_button")
                                ) {
                                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Clear Cached Tiles (${Formatters.formatBytes(cacheSizeBytes)})")
                                }
                                Card(
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            Icons.Default.CloudDownload,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text("No downloaded areas", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Pan and zoom the map, then tap \"Save Area\" to download OpenStreetMap tiles for offline workouts.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item {
                                    OutlinedButton(
                                        onClick = { showClearCacheDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("clear_tile_cache_button")
                                    ) {
                                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Clear Cached Tiles (${Formatters.formatBytes(cacheSizeBytes)})")
                                    }
                                }
                                if (isRegionsLoading) {
                                    item {
                                        Card(
                                            shape = MaterialTheme.shapes.large,
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("maps_regions_loading")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(20.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = stringResource(R.string.loading_offline_areas),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                } else {
                                items(regions, key = { it.id }) { region ->
                                    Card(
                                        shape = MaterialTheme.shapes.large,
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(region.name, style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    "Zoom ${region.minZoom}–${region.maxZoom} · ${region.estimatedTiles} tiles · ${Formatters.formatBytes(region.downloadedBytes)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    "${region.status} · ${Formatters.formatShortDate(region.createdAtMs)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.tertiary
                                                )
                                            }
                                            IconButton(onClick = { pendingDeleteRegion = region }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Remove region")
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLayersSheet) {
        MapLayersBottomSheet(
            selectedStyle = prefs.mapStyle,
            onSelectStyle = { viewModel.setMapStyle(it) },
            onDismiss = { showLayersSheet = false }
        )
    }

    if (showDownloadDialog) {
        var regionName by remember { mutableStateOf("Home Area") }
        var minZoom by remember { mutableFloatStateOf(10f) }
        var maxZoom by remember { mutableFloatStateOf(14f) }
        val isOnline = OfflineMapManager.hasInternetConnection(context)
        val activeBox = currentBox
        val estimated = remember(activeBox, minZoom, maxZoom) {
            if (activeBox == null) 0 else GeoMath.estimateOsmTiles(
                activeBox.north,
                activeBox.south,
                activeBox.east,
                activeBox.west,
                minZoom.toInt(),
                maxZoom.toInt().coerceAtLeast(minZoom.toInt())
            )
        }
        val exceedsLimit = estimated > OfflineMapManager.MAX_RECOMMENDED_TILES
        AlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = { Text("Download Offline Map") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isOnline) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No internet connection. Connect to Wi-Fi or mobile data before downloading an area.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (activeBox == null) {
                        Text(
                            text = "Waiting for the map bounds to finish loading…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = regionName,
                        onValueChange = { regionName = it },
                        label = { Text("Area name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Min zoom: ${minZoom.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = minZoom,
                        onValueChange = {
                            minZoom = it
                            if (maxZoom < it) maxZoom = it
                        },
                        valueRange = 9f..14f,
                        steps = 4
                    )
                    Text("Max zoom: ${maxZoom.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = maxZoom,
                        onValueChange = { maxZoom = it.coerceAtLeast(minZoom) },
                        valueRange = 10f..14f,
                        steps = 3
                    )
                    Text(
                        text = buildString {
                            if (exceedsLimit) {
                                append("Area is too large ($estimated tiles). Zoom in on your city/neighborhood or lower max zoom to under ${OfflineMapManager.MAX_RECOMMENDED_TILES} tiles.")
                            } else {
                                append("Estimated: $estimated tiles (~${Formatters.formatBytes(estimated * 18_000L)}). Vector tiles stay sharp past zoom 14 via overzooming.")
                                if (estimated > 600) {
                                    append(" Large area — consider zooming in for a faster download.")
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (exceedsLimit || estimated > 600) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = isOnline && activeBox != null && !exceedsLimit,
                    onClick = {
                        val box = activeBox ?: return@Button
                        showDownloadDialog = false
                        selectedTab = 1
                        sheetExpanded = true
                        viewModel.downloadOfflineRegion(
                            name = regionName.trim().ifEmpty { "Offline Region" },
                            box = box,
                            minZoom = minZoom.toInt(),
                            maxZoom = maxZoom.toInt().coerceAtLeast(minZoom.toInt()),
                            isDark = isDark
                        )
                    }
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteRoute?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRoute = null },
            title = { Text("Delete route?") },
            text = { Text("Remove \"${target.name}\" from your saved routes?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        pendingDeleteRoute = null
                        if (previewRoute?.id == target.id) previewRoute = null
                        viewModel.deleteRoute(target)
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRoute = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteRegion?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRegion = null },
            title = { Text("Remove offline area?") },
            text = { Text("Delete \"${target.name}\" and its cached offline map tiles?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        pendingDeleteRegion = null
                        viewModel.deleteOfflineRegion(target)
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRegion = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text("Clear tile cache?") },
            text = { Text("Remove ambient cached map tiles (${Formatters.formatBytes(cacheSizeBytes)}) to free up storage?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showClearCacheDialog = false
                        viewModel.clearTileCache()
                    }
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MapPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "chip_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surface
        else MaterialTheme.colorScheme.onSurface,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "chip_fg"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        ),
        shadowElevation = 3.dp,
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactRoutePreviewCard(
    route: SavedRouteEntity,
    sport: SportType,
    points: List<com.example.domain.model.SimplePoint>,
    unitSystem: com.example.data.prefs.UnitSystem,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onFollow: () -> Unit
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .width(300.dp)
            .heightIn(min = 124.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RouteThumbnail(
                points = points,
                strokeColor = sportAccent(sport),
                modifier = Modifier
                    .width(96.dp)
                    .height(104.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = route.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = sportIcon(sport),
                        contentDescription = sport.label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "${Formatters.formatDistance(route.distanceMeters, unitSystem)} · ${Formatters.formatElevation(route.elevationGainMeters, unitSystem)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Surface(
                    onClick = onFollow,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Follow",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}
