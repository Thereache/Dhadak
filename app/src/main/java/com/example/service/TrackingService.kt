package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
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
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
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
 * Runs as a location foreground service using native LocationManager (works offline & on AOSP/LineageOS).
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

    private var lastTickTimeMs = 0L
    private var lastCueDistanceMeters = 0.0
    private var lastBandCueText = ""
    private var lastMovingFixTimeMs = 0L
    private var lastAcceptedLocation: Location? = null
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
        lastTickTimeMs = now
        lastMovingFixTimeMs = now
        lastCueDistanceMeters = 0.0
        lastBandCueText = ""

        val initialState = LiveTrackingState(
            status = TrackingStatus.RECORDING,
            sport = sport,
            gearId = gearId,
            followRouteId = routeId,
            followRouteName = routeName,
            followRoutePoints = routePoints,
            startTimeMs = now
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
        collectedPoints.lastOrNull()?.let { last ->
            collectedPoints.add(last.copy(isPausedSegment = true, timestampMs = System.currentTimeMillis()))
        }
        _trackingState.update { it.copy(status = TrackingStatus.PAUSED, currentSpeedMps = 0.0, trackPoints = collectedPoints.toList()) }
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Workout paused.")
    }

    private fun resumeWorkout() {
        val current = _trackingState.value
        if (current.status != TrackingStatus.PAUSED && current.status != TrackingStatus.AUTO_PAUSED) return
        val now = System.currentTimeMillis()
        lastTickTimeMs = now
        lastMovingFixTimeMs = now
        _trackingState.update { it.copy(status = TrackingStatus.RECORDING) }
        notificationHelper.updateTrackingNotification(_trackingState.value, currentPrefs.unitSystem)
        if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Workout resumed.")
    }

    private fun stopWorkout() {
        timerJob?.cancel()
        runCatching { locationManager.removeUpdates(this) }
        releaseWakeLock()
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
                    val shouldAutoPause = currentPrefs.autoPauseEnabled &&
                        st.status == TrackingStatus.RECORDING &&
                        st.movingMillis > 10_000L &&
                        (now - lastMovingFixTimeMs) > 6_000L

                    val nextStatus = if (shouldAutoPause) TrackingStatus.AUTO_PAUSED else st.status
                    if (shouldAutoPause && currentPrefs.voiceCuesEnabled) {
                        voiceCueEngine.speak("Auto paused.")
                    }

                    st.copy(
                        status = nextStatus,
                        elapsedMillis = st.elapsedMillis + delta,
                        movingMillis = if (isMoving && !shouldAutoPause) st.movingMillis + delta else st.movingMillis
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
                    1500L,
                    2f,
                    this,
                    Looper.getMainLooper()
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    4000L,
                    10f,
                    this,
                    Looper.getMainLooper()
                )
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        val state = _trackingState.value
        if (state.status == TrackingStatus.IDLE) return

        val accuracyOk = !location.hasAccuracy() || location.accuracy <= currentPrefs.minGpsAccuracyMeters
        _trackingState.update {
            it.copy(
                gpsAccuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                isGpsLocked = accuracyOk
            )
        }
        if (!accuracyOk) return

        val speedMps = if (location.hasSpeed()) location.speed.toDouble() else 0.0
        val now = System.currentTimeMillis()
        val prevLoc = lastAcceptedLocation
        val distDelta = if (prevLoc != null) {
            GeoMath.haversineMeters(prevLoc.latitude, prevLoc.longitude, location.latitude, location.longitude)
        } else 0.0

        // Reject tiny jitter spikes and impossible GPS jumps
        if (prevLoc != null && distDelta < 2.0) return
        if (prevLoc != null && distDelta > 200.0 && (now - prevLoc.time) < 3000L) return

        val inferredSpeed = if (speedMps > 0.1) speedMps else if (prevLoc != null) {
            val dtSec = ((location.time - prevLoc.time) / 1000.0).coerceAtLeast(1.0)
            distDelta / dtSec
        } else 0.0

        val isActuallyMoving = inferredSpeed >= currentPrefs.autoPauseSpeedMps
        if (isActuallyMoving) lastMovingFixTimeMs = now

        // Auto-resume if previously auto-paused and movement detected
        if (state.status == TrackingStatus.AUTO_PAUSED && isActuallyMoving) {
            _trackingState.update { it.copy(status = TrackingStatus.RECORDING) }
            if (currentPrefs.voiceCuesEnabled) voiceCueEngine.speak("Resumed.")
        }

        val currentStatus = _trackingState.value.status
        if (currentStatus != TrackingStatus.RECORDING) return

        val point = SimplePoint(
            latitude = location.latitude,
            longitude = location.longitude,
            elevation = if (location.hasAltitude()) location.altitude else (collectedPoints.lastOrNull()?.elevation ?: 0.0),
            timestampMs = if (location.time > 0L) location.time else now,
            accuracy = if (location.hasAccuracy()) location.accuracy else 0f,
            speedMps = inferredSpeed
        )
        collectedPoints.add(point)
        lastAcceptedLocation = location

        val newDistance = _trackingState.value.distanceMeters + distDelta
        val (gain, loss) = GeoMath.computeElevationStats(collectedPoints)

        // Optional Ruta-style route cue calculation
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
