package com.omersusin.ruta.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.omersusin.ruta.EXTRA_AUTO_START_WORKOUT
import com.omersusin.ruta.AutoStartActivity
import com.omersusin.ruta.R
import com.omersusin.ruta.RutaApp
import com.omersusin.ruta.data.AutoResumeDetector
import com.omersusin.ruta.data.GeoMath
import com.omersusin.ruta.data.IntervalEngine
import com.omersusin.ruta.data.IntervalPhase
import com.omersusin.ruta.data.IntervalPlan
import com.omersusin.ruta.data.IntervalSnapshot
import com.omersusin.ruta.data.StationaryTracker
import com.omersusin.ruta.ui.widget.RutaWidgetUpdater
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.ArrayDeque
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Live workout snapshot shared with the UI (same process). */
data class LiveWorkoutState(
    val workoutId: Long? = null,
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val distanceMeters: Double = 0.0,
    /** Wall time minus manual pauses (compat alias of [totalSeconds]). */
    val elapsedSeconds: Long = 0L,
    val totalSeconds: Long = 0L,
    /** [totalSeconds] minus auto-detected breaks (when auto-pause is on). */
    val movingSeconds: Long = 0L,
    val steps: Long = 0L,
    /** Last accepted fix accuracy in metres, for the live GPS tag. */
    val accuracyMeters: Float? = null,
    val temperatureC: Float? = null,
    val humidityPercent: Int? = null,
    /** Mode of the current workout: "run", or a legacy walk/dog/indoor/wheelchair. */
    val mode: String = "run",
    /** Active or most recent interval plan snapshot, null when intervals are off. */
    val interval: IntervalSnapshot? = null,
)

/**
 * Always-on step counting from the hardware TYPE_STEP_COUNTER sensor.
 *
 * One service, two modes (project decision): daily mode runs the `health`
 * foreground-service type and never touches GPS; workout mode promotes the
 * same service to `health|location`, records GPS points above a 25 m
 * accuracy bar, and demotes back on finish. One silent notification either
 * way. Pause freezes the workout clock and location recording — daily
 * step counting keeps running underneath.
 */
