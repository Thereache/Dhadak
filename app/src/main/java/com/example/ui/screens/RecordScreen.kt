package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.GpsSignalQuality
import com.example.domain.model.LiveTrackingState
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.model.TrackingStatus
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.service.TrackingService
import com.example.ui.components.FloatingMapControlStack
import com.example.ui.components.MapAttributionIconButton
import com.example.ui.components.MapCameraMode
import com.example.ui.components.MapCompassBadge
import com.example.ui.components.MapLayersBottomSheet
import com.example.ui.components.OsmMapView
import com.example.ui.components.PulseStatusChip
import com.example.ui.components.StatBlock
import com.example.ui.components.hasDeviceCompassSensor
import com.example.ui.components.rememberNavigationHeadingDegrees
import com.example.ui.components.sportIcon
import com.example.ui.theme.StatusWarningAmber
import com.example.ui.theme.TelemetryStyleMedium
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("MissingPermission")
@Composable
fun RecordScreen(
    viewModel: MainViewModel,
    onActivitySaved: (Long) -> Unit,
    onMinimizeToHome: () -> Unit = {}
) {
    val context = LocalContext.current
    val liveState by viewModel.liveTrackingState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val gearList by viewModel.gearItems.collectAsStateWithLifecycle()
    val followRoute by viewModel.selectedFollowRoute.collectAsStateWithLifecycle()

    var selectedSport by remember { mutableStateOf(SportType.fromCode(prefs.defaultSport)) }
    var sportInitializedFromPrefs by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(prefs.defaultSport) {
        if (!sportInitializedFromPrefs && liveState.status == TrackingStatus.IDLE) {
            selectedSport = SportType.fromCode(prefs.defaultSport)
            sportInitializedFromPrefs = true
        }
    }
    var selectedGearId by rememberSaveable(selectedSport) {
        mutableStateOf<Long?>(
            gearList.firstOrNull { !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code && it.isDefaultForSport }?.id
                ?: gearList.firstOrNull { !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code }?.id
        )
    }
    var gearClearedManually by rememberSaveable(selectedSport) { mutableStateOf(false) }
    LaunchedEffect(gearList, selectedSport) {
        val matching = gearList.filter { !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code }
        if (selectedGearId != null && matching.none { it.id == selectedGearId }) {
            selectedGearId = matching.firstOrNull { it.isDefaultForSport }?.id ?: matching.firstOrNull()?.id
        } else if (selectedGearId == null && !gearClearedManually && matching.isNotEmpty()) {
            selectedGearId = matching.firstOrNull { it.isDefaultForSport }?.id ?: matching.firstOrNull()?.id
        }
    }

    var cameraMode by remember { mutableStateOf(MapCameraMode.FOLLOW) }
    var recenterSignal by remember { mutableIntStateOf(0) }
    var is3DEnabled by remember { mutableStateOf(false) }
    var mapBearing by remember { mutableDoubleStateOf(0.0) }
    var bearingResetSignal by remember { mutableIntStateOf(0) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showSportPickerSheet by remember { mutableStateOf(false) }
    var metricsExpanded by remember { mutableStateOf(false) }
    var isPocketLocked by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var pausedByFinishTap by rememberSaveable { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var pendingStartSport by remember { mutableStateOf<SportType?>(null) }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    var locationGranted by remember { mutableStateOf(hasLocationPermission()) }
    var previewLocation by remember { mutableStateOf<SimplePoint?>(null) }
    var previewAccuracyMeters by remember { mutableStateOf<Float?>(null) }
    var previewLastFixAtMs by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var countdownSport by remember { mutableStateOf<SportType?>(null) }
    var countdownValue by remember { mutableIntStateOf(3) }

    val latestStartRecording by rememberUpdatedState< (SportType) -> Unit > { sport ->
        selectedSport = sport
        val matchingGear = gearList.filter { !it.isRetired && it.categoryCode == sport.defaultGearCategory.code }
        val gearForSport = if (gearClearedManually) {
            null
        } else {
            selectedGearId?.takeIf { id -> matchingGear.any { it.id == id } }
                ?: matchingGear.firstOrNull { it.isDefaultForSport }?.id
                ?: matchingGear.firstOrNull()?.id
        }
        val route = followRoute
        TrackingService.start(
            context = context,
            sport = sport,
            gearId = gearForSport,
            routeId = route?.id,
            routeName = route?.name,
            // Pass empty JSON when routeId is persisted in Room to avoid Binder TransactionTooLargeException.
            routePointsJson = if (route != null && route.id > 0L) "" else route?.pointsJson.orEmpty()
        )
    }

    val isActive = liveState.status != TrackingStatus.IDLE

    val beginCountdown: (SportType) -> Unit = { sport ->
        if (!isActive && countdownSport == null) {
            selectedSport = sport
            countdownValue = 3
            countdownSport = sport
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        locationGranted = fineGranted || coarseGranted
        if (locationGranted) {
            permissionDeniedNote = false
            recenterSignal++
            pendingStartSport?.let { sport ->
                pendingStartSport = null
                beginCountdown(sport)
            }
        } else {
            pendingStartSport = null
            permissionDeniedNote = true
        }
    }

    fun requestPermissions(startSport: SportType?) {
        if (hasLocationPermission()) {
            locationGranted = true
            permissionDeniedNote = false
            if (startSport != null) beginCountdown(startSport) else recenterSignal++
        } else {
            pendingStartSport = startSport
            val perms = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    val isPaused = liveState.status == TrackingStatus.PAUSED || liveState.status == TrackingStatus.AUTO_PAUSED
    val activeRoutePts = if (isActive) liveState.followRoutePoints else followRoute?.points.orEmpty()
    val activeSport = if (isActive) liveState.sport else selectedSport

    // Warm up GPS while Record screen is open and idle so live fix locks immediately on Start.
    DisposableEffect(locationGranted, isActive) {
        if (!locationGranted || isActive) {
            return@DisposableEffect onDispose {}
        }
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var bestLocation: Location? = null

        fun applyLocation(location: Location, isLiveFix: Boolean) {
            val previousBest = bestLocation
            if (!TrackingService.isBetterLocation(location, previousBest)) return
            val newAcc = if (location.hasAccuracy()) location.accuracy else 999f
            val prevPoint = previewLocation
            val prevAcc = previewAccuracyMeters ?: 999f

            // Drop sudden coarse jumps if we already have an accurate recent lock.
            if (prevPoint != null && prevAcc <= 20f && newAcc > 45f &&
                (location.time - (previousBest?.time ?: 0L)) < 60_000L
            ) {
                return
            }

            // Keep the dot pinned steadily when fixes wander inside the GPS accuracy radius while stationary.
            val distFromPrev = prevPoint?.let {
                GeoMath.haversineMeters(it.latitude, it.longitude, location.latitude, location.longitude)
            } ?: Double.MAX_VALUE
            val isStationarySpeed = !location.hasSpeed() || location.speed < 0.5f ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    location.hasSpeedAccuracy() &&
                    location.speed <= location.speedAccuracyMetersPerSecond)
            val holdRadius = maxOf(5.0, minOf(newAcc.toDouble() * 0.75, 18.0))
            val meaningfullySharper = location.hasAccuracy() && (prevAcc - newAcc) >= 3f

            bestLocation = location
            previewLastFixAtMs = if (isLiveFix) {
                System.currentTimeMillis()
            } else {
                if (location.time > 0L) location.time else 0L
            }
            if (prevPoint != null && isStationarySpeed && distFromPrev < holdRadius && !meaningfullySharper) {
                if (location.hasAccuracy()) {
                    previewAccuracyMeters = location.accuracy
                }
                return
            }

            previewLocation = SimplePoint(
                latitude = location.latitude,
                longitude = location.longitude,
                elevation = if (location.hasAltitude()) location.altitude else 0.0,
                timestampMs = if (location.time > 0L) location.time else System.currentTimeMillis(),
                accuracy = if (location.hasAccuracy()) location.accuracy else 0f,
                speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0,
                bearingDegrees = if (location.hasBearing()) location.bearing else null
            )
            previewAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null
        }

        TrackingService.findBestLastKnownLocation(locationManager)?.let { applyLocation(it, isLiveFix = false) }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = applyLocation(location, isLiveFix = true)
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        var registered = false
        fun registerUpdates() {
            if (registered) return
            runCatching {
                var anyRegistered = false
                val hasGps = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                if (hasGps) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                    anyRegistered = true
                }
                val hasFused = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    locationManager.allProviders.contains(LocationManager.FUSED_PROVIDER)
                if (!hasGps && hasFused && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val request = LocationRequest.Builder(1000L)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                        .setMinUpdateIntervalMillis(500L)
                        .setMinUpdateDistanceMeters(0f)
                        .build()
                    locationManager.requestLocationUpdates(
                        LocationManager.FUSED_PROVIDER,
                        request,
                        context.mainExecutor,
                        listener
                    )
                    anyRegistered = true
                }
                if (!hasGps && !hasFused && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    locationManager.requestLocationUpdates(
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
            runCatching { locationManager.removeUpdates(listener) }
            registered = false
        }

        val warmupLifecycle = context as? androidx.lifecycle.LifecycleOwner
        val lifecycleRef = warmupLifecycle?.lifecycle
        if (lifecycleRef == null || lifecycleRef.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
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
        lifecycleRef?.addObserver(observer)

        onDispose {
            lifecycleRef?.removeObserver(observer)
            unregisterUpdates()
        }
    }

    LaunchedEffect(locationGranted, isActive, previewLastFixAtMs) {
        if (!locationGranted || isActive) return@LaunchedEffect
        val current = System.currentTimeMillis()
        nowMs = current
        if (previewLastFixAtMs <= 0L) return@LaunchedEffect
        val remaining = 10_000L - (current - previewLastFixAtMs)
        if (remaining > 0L) {
            delay(remaining + 50L)
            nowMs = System.currentTimeMillis()
        }
    }

    val displayedCenter = if (isActive) (liveState.lastPoint ?: previewLocation) else previewLocation
    val displayedAccuracy = if (isActive) liveState.gpsAccuracyMeters else previewAccuracyMeters
    val isPreviewFixStale = previewLocation == null || previewLastFixAtMs <= 0L || (nowMs - previewLastFixAtMs) > 10_000L
    val displayedGpsQuality: GpsSignalQuality = if (isActive) {
        liveState.signalQuality
    } else if (isPreviewFixStale) {
        GpsSignalQuality.SEARCHING
    } else {
        LiveTrackingState(
            gpsAccuracyMeters = previewAccuracyMeters,
            isGpsLocked = true
        ).signalQuality
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationGranted = hasLocationPermission()
            } else if (event == Lifecycle.Event.ON_STOP && countdownSport != null) {
                countdownSport = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(countdownSport) {
        val sport = countdownSport ?: return@LaunchedEffect
        countdownValue = 3
        delay(1000L)
        countdownValue = 2
        delay(1000L)
        countdownValue = 1
        delay(1000L)
        countdownSport = null
        if (!isActive && hasLocationPermission()) {
            latestStartRecording(sport)
        } else if (!hasLocationPermission()) {
            locationGranted = false
            permissionDeniedNote = true
        }
    }

    val readyLabel = when {
        !locationGranted -> "Tap Start for GPS"
        displayedGpsQuality == GpsSignalQuality.SEARCHING -> "Searching GPS"
        displayedGpsQuality == GpsSignalQuality.WEAK -> "Weak GPS"
        else -> "Strong GPS"
    }
    val readyColor = when {
        !locationGranted -> MaterialTheme.colorScheme.error
        displayedGpsQuality == GpsSignalQuality.SEARCHING -> MaterialTheme.colorScheme.primary
        displayedGpsQuality == GpsSignalQuality.WEAK -> StatusWarningAmber
        else -> MaterialTheme.colorScheme.tertiary
    }
    val readyPulsing = locationGranted && displayedGpsQuality == GpsSignalQuality.SEARCHING

    BackHandler(enabled = countdownSport != null || isPocketLocked) {
        if (countdownSport != null) {
            countdownSport = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    // Smooth transition between the clean pre-start Sport Picker and the full-bleed Live Recording map.
    AnimatedContent(
        targetState = isActive,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith ExitTransition.None
        },
        label = "record_phase_transition"
    ) { recordingActive ->
        if (!recordingActive) {
            // PHASE 1: Clean Athletic Sport Picker (matches 00:05–00:08)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Record",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    PulseStatusChip(
                        label = readyLabel,
                        dotColor = readyColor,
                        isPulsing = readyPulsing
                    )
                }

                // Follow Route Banner if selected from Maps
                val activeRouteName = followRoute?.name
                if (!activeRouteName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.Navigation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Following: $activeRouteName",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { viewModel.clearFollowRoute() }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear route")
                            }
                        }
                    }
                }

                if (permissionDeniedNote) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Location permission is required to record GPS workouts. Tap Start to grant access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else if (locationGranted && displayedGpsQuality == GpsSignalQuality.WEAK) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("record_weak_gps_warning")
                    ) {
                        val safeAcc = displayedAccuracy?.takeIf { it.isFinite() }?.roundToInt() ?: 0
                        Text(
                            text = "Weak GPS signal (±$safeAcc m). Move to open sky for a cleaner track, or start anyway.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Primary Quick-Start Sport Cards (Run & Ride)
                SportQuickStartCard(
                    sport = SportType.RUN,
                    isSelected = selectedSport == SportType.RUN,
                    onSelectCard = {
                        selectedSport = SportType.RUN
                        showSportPickerSheet = true
                    },
                    onStart = { requestPermissions(SportType.RUN) },
                    testTag = "record_start_run_button"
                )

                SportQuickStartCard(
                    sport = SportType.RIDE,
                    isSelected = selectedSport == SportType.RIDE,
                    onSelectCard = {
                        selectedSport = SportType.RIDE
                        showSportPickerSheet = true
                    },
                    onStart = { requestPermissions(SportType.RIDE) },
                    testTag = "record_start_ride_button"
                )

                // If another sport (Walk/Hike) is chosen from More sports, show its dedicated card too
                if (selectedSport != SportType.RUN && selectedSport != SportType.RIDE) {
                    SportQuickStartCard(
                        sport = selectedSport,
                        isSelected = true,
                        onSelectCard = { showSportPickerSheet = true },
                        onStart = { requestPermissions(selectedSport) },
                        testTag = "record_start_button"
                    )
                }

                // More sports pill button opening ModalBottomSheet
                OutlinedButton(
                    onClick = { showSportPickerSheet = true },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("record_more_sports_button")
                ) {
                    Text(
                        text = "More sports",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                // Gear selection chips if the user owns active gear for the selected sport
                val matchingGear = gearList.filter {
                    !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code
                }
                if (matchingGear.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Gear for ${selectedSport.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            matchingGear.forEach { g ->
                                FilterChip(
                                    selected = selectedGearId == g.id,
                                    onClick = {
                                        val next = if (selectedGearId == g.id) null else g.id
                                        selectedGearId = next
                                        gearClearedManually = (next == null)
                                    },
                                    label = { Text(g.name) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Quick audio/watch toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TogglePill(
                        label = "Voice Cues",
                        icon = if (prefs.voiceCuesEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        active = prefs.voiceCuesEnabled,
                        onClick = { viewModel.setVoiceCues(!prefs.voiceCuesEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                    TogglePill(
                        label = "Watch Alerts",
                        icon = Icons.Default.Watch,
                        active = prefs.bandAlertsEnabled,
                        onClick = { viewModel.setBandAlerts(!prefs.bandAlertsEnabled) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            // PHASE 2: Full-bleed Live Recording Map View (matches 00:09–00:15)
            val isCompassMode = cameraMode == MapCameraMode.COMPASS
            val isFollowingUser = cameraMode != MapCameraMode.NONE
            val effectiveGpsBearing = liveState.lastPoint?.bearingDegrees?.toDouble()
                ?: displayedCenter?.bearingDegrees?.toDouble()
            val effectiveGpsSpeed = maxOf(
                liveState.currentSpeedMps,
                displayedCenter?.speedMps ?: 0.0
            )
            val navHeading = rememberNavigationHeadingDegrees(
                enabled = isCompassMode,
                location = displayedCenter,
                gpsBearingDegrees = effectiveGpsBearing,
                gpsSpeedMps = effectiveGpsSpeed
            )
            val dotHeading = if (isCompassMode) {
                navHeading
            } else {
                if (effectiveGpsSpeed >= 1.2) effectiveGpsBearing else null
            }
            Box(modifier = Modifier.fillMaxSize()) {
                OsmMapView(
                    modifier = Modifier.fillMaxSize(),
                    themeMode = prefs.themeMode,
                    mapStyle = prefs.mapStyle,
                    primaryPolyline = liveState.trackPoints,
                    secondaryPolyline = activeRoutePts,
                    secondaryColorArgb = AndroidColor.parseColor("#1E3A5F"),
                    centerPoint = displayedCenter,
                    defaultZoom = 16.5,
                    followCenter = isFollowingUser,
                    recenterSignal = recenterSignal,
                    tiltDegrees = if (is3DEnabled) 48.0 else 0.0,
                    compassBearingDegrees = if (isCompassMode) navHeading else null,
                    headingDegrees = dotHeading,
                    bearingResetSignal = bearingResetSignal,
                    showMyLocation = true,
                    showAttributionChip = false,
                    onBearingChanged = { mapBearing = it },
                    onUserPanned = { cameraMode = MapCameraMode.NONE }
                )

                // Floating top bar: Back circle + Compass / Audio / Watch buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onMinimizeToHome,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("record_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Minimize recording",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isMapRotated = abs(mapBearing) > 2.0
                            val compassHeading = when {
                                isCompassMode && navHeading != null -> navHeading
                                else -> mapBearing
                            }
                            Surface(
                                onClick = { viewModel.setVoiceCues(!prefs.voiceCuesEnabled) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (prefs.voiceCuesEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                        contentDescription = "Toggle voice cues",
                                        tint = if (prefs.voiceCuesEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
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
                                }
                            )
                        }
                    }

                    // Follow Route turn cue banner
                    val activeRouteName = liveState.followRouteName
                    if (!activeRouteName.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Navigation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (!liveState.nextCueText.isNullOrBlank()) liveState.nextCueText!! else "Following: $activeRouteName",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1
                                    )
                                    if (!liveState.nextCueText.isNullOrBlank()) {
                                        Text(
                                            text = activeRouteName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom overlay: Attribution + Floating Control Stack + Telemetry Card + Dual Action Pills
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        MapAttributionIconButton()
                        FloatingMapControlStack(
                            is3DEnabled = is3DEnabled,
                            isFollowingUser = isFollowingUser,
                            cameraMode = cameraMode,
                            showRecenter = true,
                            onOpenLayers = { showLayersSheet = true },
                            onToggle3D = { is3DEnabled = !is3DEnabled },
                            onRecenter = {
                                if (!locationGranted) {
                                    requestPermissions(startSport = null)
                                } else {
                                    when (cameraMode) {
                                        MapCameraMode.NONE -> {
                                            cameraMode = MapCameraMode.FOLLOW
                                            recenterSignal++
                                            if (abs(mapBearing) > 2.0) bearingResetSignal++
                                        }
                                        MapCameraMode.FOLLOW -> {
                                            cameraMode = MapCameraMode.COMPASS
                                            recenterSignal++
                                            if (!hasDeviceCompassSensor(context)) {
                                                viewModel.emitMessage("No compass sensor — using GPS bearing while moving")
                                            } else {
                                                viewModel.emitMessage("Compass heading-up on")
                                            }
                                        }
                                        MapCameraMode.COMPASS -> {
                                            cameraMode = MapCameraMode.FOLLOW
                                            recenterSignal++
                                            bearingResetSignal++
                                            viewModel.emitMessage("Follow mode (North up)")
                                        }
                                    }
                                }
                            },
                            activeStyleCount = 1
                        )
                    }

                    // Expandable floating dark telemetry card (matches 00:09–00:15)
                    val headerText = when {
                        liveState.status == TrackingStatus.AUTO_PAUSED -> "Auto-Paused"
                        liveState.status == TrackingStatus.PAUSED -> "Paused"
                        !liveState.isGpsLocked -> "Searching GPS"
                        displayedGpsQuality == GpsSignalQuality.WEAK -> "Weak GPS Signal"
                        else -> activeSport.label
                    }
                    val showAlertTint = liveState.status == TrackingStatus.PAUSED ||
                        liveState.status == TrackingStatus.AUTO_PAUSED ||
                        displayedGpsQuality == GpsSignalQuality.WEAK ||
                        !liveState.isGpsLocked
                    val headerBg by animateColorAsState(
                        targetValue = when {
                            liveState.status == TrackingStatus.PAUSED || liveState.status == TrackingStatus.AUTO_PAUSED ->
                                MaterialTheme.colorScheme.errorContainer
                            displayedGpsQuality == GpsSignalQuality.WEAK || !liveState.isGpsLocked ->
                                MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "telemetry_header_bg"
                    )
                    val headerFg by animateColorAsState(
                        targetValue = when {
                            liveState.status == TrackingStatus.PAUSED || liveState.status == TrackingStatus.AUTO_PAUSED ->
                                MaterialTheme.colorScheme.onErrorContainer
                            displayedGpsQuality == GpsSignalQuality.WEAK || !liveState.isGpsLocked ->
                                MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "telemetry_header_fg"
                    )

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(headerBg)
                                    .clickable { metricsExpanded = !metricsExpanded }
                                    .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                            ) {
                                val safeAcc = displayedAccuracy?.takeIf { it.isFinite() }?.roundToInt()
                                Text(
                                    text = if (showAlertTint && safeAcc != null) {
                                        "$headerText · ±$safeAcc m"
                                    } else headerText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = headerFg,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                                IconButton(
                                    onClick = { metricsExpanded = !metricsExpanded },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .testTag("record_expand_metrics_button")
                                ) {
                                    Icon(
                                        imageVector = if (metricsExpanded) Icons.Default.CloseFullscreen else Icons.Default.OpenInFull,
                                        contentDescription = if (metricsExpanded) "Collapse stats" else "Expand stats",
                                        tint = headerFg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = Formatters.formatDuration(liveState.movingMillis),
                                        style = TelemetryStyleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Time",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (activeSport.usesPace) {
                                            Formatters.formatPaceCompact(liveState.averageSpeedMps, prefs.unitSystem)
                                        } else {
                                            Formatters.formatSpeedCompact(liveState.averageSpeedMps, prefs.unitSystem)
                                        },
                                        style = TelemetryStyleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (activeSport.usesPace) "Split avg." else "Avg speed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = Formatters.formatDistanceValue(liveState.distanceMeters, prefs.unitSystem),
                                        style = TelemetryStyleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "Distance (${prefs.unitSystem.distanceUnit})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (metricsExpanded) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatBlock(
                                        label = if (activeSport.usesPace) "Current" else "Speed",
                                        value = if (activeSport.usesPace) Formatters.formatPaceCompact(liveState.currentSpeedMps, prefs.unitSystem)
                                        else Formatters.formatSpeedCompact(liveState.currentSpeedMps, prefs.unitSystem),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatBlock(
                                        label = if (liveState.breakCount > 0) "Elev · ${liveState.breakCount} brk" else "Elev Gain",
                                        value = Formatters.formatElevation(liveState.elevationGainMeters, prefs.unitSystem),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = { isPocketLocked = true },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("record_lock_button")
                                    ) {
                                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lock")
                                    }
                                }
                            }
                        }
                    }

                    // Dual Bottom Action Bar (Pause/Resume + Finish, or Unlock when pocket-locked)
                    if (isPocketLocked) {
                        OutlinedButton(
                            onClick = { isPocketLocked = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("record_unlock_button"),
                            shape = CircleShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            )
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Tap to Unlock Controls", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isPaused) TrackingService.resume(context)
                                    else TrackingService.pause(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("record_pause_resume_button"),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isPaused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(
                                    if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isPaused) "Resume" else "Pause",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (!isPaused) {
                                        pausedByFinishTap = true
                                        TrackingService.pause(context)
                                    } else {
                                        pausedByFinishTap = false
                                    }
                                    showSaveDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .testTag("record_finish_button"),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                Icon(
                                    Icons.Default.Stop,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Finish",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val activeCountdownSport = countdownSport
    if (activeCountdownSport != null) {
        Surface(
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
            modifier = Modifier
                .fillMaxSize()
                .clickable(enabled = true, onClick = {})
                .testTag("record_countdown_overlay")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.countdown_starting_format, activeCountdownSport.label),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    text = countdownValue.toString(),
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 96.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("record_countdown_value")
                )
                Spacer(Modifier.height(24.dp))
                PulseStatusChip(
                    label = readyLabel,
                    dotColor = readyColor,
                    isPulsing = readyPulsing
                )
                Spacer(Modifier.height(40.dp))
                OutlinedButton(
                    onClick = { countdownSport = null },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag("record_countdown_cancel_button")
                ) {
                    Text(
                        text = stringResource(R.string.countdown_cancel),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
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

    if (showSportPickerSheet) {
        SportPickerBottomSheet(
            selectedSport = selectedSport,
            onSelectSport = { sport ->
                selectedSport = sport
                showSportPickerSheet = false
            },
            onDismiss = { showSportPickerSheet = false }
        )
    }

    if (showSaveDialog) {
        var title by remember { mutableStateOf(Formatters.defaultActivityTitle(activeSport, System.currentTimeMillis())) }
        var notes by remember { mutableStateOf("") }
        var effort by remember { mutableFloatStateOf(6f) }
        var saveGearId by remember { mutableStateOf(liveState.gearId ?: selectedGearId) }
        var showMoreDetails by remember { mutableStateOf(false) }
        val matchingGear = gearList.filter { !it.isRetired && it.categoryCode == activeSport.defaultGearCategory.code }

        val dismissSaveDialog = {
            showSaveDialog = false
            if (pausedByFinishTap) {
                pausedByFinishTap = false
                TrackingService.resume(context)
            }
        }

        AlertDialog(
            onDismissRequest = dismissSaveDialog,
            title = { Text("Save ${activeSport.label}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text(
                                text = Formatters.formatDistance(liveState.distanceMeters, prefs.unitSystem),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = Formatters.formatDuration(liveState.movingMillis),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = Formatters.formatElevation(liveState.elevationGainMeters, prefs.unitSystem),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Workout title") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_title_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showMoreDetails = !showMoreDetails }
                            .testTag("save_toggle_details_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (showMoreDetails) "Hide details" else "Add details",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showMoreDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showMoreDetails) "Hide optional details" else "Add optional details",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    AnimatedVisibility(visible = showMoreDetails) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Notes (optional)") },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Perceived effort: ${effort.toInt()}/10",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = effort,
                                onValueChange = { effort = it },
                                valueRange = 1f..10f,
                                steps = 8
                            )
                            if (matchingGear.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    matchingGear.forEach { g ->
                                        FilterChip(
                                            selected = saveGearId == g.id,
                                            onClick = { saveGearId = if (saveGearId == g.id) null else g.id },
                                            label = { Text(g.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                showSaveDialog = false
                                showDiscardDialog = true
                            }
                            .testTag("save_discard_button"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "Discard workout",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pausedByFinishTap = false
                        showSaveDialog = false
                        viewModel.finishAndSaveWorkout(
                            context = context,
                            title = title,
                            notes = notes,
                            effortRating = effort.toInt(),
                            gearId = saveGearId,
                            onSaved = onActivitySaved
                        )
                    },
                    modifier = Modifier.testTag("save_confirm_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = dismissSaveDialog) { Text("Back") }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard workout?") },
            text = { Text("All recorded GPS points for this session will be deleted.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardWorkout(context)
                    }
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep") }
            }
        )
    }
}

@Composable
private fun SportQuickStartCard(
    sport: SportType,
    isSelected: Boolean,
    onSelectCard: () -> Unit,
    onStart: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onSelectCard,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isSelected) 1.dp else 0.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = sportIcon(sport),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = sport.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Choose sport",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = onStart,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag(testTag)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Start",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TogglePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SportPickerBottomSheet(
    selectedSport: SportType,
    onSelectSport: (SportType) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        SportType.entries.filter { q.isEmpty() || it.label.lowercase().contains(q) }
    }
    val footSports = filtered.filter { it != SportType.RIDE }
    val rideSports = filtered.filter { it == SportType.RIDE }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filter by Sport",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Your Top Sports",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                listOf(SportType.RUN, SportType.RIDE).forEach { sport ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onSelectSport(sport) }
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (selectedSport == sport) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = sportIcon(sport),
                                    contentDescription = sport.label,
                                    tint = if (selectedSport == sport) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(sport.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (footSports.isNotEmpty()) {
                Text(
                    text = "Foot Sports",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                footSports.forEach { sport ->
                    SportRowItem(
                        sport = sport,
                        selected = selectedSport == sport,
                        onClick = { onSelectSport(sport) }
                    )
                }
            }

            if (rideSports.isNotEmpty()) {
                Text(
                    text = "Cycling",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                rideSports.forEach { sport ->
                    SportRowItem(
                        sport = sport,
                        selected = selectedSport == sport,
                        onClick = { onSelectSport(sport) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SportRowItem(
    sport: SportType,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("record_sport_${sport.code.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = sportIcon(sport),
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = sport.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
