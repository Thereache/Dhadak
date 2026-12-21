package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.example.DhadakApplication
import com.example.data.prefs.UnitSystem
import com.example.data.prefs.UserPreferences
import com.example.domain.model.LiveTrackingState
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.model.TrackingStatus
import com.example.domain.util.AutoResumeDetector
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.domain.util.StationaryTracker
import com.example.domain.util.WorkoutAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single source of truth for active GPS workout recording.
 * Runs as a location foreground service using native LocationManager (no Play Services required).
 *
 * GPS pipeline adapted from Ruta (com.omersusin.ruta.service.StepService):
 * - Adaptive accuracy gate (user threshold default 25 m; relaxes to 65 m after 15 s without a fix)
 * - Speed-based teleport rejection tuned per sport
 * - Pacer-style StationaryTracker break detection with amber map markers
 * - AutoResumeDetector that watches fixes during manual pause and resumes on sustained
 *   movement >= 12 m away from the pause anchor
 */
class TrackingService : Service(), LocationListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var locationManager: LocationManager
    private lateinit var notificationHelper: TrackingNotificationHelper
    private lateinit var voiceCueEngine: VoiceCueEngine
    private var wakeLock: PowerManager.WakeLock? = null

    private var timerJob: Job? = null
    private var prefsJob: Job? = null
    private var currentPrefs = UserPreferences()

    private val stationaryTracker = StationaryTracker(minDurationMillis = 20_000L, maxSpeedMps = 0.5)
    private val autoResumeDetector = AutoResumeDetector(
        resumeSpeedMps = 0.5,
        minDisplacementMeters = 12.0,
        sustainedMillis = 3_000L
    )

    private var lastTickTimeMs = 0L
    private var lastCueDistanceMeters = 0.0
    private var lastBandCueText = ""
    private var lastAcceptedLocation: Location? = null
    private var lastAcceptedPointAtMillis = 0L
    private var lastStrongGpsFixTimeMillis = 0L
    private var lastFixLatitude: Double? = null
    private var lastFixLongitude: Double? = null
    private var lastFixTimeMillis = 0L
    private var pauseAnchorLatitude: Double? = null
    private var pauseAnchorLongitude: Double? = null
    private var openAutoBreakStartedAtMillis: Long? = null
    private var autoBreakClosedMillis = 0L
    private val collectedPoints = ArrayList<SimplePoint>()

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        notificationHelper = TrackingNotificationHelper(this)
        voiceCueEngine = VoiceCueEngine(this)

        val app = application as? DhadakApplication
        if (app != null) {
            prefsJob = serviceScope.launch {
                app.container.preferencesRepository.preferences.collect { prefs ->
                    currentPrefs = prefs
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val sportCode = intent.getStringExtra(EXTRA_SPORT) ?: SportType.RUN.code
                val gearId = intent.getLongExtra(EXTRA_GEAR_ID, -1L).takeIf { it > 0L }
                val routeId = intent.getLongExtra(EXTRA_ROUTE_ID, -1L).takeIf { it > 0L }
                val routeName = intent.getStringExtra(EXTRA_ROUTE_NAME)
                val routeJson = intent.getStringExtra(EXTRA_ROUTE_JSON).orEmpty()
                val routePoints = GeoMath.jsonToPoints(routeJson)
                startWorkout(SportType.fromCode(sportCode), gearId, routeId, routeName, routePoints)
            }

            ACTION_PAUSE -> pauseWorkout()
            ACTION_RESUME -> resumeWorkout()
            ACTION_STOP -> stopWorkout()
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startWorkout(
        sport: SportType,
        gearId: Long?,
        routeId: Long?,
        routeName: String?,
        routePoints: List<SimplePoint>
    ) {
        val now = System.currentTimeMillis()
        collectedPoints.clear()
        lastAcceptedLocation = null
        lastAcceptedPointAtMillis = 0L
        lastStrongGpsFixTimeMillis = 0L
        lastFixLatitude = null
        lastFixLongitude = null
        lastFixTimeMillis = 0L
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        openAutoBreakStartedAtMillis = null
        autoBreakClosedMillis = 0L
        stationaryTracker.reset()
        autoResumeDetector.reset()
        lastTickTimeMs = now
        lastCueDistanceMeters = 0.0
        lastBandCueText = ""

        // Seed the map center immediately from the freshest last-known device fix so it never shows a wrong city
        val initialLoc = findBestLastKnownLocation(locationManager)
        val initialPoint = initialLoc?.let {
            SimplePoint(
                latitude = it.latitude,
                longitude = it.longitude,
                elevation = if (it.hasAltitude()) it.altitude else 0.0,
                timestampMs = if (it.time > 0L) it.time else now,
                accuracy = if (it.hasAccuracy()) it.accuracy else 0f
            )
        }

        val initialState = LiveTrackingState(
            status = TrackingStatus.RECORDING,
            sport = sport,
            gearId = gearId,
            followRouteId = routeId,
            followRouteName = routeName,
            followRoutePoints = routePoints,
            startTimeMs = now,
            gpsAccuracyMeters = initialLoc?.takeIf { it.hasAccuracy() }?.accuracy,
            lastPoint = initialPoint
        )
        _trackingState.value = initialState

        val notification = notificationHelper.buildTrackingNotification(initialState, currentPrefs.unitSystem)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                TrackingNotificationHelper.NOTIFICATION_ID_TRACKING,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(TrackingNotificationHelper.NOTIFICATION_ID_TRACKING, notification)
        }

        acquireWakeLock()
        registerLocationUpdates()
        startTimerLoop()

        if (currentPrefs.voiceCuesEnabled) {
            voiceCueEngine.speak("${sport.label} started. Have a great workout.")
        }
        if (currentPrefs.bandAlertsEnabled) {
            val subtitle = if (!routeName.isNullOrBlank()) "Following $routeName" else "Live GPS tracking active"
            notificationHelper.postSmartBandAlert("Dhadak · ${sport.label} Started", subtitle)
        }
    }

    private fun pauseWorkout() {
        val current = _trackingState.value
        if (current.status == TrackingStatus.IDLE || current.status == TrackingStatus.PAUSED) return

        val now = System.currentTimeMillis()
        // If transitioning from auto-pause, close the auto-break timer first
        openAutoBreakStartedAtMillis?.let { started ->
            autoBreakClosedMillis += (now - started).coerceAtLeast(0L)
            openAutoBreakStartedAtMillis = null
        }

        val anchor = collectedPoints.lastOrNull() ?: current.lastPoint
        pauseAnchorLatitude = anchor?.latitude
        pauseAnchorLongitude = anchor?.longitude
        autoResumeDetector.reset()
        stationaryTracker.markBreakOpenManually()

        val addedBreak = if (anchor != null && collectedPoints.lastOrNull()?.isPausedSegment != true) {
            collectedPoints.add(anchor.copy(isPausedSegment = true, timestampMs = now))
            1
        } else 0

        _trackingState.update {
            it.copy(
                status = TrackingStatus.PAUSED,
                currentSpeedMps = 0.0,
                breakCount = it.breakCount + addedBreak,
                autoBreakMillis = autoBreakClosedMillis,
                trackPoints = collectedPoints.toList()
            )
        }
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Workout paused.")
    }

    private fun resumeWorkout(autoResumed: Boolean = false) {
        val current = _trackingState.value
        if (current.status != TrackingStatus.PAUSED && current.status != TrackingStatus.AUTO_PAUSED) return
        val now = System.currentTimeMillis()
        openAutoBreakStartedAtMillis?.let { started ->
            autoBreakClosedMillis += (now - started).coerceAtLeast(0L)
            openAutoBreakStartedAtMillis = null
        }
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        autoResumeDetector.reset()
        stationaryTracker.reset()
        lastTickTimeMs = now
        _trackingState.update {
            it.copy(
                status = TrackingStatus.RECORDING,
                autoBreakMillis = autoBreakClosedMillis
            )
        }
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) {
            voiceCueEngine.speak(if (autoResumed) "Movement detected. Workout resumed." else "Workout resumed.")
        }
    }

    private fun stopWorkout() {
        timerJob?.cancel()
        runCatching { locationManager.removeUpdates(this) }
        releaseWakeLock()
        stationaryTracker.reset()
        autoResumeDetector.reset()
        _trackingState.update {
            it.copy(status = TrackingStatus.IDLE, currentSpeedMps = 0.0, trackPoints = collectedPoints.toList())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var tickCount = 0
            while (true) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val delta = (now - lastTickTimeMs).coerceIn(0L, 5000L)
                lastTickTimeMs = now

                _trackingState.update { st ->
                    if (st.status == TrackingStatus.IDLE) return@update st
                    val isMoving = st.status == TrackingStatus.RECORDING
                    val openBreakMs = openAutoBreakStartedAtMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L
                    st.copy(
                        elapsedMillis = st.elapsedMillis + delta,
                        movingMillis = if (isMoving) st.movingMillis + delta else st.movingMillis,
                        autoBreakMillis = autoBreakClosedMillis + openBreakMs
                    )
                }

                tickCount++
                if (tickCount % 3 == 0 && _trackingState.value.status != TrackingStatus.IDLE) {
                    notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerLocationUpdates() {
        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    this,
                    Looper.getMainLooper()
                )
            }
            // Native OS Fused provider on Android 12+ (no Google Play Services required)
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
                    mainExecutor,
                    this
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    3000L,
                    0f,
                    this,
                    Looper.getMainLooper()
                )
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        val state = _trackingState.value
        if (state.status == TrackingStatus.IDLE) return

        val atMillis = if (location.time > 0L) location.time else System.currentTimeMillis()
        val isNetworkProvider = location.provider == LocationManager.NETWORK_PROVIDER

        // Once satellite GPS is locked (<= 20 m), ignore coarse network fixes unless GPS goes silent > 15 s
        if (isNetworkProvider && lastStrongGpsFixTimeMillis > 0L && (atMillis - lastStrongGpsFixTimeMillis) < 15_000L) {
            return
        }

        // Ruta adaptive accuracy gate: discard fixes worse than preferred threshold (default 25 m),
        // unless nothing was accepted for > 15 s (indoors / urban canyon) — then widen to 65 m.
        val isFallbackWindow = lastAcceptedPointAtMillis > 0L && (atMillis - lastAcceptedPointAtMillis) > 15_000L
        val maxAccuracy = if (isFallbackWindow) maxOf(currentPrefs.minGpsAccuracyMeters, 65f) else currentPrefs.minGpsAccuracyMeters
        val accuracy = if (location.hasAccuracy()) location.accuracy else 0f
        val accuracyOk = !location.hasAccuracy() || accuracy <= maxAccuracy

        if (!isNetworkProvider && location.hasAccuracy() && accuracy <= 20f) {
            lastStrongGpsFixTimeMillis = atMillis
        }

        _trackingState.update {
            it.copy(
                gpsAccuracyMeters = if (location.hasAccuracy()) accuracy else null,
                isGpsLocked = accuracyOk,
                isGpsFallbackAccuracy = accuracyOk && isFallbackWindow && accuracy > currentPrefs.minGpsAccuracyMeters
            )
        }
        if (!accuracyOk) return

        val inferredSpeed = computeSpeedMps(location, atMillis)
        lastFixLatitude = location.latitude
        lastFixLongitude = location.longitude
        lastFixTimeMillis = atMillis

        // Ruta AutoResumeDetector: while manually paused, keep watching fixes and auto-resume
        // only when speed AND displacement >= 12 m from pause anchor hold for 3 s.
        if (state.status == TrackingStatus.PAUSED) {
            handlePausedFix(location, inferredSpeed, atMillis)
            return
        }

        // Ruta Pacer-style StationaryTracker runs on every usable fix before the jitter filter.
        if (currentPrefs.autoPauseEnabled) {
            when (stationaryTracker.onSpeed(inferredSpeed, atMillis)) {
                StationaryTracker.Event.BreakStarted -> {
                    openAutoBreakStartedAtMillis = stationaryTracker.stationarySinceMillis ?: atMillis
                    collectedPoints.add(
                        SimplePoint(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            elevation = if (location.hasAltitude()) location.altitude else (collectedPoints.lastOrNull()?.elevation ?: 0.0),
                            timestampMs = openAutoBreakStartedAtMillis ?: atMillis,
                            accuracy = accuracy,
                            speedMps = 0.0,
                            isPausedSegment = true
                        )
                    )
                    _trackingState.update {
                        it.copy(
                            status = TrackingStatus.AUTO_PAUSED,
                            currentSpeedMps = 0.0,
                            breakCount = it.breakCount + 1,
                            trackPoints = collectedPoints.toList()
                        )
                    }
                    notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
                    if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Auto paused.")
                    if (currentPrefs.bandAlertsEnabled) {
                        notificationHelper.postSmartBandAlert("Dhadak · Auto-Paused", "Stopped moving — break marker dropped")
                    }
                }

                StationaryTracker.Event.BreakEnded -> {
                    openAutoBreakStartedAtMillis?.let { started ->
                        autoBreakClosedMillis += (atMillis - started).coerceAtLeast(0L)
                        openAutoBreakStartedAtMillis = null
                    }
                    _trackingState.update {
                        it.copy(
                            status = TrackingStatus.RECORDING,
                            autoBreakMillis = autoBreakClosedMillis
                        )
                    }
                    notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
                    if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Resumed.")
                }

                StationaryTracker.Event.None -> Unit
            }
        }

        if (_trackingState.value.status != TrackingStatus.RECORDING) return

        val prevLoc = lastAcceptedLocation
        val distDelta = if (prevLoc != null) {
            GeoMath.haversineMeters(prevLoc.latitude, prevLoc.longitude, location.latitude, location.longitude)
        } else 0.0

        // Skip sub-1.5 m jitter so the route doesn't fuzz while standing still.
        if (prevLoc != null && distDelta < 1.5) return

        // Ruta speed-based teleport rejection (tuned per sport to reject indoor/network jumps
        // while keeping sprints and fast cycling descents intact).
        val dtSeconds = if (lastAcceptedPointAtMillis > 0L) (atMillis - lastAcceptedPointAtMillis) / 1000.0 else 0.0
        val maxRealisticSpeedMps = when (_trackingState.value.sport) {
            SportType.RIDE -> 30.0
            SportType.RUN -> 12.0
            SportType.WALK, SportType.HIKE -> 8.0
        }
        if (prevLoc != null && dtSeconds >= 1.0 && distDelta / dtSeconds > maxRealisticSpeedMps) return

        val point = SimplePoint(
            latitude = location.latitude,
            longitude = location.longitude,
            elevation = if (location.hasAltitude()) location.altitude else (collectedPoints.lastOrNull()?.elevation ?: 0.0),
            timestampMs = atMillis,
            accuracy = accuracy,
            speedMps = inferredSpeed
        )
        collectedPoints.add(point)
        lastAcceptedLocation = location
        lastAcceptedPointAtMillis = atMillis

        val newDistance = _trackingState.value.distanceMeters + distDelta
        val (gain, loss) = GeoMath.computeElevationStats(collectedPoints)

        // Route turn cue calculation
        val cuePair = if (_trackingState.value.followRoutePoints.size >= 3) {
            WorkoutAnalyzer.computeRouteCue(point, _trackingState.value.followRoutePoints)
        } else null

        _trackingState.update { st ->
            st.copy(
                distanceMeters = newDistance,
                elevationGainMeters = gain,
                elevationLossMeters = loss,
                currentSpeedMps = inferredSpeed,
                maxSpeedMps = maxOf(st.maxSpeedMps, inferredSpeed),
                lastPoint = point,
                trackPoints = collectedPoints.toList(),
                nextCueText = cuePair?.first,
                distanceToRouteMeters = cuePair?.second
            )
        }

        // Smart-band turn/waypoint alert when cue meaningfully changes
        val cueText = cuePair?.first
        if (currentPrefs.bandAlertsEnabled && !cueText.isNullOrBlank() && cueText != lastBandCueText && cueText != "Stay on route") {
            lastBandCueText = cueText
            notificationHelper.postSmartBandAlert("Dhadak Route Cue", cueText)
            if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak(cueText)
        }

        // Interval voice cue & smart-band split alert
        val intervalMeters = currentPrefs.voiceCueIntervalKm * 1000.0
        if (intervalMeters >= 200.0 && newDistance - lastCueDistanceMeters >= intervalMeters) {
            lastCueDistanceMeters = newDistance - (newDistance % intervalMeters)
            val units = currentPrefs.unitSystem
            val distText = Formatters.formatDistance(newDistance, units, decimals = if (units == UnitSystem.METRIC) 1 else 2)
            val durText = Formatters.formatDuration(_trackingState.value.movingMillis)
            val paceText = Formatters.formatPaceOrSpeed(_trackingState.value.averageSpeedMps, _trackingState.value.sport, units)

            if (currentPrefs.voiceCuesEnabled) {
                voiceCueEngine.speak("Distance $distText. Time $durText. Average $paceText.")
            }
            if (currentPrefs.bandAlertsEnabled) {
                notificationHelper.postSmartBandAlert(
                    "Split · $distText",
                    "Time $durText · Avg $paceText"
                )
            }
        }
    }

    private fun handlePausedFix(location: Location, speedMps: Double, atMillis: Long) {
        val anchorLat = pauseAnchorLatitude ?: location.latitude.also { pauseAnchorLatitude = it }
        val anchorLon = pauseAnchorLongitude ?: location.longitude.also { pauseAnchorLongitude = it }
        val displacement = GeoMath.haversineMeters(anchorLat, anchorLon, location.latitude, location.longitude)
        if (autoResumeDetector.onSample(speedMps, displacement, atMillis)) {
            resumeWorkout(autoResumed = true)
        }
    }

    private fun computeSpeedMps(location: Location, atMillis: Long): Double {
        if (location.hasSpeed() && location.speed > 0f) return location.speed.toDouble()
        val prevLat = lastFixLatitude ?: return 0.0
        val prevLon = lastFixLongitude ?: return 0.0
        val dtSec = (atMillis - lastFixTimeMillis) / 1000.0
        if (dtSec <= 0.5) return 0.0
        return GeoMath.haversineMeters(prevLat, prevLon, location.latitude, location.longitude) / dtSec
    }

    @Deprecated("Deprecated in Android API 29")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Dhadak::TrackingWakeLock").apply {
                acquire(4 * 60 * 60 * 1000L) // max 4h safety cap
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        timerJob?.cancel()
        prefsJob?.cancel()
        serviceScope.cancel()
        runCatching { locationManager.removeUpdates(this) }
        voiceCueEngine.shutdown()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.action.START_TRACKING"
        const val ACTION_PAUSE = "com.example.action.PAUSE_TRACKING"
        const val ACTION_RESUME = "com.example.action.RESUME_TRACKING"
        const val ACTION_STOP = "com.example.action.STOP_TRACKING"

        const val EXTRA_SPORT = "extra_sport"
        const val EXTRA_GEAR_ID = "extra_gear_id"
        const val EXTRA_ROUTE_ID = "extra_route_id"
        const val EXTRA_ROUTE_NAME = "extra_route_name"
        const val EXTRA_ROUTE_JSON = "extra_route_json"

        private val _trackingState = MutableStateFlow(LiveTrackingState())
        val trackingState: StateFlow<LiveTrackingState> = _trackingState.asStateFlow()

        fun resetState() {
            _trackingState.value = LiveTrackingState()
        }

        /**
         * Official Android location quality comparator: favors fresh accurate GPS fixes
         * over newer coarse network/cell fixes so a 1500 m tower fix never beats an 8 m GPS lock.
         */
        fun isBetterLocation(candidate: Location, currentBest: Location?): Boolean {
            if (currentBest == null) return true
            val twoMinutesMs = 120_000L
            val timeDelta = candidate.time - currentBest.time
            val isSignificantlyNewer = timeDelta > twoMinutesMs
            val isSignificantlyOlder = timeDelta < -twoMinutesMs
            val isNewer = timeDelta > 0

            if (isSignificantlyNewer) return true
            if (isSignificantlyOlder) return false

            val candidateAcc = if (candidate.hasAccuracy()) candidate.accuracy else 9999f
            val bestAcc = if (currentBest.hasAccuracy()) currentBest.accuracy else 9999f
            val accuracyDelta = (candidateAcc - bestAcc).toInt()
            val isLessAccurate = accuracyDelta > 0
            val isMoreAccurate = accuracyDelta < 0
            val isSignificantlyLessAccurate = accuracyDelta > 80
            val isFromSameProvider = candidate.provider == currentBest.provider

            return when {
                isMoreAccurate -> true
                isNewer && !isLessAccurate -> true
                isNewer && !isSignificantlyLessAccurate && isFromSameProvider -> true
                else -> false
            }
        }

        @SuppressLint("MissingPermission")
        fun findBestLastKnownLocation(locationManager: LocationManager): Location? {
            val providers = buildList {
                add(LocationManager.GPS_PROVIDER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }
            var best: Location? = null
            for (provider in providers) {
                val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() ?: continue
                if (isBetterLocation(loc, best)) best = loc
            }
            return best
        }

        fun start(
            context: Context,
            sport: SportType,
            gearId: Long? = null,
            routeId: Long? = null,
            routeName: String? = null,
            routePointsJson: String = ""
        ) {
            val intent = Intent(context, TrackingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SPORT, sport.code)
                if (gearId != null) putExtra(EXTRA_GEAR_ID, gearId)
                if (routeId != null) putExtra(EXTRA_ROUTE_ID, routeId)
                if (!routeName.isNullOrBlank()) putExtra(EXTRA_ROUTE_NAME, routeName)
                putExtra(EXTRA_ROUTE_JSON, routePointsJson)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pause(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).apply { action = ACTION_PAUSE })
        }

        fun resume(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).apply { action = ACTION_RESUME })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).apply { action = ACTION_STOP })
        }
    }
}