class StepService : Service(), SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Sensor readings must be applied in arrival order (baseline/delta math
    // assumes monotonic raw values); a single-thread scope guarantees it.
    private val sensorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var sensorManager: SensorManager
    private var locationManager: LocationManager? = null

    // Workout recording state (service-process only; UI reads liveState).
    private var recordingWorkoutId: Long? = null
    private var workoutMode: String = "run"
    private var workoutStartedAtMillis: Long = 0L
    private var accumulatedPausedMillis: Long = 0L
    private var pausedAtMillis: Long = 0L
    private var workoutDistanceMeters: Double = 0.0
    private var workoutSteps: Long = 0L
    private var routeSeq: Int = 0
    private var lastAcceptedPointAtMillis: Long = 0L
    private var lastLatitude: Double? = null
    private var lastLongitude: Double? = null

    // Break detection (Pacer-style): sustained stop opens a marker,
    // moving again closes it. Manual pause opens/closes it too.
    private val stationaryTracker = StationaryTracker()
    private var lastAccuracyMeters: Float? = null
    private var lastFixLatitude: Double? = null
    private var lastFixLongitude: Double? = null
    private var lastFixTimeMillis: Long = 0L
    private var openBreakId: Long? = null
    private var breakDropInFlight: Boolean = false

    // Auto-resume after manual pause: while paused we keep listening and
    // resume recording once the user is clearly moving away again.
    private val autoResumeDetector = AutoResumeDetector()
    private var pauseAnchorLatitude: Double? = null
    private var pauseAnchorLongitude: Double? = null

    // Moving-time accounting: auto-detected breaks (not manual pauses,
    // which the paused accumulator already excludes).
    private var autoBreakClosedMillis: Long = 0L
    private var openAutoBreakStartedAtMillis: Long? = null

    // Live settings cache (updated from the settings flow in onCreate).
    @Volatile private var autoPauseEnabled: Boolean = true
    @Volatile private var voiceCuesEnabled: Boolean = false
    @Volatile private var smartDetectEnabled: Boolean = false
    @Volatile private var autoRecordEnabled: Boolean = false
    @Volatile private var autoRecordDelayMinutes: Int = 1
    /** When cadence first crossed the walk threshold in this bout. */
    private var sustainedWalkSinceMillis: Long = 0L

    // Voice cues (TextToSpeech, on-device) and smart-walk detection window.
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var lastAnnouncedKm: Int = 0
    private val stepWindow = ArrayDeque<Pair<Long, Long>>()
    private var lastDetectPromptAtMillis: Long = 0L

    // Notification live counters (throttled re-posts while counting).
    private var todayStepsForNotification: Long = 0L
    private var todayNotifEpochDay: Long = 0L
    private var lastNotifUpdateAtMillis: Long = 0L
    private var lastWidgetUpdateAtMillis: Long = 0L

    // Weather snapshot for the calorie model (fetched once per workout).
    private var weatherRequested: Boolean = false
    private var workoutTemperatureC: Float? = null
    private var workoutHumidityPercent: Int? = null
    private var workoutWindKph: Float? = null

    // Interval session attached to the current workout (null when off).
    private var intervalEngine: IntervalEngine? = null
    private var lastIntervalPhase: IntervalPhase? = null
    private var lastIntervalRound: Int = -1

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val workoutId = recordingWorkoutId ?: return
            val atMillis = location.time
            // Research rule: discard fixes worse than 25 m accuracy, unless
            // nothing was accepted for a while (indoors) — then tolerate
            // 65 m so distance/route don't freeze completely.
            val maxAccuracy = if (lastAcceptedPointAtMillis > 0L &&
                atMillis - lastAcceptedPointAtMillis > 15_000L
            ) {
                65f
            } else {
                MAX_ACCURACY_METERS
            }
            if (location.accuracy > maxAccuracy) return
            lastAccuracyMeters = location.accuracy
            if (liveState.value.isPaused) {
                handlePausedFix(location, atMillis)
                return
            }
            // Break detection runs on every usable fix, before the
            // sub-metre segment filter below (auto-pause toggle gates it;
            // manual-pause markers are dropped separately).
            val breakEvent = if (autoPauseEnabled) {
                stationaryTracker.onSpeed(computeSpeedMps(location, atMillis), atMillis)
            } else {
                StationaryTracker.Event.None
            }
            when (breakEvent) {
                StationaryTracker.Event.BreakStarted -> {
                    dropBreakMarker(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        startedAtMillis = stationaryTracker.stationarySinceMillis ?: atMillis,
                        isAuto = true,
                    )
                    speak("Run paused")
                }
                StationaryTracker.Event.BreakEnded -> {
                    closeBreakMarker(atMillis, isAuto = true)
                    speak("Run resumed")
                }
                StationaryTracker.Event.None -> Unit
            }
            lastFixLatitude = location.latitude
            lastFixLongitude = location.longitude
            lastFixTimeMillis = atMillis
            val previousLat = lastLatitude
            val previousLon = lastLongitude
            var segmentMeters = 0.0
            if (previousLat != null && previousLon != null) {
                segmentMeters = GeoMath.distanceMeters(
                    previousLat,
                    previousLon,
                    location.latitude,
                    location.longitude,
                )
                // Skip sub-metre jitter so the route doesn't fuzz.
                if (segmentMeters < 1.0) return
                // Reject teleports: alternating GPS/network fixes indoors
                // can bounce hundreds of metres in a second. Walking (and
                // running) never implies >8 m/s between accepted fixes.
                val dtSeconds = if (lastAcceptedPointAtMillis > 0L) {
                    (atMillis - lastAcceptedPointAtMillis) / 1000.0
                } else {
                    0.0
                }
                if (dtSeconds >= 1.0 && segmentMeters / dtSeconds > 8.0) return
            }
            lastLatitude = location.latitude
            lastLongitude = location.longitude
            workoutDistanceMeters += segmentMeters
            routeSeq += 1
            val seqSnapshot = routeSeq
            lastAcceptedPointAtMillis = atMillis
            val repository = (application as RutaApp).container.workoutRepository
            scope.launch {
                repository.addRoutePoint(
                    workoutId = workoutId,
                    seq = seqSnapshot,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    recordedAtMillis = location.time,
                    accuracyMeters = location.accuracy,
                )
            }
            if (!weatherRequested) {
                weatherRequested = true
                fetchWeatherAsync(workoutId, location.latitude, location.longitude)
            }
            val kmNow = (workoutDistanceMeters / 1000.0).toInt()
            if (kmNow > lastAnnouncedKm) {
                lastAnnouncedKm = kmNow
                val secs = if (autoPauseEnabled) {
                    movingSecondsNow(atMillis)
                } else {
                    elapsedSecondsNow(atMillis)
                }
                speak("$kmNow ${if (kmNow == 1) "kilometer" else "kilometers"}. Time ${spokenDuration(secs)}.")
            }
            publishLiveState()
            maybeUpdateNotification()
        }

        override fun onProviderEnabled(provider: String) = Unit

        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val elapsedTicker = object : Runnable {
        override fun run() {
            if (recordingWorkoutId != null) {
                val phaseChanged = advanceInterval(System.currentTimeMillis())
                publishLiveState()
                if (phaseChanged) {
                    lastNotifUpdateAtMillis = 0L
                    maybeUpdateNotification()
                }
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat(workoutActive = false)
        sensorManager = getSystemService(SensorManager::class.java)
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor == null) {
            // TODO(ui): devices without the sensor must be told clearly in
            // the app; for now just stop quietly instead of crashing.
            stopSelf()
            return
        }
        sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
        // Live settings cache + tracking gate: if counting is paused in
        // Settings, this service (e.g. started from BOOT_COMPLETED) stops
        // itself. A workout in progress is never interrupted by the gate.
        scope.launch {
            (application as RutaApp).container.settingsRepository.settings.collect { s ->
                autoPauseEnabled = s.autoPauseEnabled
                voiceCuesEnabled = s.voiceCuesEnabled
                smartDetectEnabled = s.smartWalkDetectEnabled
                autoRecordEnabled = s.autoRecordEnabled
                autoRecordDelayMinutes = s.autoRecordDelayMinutes
                if (!s.trackingEnabled && recordingWorkoutId == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        initTextToSpeech()
        scheduleMidnightReset()
        scope.launch {
            val today = LocalDateTime.now().toLocalDate().toEpochDay()
            todayNotifEpochDay = today
            todayStepsForNotification = (application as RutaApp).container.stepRepository
                .observeTodaySteps(today).first()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_WORKOUT -> startWorkoutRecording(intent)
            ACTION_PAUSE_WORKOUT -> pauseWorkoutRecording()
            ACTION_RESUME_WORKOUT -> resumeWorkoutRecording()
            ACTION_START_INTERVALS -> startIntervals(intent)
            ACTION_STOP_INTERVALS -> stopIntervals()
            ACTION_STOP_WORKOUT -> {
                // Notification "Finish" lands here too: persist the finish
                // (unless the UI already finished it) before resetting.
                val finishingId = recordingWorkoutId
                if (finishingId != null) {
                    val snapshot = liveState.value
                    val endedAt = System.currentTimeMillis()
                    scope.launch {
                        val repository =
                            (application as RutaApp).container.workoutRepository
                        val existing = repository.observeWorkout(finishingId).first()
                        if (existing?.endedAtMillis == null) {
                            repository.finishWorkout(
                                workoutId = finishingId,
                                endedAtMillis = endedAt,
                                distanceMeters = snapshot.distanceMeters,
                                durationSeconds = snapshot.movingSeconds,
                                totalDurationSeconds = snapshot.totalSeconds,
                                steps = snapshot.steps,
                            )
                        }
                    }
                }
                stopWorkoutRecording()
            }
            ACTION_MIDNIGHT_RESET -> {
                // Reliability pack (Stepsy pattern): roll the day over on
                // time even with no steps and no UI resume, refresh the
                // notification count and widget, then re-arm.
                val today = LocalDate.now().toEpochDay()
                if (today != todayNotifEpochDay) {
                    todayNotifEpochDay = today
                    scope.launch {
                        todayStepsForNotification = (application as RutaApp).container
                            .stepRepository.observeTodaySteps(today).first()
                        startForegroundCompat(
                            workoutActive = recordingWorkoutId != null,
                            paused = liveState.value.isPaused,
                        )
                    }
                }
                scope.launch { RutaWidgetUpdater.updateAll(applicationContext) }
                scheduleMidnightReset()
            }
            ACTION_STOP_SERVICE -> {
                // Never kill an in-progress workout via the tracking toggle.
                if (recordingWorkoutId == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        // START_STICKY: OEM battery savers may kill us; come back if recreated.
        return START_STICKY
    }

    override fun onDestroy() {
        (getSystemService(ALARM_SERVICE) as AlarmManager).cancel(midnightPendingIntent())
        sensorManager.unregisterListener(this)
        stopLocationUpdates()
        handler.removeCallbacks(elapsedTicker)
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
        scope.cancel()
        sensorScope.cancel()
        super.onDestroy()
    }

    private fun midnightPendingIntent(): PendingIntent =
        PendingIntent.getService(
            this,
            MIDNIGHT_REQUEST_CODE,
            Intent(this, StepService::class.java).setAction(ACTION_MIDNIGHT_RESET),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Arms the next local midnight reset. Inexact on purpose (no exact-alarm permission). */
    private fun scheduleMidnightReset() {
        val nextMidnight = LocalDateTime.now().toLocalDate().plusDays(1)
            .atStartOfDay(ZoneId.systemDefault())
        (getSystemService(ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextMidnight.toInstant().toEpochMilli(),
            midnightPendingIntent(),
        )
    }

    private fun initTextToSpeech() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                try {
                    tts?.language = Locale.ENGLISH
                } catch (e: Exception) {
                    // TTS engine without English still speaks defaults.
                }
            }
        }
    }

    private fun speak(text: String) {
        if (!voiceCuesEnabled) return
        val engine = tts ?: return
        if (!ttsReady) return
        try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ruta-cue")
        } catch (e: Exception) {
            // Voice cues are best-effort; never disturb recording.
        }
    }

    /** Interval cues belong to the interval session, so they ignore the general voice-cue switch. */
    private fun speakInterval(text: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ruta-interval-cue")
        } catch (e: Exception) {
            // Voice cues are best-effort; never disturb recording.
        }
    }

    private fun intervalClockSeconds(nowMillis: Long): Long =
        if (autoPauseEnabled) movingSecondsNow(nowMillis) else elapsedSecondsNow(nowMillis)

    private fun startIntervals(intent: Intent) {
        if (recordingWorkoutId == null) return
        val plan = IntervalPlan.custom(
            workSeconds = intent.getIntExtra(EXTRA_INTERVAL_WORK, 60),
            restSeconds = intent.getIntExtra(EXTRA_INTERVAL_REST, 60),
            rounds = intent.getIntExtra(EXTRA_INTERVAL_ROUNDS, 8),
        )
        val engine = IntervalEngine(plan)
        val now = System.currentTimeMillis()
        engine.start(intervalClockSeconds(now))
        intervalEngine = engine
        lastIntervalPhase = null
        lastIntervalRound = -1
        advanceInterval(now)
        publishLiveState()
        lastNotifUpdateAtMillis = 0L
        maybeUpdateNotification()
    }

    private fun stopIntervals() {
        if (intervalEngine == null) return
        intervalEngine = null
        lastIntervalPhase = null
        lastIntervalRound = -1
        publishLiveState()
        lastNotifUpdateAtMillis = 0L
        maybeUpdateNotification()
    }

    /**
     * Announces each new phase or round once, even when ticks arrive late.
     * Returns true when the displayed phase or round changed.
     */
    private fun advanceInterval(nowMillis: Long): Boolean {
        val engine = intervalEngine ?: return false
        val snapshot = engine.snapshotAt(intervalClockSeconds(nowMillis)) ?: return false
        if (snapshot.phase == lastIntervalPhase && snapshot.round == lastIntervalRound) return false
        lastIntervalPhase = snapshot.phase
        lastIntervalRound = snapshot.round
        when (snapshot.phase) {
            IntervalPhase.WORK -> speakInterval(
                "Round ${snapshot.round} of ${snapshot.plan.rounds}. Run " +
                    spokenDuration(snapshot.plan.workSeconds.toLong()) + ".",
            )
            IntervalPhase.REST -> speakInterval(
                "Rest " + spokenDuration(snapshot.plan.restSeconds.toLong()) + ".",
            )
            IntervalPhase.DONE -> speakInterval("Intervals complete.")
        }
        return true
    }

    private fun spokenDuration(totalSeconds: Long): String {
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val minutesText = if (minutes == 1L) "1 minute" else "$minutes minutes"
        val secondsText = if (seconds == 1L) "1 second" else "$seconds seconds"
        return when {
            minutes > 0 && seconds > 0 -> "$minutesText $secondsText"
            minutes > 0 -> minutesText
            else -> secondsText
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val rawValue = event.values.firstOrNull()?.toLong() ?: return
        val repository = (application as RutaApp).container.stepRepository
        val now = LocalDateTime.now()
        sensorScope.launch {
            val delta = repository.recordSensorReading(
                rawValue = rawValue,
                epochDay = now.toLocalDate().toEpochDay(),
                hourOfDay = now.hour,
                nowMillis = System.currentTimeMillis(),
            )
            val epochDay = now.toLocalDate().toEpochDay()
            if (epochDay != todayNotifEpochDay) {
                todayNotifEpochDay = epochDay
                todayStepsForNotification = 0L
            }
            todayStepsForNotification += delta
            if (delta > 0L) maybeUpdateNotification()
            // Home widget: refresh at most once a minute while counting.
            val widgetNow = System.currentTimeMillis()
            if (delta > 0L && widgetNow - lastWidgetUpdateAtMillis >= 60_000L) {
                lastWidgetUpdateAtMillis = widgetNow
                RutaWidgetUpdater.updateAll(applicationContext)
            }
            detectWalkIfIdle(delta, System.currentTimeMillis())
            if (recordingWorkoutId != null && !liveState.value.isPaused && delta > 0L) {
                workoutSteps += delta
                publishLiveState()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * While manually paused we still watch fixes: once the user is clearly
     * moving away from the pause anchor, recording resumes by itself
     * (they may forget to press resume).
     */
    private fun handlePausedFix(location: Location, atMillis: Long) {
        val anchorLat = pauseAnchorLatitude
            ?: location.latitude.also { pauseAnchorLatitude = it }
        val anchorLon = pauseAnchorLongitude
            ?: location.longitude.also { pauseAnchorLongitude = it }
        val speed = computeSpeedMps(location, atMillis)
        lastFixLatitude = location.latitude
        lastFixLongitude = location.longitude
        lastFixTimeMillis = atMillis
        val displacement = GeoMath.distanceMeters(
            anchorLat,
            anchorLon,
            location.latitude,
            location.longitude,
        )
        if (autoResumeDetector.onSample(speed, displacement, atMillis)) {
            resumeWorkoutRecording()
        }
    }

    private fun computeSpeedMps(location: Location, atMillis: Long): Double {
        if (location.hasSpeed()) return location.speed.toDouble()
        val prevLat = lastFixLatitude
        val prevLon = lastFixLongitude
        if (prevLat == null || prevLon == null || lastFixTimeMillis <= 0L) {
            return 1.0 // first fix: assume moving, never open a break
        }
        val dtSeconds = (atMillis - lastFixTimeMillis) / 1000.0
        if (dtSeconds <= 0.0) return 0.0
        return GeoMath.distanceMeters(
            prevLat,
            prevLon,
            location.latitude,
            location.longitude,
        ) / dtSeconds
    }

    private fun dropBreakMarker(
        latitude: Double,
        longitude: Double,
        startedAtMillis: Long,
        isAuto: Boolean = true,
    ) {
        if (openBreakId != null || breakDropInFlight) return
        val workoutId = recordingWorkoutId ?: return
        if (isAuto) openAutoBreakStartedAtMillis = startedAtMillis
        breakDropInFlight = true
        scope.launch {
            val markerId = (application as RutaApp).container.workoutRepository.addBreakMarker(
                workoutId = workoutId,
                latitude = latitude,
                longitude = longitude,
                startedAtMillis = startedAtMillis,
            )
            openBreakId = markerId
            breakDropInFlight = false
        }
    }

    private fun closeBreakMarker(endedAtMillis: Long, isAuto: Boolean = false) {
        if (isAuto) {
            val started = openAutoBreakStartedAtMillis
            if (started != null) {
                autoBreakClosedMillis += (endedAtMillis - started).coerceAtLeast(0L)
                openAutoBreakStartedAtMillis = null
            }
        }
        val markerId = openBreakId ?: return
        openBreakId = null
        scope.launch {
            (application as RutaApp).container.workoutRepository
                .closeBreakMarker(markerId, endedAtMillis)
        }
    }

    /**
     * Smart run detection (daily mode only): a sustained running cadence
     * (~130+ steps in the last minute, above a brisk walk) either posts a tappable
     * notification that opens the app ready to record, or — when the
     * user opted into auto-record in Settings — starts recording
     * directly. Detection needs about a minute of continuous running,
     * so short indoor movement never triggers it, and the recording
     * notification always shows while GPS runs (transparency).
     */
    private fun detectWalkIfIdle(delta: Long, nowMillis: Long) {
        if (recordingWorkoutId != null || !smartDetectEnabled || delta <= 0L) return
        stepWindow.addLast(nowMillis to delta)
        while (stepWindow.isNotEmpty() && nowMillis - stepWindow.first().first > 60_000L) {
            stepWindow.removeFirst()
        }
        val stepsInWindow = stepWindow.sumOf { it.second }
        if (stepsInWindow < RUN_CADENCE_STEPS_PER_MINUTE) {
            sustainedWalkSinceMillis = 0L
            return
        }
        // Auto-record delay (owner-selected 1/5/10 min): cadence must stay
        // at walk level continuously before anything fires. The 1-minute
        // default equals the old immediate behaviour. Notification mode
        // keeps its own 5-minute cooldown below.
        if (autoRecordEnabled) {
            if (sustainedWalkSinceMillis == 0L) sustainedWalkSinceMillis = nowMillis
            if (nowMillis - sustainedWalkSinceMillis < autoRecordDelayMinutes * 60_000L) return
        }
        if (nowMillis - lastDetectPromptAtMillis < 5 * 60_000L) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        lastDetectPromptAtMillis = nowMillis
        if (autoRecordEnabled) {
            autoStartDetectedWorkout()
        } else {
            postWalkDetectedNotification()
        }
    }

    /**
     * Opt-in auto-record (owner feature request 2026-12-14): sustained
     * walking detected by cadence starts a real workout row through the
     * exact same startWorkout path the UI uses, so finish, pause,
     * breaks, calibration, and notifications all behave identically.
     * The ongoing recording notification is the visible consent signal;
     * stopping from it works as usual. Duration and pace need no
     * separate timers: auto-pause and stationary finish already govern
     * long walks, and pace only feeds calorie estimates.
     */
    private fun autoStartDetectedWorkout() {
        sustainedWalkSinceMillis = 0L
        scope.launch {
            if (recordingWorkoutId != null) return@launch
            val startedAt = System.currentTimeMillis()
            val workoutId = (application as RutaApp).container.workoutRepository
                .startWorkout(startedAt, "run")
            StepService.startWorkout(this@StepService, workoutId, startedAt, "run")
        }
    }

    // Runtime guard below already checks POST_NOTIFICATIONS; lint's
    // detector cannot trace the combined SDK+permission condition.
    @SuppressLint("NotificationPermission")
    private fun postWalkDetectedNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                WALK_DETECT_CHANNEL_ID,
                "Run detection",
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        // SEC-01: target the non-exported trampoline, never the exported
        // MainActivity. Our own PendingIntent can open AutoStartActivity;
        // other apps cannot launch it or set the auto-start flag.
        val intent = Intent(this, AutoStartActivity::class.java).apply {
            putExtra(EXTRA_AUTO_START_WORKOUT, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            2001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, WALK_DETECT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ruta)
            .setContentTitle("Run detected")
            .setContentText("Tap to record")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        // Lint's permission detector only traces the positive branch, so
        // structure the check that way (runtime behavior is identical).
        val canPostNotifications =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
        if (canPostNotifications) {
            manager.notify(WALK_DETECT_NOTIFICATION_ID, notification)
        }
    }

    /**
     * One-shot Open-Meteo fetch (free, no API key) for the calorie model.
     * Any failure leaves the weather fields null and the estimate neutral.
     */
    private fun fetchWeatherAsync(workoutId: Long, latitude: Double, longitude: Double) {
        scope.launch {
            val result = runCatching {
                // SEC-02: weather only needs about 1 km precision. Round to
                // 2 decimals before it leaves the device, formatted with a
                // dot decimal separator regardless of locale.
                val roundedLat = String.format(Locale.US, "%.2f", latitude)
                val roundedLon = String.format(Locale.US, "%.2f", longitude)
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=$roundedLat&longitude=$roundedLon" +
                        "&current=temperature_2m,relative_humidity_2m,wind_speed_10m",
                )
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                }
                try {
                    val text = connection.inputStream.bufferedReader().use { it.readText() }
                    val current = JSONObject(text).getJSONObject("current")
                    Triple(
                        current.optDouble("temperature_2m", Double.NaN),
                        current.optInt("relative_humidity_2m", -1),
                        current.optDouble("wind_speed_10m", Double.NaN),
                    )
                } finally {
                    connection.disconnect()
                }
            }.getOrNull() ?: return@launch
            val (temp, humidity, wind) = result
            if (temp.isNaN()) return@launch
            workoutTemperatureC = temp.toFloat()
            workoutHumidityPercent = if (humidity >= 0) humidity else null
            workoutWindKph = if (wind.isNaN()) null else wind.toFloat()
            (application as RutaApp).container.workoutRepository.setWorkoutWeather(
                workoutId = workoutId,
                temperatureC = workoutTemperatureC,
                humidityPercent = workoutHumidityPercent,
                windKph = workoutWindKph,
            )
            publishLiveState()
        }
    }

    private fun startWorkoutRecording(intent: Intent) {
        val workoutId = intent.getLongExtra(EXTRA_WORKOUT_ID, -1L)
        if (workoutId < 0L) return
        recordingWorkoutId = workoutId
        workoutMode = intent.getStringExtra(EXTRA_MODE) ?: "run"
        workoutStartedAtMillis = intent.getLongExtra(EXTRA_STARTED_AT, System.currentTimeMillis())
        accumulatedPausedMillis = 0L
        pausedAtMillis = 0L
        workoutDistanceMeters = 0.0
        workoutSteps = 0L
        routeSeq = 0
        lastLatitude = null
        lastLongitude = null
        stationaryTracker.reset()
        autoResumeDetector.reset()
        openBreakId = null
        breakDropInFlight = false
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        autoBreakClosedMillis = 0L
        openAutoBreakStartedAtMillis = null
        lastAnnouncedKm = 0
        weatherRequested = false
        workoutTemperatureC = null
        workoutHumidityPercent = null
        workoutWindKph = null
        intervalEngine = null
        lastIntervalPhase = null
        lastIntervalRound = -1
        stepWindow.clear()
        lastAccuracyMeters = null
        lastFixLatitude = null
        lastFixLongitude = null
        lastFixTimeMillis = 0L
        startForegroundCompat(workoutActive = true)
        startLocationUpdates()
        handler.removeCallbacks(elapsedTicker)
        handler.post(elapsedTicker)
        publishLiveState()
    }

    private fun pauseWorkoutRecording() {
        if (recordingWorkoutId == null || liveState.value.isPaused) return
        pausedAtMillis = System.currentTimeMillis()
        // Keep listening while paused so movement can auto-resume the
        // workout; route points are simply not recorded until resume.
        pauseAnchorLatitude = lastLatitude
        pauseAnchorLongitude = lastLongitude
        autoResumeDetector.reset()
        startForegroundCompat(workoutActive = true, paused = true)
        // Manual pause is a break too: drop the marker where we stand.
        val lat = lastLatitude
        val lon = lastLongitude
        if (lat != null && lon != null) {
            dropBreakMarker(lat, lon, pausedAtMillis, isAuto = false)
            stationaryTracker.markBreakOpenManually()
            speak("Run paused")
        }
        publishLiveState(isPaused = true)
    }

    private fun resumeWorkoutRecording() {
        if (recordingWorkoutId == null || !liveState.value.isPaused) return
        val now = System.currentTimeMillis()
        if (pausedAtMillis > 0L) accumulatedPausedMillis += now - pausedAtMillis
        pausedAtMillis = 0L
        stationaryTracker.reset()
        autoResumeDetector.reset()
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        closeBreakMarker(now, isAuto = false)
        speak("Run resumed")
        startLocationUpdates()
        startForegroundCompat(workoutActive = true, paused = false)
        publishLiveState(isPaused = false)
    }

    private fun stopWorkoutRecording() {
        val wasAutoBreak = openAutoBreakStartedAtMillis != null
        if (recordingWorkoutId != null) {
            val km = workoutDistanceMeters / 1000.0
            speak(
                "Run saved. ${String.format(Locale.US, "%.1f", km)} kilometers.",
            )
        }
        closeBreakMarker(System.currentTimeMillis(), isAuto = wasAutoBreak)
        stationaryTracker.reset()
        autoResumeDetector.reset()
        pauseAnchorLatitude = null
        pauseAnchorLongitude = null
        autoBreakClosedMillis = 0L
        openAutoBreakStartedAtMillis = null
        lastAnnouncedKm = 0
        weatherRequested = false
        workoutTemperatureC = null
        workoutHumidityPercent = null
        workoutWindKph = null
        intervalEngine = null
        lastIntervalPhase = null
        lastIntervalRound = -1
        stepWindow.clear()
        breakDropInFlight = false
        lastAccuracyMeters = null
        lastFixLatitude = null
        lastFixLongitude = null
        lastFixTimeMillis = 0L
        recordingWorkoutId = null
        workoutDistanceMeters = 0.0
        workoutSteps = 0L
        accumulatedPausedMillis = 0L
        pausedAtMillis = 0L
        lastLatitude = null
        lastLongitude = null
        stopLocationUpdates()
        handler.removeCallbacks(elapsedTicker)
        startForegroundCompat(workoutActive = false)
        liveState.value = LiveWorkoutState()
    }

    private fun elapsedSecondsNow(nowMillis: Long): Long {
        if (recordingWorkoutId == null) return 0L
        val pausedNow = if (pausedAtMillis > 0L) nowMillis - pausedAtMillis else 0L
        val elapsed = nowMillis - workoutStartedAtMillis - accumulatedPausedMillis - pausedNow
        return (elapsed / 1000L).coerceAtLeast(0L)
    }

    private fun movingSecondsNow(nowMillis: Long): Long {
        val total = elapsedSecondsNow(nowMillis)
        if (!autoPauseEnabled) return total
        var moving = total - autoBreakClosedMillis / 1000L
        val openStart = openAutoBreakStartedAtMillis
        if (openStart != null) moving -= (nowMillis - openStart) / 1000L
        return moving.coerceAtLeast(0L)
    }

    private fun publishLiveState(isPaused: Boolean = liveState.value.isPaused) {
        val now = System.currentTimeMillis()
        val total = elapsedSecondsNow(now)
        liveState.value = LiveWorkoutState(
            workoutId = recordingWorkoutId,
            isRecording = recordingWorkoutId != null,
            isPaused = isPaused,
            distanceMeters = workoutDistanceMeters,
            elapsedSeconds = total,
            totalSeconds = total,
            movingSeconds = movingSecondsNow(now),
            steps = workoutSteps,
            accuracyMeters = lastAccuracyMeters,
            temperatureC = workoutTemperatureC,
            humidityPercent = workoutHumidityPercent,
            mode = workoutMode,
            interval = intervalEngine?.snapshotAt(intervalClockSeconds(now)),
        )
    }

    private fun startLocationUpdates() {
        // Lint + runtime correctness: never request updates without the grant.
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = locationManager
            ?: (getSystemService(Context.LOCATION_SERVICE) as LocationManager).also {
                locationManager = it
            }
        // GPS + network together so fixes keep flowing indoors too.
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { provider ->
                runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            }
            .ifEmpty { listOf(LocationManager.GPS_PROVIDER) }
        try {
            manager.removeUpdates(locationListener)
        } catch (e: SecurityException) {
            // Permission revoked between check and request; ignore.
        }
        for (provider in providers) {
            try {
                @Suppress("DEPRECATION")
                manager.requestLocationUpdates(provider, 1000L, 1f, locationListener)
            } catch (e: SecurityException) {
                // Permission revoked between check and request; ignore.
            } catch (e: IllegalArgumentException) {
                // Provider unavailable on this device; try the next one.
            }
        }
    }

    private fun stopLocationUpdates() {
        locationManager?.removeUpdates(locationListener)
    }

    /** Throttled live-counter re-post (at most every 5 s while counting). */
    private fun maybeUpdateNotification() {
        val now = System.currentTimeMillis()
        if (now - lastNotifUpdateAtMillis < 5_000L) return
        lastNotifUpdateAtMillis = now
        startForegroundCompat(
            workoutActive = recordingWorkoutId != null,
            paused = liveState.value.isPaused,
        )
    }

    private fun formatClock(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    private fun buildNotification(workoutActive: Boolean, paused: Boolean = false): Notification {
        val channelId = CHANNEL_ID
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channelId, "Step counting", NotificationManager.IMPORTANCE_LOW),
        )
        val numberFormat = NumberFormat.getInstance(Locale.getDefault())
        val title = when {
            paused -> "Ruta run paused"
            workoutActive -> "Ruta is recording your run"
            else -> "Ruta is counting steps"
        }
        val text = when {
            paused -> "Resumes automatically when you move"
            workoutActive -> {
                val km = String.format(
                    Locale.US,
                    "%.2f",
                    workoutDistanceMeters / 1000.0,
                )
                val secs = if (autoPauseEnabled) {
                    movingSecondsNow(System.currentTimeMillis())
                } else {
                    elapsedSecondsNow(System.currentTimeMillis())
                }
                val summary = "$km km · ${formatClock(secs)} · ${numberFormat.format(workoutSteps)} steps"
                val interval = liveState.value.interval?.takeIf { !it.isComplete }
                val intervalText = when (interval?.phase) {
                    IntervalPhase.WORK -> "Run ${formatClock(interval.remainingSeconds)}"
                    IntervalPhase.REST -> "Rest ${formatClock(interval.remainingSeconds)}"
                    else -> null
                }
                if (intervalText != null) "$intervalText · $summary" else summary
            }
            else -> "${numberFormat.format(todayStepsForNotification)} steps counted today"
        }
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_ruta)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
        if (workoutActive) {
            val pauseIntent = PendingIntent.getService(
                this,
                3002,
                Intent(this, StepService::class.java).setAction(
                    if (paused) ACTION_RESUME_WORKOUT else ACTION_PAUSE_WORKOUT,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (paused) "Resume" else "Pause",
                pauseIntent,
            )
            val finishIntent = PendingIntent.getService(
                this,
                3003,
                Intent(this, StepService::class.java).setAction(ACTION_STOP_WORKOUT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Finish",
                finishIntent,
            )
        }
        return builder.build()
    }

    private fun startForegroundCompat(workoutActive: Boolean, paused: Boolean = false) {
        val notification = buildNotification(workoutActive, paused)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (workoutActive) {
                // Location FGS type is only legal with the fine-location grant.
                val fineGranted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
                if (fineGranted) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
                }
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            @Suppress("DEPRECATION")
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "step-tracking"
        private const val NOTIFICATION_ID = 1001
        private const val WALK_DETECT_CHANNEL_ID = "walk-detect"
        private const val WALK_DETECT_NOTIFICATION_ID = 3001
        private const val MAX_ACCURACY_METERS = 25f

        /** Steps in the last minute that count as running, not walking. */
        private const val RUN_CADENCE_STEPS_PER_MINUTE = 130L

        const val ACTION_START_WORKOUT = "com.omersusin.ruta.action.START_WORKOUT"
        const val ACTION_PAUSE_WORKOUT = "com.omersusin.ruta.action.PAUSE_WORKOUT"
        const val ACTION_RESUME_WORKOUT = "com.omersusin.ruta.action.RESUME_WORKOUT"
        const val ACTION_STOP_WORKOUT = "com.omersusin.ruta.action.STOP_WORKOUT"
        const val ACTION_START_INTERVALS = "com.omersusin.ruta.action.START_INTERVALS"
        const val ACTION_STOP_INTERVALS = "com.omersusin.ruta.action.STOP_INTERVALS"
        const val ACTION_STOP_SERVICE = "com.omersusin.ruta.action.STOP_SERVICE"
        const val ACTION_MIDNIGHT_RESET = "com.omersusin.ruta.action.MIDNIGHT_RESET"
        const val MIDNIGHT_REQUEST_CODE = 3103
        private const val EXTRA_WORKOUT_ID = "workoutId"
        private const val EXTRA_STARTED_AT = "startedAtMillis"
        private const val EXTRA_MODE = "workoutMode"
        private const val EXTRA_INTERVAL_WORK = "intervalWorkSeconds"
        private const val EXTRA_INTERVAL_REST = "intervalRestSeconds"
        private const val EXTRA_INTERVAL_ROUNDS = "intervalRounds"

        /** Shared with the UI (same process by design). */
        val liveState = MutableStateFlow(LiveWorkoutState())

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, StepService::class.java),
            )
        }

        fun startWorkout(
            context: Context,
            workoutId: Long,
            startedAtMillis: Long,
            mode: String = "run",
        ) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, StepService::class.java).apply {
                    action = ACTION_START_WORKOUT
                    putExtra(EXTRA_WORKOUT_ID, workoutId)
                    putExtra(EXTRA_STARTED_AT, startedAtMillis)
                    putExtra(EXTRA_MODE, mode)
                },
            )
        }

        fun pauseWorkout(context: Context) {
            context.startService(
                Intent(context, StepService::class.java).setAction(ACTION_PAUSE_WORKOUT),
            )
        }

        fun resumeWorkout(context: Context) {
            context.startService(
                Intent(context, StepService::class.java).setAction(ACTION_RESUME_WORKOUT),
            )
        }

        fun startIntervals(
            context: Context,
            workSeconds: Int,
            restSeconds: Int,
            rounds: Int,
        ) {
            val plan = IntervalPlan.custom(workSeconds, restSeconds, rounds)
            context.startService(
                Intent(context, StepService::class.java)
                    .setAction(ACTION_START_INTERVALS)
                    .putExtra(EXTRA_INTERVAL_WORK, plan.workSeconds)
                    .putExtra(EXTRA_INTERVAL_REST, plan.restSeconds)
                    .putExtra(EXTRA_INTERVAL_ROUNDS, plan.rounds),
            )
        }

        fun stopIntervals(context: Context) {
            context.startService(
                Intent(context, StepService::class.java).setAction(ACTION_STOP_INTERVALS),
            )
        }

        fun stopWorkout(context: Context) {
            context.startService(
                Intent(context, StepService::class.java).setAction(ACTION_STOP_WORKOUT),
            )
        }

        /** Stops daily counting entirely (Settings tracking pause). */
        fun stopCounting(context: Context) {
            context.startService(
                Intent(context, StepService::class.java).setAction(ACTION_STOP_SERVICE),
            )
        }
    }
}
