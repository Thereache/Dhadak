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
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.DhadakApplication
import com.example.data.db.ActiveSessionEntity
import com.example.data.db.ActiveTrackPointEntity
import com.example.data.logging.LocalErrorLogger
import com.example.data.prefs.UnitSystem
import com.example.data.prefs.UserPreferences
import com.example.domain.model.LiveTrackingState
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.model.TrackingStatus
import com.example.domain.util.AutoResumeDetector
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.domain.util.OffRouteDetector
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Foreground GPS tracking service:
 * - Adaptive accuracy gate (user threshold default 25 m; relaxes to 65 m after 15 s without a fix)
 * - Speed-based teleport rejection tuned per sport
 * - StationaryTracker break detection with amber map markers
 * - AutoResumeDetector that watches fixes during manual pause and resumes on sustained
 *   movement >= 12 m away from the pause anchor
 * - Monotonic elapsedRealtime() timer deltas so NTP clock jumps never skew durations
 */
class TrackingService : Service(), LocationListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var locationManager: LocationManager
    private lateinit var notificationHelper: TrackingNotificationHelper
    private lateinit var voiceCueEngine: VoiceCueEngine
    private var wakeLock: PowerManager.WakeLock? = null

    private var timerJob: Job? = null
    private var prefsJob: Job? = null
    private var routeLoadJob: Job? = null
    private var currentPrefs = UserPreferences()
    private var prefsInitialized = false

    private val stationaryTracker = StationaryTracker(minDurationMillis = 20_000L, maxSpeedMps = 0.5)
    private val autoResumeDetector = AutoResumeDetector(
        resumeSpeedMps = 0.5,
        minDisplacementMeters = 12.0,
        sustainedMillis = 3_000L
    )
    private val offRouteDetector = OffRouteDetector(
        baseThresholdMeters = 40.0,
        sustainedMillis = 10_000L,
        returnHysteresisMeters = 10.0,
        goodAccuracyCutoffMeters = 15f
    )

    private var lastTickElapsedMs = 0L
    private var lastCueDistanceMeters = 0.0
    private var lastBandCueText = ""
    private var followRouteProgressIdx = 0
    private var lastAcceptedLocation: Location? = null
    private var lastAcceptedPointAtMillis = 0L
    private var lastStrongGpsFixTimeMillis = 0L
    private var lastFixLatitude: Double? = null
    private var lastFixLongitude: Double? = null
    private var lastFixTimeMillis = 0L
    private var pauseAnchorLatitude: Double? = null
    private var pauseAnchorLongitude: Double? = null
    private var openAutoBreakStartedElapsedMs: Long? = null
    private var autoBreakClosedMillis = 0L
    private val collectedPoints = ArrayList<SimplePoint>()
    private val elevationTracker = IncrementalElevationTracker(thresholdMeters = 2.0)
    private var sessionPersistBuffer = PersistBatchBuffer()
    private var nextPersistSeqIndex = 0
    private var lastPersistWallMs = 0L
    private var isPersistingSession = false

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
                    prefsInitialized = true
                    if (!prefs.offRouteAlertsEnabled) {
                        offRouteDetector.reset()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (_trackingState.value.status == TrackingStatus.IDLE) stopSelf()
            return START_NOT_STICKY
        }
        when (intent.action) {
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
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startWorkout(
        sport: SportType,
        gearId: Long?,
        routeId: Long?,
        routeName: String?,
        routePoints: List<SimplePoint>
    ) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        runCatching { locationManager.removeUpdates(this) }
        collectedPoints.clear()
        elevationTracker.reset()
        sessionPersistBuffer = PersistBatchBuffer()
        nextPersistSeqIndex = 0
        lastPersistWallMs = nowWall
        isPersistingSession = true
        lastAcceptedLocation = null
        lastAcceptedPointAtMillis = 0L
        lastStrongGpsFixTimeMillis = 0L
        lastFixLatitude = null
        lastFixLongitude = null
        lastFixTimeMillis = 0L
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        openAutoBreakStartedElapsedMs = null
        autoBreakClosedMillis = 0L
        followRouteProgressIdx = 0
        stationaryTracker.reset()
        autoResumeDetector.reset()
        offRouteDetector.reset()
        lastTickElapsedMs = nowElapsed
        lastCueDistanceMeters = 0.0
        lastBandCueText = ""

        // Seed the map center immediately from the freshest last-known device fix so it never shows a wrong city
        val initialLoc = findBestLastKnownLocation(locationManager)
        val initialPoint = initialLoc?.let {
            SimplePoint(
                latitude = it.latitude,
                longitude = it.longitude,
                elevation = if (it.hasAltitude()) it.altitude else 0.0,
                timestampMs = if (it.time > 0L) it.time else nowWall,
                accuracy = if (it.hasAccuracy()) it.accuracy else 0f,
                speedMps = if (it.hasSpeed()) it.speed.toDouble() else 0.0,
                bearingDegrees = if (it.hasBearing()) it.bearing else null
            )
        }

        val initialState = LiveTrackingState(
            status = TrackingStatus.RECORDING,
            sport = sport,
            gearId = gearId,
            followRouteId = routeId,
            followRouteName = routeName,
            followRoutePoints = routePoints,
            startTimeMs = nowWall,
            gpsAccuracyMeters = initialLoc?.takeIf { it.hasAccuracy() }?.accuracy,
            lastPoint = initialPoint
        )
        _trackingState.value = initialState
        enqueueSessionStart(snapshotSession(initialState, nowWall))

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

        routeLoadJob?.cancel()
        if (routePoints.isEmpty() && routeId != null) {
            val generation = activeSessionGeneration.get()
            val repo = (application as? DhadakApplication)?.container?.repository
            if (repo != null) {
                routeLoadJob = serviceScope.launch {
                    val loaded = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        runCatching { repo.getRouteById(routeId) }.getOrNull()?.let { route ->
                            route.name to GeoMath.jsonToPoints(route.pointsJson)
                        }
                    } ?: return@launch
                    if (activeSessionGeneration.get() == generation && _trackingState.value.status != TrackingStatus.IDLE) {
                        _trackingState.update { st ->
                            st.copy(
                                followRouteName = st.followRouteName ?: loaded.first,
                                followRoutePoints = loaded.second
                            )
                        }
                    }
                }
            }
        }

        val emitStartupAlerts = { prefs: UserPreferences ->
            if (prefs.voiceCuesEnabled) {
                voiceCueEngine.speak("${sport.label} started. Have a great workout.", urgent = true)
            }
            if (prefs.bandAlertsEnabled) {
                val subtitle = if (!routeName.isNullOrBlank()) "Following $routeName" else "Live GPS tracking active"
                notificationHelper.postSmartBandAlert("Dhadak · ${sport.label} Started", subtitle)
            }
        }
        val app = application as? DhadakApplication
        if (prefsInitialized || app == null) {
            emitStartupAlerts(currentPrefs)
        } else {
            val generation = activeSessionGeneration.get()
            serviceScope.launch {
                val prefs = runCatching {
                    app.container.preferencesRepository.preferences.first()
                }.getOrDefault(currentPrefs)
                currentPrefs = prefs
                prefsInitialized = true
                if (activeSessionGeneration.get() == generation && _trackingState.value.status != TrackingStatus.IDLE) {
                    emitStartupAlerts(prefs)
                }
            }
        }
    }

    private fun pauseWorkout() {
        val current = _trackingState.value
        if (current.status == TrackingStatus.IDLE || current.status == TrackingStatus.PAUSED) return
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        openAutoBreakStartedElapsedMs?.let { started ->
            autoBreakClosedMillis += (nowElapsed - started).coerceAtLeast(0L)
            openAutoBreakStartedElapsedMs = null
        }

        val anchor = collectedPoints.lastOrNull() ?: current.lastPoint
        pauseAnchorLatitude = anchor?.latitude
        pauseAnchorLongitude = anchor?.longitude
        // Clear previous fix so resuming at a different spot does not add the paused gap to distanceMeters.
        lastAcceptedLocation = null
        lastAcceptedPointAtMillis = 0L
        autoResumeDetector.reset()
        stationaryTracker.markBreakOpenManually()
        offRouteDetector.onPaused()

        val addedBreak = if (anchor != null && collectedPoints.lastOrNull()?.isPausedSegment != true) {
            val breakPt = anchor.copy(isPausedSegment = true, timestampMs = nowWall)
            collectedPoints.add(breakPt)
            elevationTracker.addElevation(breakPt.elevation)
            queuePointForPersist(breakPt)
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
        flushPersistBatch(force = true)
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Workout paused.", urgent = true)
    }

    private fun resumeWorkout(autoResumed: Boolean = false) {
        val current = _trackingState.value
        if (current.status != TrackingStatus.PAUSED && current.status != TrackingStatus.AUTO_PAUSED) return
        val nowElapsed = SystemClock.elapsedRealtime()
        openAutoBreakStartedElapsedMs?.let { started ->
            autoBreakClosedMillis += (nowElapsed - started).coerceAtLeast(0L)
            openAutoBreakStartedElapsedMs = null
        }
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        lastAcceptedLocation = null
        lastAcceptedPointAtMillis = 0L
        autoResumeDetector.reset()
        stationaryTracker.reset()
        lastTickElapsedMs = nowElapsed
        _trackingState.update {
            it.copy(
                status = TrackingStatus.RECORDING,
                autoBreakMillis = autoBreakClosedMillis
            )
        }
        flushPersistBatch(force = true)
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) {
            voiceCueEngine.speak(
                if (autoResumed) "Movement detected. Workout resumed." else "Workout resumed.",
                urgent = true
            )
        }
    }

    private fun stopWorkout() {
        timerJob?.cancel()
        routeLoadJob?.cancel()
        runCatching { locationManager.removeUpdates(this) }
        releaseWakeLock()
        stationaryTracker.reset()
        autoResumeDetector.reset()
        offRouteDetector.reset()
        elevationTracker.reset()
        val snapshotBeforeIdle = _trackingState.value
        if (isPersistingSession && snapshotBeforeIdle.status != TrackingStatus.IDLE) {
            flushPersistBatch(force = true, overrideStatus = TrackingStatus.PAUSED)
            isPersistingSession = false
        }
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
                val nowElapsed = SystemClock.elapsedRealtime()
                val delta = (nowElapsed - lastTickElapsedMs).coerceAtLeast(0L)
                lastTickElapsedMs = nowElapsed
                _trackingState.update { st ->
                    if (st.status == TrackingStatus.IDLE) return@update st
                    val isMoving = st.status == TrackingStatus.RECORDING
                    val openBreakMs = openAutoBreakStartedElapsedMs?.let { (nowElapsed - it).coerceAtLeast(0L) } ?: 0L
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
                if (tickCount % 10 == 0 && _trackingState.value.status != TrackingStatus.IDLE) {
                    flushPersistBatch(force = false)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerLocationUpdates() {
        runCatching {
            val hasGps = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
            if (hasGps) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    this,
                    Looper.getMainLooper()
                )
            }
            // Use a single primary provider when GPS is enabled to avoid ping-pong jumps
            // between satellite coordinates and fused Wi-Fi/cell estimates while standing still.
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
                    mainExecutor,
                    this
                )
            }
            if (!hasGps && !hasFused && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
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
        val nowElapsed = SystemClock.elapsedRealtime()
        val isNetworkProvider = location.provider == LocationManager.NETWORK_PROVIDER

        // Drop stale/out-of-order fixes arriving from a secondary provider so they never
        // compute dt <= 0 and feed a spurious 0.0 m/s into StationaryTracker.
        if (lastFixTimeMillis > 0L && atMillis < lastFixTimeMillis) {
            return
        }

        // Once satellite GPS is locked (<= 20 m), ignore coarse network fixes unless GPS goes silent > 15 s
        if (isNetworkProvider && lastStrongGpsFixTimeMillis > 0L && (atMillis - lastStrongGpsFixTimeMillis) < 15_000L) {
            return
        }

        // Adaptive accuracy gate: discard fixes worse than preferred threshold (default 25 m),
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

        // While manually paused, watch fixes and auto-resume only when speed AND displacement
        // >= 12 m from pause anchor hold for 3 s.
        if (state.status == TrackingStatus.PAUSED) {
            handlePausedFix(location, inferredSpeed, nowElapsed)
            return
        }

        // StationaryTracker runs on every usable fix before the jitter filter.
        if (currentPrefs.autoPauseEnabled) {
            when (stationaryTracker.onSpeed(inferredSpeed, nowElapsed)) {
                StationaryTracker.Event.BreakStarted -> {
                    openAutoBreakStartedElapsedMs = stationaryTracker.stationarySinceMillis ?: nowElapsed
                    lastAcceptedLocation = null
                    lastAcceptedPointAtMillis = 0L
                    val breakPt = SimplePoint(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        elevation = if (location.hasAltitude()) location.altitude else (collectedPoints.lastOrNull()?.elevation ?: 0.0),
                        timestampMs = atMillis,
                        accuracy = accuracy,
                        speedMps = 0.0,
                        isPausedSegment = true
                    )
                    collectedPoints.add(breakPt)
                    elevationTracker.addElevation(breakPt.elevation)
                    queuePointForPersist(breakPt)
                    _trackingState.update {
                        it.copy(
                            status = TrackingStatus.AUTO_PAUSED,
                            currentSpeedMps = 0.0,
                            breakCount = it.breakCount + 1,
                            trackPoints = collectedPoints.toList()
                        )
                    }
                    flushPersistBatch(force = true)
                    notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
                    if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Auto paused.", urgent = true)
                    if (currentPrefs.bandAlertsEnabled) {
                        notificationHelper.postSmartBandAlert("Dhadak · Auto-Paused", "Stopped moving — break marker dropped")
                    }
                    offRouteDetector.onPaused()
                }
                StationaryTracker.Event.BreakEnded -> {
                    openAutoBreakStartedElapsedMs?.let { started ->
                        autoBreakClosedMillis += (nowElapsed - started).coerceAtLeast(0L)
                        openAutoBreakStartedElapsedMs = null
                    }
                    lastAcceptedLocation = null
                    lastAcceptedPointAtMillis = 0L
                    _trackingState.update {
                        it.copy(
                            status = TrackingStatus.RECORDING,
                            autoBreakMillis = autoBreakClosedMillis
                        )
                    }
                    notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
                    if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Resumed.", urgent = true)
                }
                StationaryTracker.Event.None -> Unit
            }
        }

        if (_trackingState.value.status != TrackingStatus.RECORDING) return

        val prevLoc = lastAcceptedLocation
        val distDelta = if (prevLoc != null) {
            GeoMath.haversineMeters(prevLoc.latitude, prevLoc.longitude, location.latitude, location.longitude)
        } else 0.0

        val hasReliableMotion = location.hasSpeed() &&
            location.speed >= 0.8f &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                !location.hasSpeedAccuracy() ||
                location.speed > location.speedAccuracyMetersPerSecond)

        // Stationary deadband: hold position & zero speed when fixes merely wander inside
        // the GPS error circle while the user is not actually moving.
        val accuracyD = accuracy.toDouble().coerceAtLeast(0.0)
        if (prevLoc != null && !hasReliableMotion) {
            val holdRadiusMeters = if (inferredSpeed < 0.45) {
                maxOf(5.0, minOf(accuracyD * 0.75, 15.0))
            } else {
                maxOf(4.0, minOf(accuracyD * 0.55, 10.0))
            }
            if (distDelta < holdRadiusMeters) {
                if (_trackingState.value.currentSpeedMps != 0.0 && inferredSpeed < 0.45) {
                    _trackingState.update { it.copy(currentSpeedMps = 0.0) }
                }
                evaluateOffRoute(if (location.hasAccuracy()) accuracy else null, nowElapsed)
                return
            }
        }

        // Minimum step gate even when moving to prevent micro-zigzag inflation.
        val minStepMeters = if (hasReliableMotion) 3.0 else 4.0
        if (prevLoc != null && distDelta < minStepMeters) {
            evaluateOffRoute(if (location.hasAccuracy()) accuracy else null, nowElapsed)
            return
        }

        // Speed-based teleport rejection (tuned per sport to reject indoor/network jumps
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
            speedMps = inferredSpeed,
            bearingDegrees = if (location.hasBearing()) location.bearing else null
        )
        collectedPoints.add(point)
        queuePointForPersist(point)
        lastAcceptedLocation = location
        lastAcceptedPointAtMillis = atMillis

        val newDistance = _trackingState.value.distanceMeters + distDelta
        val (gain, loss) = elevationTracker.addElevation(point.elevation)

        // Route turn cue calculation with monotonic progress index (only advance while on-route
        // so brief detours on loops/out-and-backs never lock onto the return leg).
        val cueTriple = if (_trackingState.value.followRoutePoints.size >= 3) {
            WorkoutAnalyzer.computeRouteCueWithIndex(point, _trackingState.value.followRoutePoints, followRouteProgressIdx)
        } else null
        if (cueTriple != null && cueTriple.second <= 120.0 && cueTriple.third >= followRouteProgressIdx) {
            followRouteProgressIdx = cueTriple.third
        }

        _trackingState.update { st ->
            st.copy(
                distanceMeters = newDistance,
                elevationGainMeters = gain,
                elevationLossMeters = loss,
                currentSpeedMps = inferredSpeed,
                maxSpeedMps = maxOf(st.maxSpeedMps, inferredSpeed),
                lastPoint = point,
                trackPoints = collectedPoints.toList(),
                nextCueText = cueTriple?.first,
                distanceToRouteMeters = cueTriple?.second
            )
        }
        evaluateOffRoute(if (location.hasAccuracy()) accuracy else null, nowElapsed)
        if (sessionPersistBuffer.unsentCount() >= PERSIST_POINT_BATCH_SIZE) {
            flushPersistBatch(force = false)
        }

        // Smart-band turn/waypoint alert when cue meaningfully changes
        val cueText = cueTriple?.first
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

    private fun handlePausedFix(location: Location, speedMps: Double, atElapsedMs: Long) {
        val anchorLat = pauseAnchorLatitude ?: location.latitude.also { pauseAnchorLatitude = it }
        val anchorLon = pauseAnchorLongitude ?: location.longitude.also { pauseAnchorLongitude = it }
        val displacement = GeoMath.haversineMeters(anchorLat, anchorLon, location.latitude, location.longitude)
        if (autoResumeDetector.onSample(speedMps, displacement, atElapsedMs)) {
            resumeWorkout(autoResumed = true)
        }
    }

    private fun evaluateOffRoute(gpsAccuracyMeters: Float?, nowElapsedMs: Long) {
        val state = _trackingState.value
        if (state.followRoutePoints.size < 3) return
        val event = offRouteDetector.onSample(
            distanceToRouteMeters = state.distanceToRouteMeters,
            gpsAccuracyMeters = gpsAccuracyMeters,
            atMillis = nowElapsedMs,
            enabled = currentPrefs.offRouteAlertsEnabled,
            isPaused = state.status != TrackingStatus.RECORDING
        )
        when (event) {
            is OffRouteDetector.Event.OffRoute -> {
                val units = currentPrefs.unitSystem
                val distLabel = if (units == UnitSystem.IMPERIAL) {
                    val feet = (event.distanceMeters * 3.28084).toInt()
                    "$feet feet" to "$feet ft"
                } else {
                    val meters = event.distanceMeters.toInt()
                    "$meters meters" to "$meters m"
                }
                vibratePattern(longArrayOf(0L, 250L, 120L, 250L))
                if (currentPrefs.voiceCuesEnabled) {
                    voiceCueEngine.speak("Off route. ${distLabel.first} from route.", urgent = true)
                }
                if (currentPrefs.bandAlertsEnabled) {
                    notificationHelper.postSmartBandAlert("Off Route", "${distLabel.second} from route")
                }
            }
            is OffRouteDetector.Event.BackOnRoute -> {
                vibratePattern(longArrayOf(0L, 200L))
                if (currentPrefs.voiceCuesEnabled) {
                    voiceCueEngine.speak("Back on route.", urgent = true)
                }
                if (currentPrefs.bandAlertsEnabled) {
                    notificationHelper.postSmartBandAlert("Back on Route", "Resuming route guidance")
                }
            }
            OffRouteDetector.Event.None -> Unit
        }
    }

    private fun vibratePattern(pattern: LongArray) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() != true) return@runCatching
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        }
    }

    private fun computeSpeedMps(location: Location, atMillis: Long): Double {
        if (location.hasSpeed()) {
            val s = location.speed
            if (s < 0.45f) return 0.0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                location.hasSpeedAccuracy() &&
                s <= location.speedAccuracyMetersPerSecond
            ) {
                return 0.0
            }
            return s.toDouble()
        }
        val prevLat = lastFixLatitude ?: return 0.0
        val prevLon = lastFixLongitude ?: return 0.0
        val dtSec = (atMillis - lastFixTimeMillis) / 1000.0
        if (dtSec <= 0.5) return 0.0
        val dist = GeoMath.haversineMeters(prevLat, prevLon, location.latitude, location.longitude)
        val accuracyD = if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0
        // Ignore position-delta speed inside the GPS error circle so standing bounce never looks like running.
        if (dist < maxOf(4.0, minOf(accuracyD * 0.65, 14.0))) return 0.0
        return dist / dtSec
    }

    @Deprecated("Deprecated in Android API 29")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) {
        if (_trackingState.value.status != TrackingStatus.IDLE) {
            runCatching { locationManager.removeUpdates(this) }
            registerLocationUpdates()
        }
    }
    override fun onProviderDisabled(provider: String) {
        if (_trackingState.value.status != TrackingStatus.IDLE) {
            runCatching { locationManager.removeUpdates(this) }
            registerLocationUpdates()
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Dhadak::TrackingWakeLock").apply {
                acquire(12 * 60 * 60 * 1000L) // 12h safety cap for endurance rides/hikes
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun queuePointForPersist(point: SimplePoint) {
        sessionPersistBuffer.enqueue(
            ActiveTrackPointEntity(
                sessionId = ACTIVE_SESSION_ID,
                seqIndex = nextPersistSeqIndex++,
                latitude = point.latitude,
                longitude = point.longitude,
                elevation = point.elevation,
                timestampMs = point.timestampMs,
                accuracy = point.accuracy,
                speedMps = point.speedMps,
                isPausedSegment = point.isPausedSegment
            )
        )
    }

    private fun snapshotSession(
        state: LiveTrackingState,
        nowWall: Long,
        overrideStatus: TrackingStatus? = null
    ): ActiveSessionEntity {
        val status = overrideStatus ?: state.status
        return ActiveSessionEntity(
            id = ACTIVE_SESSION_ID,
            sportCode = state.sport.code,
            gearId = state.gearId,
            followRouteId = state.followRouteId,
            followRouteName = state.followRouteName,
            startTimeMs = if (state.startTimeMs > 0L) state.startTimeMs else nowWall,
            lastUpdatedAtMs = nowWall,
            elapsedMillis = state.elapsedMillis,
            movingMillis = state.movingMillis,
            autoBreakMillis = state.autoBreakMillis,
            breakCount = state.breakCount,
            distanceMeters = state.distanceMeters,
            elevationGainMeters = state.elevationGainMeters,
            elevationLossMeters = state.elevationLossMeters,
            maxSpeedMps = state.maxSpeedMps,
            statusCode = status.name
        )
    }

    private fun enqueueSessionStart(session: ActiveSessionEntity) {
        val repo = (application as? DhadakApplication)?.container?.repository ?: return
        val generation = activeSessionGeneration.incrementAndGet()
        ioPersistScope.launch {
            persistMutex.withLock {
                if (activeSessionGeneration.get() == generation) {
                    runCatching { repo.startNewActiveSession(session) }
                        .onFailure { err ->
                            LocalErrorLogger.error(
                                tag = "TrackingPersist",
                                message = "Failed to start active session (status=${session.statusCode}, error=${err::class.java.simpleName})"
                            )
                        }
                }
            }
        }
    }

    private fun flushPersistBatch(force: Boolean, overrideStatus: TrackingStatus? = null) {
        if (!isPersistingSession) return
        val state = _trackingState.value
        if (state.status == TrackingStatus.IDLE && overrideStatus == null) return
        val nowWall = System.currentTimeMillis()
        val buffer = sessionPersistBuffer
        val shouldRetryByInterval = (nowWall - lastPersistWallMs) >= PERSIST_INTERVAL_MS
        if (!force && buffer.unsentCount() < PERSIST_POINT_BATCH_SIZE && !shouldRetryByInterval) {
            return
        }
        val repo = (application as? DhadakApplication)?.container?.repository ?: return
        val session = snapshotSession(state, nowWall, overrideStatus)
        val generation = activeSessionGeneration.get()
        lastPersistWallMs = nowWall
        ioPersistScope.launch {
            persistMutex.withLock {
                if (activeSessionGeneration.get() == generation) {
                    buffer.flush(
                        persist = { batch -> repo.saveActiveSessionBatch(session, batch) },
                        onFailure = { batch, err ->
                            LocalErrorLogger.error(
                                tag = "TrackingPersist",
                                message = formatPersistFailureMessage(session.statusCode, batch, err)
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        // Best-effort flush of any buffered points; never delete the Room session here so
        // unexpected service termination can be recovered on next launch.
        if (isPersistingSession && _trackingState.value.status != TrackingStatus.IDLE) {
            flushPersistBatch(force = true, overrideStatus = TrackingStatus.PAUSED)
            isPersistingSession = false
        }
        timerJob?.cancel()
        routeLoadJob?.cancel()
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

        private const val ACTIVE_SESSION_ID = 1L
        private const val PERSIST_POINT_BATCH_SIZE = 5
        private const val PERSIST_INTERVAL_MS = 10_000L

        private val ioPersistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val persistMutex = Mutex()
        private val activeSessionGeneration = java.util.concurrent.atomic.AtomicLong(0L)

        private val _trackingState = MutableStateFlow(LiveTrackingState())
        val trackingState: StateFlow<LiveTrackingState> = _trackingState.asStateFlow()

        /**
         * Invalidates any queued background persist batch and waits for in-flight writes
         * to finish before clearing the Room active_sessions table.
         */
        suspend fun <T> clearPersistedSessionSafely(block: suspend () -> T): T {
            activeSessionGeneration.incrementAndGet()
            return persistMutex.withLock {
                block()
            }
        }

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

        internal fun formatPersistFailureMessage(
            statusCode: String,
            batch: List<ActiveTrackPointEntity>,
            error: Throwable
        ): String {
            val range = if (batch.isEmpty()) {
                "none"
            } else {
                "${batch.first().seqIndex}..${batch.last().seqIndex}"
            }
            val cause = error.cause?.javaClass?.simpleName?.let { ", cause=$it" }.orEmpty()
            return "Failed to save active session batch (status=$statusCode, points=${batch.size}, seq=$range, error=${error::class.java.simpleName}$cause)"
        }
    }
}

/**
 * Thread-safe, ordered buffer of uncommitted active-session track points keyed by [ActiveTrackPointEntity.seqIndex].
 * Failed flushes keep their points so the next flush retries them in order without duplicates.
 */
internal class PersistBatchBuffer {
    private val lock = Any()
    private val pendingBySeq = java.util.TreeMap<Int, ActiveTrackPointEntity>()
    private var unsentSinceFlush = 0

    fun enqueue(point: ActiveTrackPointEntity) = synchronized(lock) {
        if (pendingBySeq.putIfAbsent(point.seqIndex, point) == null) {
            unsentSinceFlush++
        }
    }

    fun hasPending(): Boolean = synchronized(lock) {
        pendingBySeq.isNotEmpty()
    }

    fun unsentCount(): Int = synchronized(lock) {
        unsentSinceFlush
    }

    suspend fun flush(
        persist: suspend (List<ActiveTrackPointEntity>) -> Unit,
        onFailure: (List<ActiveTrackPointEntity>, Throwable) -> Unit = { _, _ -> }
    ): Boolean {
        val batch = synchronized(lock) {
            unsentSinceFlush = 0
            ArrayList(pendingBySeq.values)
        }
        return try {
            persist(batch)
            synchronized(lock) {
                for (p in batch) {
                    pendingBySeq.remove(p.seqIndex)
                }
            }
            true
        } catch (err: kotlinx.coroutines.CancellationException) {
            throw err
        } catch (err: Throwable) {
            onFailure(batch, err)
            false
        }
    }

    fun clear() = synchronized(lock) {
        pendingBySeq.clear()
        unsentSinceFlush = 0
    }
}

/**
 * O(1) incremental elevation gain/loss tracker matching [GeoMath.computeElevationStats].
 */
internal class IncrementalElevationTracker(
    private val thresholdMeters: Double = 2.0
) {
    private var anchorElevationMeters: Double? = null

    var gainMeters: Double = 0.0
        private set

    var lossMeters: Double = 0.0
        private set

    fun addElevation(elevationMeters: Double): Pair<Double, Double> {
        val anchor = anchorElevationMeters
        if (anchor == null) {
            anchorElevationMeters = elevationMeters
            return 0.0 to 0.0
        }
        val delta = elevationMeters - anchor
        if (delta >= thresholdMeters) {
            gainMeters += delta
            anchorElevationMeters = elevationMeters
        } else if (delta <= -thresholdMeters) {
            lossMeters += -delta
            anchorElevationMeters = elevationMeters
        }
        return gainMeters to lossMeters
    }

    fun reset() {
        anchorElevationMeters = null
        gainMeters = 0.0
        lossMeters = 0.0
    }
}
