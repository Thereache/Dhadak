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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.GpsSignalQuality
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.model.TrackingStatus
import com.example.domain.util.Formatters
import com.example.service.TrackingService
import com.example.ui.components.OsmMapView
import com.example.ui.components.PulseStatusChip
import com.example.ui.components.StatBlock
import com.example.ui.components.sportIcon
import com.example.ui.theme.TelemetryStyleLarge
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel
import kotlin.math.roundToInt

@SuppressLint("MissingPermission")
@Composable
fun RecordScreen(
    viewModel: MainViewModel,
    onActivitySaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val liveState by viewModel.liveTrackingState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val gearList by viewModel.gearItems.collectAsStateWithLifecycle()
    val followRoute by viewModel.selectedFollowRoute.collectAsStateWithLifecycle()

    var selectedSport by remember(prefs.defaultSport) {
        mutableStateOf(SportType.fromCode(prefs.defaultSport))
    }
    var selectedGearId by remember(selectedSport, gearList) {
        mutableStateOf(
            gearList.firstOrNull { !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code && it.isDefaultForSport }?.id
                ?: gearList.firstOrNull { !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code }?.id
        )
    }
    var followCenter by remember { mutableStateOf(true) }
    var recenterSignal by remember { mutableIntStateOf(0) }
    var isPocketLocked by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var pendingStartAfterPermission by remember { mutableStateOf(false) }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    var locationGranted by remember { mutableStateOf(hasLocationPermission()) }
    var previewLocation by remember { mutableStateOf<SimplePoint?>(null) }
    var previewAccuracyMeters by remember { mutableStateOf<Float?>(null) }

    val startRecordingAction: () -> Unit = {
        TrackingService.start(
            context = context,
            sport = selectedSport,
            gearId = selectedGearId,
            routeId = followRoute?.id,
            routeName = followRoute?.name,
            routePointsJson = followRoute?.pointsJson.orEmpty()
        )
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
            if (pendingStartAfterPermission) {
                pendingStartAfterPermission = false
                startRecordingAction()
            }
        } else {
            pendingStartAfterPermission = false
            permissionDeniedNote = true
        }
    }

    fun requestPermissions(startAfter: Boolean) {
        if (hasLocationPermission()) {
            locationGranted = true
            permissionDeniedNote = false
            if (startAfter) startRecordingAction() else recenterSignal++
        } else {
            pendingStartAfterPermission = startAfter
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

    // Automatically request foreground location when Record screen opens so the map shows the user's real location
    LaunchedEffect(Unit) {
        if (!locationGranted) {
            requestPermissions(startAfter = false)
        }
    }

    val isActive = liveState.status != TrackingStatus.IDLE
    val isPaused = liveState.status == TrackingStatus.PAUSED
    val activeRoutePts = if (isActive) liveState.followRoutePoints else followRoute?.points.orEmpty()
    val activeSport = if (isActive) liveState.sport else selectedSport

    // High-accuracy foreground location preview while Record screen is open and idle.
    // Stops immediately when leaving the screen or once TrackingService takes over.
    DisposableEffect(locationGranted, isActive) {
        if (!locationGranted || isActive) {
            return@DisposableEffect onDispose {}
        }
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var bestLocation: Location? = null

        fun applyLocation(location: Location) {
            val previousBest = bestLocation
            if (!TrackingService.isBetterLocation(location, previousBest)) return

            val prevAcc = previousBest?.takeIf { it.hasAccuracy() }?.accuracy ?: Float.MAX_VALUE
            val newAcc = if (location.hasAccuracy()) location.accuracy else Float.MAX_VALUE
            bestLocation = location

            previewLocation = SimplePoint(
                latitude = location.latitude,
                longitude = location.longitude,
                elevation = if (location.hasAltitude()) location.altitude else 0.0,
                timestampMs = if (location.time > 0L) location.time else System.currentTimeMillis(),
                accuracy = if (location.hasAccuracy()) location.accuracy else 0f
            )
            previewAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null

            // Auto-snap straight onto the sharper GPS spot so the user never has to tap the Locate button
            val sharpUpgrade = previousBest == null || (newAcc < prevAcc * 0.65f && prevAcc > 20f)
            if (sharpUpgrade) {
                followCenter = true
                recenterSignal++
            }
        }

        TrackingService.findBestLastKnownLocation(locationManager)?.let(::applyLocation)

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = applyLocation(location)
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    500L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.allProviders.contains(LocationManager.FUSED_PROVIDER)
            ) {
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
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2500L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
        }

        onDispose {
            runCatching { locationManager.removeUpdates(listener) }
        }
    }

    val displayedCenter = if (isActive) (liveState.lastPoint ?: previewLocation) else previewLocation
    val displayedAccuracy = if (isActive) (liveState.gpsAccuracyMeters ?: previewAccuracyMeters) else previewAccuracyMeters

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed OpenStreetMap vector background (MapLibre + OpenFreeMap, no API key)
        OsmMapView(
            modifier = Modifier.fillMaxSize(),
            themeMode = prefs.themeMode,
            mapStyle = prefs.mapStyle,
            primaryPolyline = liveState.trackPoints,
            secondaryPolyline = activeRoutePts,
            secondaryColorArgb = AndroidColor.parseColor("#1E3A5F"),
            centerPoint = displayedCenter,
            defaultZoom = 16.5,
            followCenter = followCenter,
            recenterSignal = recenterSignal,
            showMyLocation = true,
            onUserPanned = { followCenter = false }
        )

        // Top Overlay Status Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val chipLabel = when {
                        !locationGranted -> "Grant GPS Access"
                        !isActive && previewLocation == null -> "Locating you..."
                        !isActive -> "Ready · Local GPS"
                        liveState.status == TrackingStatus.AUTO_PAUSED -> "Auto-Paused"
                        liveState.status == TrackingStatus.PAUSED -> "Paused"
                        liveState.isGpsLocked -> "Recording"
                        else -> "Searching GPS..."
                    }
                    val chipColor = when {
                        !locationGranted -> MaterialTheme.colorScheme.error
                        !isActive && previewLocation == null -> MaterialTheme.colorScheme.primary
                        !isActive -> MaterialTheme.colorScheme.tertiary
                        liveState.status == TrackingStatus.PAUSED || liveState.status == TrackingStatus.AUTO_PAUSED -> MaterialTheme.colorScheme.error
                        liveState.isGpsLocked -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    }
                    PulseStatusChip(
                        label = chipLabel,
                        dotColor = chipColor,
                        isPulsing = (isActive && liveState.status == TrackingStatus.RECORDING) || (locationGranted && !isActive && previewLocation == null)
                    )

                    // Ruta-style live GPS accuracy pill
                    if (displayedAccuracy != null && locationGranted) {
                        val accInt = displayedAccuracy.roundToInt()
                        val quality = if (isActive) {
                            liveState.signalQuality
                        } else {
                            when {
                                accInt <= 10 -> GpsSignalQuality.STRONG
                                accInt <= 25 -> GpsSignalQuality.FAIR
                                else -> GpsSignalQuality.WEAK
                            }
                        }
                        val pillContainer = when (quality) {
                            GpsSignalQuality.STRONG -> MaterialTheme.colorScheme.tertiaryContainer
                            GpsSignalQuality.FAIR -> MaterialTheme.colorScheme.secondaryContainer
                            GpsSignalQuality.WEAK -> MaterialTheme.colorScheme.errorContainer
                            GpsSignalQuality.SEARCHING -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val pillContent = when (quality) {
                            GpsSignalQuality.STRONG -> MaterialTheme.colorScheme.onTertiaryContainer
                            GpsSignalQuality.FAIR -> MaterialTheme.colorScheme.onSecondaryContainer
                            GpsSignalQuality.WEAK -> MaterialTheme.colorScheme.onErrorContainer
                            GpsSignalQuality.SEARCHING -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = pillContainer.copy(alpha = 0.94f),
                            modifier = Modifier.testTag("record_gps_accuracy_pill")
                        ) {
                            Text(
                                text = if (isActive && liveState.isGpsFallbackAccuracy) "±${accInt} m*" else "±${accInt} m",
                                style = TelemetryStyleSmall,
                                color = pillContent,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 2.dp
                    ) {
                        IconButton(onClick = { viewModel.setVoiceCues(!prefs.voiceCuesEnabled) }) {
                            Icon(
                                if (prefs.voiceCuesEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                contentDescription = "Toggle voice cues",
                                tint = if (prefs.voiceCuesEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        tonalElevation = 2.dp
                    ) {
                        IconButton(onClick = { viewModel.setBandAlerts(!prefs.bandAlertsEnabled) }) {
                            Icon(
                                Icons.Default.Watch,
                                contentDescription = "Toggle smart-band alerts",
                                tint = if (prefs.bandAlertsEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Follow Route Banner (Ruta-style live next turn cue)
            val activeRouteName = if (isActive) liveState.followRouteName else followRoute?.name
            if (!activeRouteName.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                Icons.Default.Navigation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isActive && !liveState.nextCueText.isNullOrBlank()) liveState.nextCueText!! else "Following: $activeRouteName",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1
                                )
                                if (isActive && !liveState.nextCueText.isNullOrBlank()) {
                                    Text(
                                        text = activeRouteName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                        if (!isActive) {
                            IconButton(onClick = { viewModel.clearFollowRoute() }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear route")
                            }
                        }
                    }
                }
            }

            if (permissionDeniedNote) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = "Location permission is required to show your live location and record GPS workouts. Tap Start or the GPS button to grant access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Recenter / Locate FAB (snaps straight to live GPS position or requests permission)
        FloatingActionButton(
            onClick = {
                if (!locationGranted) {
                    requestPermissions(startAfter = false)
                } else {
                    followCenter = true
                    recenterSignal++
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = if (followCenter && locationGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (isActive) 304.dp else 256.dp)
                .testTag("record_recenter_fab")
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Center on my live location")
        }

        // Bottom Telemetry & Controls Drawer
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
            tonalElevation = 6.dp
        ) {
            if (!isActive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Choose Sport", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SportType.entries.forEach { sport ->
                            FilterChip(
                                selected = selectedSport == sport,
                                onClick = { selectedSport = sport },
                                leadingIcon = { Icon(sportIcon(sport), contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(sport.label) },
                                modifier = Modifier.testTag("record_sport_${sport.code.lowercase()}")
                            )
                        }
                    }

                    val matchingGear = gearList.filter {
                        !it.isRetired && it.categoryCode == selectedSport.defaultGearCategory.code
                    }
                    if (matchingGear.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Gear:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            matchingGear.forEach { g ->
                                FilterChip(
                                    selected = selectedGearId == g.id,
                                    onClick = { selectedGearId = if (selectedGearId == g.id) null else g.id },
                                    label = { Text(g.name) }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { requestPermissions(startAfter = true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("record_start_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Start ${selectedSport.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Big primary timer + distance
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text("MOVING TIME", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = Formatters.formatDuration(liveState.movingMillis),
                                style = TelemetryStyleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("DISTANCE (${prefs.unitSystem.distanceUnit.uppercase()})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = Formatters.formatDistanceValue(liveState.distanceMeters, prefs.unitSystem),
                                style = TelemetryStyleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatBlock(
                            label = if (activeSport.usesPace) "Avg Pace" else "Avg Speed",
                            value = if (activeSport.usesPace) Formatters.formatPaceCompact(liveState.averageSpeedMps, prefs.unitSystem)
                            else Formatters.formatSpeedCompact(liveState.averageSpeedMps, prefs.unitSystem),
                            modifier = Modifier.weight(1f)
                        )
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
                    }

                    if (isPocketLocked) {
                        OutlinedButton(
                            onClick = { isPocketLocked = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("record_unlock_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Tap to Unlock Controls")
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                IconButton(
                                    onClick = { isPocketLocked = true },
                                    modifier = Modifier.size(52.dp).testTag("record_lock_button")
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = "Lock controls")
                                }
                            }

                            Button(
                                onClick = {
                                    if (isPaused) TrackingService.resume(context)
                                    else TrackingService.pause(context)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("record_pause_resume_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isPaused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPaused) "Resume" else "Pause", fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = {
                                    TrackingService.pause(context)
                                    showSaveDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("record_finish_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Finish", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        var title by remember { mutableStateOf(Formatters.defaultActivityTitle(activeSport, System.currentTimeMillis())) }
        var notes by remember { mutableStateOf("") }
        var effort by remember { mutableFloatStateOf(6f) }
        var saveGearId by remember { mutableStateOf(liveState.gearId ?: selectedGearId) }
        val matchingGear = gearList.filter { !it.isRetired && it.categoryCode == activeSport.defaultGearCategory.code }

        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save ${activeSport.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${Formatters.formatDistance(liveState.distanceMeters, prefs.unitSystem)} · ${Formatters.formatDuration(liveState.movingMillis)} · ${Formatters.formatElevation(liveState.elevationGainMeters, prefs.unitSystem)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Workout title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Perceived effort: ${effort.toInt()}/10", style = MaterialTheme.typography.labelMedium)
                    Slider(value = effort, onValueChange = { effort = it }, valueRange = 1f..10f, steps = 8)
                    if (matchingGear.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            matchingGear.forEach { g ->
                                FilterChip(
                                    selected = saveGearId == g.id,
                                    onClick = { saveGearId = g.id },
                                    label = { Text(g.name) }
                                )
                            }
                        }
                    }
                    Text(
                        text = "Discard workout",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clickable {
                                showSaveDialog = false
                                showDiscardDialog = true
                            }
                            .padding(vertical = 8.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSaveDialog = false
                    viewModel.finishAndSaveWorkout(
                        context = context,
                        title = title,
                        notes = notes,
                        effortRating = effort.toInt(),
                        gearId = saveGearId,
                        onSaved = onActivitySaved
                    )
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Back") }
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
