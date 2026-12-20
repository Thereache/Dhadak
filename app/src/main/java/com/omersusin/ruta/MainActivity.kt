package com.omersusin.ruta

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.omersusin.ruta.data.Calibration
import com.omersusin.ruta.data.GeoMath
import com.omersusin.ruta.data.RutaSettings
import com.omersusin.ruta.data.SettingsRepository
import com.omersusin.ruta.data.StatsRepository
import com.omersusin.ruta.data.StepRepository
import com.omersusin.ruta.data.WorkoutRepository
import com.omersusin.ruta.data.export.BackupWorkout
import com.omersusin.ruta.data.export.RutaExporter
import com.omersusin.ruta.data.db.RoutePointEntity
import com.omersusin.ruta.service.NowPlayingListenerService
import com.omersusin.ruta.service.StepService
import com.omersusin.ruta.data.db.WorkoutEntity
import com.omersusin.ruta.ui.history.CumulativeMapContent
import com.omersusin.ruta.ui.history.HistoryContent
import com.omersusin.ruta.ui.components.RutaDestination
import com.omersusin.ruta.ui.components.RutaNavBar
import com.omersusin.ruta.ui.history.WorkoutDetailContent
import com.omersusin.ruta.ui.home.HomeContent
import com.omersusin.ruta.ui.settings.SettingsContent
import com.omersusin.ruta.ui.share.ShareCardGenerator
import com.omersusin.ruta.ui.stats.StatsContent
import com.omersusin.ruta.ui.theme.RutaTheme
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import com.omersusin.ruta.data.HealthConnectWriter
import com.omersusin.ruta.service.HourlyReminderScheduler
import com.omersusin.ruta.ui.widget.RutaWidgetUpdater
import com.omersusin.ruta.ui.workout.FinishContent
import com.omersusin.ruta.ui.workout.FinishSummary
import com.omersusin.ruta.ui.workout.LiveWorkoutContent
import java.io.File
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng

/**
 * Notification tap from smart walk detection asks the app to start recording.
 * Only the non-exported [AutoStartActivity] trampoline may set this.
 * MainActivity is exported (launcher), so it must never honour this extra
 * from an incoming intent: any other app could otherwise force-start
 * precise GPS recording (audit SEC-01, Pass 1).
 */
const val EXTRA_AUTO_START_WORKOUT = "ruta.auto_start_workout"

private object PendingAutoStart {
    val value = MutableStateFlow(false)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Deliberately ignores EXTRA_AUTO_START_WORKOUT. See AutoStartActivity.
        val container = (application as RutaApp).container
        setContent {
            val topSettings by container.settingsRepository.settings
                .collectAsState(initial = com.omersusin.ruta.data.RutaSettings())
            val darkTheme = when (topSettings.themeMode) {
                "dark" -> true
                "light" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            RutaTheme(darkTheme = darkTheme) {
                RutaRoot(
                    container.stepRepository,
                    container.workoutRepository,
                    container.settingsRepository,
                    container.statsRepository,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Deliberately ignores EXTRA_AUTO_START_WORKOUT. See AutoStartActivity.
    }
}

/**
 * Non-exported trampoline for our own smart-walk notification.
 * Other apps cannot launch it (exported=false in the manifest), while
 * the PendingIntent our service creates can, because the system acts
 * with the creator's identity. It only forwards to MainActivity.
 */
class AutoStartActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_AUTO_START_WORKOUT, false) == true) {
            PendingAutoStart.value.value = true
        }
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
        )
        finish()
    }
}

private enum class RutaScreen { HOME, LIVE, FINISH, SETTINGS, STATS, HISTORY, WORKOUT_DETAIL, MAP }

/**
 * Wiring layer: runtime permissions, step service start, Room flows,
 * lightweight location updates for the map dot, and home <-> live screen
 * switching (state-based for now; Navigation Compose arrives with the
 * history/settings screens).
 *
 * Location here only centers the home map and moves its dot while visible
 * (1 s / 1 m). Workout route recording runs inside StepService with its
 * own stricter filtering.
 */
@Composable
private fun RutaRoot(
    stepRepository: StepRepository,
    workoutRepository: WorkoutRepository,
    settingsRepository: SettingsRepository,
    statsRepository: StatsRepository,
) {
    val context = LocalContext.current
    // Read the locale through Compose, not Context resources, so a language
    // change recomposes the share card instead of using a stale config.
    val locale = LocalConfiguration.current.locales[0]
    // Resource reads go through LocalResources so a configuration change
    // recomposes callers instead of serving a stale string.
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf(RutaScreen.HOME) }
    var mapFromHistory by remember { mutableStateOf(false) }
    var finishSummary by remember { mutableStateOf<FinishSummary?>(null) }
    var calibrating by remember { mutableStateOf(false) }
    var selectedWorkoutId by remember { mutableStateOf<Long?>(null) }
    var dataStatusText by remember { mutableStateOf<String?>(null) }
    var hcAvailable by remember { mutableStateOf(false) }
    var hcGranted by remember { mutableStateOf(false) }
    var hcStatusText by remember { mutableStateOf<String?>(null) }
    var aiText by remember { mutableStateOf<String?>(null) }
    var aiGenerating by remember { mutableStateOf(false) }
    var aiStatusText by remember { mutableStateOf<String?>(null) }
    var aiModels by remember { mutableStateOf<List<String>>(emptyList()) }

    // Refresh the home widget whenever the app comes to the foreground.
    LaunchedEffect(Unit) {
        RutaWidgetUpdater.updateAll(context)
    }

    var hasActivityPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val stepSensorAvailable = remember {
        (context.getSystemService(Context.SENSOR_SERVICE) as SensorManager)
            .getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    }
    val powerManager = remember {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    var batteryExempt by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val settings by remember(settingsRepository) {
        settingsRepository.settings
    }.collectAsState(initial = RutaSettings())

    // Opt-in hourly reminder alarm follows its toggle.
    LaunchedEffect(settings.hourlyReminderEnabled) {
        if (settings.hourlyReminderEnabled) {
            HourlyReminderScheduler.schedule(context)
        } else {
            HourlyReminderScheduler.cancel(context)
        }
    }

    // Health Connect (write-only): probe availability + grant state once.
    LaunchedEffect(Unit) {
        val available = withContext(Dispatchers.IO) {
            HealthConnectWriter.client(context) != null
        }
        hcAvailable = available
        if (available) {
            hcGranted = withContext(Dispatchers.IO) {
                HealthConnectWriter.hasWritePermission(context)
            }
        }
    }

    fun syncHealthConnect() {
        scope.launch {
            try {
                val written = withContext(Dispatchers.IO) {
                    HealthConnectWriter.writeRecentDays(
                        context,
                        stepRepository.getAllDaysOnce(),
                    )
                }
                hcStatusText = if (written > 0) {
                    resources.getString(R.string.hc_sync_sent, written)
                } else {
                    resources.getString(R.string.hc_sync_none)
                }
            } catch (error: Exception) {
                hcStatusText = resources.getString(
                    R.string.hc_sync_failed,
                    error.message ?: resources.getString(R.string.common_unknown_error),
                )
            }
        }
    }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        hcGranted = granted.contains(HealthPermission.getWritePermission(StepsRecord::class))
        if (hcGranted) syncHealthConnect()
    }

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasActivityPermission = granted
        if (granted && settings.trackingEnabled) StepService.start(context)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* FGS keeps running without it; the notification just stays hidden. */ }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasLocationPermission = granted }

    // Tracking pause: service follows the setting (also enforced inside the
    // service itself for boot starts). Permission prompts happen once below.
    LaunchedEffect(settings.trackingEnabled) {
        val activityGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACTIVITY_RECOGNITION,
        ) == PackageManager.PERMISSION_GRANTED
        if (settings.trackingEnabled) {
            if (activityGranted) StepService.start(context)
        } else {
            StepService.stopCounting(context)
        }
    }

    // One combined dialog: back-to-back single requests can make Android
    // auto-deny all but the first (audit finding: steps silently stayed 0).
    val multiPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        results[Manifest.permission.ACTIVITY_RECOGNITION]?.let { granted ->
            hasActivityPermission = granted
            if (granted && settings.trackingEnabled) StepService.start(context)
        }
        results[Manifest.permission.ACCESS_FINE_LOCATION]?.let { granted ->
            hasLocationPermission = granted
        }
    }

    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (!hasActivityPermission) needed += Manifest.permission.ACTIVITY_RECOGNITION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (!hasLocationPermission) needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (needed.isNotEmpty()) {
            multiPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    var today by remember { mutableStateOf(LocalDate.now()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Rolls dates over at midnight and refreshes permission
                // states after returning from system settings.
                today = LocalDate.now()
                hasActivityPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION,
                ) == PackageManager.PERMISSION_GRANTED
                hasLocationPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
                batteryExempt =
                    powerManager.isIgnoringBatteryOptimizations(context.packageName)
                if (hasActivityPermission && settings.trackingEnabled) {
                    StepService.start(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val monday = remember(today) { today.minusDays((today.dayOfWeek.value - 1).toLong()) }
    val todaySteps by remember(stepRepository, today) {
        stepRepository.observeTodaySteps(today.toEpochDay())
    }.collectAsState(initial = 0L)
    val todayHourlySteps by remember(stepRepository, today) {
        stepRepository.observeHourlyForDay(today.toEpochDay())
    }.collectAsState(initial = emptyMap())
    val weekSteps by remember(stepRepository, monday) {
        stepRepository.observeWeekSteps(monday.toEpochDay())
    }.collectAsState(initial = emptyMap())
    // Today screen strip is a rolling 7 days ending today, not the calendar week.
    val lastSevenDaysSteps by remember(stepRepository, today) {
        stepRepository.observeStepsBetween(today.toEpochDay() - 6, today.toEpochDay())
    }.collectAsState(initial = emptyMap())

    val lastRawSensorValue by remember(stepRepository) {
        stepRepository.observeLastRawSensorValue()
    }.collectAsState(initial = null)
    val nowPlaying by NowPlayingListenerService.state.collectAsState()
    val nowPlayingAccessGranted = remember(screen, settings.showNowPlaying) {
        NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }

    val restDays = remember(settings.restStartEpochDay, settings.restEndEpochDay) {
        if (settings.restEndEpochDay >= settings.restStartEpochDay &&
            settings.restEndEpochDay > 0L
        ) {
            (settings.restStartEpochDay..settings.restEndEpochDay).toSet()
        } else {
            emptySet()
        }
    }
    val stats by remember(statsRepository, settings.goalSteps, restDays, settings.strideMeters) {
        statsRepository.observeStats(settings.goalSteps, restDays, settings.strideMeters)
    }.collectAsState(initial = null)
    val allDays by remember(stepRepository) {
        stepRepository.observeAllDays()
    }.collectAsState(initial = emptyList())
    val allStepsByDay = remember(allDays) { allDays.associate { it.epochDay to it.steps } }
    // History paging is its own state so the archive keeps the month the
    // owner was reading while Stats may sit on another one.
    var historyMonthOffset by remember { mutableIntStateOf(0) }
    val historyMonth = remember(today, historyMonthOffset) {
        YearMonth.from(today).plusMonths(historyMonthOffset.toLong())
    }
    // Stats month paging: offset 0 = current month, negative goes back.
    var statsMonthOffset by remember { mutableIntStateOf(0) }
    val yearMonth = remember(today, statsMonthOffset) {
        YearMonth.from(today).plusMonths(statsMonthOffset.toLong())
    }
    val monthSteps by remember(stepRepository, yearMonth) {
        stepRepository.observeStepsBetween(
            yearMonth.atDay(1).toEpochDay(),
            yearMonth.atEndOfMonth().toEpochDay(),
        )
    }.collectAsState(initial = emptyMap())
    val prevMonthSteps by remember(stepRepository, yearMonth) {
        val prev = yearMonth.minusMonths(1)
        stepRepository.observeStepsBetween(
            prev.atDay(1).toEpochDay(),
            prev.atEndOfMonth().toEpochDay(),
        )
    }.collectAsState(initial = emptyMap())
    val manualDays by remember(stepRepository) {
        stepRepository.observeManualDays()
    }.collectAsState(initial = emptySet())
    val yearSteps by remember(stepRepository, yearMonth) {
        stepRepository.observeStepsBetween(
            yearMonth.atDay(1).withDayOfYear(1).toEpochDay(),
            yearMonth.atDay(1).withDayOfYear(1).plusYears(1).minusDays(1).toEpochDay(),
        )
    }.collectAsState(initial = emptyMap())

    val latestRouteEntities by remember(workoutRepository) {
        workoutRepository.observeLatestFinishedRoutePoints()
    }.collectAsState(initial = emptyList())
    val latestRoutePoints = remember(latestRouteEntities) {
        GeoMath.simplified(latestRouteEntities, 15.0)
            .map { LatLng(it.latitude, it.longitude) }
    }
    val latestBreakEntities by remember(workoutRepository) {
        workoutRepository.observeLatestFinishedBreakMarkers()
    }.collectAsState(initial = emptyList())
    val latestBreakPoints = remember(latestBreakEntities) {
        latestBreakEntities.map { LatLng(it.latitude, it.longitude) }
    }
    val latestMarkerEntities by remember(workoutRepository) {
        workoutRepository.observeLatestFinishedManualMarkers()
    }.collectAsState(initial = emptyList())
    val latestMarkerPoints = remember(latestMarkerEntities) {
        latestMarkerEntities.map { LatLng(it.latitude, it.longitude) }
    }

    val liveState by StepService.liveState.collectAsState()
    val liveRouteEntities by remember(liveState.workoutId, workoutRepository) {
        val id = liveState.workoutId
        if (id == null) flowOf(emptyList<RoutePointEntity>())
        else workoutRepository.observeRoutePoints(id)
    }.collectAsState(initial = emptyList())
    val liveRoutePoints = remember(liveRouteEntities) {
        GeoMath.simplified(liveRouteEntities, 10.0)
            .map { LatLng(it.latitude, it.longitude) }
    }
    val liveBreakEntities by remember(liveState.workoutId, workoutRepository) {
        val id = liveState.workoutId
        if (id == null) flowOf(emptyList())
        else workoutRepository.observeBreakMarkers(id)
    }.collectAsState(initial = emptyList())
    val liveBreakPoints = remember(liveBreakEntities) {
        liveBreakEntities.map { LatLng(it.latitude, it.longitude) }
    }
    val liveMarkerEntities by remember(liveState.workoutId, workoutRepository) {
        val id = liveState.workoutId
        if (id == null) flowOf(emptyList())
        else workoutRepository.observeManualMarkers(id)
    }.collectAsState(initial = emptyList())
    val liveMarkerPoints = remember(liveMarkerEntities) {
        liveMarkerEntities.map { LatLng(it.latitude, it.longitude) }
    }
    val splitsSeconds = remember(liveRouteEntities) {
        GeoMath.kmSplitsSeconds(liveRouteEntities)
    }

    val finishedWorkouts by remember(workoutRepository) {
        workoutRepository.observeFinishedWorkouts()
    }.collectAsState(initial = emptyList())

    // Cumulative map (P2): every stored point, grouped per workout.
    val allRoutePointEntities by remember(workoutRepository) {
        workoutRepository.observeAllRoutePoints()
    }.collectAsState(initial = emptyList())
    val allRouteSegments = remember(allRoutePointEntities) {
        // Display-side GPS outlier filter: drop points far from the
        // workout's median fix, then points that jump >300 m from the
        // last accepted one (network fixes indoors can jump kilometres
        // and would blow up the cumulative map bounds). Stored data is
        // untouched — this only affects what the cumulative map draws.
        allRoutePointEntities
            .groupBy { it.workoutId }
            .values
            .map { points ->
                val sorted = points.sortedBy { it.seq }
                val medianLat = sorted.map { it.latitude }.sorted()[sorted.size / 2]
                val medianLon = sorted.map { it.longitude }.sorted()[sorted.size / 2]
                val nearMedian = sorted.filter { point ->
                    GeoMath.distanceMeters(
                        point.latitude, point.longitude, medianLat, medianLon,
                    ) <= 1_000.0
                }
                val accepted = mutableListOf<LatLng>()
                nearMedian.forEach { point ->
                    val last = accepted.lastOrNull()
                    if (last == null) {
                        accepted += LatLng(point.latitude, point.longitude)
                    } else {
                        val stepMeters = GeoMath.distanceMeters(
                            last.latitude, last.longitude,
                            point.latitude, point.longitude,
                        )
                        // 25 m floor kills stationary jitter scribbles;
                        // 300 m ceiling kills remaining teleports.
                        if (stepMeters in 25.0..300.0) {
                            accepted += LatLng(point.latitude, point.longitude)
                        }
                    }
                }
                accepted
            }
            .filter { it.size >= 2 }
    }
    val cumulativeStats = remember(allRoutePointEntities) {
        com.omersusin.ruta.data.CumulativeStats.compute(
            allRoutePointEntities,
            System.currentTimeMillis(),
        )
    }

    // On-device insights (P3) + Sunday letter from the first insight.
    val insights = remember(allDays, finishedWorkouts, settings.goalSteps, today) {
        com.omersusin.ruta.data.InsightsEngine.build(
            days = allDays,
            workouts = finishedWorkouts,
            goalSteps = settings.goalSteps,
            today = today,
        )
    }
    val sundayLetter = remember(insights, today) {
        if (today.dayOfWeek == java.time.DayOfWeek.SUNDAY ||
            today.dayOfWeek == java.time.DayOfWeek.MONDAY
        ) {
            insights.firstOrNull()?.body
        } else {
            null
        }
    }

    // Workout detail flows (null until a workout is picked).
    val detailWorkout by remember(selectedWorkoutId, workoutRepository) {
        val id = selectedWorkoutId
        if (id == null) flowOf<WorkoutEntity?>(null)
        else workoutRepository.observeWorkout(id)
    }.collectAsState(initial = null)
    val detailRouteEntities by remember(selectedWorkoutId, workoutRepository) {
        val id = selectedWorkoutId
        if (id == null) flowOf(emptyList<RoutePointEntity>())
        else workoutRepository.observeRoutePoints(id)
    }.collectAsState(initial = emptyList())
    val detailBreaks by remember(selectedWorkoutId, workoutRepository) {
        val id = selectedWorkoutId
        if (id == null) flowOf(emptyList())
        else workoutRepository.observeBreakMarkers(id)
    }.collectAsState(initial = emptyList())
    val detailMarkers by remember(selectedWorkoutId, workoutRepository) {
        val id = selectedWorkoutId
        if (id == null) flowOf(emptyList())
        else workoutRepository.observeManualMarkers(id)
    }.collectAsState(initial = emptyList())
    val detailRoutePoints = remember(detailRouteEntities) {
        GeoMath.simplified(detailRouteEntities, 15.0)
            .map { LatLng(it.latitude, it.longitude) }
    }

    var nowPoint by remember { mutableStateOf<LatLng?>(null) }
    DisposableEffect(hasLocationPermission) {
        if (!hasLocationPermission) {
            onDispose { }
        } else {
            val locationManager =
                context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    // Ignore very coarse fixes for the map dot (workout
                    // recording filters much stricter inside the service).
                    if (location.accuracy <= 100f) {
                        nowPoint = LatLng(location.latitude, location.longitude)
                    }
                }

                override fun onProviderEnabled(provider: String) = Unit

                override fun onProviderDisabled(provider: String) = Unit

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            }
            // GPS + network together: indoor/no-GPS fixes still center the map.
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { it in locationManager.allProviders }
            for (provider in providers) {
                try {
                    locationManager.getLastKnownLocation(provider)?.let { last ->
                        if (last.accuracy <= 1000f) {
                            nowPoint = LatLng(last.latitude, last.longitude)
                        }
                    }
                    @Suppress("DEPRECATION")
                    locationManager.requestLocationUpdates(provider, 1000L, 1f, listener)
                } catch (e: SecurityException) {
                    // Permission revoked between check and request; ignore.
                } catch (e: IllegalArgumentException) {
                    // Provider vanished; map dot simply stays unset.
                }
            }
            onDispose { locationManager.removeUpdates(listener) }
        }
    }

    var pendingCameraPhoto by remember { mutableStateOf<File?>(null) }
    var pendingFinishPhoto by remember { mutableStateOf<File?>(null) }

    fun dropManualMarker(photoPath: String?) {
        val workoutId = liveState.workoutId
        val point = nowPoint
        if (workoutId == null || point == null) {
            if (photoPath != null) {
                scope.launch {
                    withContext(Dispatchers.IO) { File(photoPath).delete() }
                    Toast.makeText(
                        context,
                        resources.getString(R.string.photo_not_saved),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } else {
                Toast.makeText(
                    context,
                    resources.getString(R.string.live_waiting_location),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }
        scope.launch {
            try {
                workoutRepository.addManualMarker(
                    workoutId = workoutId,
                    latitude = point.latitude,
                    longitude = point.longitude,
                    atMillis = System.currentTimeMillis(),
                    photoPath = photoPath,
                )
            } catch (error: Exception) {
                if (photoPath != null) {
                    withContext(Dispatchers.IO) { File(photoPath).delete() }
                    Toast.makeText(
                        context,
                        resources.getString(R.string.photo_not_saved),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // Full-resolution capture writes straight into filesDir/photos through
    // FileProvider, so modern camera apps have a real output URI to write to.
    fun launchPhotoCapture(
        prefix: String,
        setPending: (File?) -> Unit,
        launchCamera: (Uri) -> Unit,
    ) {
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) {
                    val dir = File(context.filesDir, "photos")
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw IllegalStateException("Photo directory unavailable")
                    }
                    File(dir, "${prefix}_${System.currentTimeMillis()}.jpg").apply {
                        if (!exists() && !createNewFile()) {
                            throw IllegalStateException("Photo file unavailable")
                        }
                    }
                }
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    resources.getString(R.string.photo_not_saved),
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            val uri = try {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
            } catch (error: Exception) {
                withContext(Dispatchers.IO) { file.delete() }
                Toast.makeText(
                    context,
                    resources.getString(R.string.photo_not_saved),
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            setPending(file)
            try {
                launchCamera(uri)
            } catch (error: Exception) {
                setPending(null)
                withContext(Dispatchers.IO) { file.delete() }
                Toast.makeText(
                    context,
                    resources.getString(R.string.photo_not_saved),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraPhoto
        pendingCameraPhoto = null
        if (file != null) {
            if (!success) {
                scope.launch { withContext(Dispatchers.IO) { file.delete() } }
            } else {
                scope.launch {
                    val hasPhoto = withContext(Dispatchers.IO) {
                        if (file.exists() && file.length() > 0L) {
                            true
                        } else {
                            file.delete()
                            false
                        }
                    }
                    if (hasPhoto) {
                        dropManualMarker(file.absolutePath)
                    } else {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.photo_not_saved),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    // A finish sheet photo becomes a manual marker on the saved walk at its
    // last fix, so History detail already knows how to show and export it.
    val finishCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingFinishPhoto
        pendingFinishPhoto = null
        if (file != null) {
            if (!success) {
                scope.launch { withContext(Dispatchers.IO) { file.delete() } }
            } else {
                val summary = finishSummary
                if (summary == null) {
                    scope.launch {
                        withContext(Dispatchers.IO) { file.delete() }
                        Toast.makeText(
                            context,
                            resources.getString(R.string.photo_not_saved),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                } else {
                    val point = summary.routePoints.lastOrNull()
                    if (point == null) {
                        scope.launch {
                            withContext(Dispatchers.IO) { file.delete() }
                            Toast.makeText(
                                context,
                                resources.getString(R.string.finish_photo_no_route),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        val targetWorkoutId = summary.workoutId
                        val targetPoint = point
                        scope.launch {
                            val hasPhoto = withContext(Dispatchers.IO) {
                                if (file.exists() && file.length() > 0L) {
                                    true
                                } else {
                                    file.delete()
                                    false
                                }
                            }
                            if (!hasPhoto) {
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.photo_not_saved),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@launch
                            }
                            try {
                                workoutRepository.addManualMarker(
                                    workoutId = targetWorkoutId,
                                    latitude = targetPoint.latitude,
                                    longitude = targetPoint.longitude,
                                    atMillis = System.currentTimeMillis(),
                                    photoPath = file.absolutePath,
                                )
                            } catch (error: Exception) {
                                withContext(Dispatchers.IO) { file.delete() }
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.photo_not_saved),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                }
            }
        }
    }

    fun launchLivePhotoCapture() {
        launchPhotoCapture(
            prefix = "marker",
            setPending = { pendingCameraPhoto = it },
            launchCamera = { uri -> cameraLauncher.launch(uri) },
        )
    }

    fun launchFinishPhotoCapture() {
        launchPhotoCapture(
            prefix = "finish",
            setPending = { pendingFinishPhoto = it },
            launchCamera = { uri -> finishCameraLauncher.launch(uri) },
        )
    }

    // --- Data export/import (P1-B): files the user keeps ---

    fun shareExportFile(file: java.io.File, mimeType: String, chooserTitle: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun exportBackup() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val days = stepRepository.getAllDaysOnce()
                val backups = workoutRepository.getFinishedOnce().map { workout ->
                    BackupWorkout(
                        workout = workout,
                        points = workoutRepository.getRoutePointsOnce(workout.id),
                        markers = workoutRepository.getAllMarkersOnce(workout.id),
                    )
                }
                val json = RutaExporter.backupJson(days, backups, System.currentTimeMillis())
                val dir = java.io.File(context.cacheDir, "shared/exports").apply { mkdirs() }
                val stamp = java.time.LocalDate.now().toString()
                java.io.File(dir, "ruta-backup-$stamp.json").apply { writeText(json) }
            }
            dataStatusText = resources.getString(R.string.backup_ready, file.name)
            shareExportFile(file, "application/json", resources.getString(R.string.backup_share))
        }
    }

    fun exportCsv() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val csv = RutaExporter.dailyStepsCsv(stepRepository.getAllDaysOnce())
                val dir = java.io.File(context.cacheDir, "shared/exports").apply { mkdirs() }
                val stamp = java.time.LocalDate.now().toString()
                java.io.File(dir, "ruta-steps-$stamp.csv").apply { writeText(csv) }
            }
            dataStatusText = resources.getString(R.string.csv_ready, file.name)
            shareExportFile(file, "text/csv", resources.getString(R.string.csv_share))
        }
    }

    fun exportKml() {
        val workout = detailWorkout ?: return
        val points = detailRouteEntities
        if (points.isEmpty()) {
            Toast.makeText(context, resources.getString(R.string.route_missing), Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val kml = RutaExporter.workoutKml(workout, points)
                val dir = java.io.File(context.cacheDir, "shared/exports").apply { mkdirs() }
                val stamp = java.time.LocalDate.now().toString()
                java.io.File(dir, "ruta-run-$stamp.kml").apply { writeText(kml) }
            }
            shareExportFile(file, "application/vnd.google-earth.kml+xml", resources.getString(R.string.kml_share))
        }
    }

    fun exportGpx() {
        val workout = detailWorkout ?: return
        val points = detailRouteEntities
        if (points.isEmpty()) {
            Toast.makeText(context, resources.getString(R.string.route_missing), Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val gpx = RutaExporter.workoutGpx(workout, points)
                val dir = java.io.File(context.cacheDir, "shared/exports").apply { mkdirs() }
                val stamp = java.time.LocalDate.now().toString()
                java.io.File(dir, "ruta-run-$stamp.gpx").apply { writeText(gpx) }
            }
            shareExportFile(file, "application/gpx+xml", resources.getString(R.string.gpx_share))
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && liveState.isRecording) {
            dataStatusText = resources.getString(R.string.restore_blocked_recording)
        } else if (uri != null) {
            scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: throw IllegalArgumentException(
                                resources.getString(R.string.restore_file_unreadable),
                            )
                    }
                    val backup = RutaExporter.parseBackupJson(text)
                    stepRepository.importDays(backup.days)
                    val inserted = workoutRepository.importWorkouts(backup.workouts)
                    dataStatusText = resources.getString(
                        R.string.restore_done,
                        backup.days.size,
                        inserted,
                    )
                } catch (error: Exception) {
                    dataStatusText = resources.getString(
                        R.string.restore_failed,
                        error.message ?: resources.getString(R.string.restore_invalid),
                    )
                }
            }
        }
    }

    /** Auto-loads the provider model list after key save (and on manual refresh). */
    fun fetchAiModels(providerId: String, keyPlain: String) {
        scope.launch {
            try {
                val key = keyPlain.ifBlank {
                    withContext(Dispatchers.IO) {
                        com.omersusin.ruta.data.AiKeyStore.decrypt(settings.aiKeyCipher)
                    } ?: ""
                }
                if (key.isBlank()) {
                    aiStatusText = resources.getString(R.string.ai_need_key_for_models)
                    return@launch
                }
                val provider = com.omersusin.ruta.data.AiInsightsClient.providerById(providerId)
                val models = com.omersusin.ruta.data.AiInsightsClient.fetchModels(provider, key)
                aiModels = models
                aiStatusText = if (models.isEmpty()) {
                    resources.getString(R.string.ai_models_empty, provider.displayName)
                } else {
                    resources.getString(R.string.ai_models_found, models.size, provider.displayName)
                }
            } catch (error: com.omersusin.ruta.data.AiInsightsClient.AiException) {
                aiStatusText = error.message
            } catch (error: Exception) {
                aiStatusText = resources.getString(
                    R.string.ai_models_failed,
                    error.message ?: resources.getString(R.string.common_network_error),
                )
            }
        }
    }

    fun saveAiConfig(providerId: String, model: String, keyPlain: String) {
        scope.launch {
            val cipher = if (keyPlain.isBlank()) {
                settings.aiKeyCipher
            } else {
                withContext(Dispatchers.IO) { com.omersusin.ruta.data.AiKeyStore.encrypt(keyPlain) }
            }
            val effectiveModel = model.ifBlank {
                com.omersusin.ruta.data.AiInsightsClient.providerById(providerId).defaultModel
            }
            settingsRepository.setAiConfig(providerId, effectiveModel, cipher)
            aiStatusText = if (cipher.isBlank()) {
                resources.getString(R.string.ai_key_empty)
            } else {
                resources.getString(
                    R.string.ai_config_saved,
                    com.omersusin.ruta.data.AiInsightsClient.providerById(providerId).displayName,
                )
            }
            if (cipher.isNotBlank()) fetchAiModels(providerId, keyPlain)
        }
    }

    fun clearAiKey() {
        scope.launch {
            settingsRepository.clearAiKey()
            aiText = null
            aiStatusText = resources.getString(R.string.ai_key_deleted)
        }
    }

    fun testAiConnection(providerId: String, model: String, keyPlain: String) {
        scope.launch {
            aiStatusText = resources.getString(R.string.ai_testing)
            try {
                val key = keyPlain.ifBlank {
                    withContext(Dispatchers.IO) {
                        com.omersusin.ruta.data.AiKeyStore.decrypt(settings.aiKeyCipher)
                    } ?: ""
                }
                if (key.isBlank()) {
                    aiStatusText = resources.getString(R.string.ai_need_key)
                    return@launch
                }
                val provider = com.omersusin.ruta.data.AiInsightsClient.providerById(providerId)
                com.omersusin.ruta.data.AiInsightsClient.testConnection(
                    provider,
                    model.ifBlank { provider.defaultModel },
                    key,
                )
                aiStatusText = resources.getString(R.string.ai_connection_ok, provider.displayName)
            } catch (error: com.omersusin.ruta.data.AiInsightsClient.AiException) {
                aiStatusText = error.message
            } catch (error: Exception) {
                aiStatusText = resources.getString(
                    R.string.ai_connection_failed,
                    error.message ?: resources.getString(R.string.common_network_error),
                )
            }
        }
    }

    fun generateAiInsight() {
        if (aiGenerating) return
        scope.launch {
            aiGenerating = true
            try {
                val key = withContext(Dispatchers.IO) {
                    com.omersusin.ruta.data.AiKeyStore.decrypt(settings.aiKeyCipher)
                }
                if (key.isNullOrBlank()) {
                    aiText = insights.firstOrNull()?.body
                    return@launch
                }
                // SEC-06 defense in depth: never build or send the payload
                // without consent for this exact provider and payload
                // version, even if a caller bypasses the Stats UI gate.
                val consentValid = settings.aiConsentProvider == settings.aiProvider &&
                    settings.aiConsentPayloadVersion ==
                    com.omersusin.ruta.data.AiInsightsClient.PAYLOAD_VERSION
                if (!consentValid) {
                    aiText = insights.firstOrNull()?.body
                    return@launch
                }
                val payload = com.omersusin.ruta.data.AiInsightsClient.buildPayloadJson(
                    days = allDays,
                    workouts = finishedWorkouts,
                    goalSteps = settings.goalSteps,
                    today = today,
                    useKm = settings.useKm,
                )
                val hash = com.omersusin.ruta.data.AiInsightsClient.payloadHash(payload)
                if (hash == settings.aiCacheHash && settings.aiCacheText.isNotBlank()) {
                    aiText = settings.aiCacheText
                    return@launch
                }
                val provider = com.omersusin.ruta.data.AiInsightsClient.providerById(settings.aiProvider)
                val model = settings.aiModel.ifBlank { provider.defaultModel }
                val reply = com.omersusin.ruta.data.AiInsightsClient.generate(
                    provider, model, key, payload,
                )
                if (com.omersusin.ruta.data.AiInsightsClient.numbersGrounded(reply, payload)) {
                    aiText = reply
                    settingsRepository.setAiCache(reply, hash)
                } else {
                    // Ungrounded numbers: fall back to the local template.
                    aiText = insights.firstOrNull()?.body
                }
            } catch (error: Exception) {
                aiText = insights.firstOrNull()?.body
            } finally {
                aiGenerating = false
            }
        }
    }


    fun shareCardWith(
        dateText: String,
        distanceText: String,
        durationText: String,
        stepsText: String,
    ) {
        val points = latestRoutePoints
        if (points.size < 2) {
            Toast.makeText(
                context,
                resources.getString(R.string.share_no_workout),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                ShareCardGenerator.generate(
                    context = context,
                    points = points,
                    dateText = dateText,
                    distanceText = distanceText,
                    durationText = durationText,
                    stepsText = stepsText,
                )
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, resources.getString(R.string.common_share)))
        }
    }

    fun shareCard() {
        val workout = stats?.latestWorkout ?: return
        val dateText = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
            .format(
                Instant.ofEpochMilli(workout.startedAtMillis)
                    .atZone(ZoneId.systemDefault()).toLocalDate(),
            )
        val distanceValue = if (settings.useKm) {
            workout.distanceMeters / 1000.0
        } else {
            workout.distanceMeters / 1609.344
        }
        shareCardWith(
            dateText = dateText,
            distanceText = String.format(
                locale,
                "%.1f %s",
                distanceValue,
                if (settings.useKm) "km" else "mi",
            ),
            durationText = resources.getString(
                R.string.finish_share_duration,
                workout.durationSeconds / 60,
            ),
            stepsText = resources.getString(
                R.string.finish_share_steps,
                NumberFormat.getIntegerInstance(locale).format(workout.steps),
            ),
        )
    }

    /** Monthly recap card (P4): totals for the month shown in Stats. */
    fun shareMonthCard() {
        val totalSteps = monthSteps.values.sum()
        if (totalSteps <= 0L) {
            Toast.makeText(
                context,
                resources.getString(R.string.share_month_empty),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val monthWorkouts = finishedWorkouts.count { workout ->
            YearMonth.from(
                Instant.ofEpochMilli(workout.startedAtMillis).atZone(ZoneId.systemDefault()),
            ) == yearMonth
        }
        val distanceValue = if (settings.useKm) {
            totalSteps * settings.strideMeters / 1000.0
        } else {
            totalSteps * settings.strideMeters / 1609.344
        }
        val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
            .format(yearMonth)
            .replaceFirstChar { it.uppercase(locale) }
        shareCardWith(
            dateText = monthTitle,
            distanceText = String.format(
                locale,
                "%.1f ${if (settings.useKm) "km" else "mi"}",
                distanceValue,
            ),
            durationText = resources.getString(R.string.stats_walks_count, monthWorkouts),
            stepsText = resources.getString(
                R.string.finish_share_steps,
                NumberFormat.getIntegerInstance(locale).format(totalSteps),
            ),
        )
    }

    fun startWorkout(mode: String = "run") {
        if (!hasActivityPermission || !hasLocationPermission) {
            Toast.makeText(
                context,
                resources.getString(R.string.start_permission_needed),
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        scope.launch {
            val startedAt = System.currentTimeMillis()
            val workoutId = workoutRepository.startWorkout(startedAt, mode)
            StepService.startWorkout(context, workoutId, startedAt, mode)
            screen = RutaScreen.LIVE
        }
    }

    fun finishWorkout() {
        scope.launch {
            calibrating = false
            val snapshot = StepService.liveState.value
            val workoutId = snapshot.workoutId
            if (workoutId == null) {
                StepService.stopWorkout(context)
                screen = RutaScreen.HOME
                return@launch
            }
            val endedAt = System.currentTimeMillis()
            // First real GPS walk calibrates stride when never set, but only
            // through the same step policy and stride bounds as the guided walk.
            if (!settings.strideCalibrated && snapshot.steps >= Calibration.TARGET_STEPS) {
                Calibration.sampledStride(snapshot.distanceMeters, snapshot.steps)?.let { stride ->
                    settingsRepository.setStrideMeters(stride)
                }
            }
            workoutRepository.finishWorkout(
                workoutId = workoutId,
                endedAtMillis = endedAt,
                distanceMeters = snapshot.distanceMeters,
                durationSeconds = snapshot.movingSeconds,
                totalDurationSeconds = snapshot.totalSeconds,
                steps = snapshot.steps,
            )
            val workout = workoutRepository.getWorkoutOnce(workoutId)
            val route = workoutRepository.getRoutePointsOnce(workoutId)
            val summary = FinishSummary(
                workoutId = workoutId,
                startedAtMillis = workout?.startedAtMillis
                    ?: (endedAt - snapshot.totalSeconds * 1000L),
                endedAtMillis = workout?.endedAtMillis ?: endedAt,
                steps = snapshot.steps,
                distanceMeters = snapshot.distanceMeters,
                movingSeconds = snapshot.movingSeconds,
                totalSeconds = snapshot.totalSeconds,
                splitsSeconds = GeoMath.kmSplitsSeconds(route),
                routePoints = route.map { LatLng(it.latitude, it.longitude) },
                title = workout?.title,
                note = workout?.note,
                mode = workout?.mode ?: snapshot.mode,
                gearId = workout?.gearId,
            )
            StepService.stopWorkout(context)
            finishSummary = summary
            screen = RutaScreen.FINISH
        }
    }

    fun shareFinish(summary: FinishSummary) {
        if (summary.routePoints.size < 2) {
            Toast.makeText(
                context,
                resources.getString(R.string.finish_share_empty),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        scope.launch {
            val dateText = DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(
                Instant.ofEpochMilli(summary.startedAtMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate(),
            )
            val distance = if (settings.useKm) {
                summary.distanceMeters / 1000.0
            } else {
                summary.distanceMeters / 1609.344
            }
            val distanceText = String.format(
                locale,
                "%.1f %s",
                distance,
                if (settings.useKm) "km" else "mi",
            )
            val durationText = resources.getString(
                R.string.finish_share_duration,
                summary.movingSeconds / 60,
            )
            val stepsText = resources.getString(
                R.string.finish_share_steps,
                NumberFormat.getInstance(locale).format(summary.steps),
            )
            val file = withContext(Dispatchers.IO) {
                ShareCardGenerator.generate(
                    context = context,
                    points = summary.routePoints,
                    dateText = dateText,
                    distanceText = distanceText,
                    durationText = durationText,
                    stepsText = stepsText,
                )
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, resources.getString(R.string.common_share)),
            )
        }
    }

    /** Ends a calibration walk: save measured stride, discard the workout. */
    fun finishCalibration() {
        scope.launch {
            val snapshot = StepService.liveState.value
            val workoutId = snapshot.workoutId
            Calibration.sampledStride(snapshot.distanceMeters, snapshot.steps)?.let { stride ->
                settingsRepository.setStrideMeters(stride)
            }
            if (workoutId != null) {
                workoutRepository.deleteWorkout(workoutId)
                StepService.stopWorkout(context)
            }
            calibrating = false
            screen = RutaScreen.HOME
        }
    }

    // Smart-detection notification tap: start recording right away.
    val pendingAutoStart by PendingAutoStart.value.collectAsState()
    LaunchedEffect(pendingAutoStart, liveState.isRecording) {
        if (pendingAutoStart && !liveState.isRecording) {
            PendingAutoStart.value.value = false
            startWorkout()
        }
    }

    // Calibration closes on the step policy, never on a fixed distance.
    LaunchedEffect(liveState.steps, liveState.distanceMeters, calibrating) {
        if (calibrating && Calibration.isComplete(liveState.steps, liveState.distanceMeters)) {
            finishCalibration()
        }
    }

    BackHandler(enabled = screen != RutaScreen.HOME) {
        // Leaving the live screen does not stop recording; the service
        // keeps the workout alive and the home pill offers to return.
        if (screen == RutaScreen.FINISH) finishSummary = null
        screen = when (screen) {
            RutaScreen.WORKOUT_DETAIL -> RutaScreen.HISTORY
            RutaScreen.MAP -> if (mapFromHistory) RutaScreen.HISTORY else RutaScreen.HOME
            else -> RutaScreen.HOME
        }
    }

    val rootTokens = RutaThemeTokens.extended
    Box(modifier = Modifier.fillMaxSize().background(rootTokens.paper)) {
        AnimatedVisibility(
            visible = screen == RutaScreen.HOME,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            HomeContent(
                stepsToday = todaySteps,
                goalSteps = settings.goalSteps,
                weekSteps = lastSevenDaysSteps,
                todayEpochDay = today.toEpochDay(),
                streakDays = stats?.streakDays ?: 0,
                nowPoint = nowPoint,
                routePoints = latestRoutePoints,
                breakPoints = latestBreakPoints,
                markerPoints = latestMarkerPoints,
                isRecording = liveState.isRecording,
                onSettingsClick = { screen = RutaScreen.SETTINGS },
                onStartWalkClick = {
                    if (liveState.isRecording) {
                        screen = RutaScreen.LIVE
                    } else {
                        startWorkout()
                    }
                },
                onOpenHistory = { screen = RutaScreen.HISTORY },
                onOpenStats = { screen = RutaScreen.STATS },
                showActivityPermissionBanner = !hasActivityPermission,
                onGrantActivityClick = {
                    activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                },
                showCalibrationBanner =
                    !settings.strideCalibrated && !settings.calibrationBannerDismissed,
                onCalibrateClick = {
                    calibrating = true
                    startWorkout()
                },
                onCalibrateDismiss = {
                    scope.launch { settingsRepository.setCalibrationBannerDismissed() }
                },
                useKm = settings.useKm,
                strideMeters = settings.strideMeters,
            )
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.LIVE,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            LiveWorkoutContent(
            routePoints = liveRoutePoints,
            nowPoint = nowPoint,
            state = liveState,
            splitsSeconds = splitsSeconds,
            onPauseResumeClick = {
                if (liveState.isPaused) {
                    StepService.resumeWorkout(context)
                } else {
                    StepService.pauseWorkout(context)
                }
            },
            onFinishClick = { finishWorkout() },
            onBackClick = { screen = RutaScreen.HOME },
            weightKg = settings.weightKg.takeIf { it > 0f } ?: 70f,
            strideMeters = settings.strideMeters,
            useKm = settings.useKm,
            breakPoints = liveBreakPoints,
            markerPoints = liveMarkerPoints,
            showMarkerControls = settings.showMarkerControls,
            calibrating = calibrating,
            onMarkerClick = { dropManualMarker(null) },
            onCameraClick = { launchLivePhotoCapture() },
            onMusicPreviousClick = { NowPlayingListenerService.skipToPrevious() },
            onMusicPlayPauseClick = {
                if (nowPlaying.isPlaying) {
                    NowPlayingListenerService.pause()
                } else {
                    NowPlayingListenerService.play()
                }
            },
            onMusicNextClick = { NowPlayingListenerService.skipToNext() },
            nowPlaying = nowPlaying,
            showNowPlaying = settings.showNowPlaying && nowPlayingAccessGranted,
            onStartIntervals = { plan ->
                StepService.startIntervals(
                    context,
                    plan.workSeconds,
                    plan.restSeconds,
                    plan.rounds,
                )
            },
            onStopIntervals = { StepService.stopIntervals(context) },
            )
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.FINISH,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            val summary = finishSummary
            if (summary != null) {
                FinishContent(
                    summary = summary,
                    useKm = settings.useKm,
                    onClose = {
                        finishSummary = null
                        screen = RutaScreen.HOME
                    },
                    onDone = {
                        finishSummary = null
                        screen = RutaScreen.HOME
                    },
                    onTitleSave = { title ->
                        val current = finishSummary
                        finishSummary = current?.copy(title = title)
                        if (current != null) {
                            scope.launch {
                                workoutRepository.updateWorkoutJournal(
                                    current.workoutId,
                                    title,
                                    current.note,
                                )
                            }
                        }
                    },
                    onNoteSave = { note ->
                        val current = finishSummary
                        finishSummary = current?.copy(note = note)
                        if (current != null) {
                            scope.launch {
                                workoutRepository.updateWorkoutJournal(
                                    current.workoutId,
                                    current.title,
                                    note,
                                )
                            }
                        }
                    },
                    onAddPhoto = { launchFinishPhotoCapture() },
                    onShare = { shareFinish(summary) },
                    shoes = settings.shoes,
                    onGearSelect = { gearId ->
                        val current = finishSummary
                        finishSummary = current?.copy(gearId = gearId)
                        if (current != null) {
                            scope.launch {
                                workoutRepository.setWorkoutGear(current.workoutId, gearId)
                            }
                        }
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.MAP,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            CumulativeMapContent(
                allRouteSegments = allRouteSegments,
                exploredCells = cumulativeStats.exploredCells,
                newCellsThisMonth = cumulativeStats.newCellsThisMonth,
                cumulativeKm = cumulativeStats.totalDistanceKm,
                useKm = settings.useKm,
                onBackClick = { screen = if (mapFromHistory) RutaScreen.HISTORY else RutaScreen.HOME },
            )
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.HISTORY,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            HistoryContent(
                month = historyMonth,
                stepsByDay = allStepsByDay,
                workouts = finishedWorkouts,
                routePoints = allRoutePointEntities,
                goalSteps = settings.goalSteps,
                todayEpochDay = today.toEpochDay(),
                useKm = settings.useKm,
                onPrevMonthClick = { historyMonthOffset -= 1 },
                onNextMonthClick = {
                    if (historyMonth < YearMonth.from(today)) historyMonthOffset += 1
                },
                onOpenMapClick = {
                    mapFromHistory = true
                    screen = RutaScreen.MAP
                },
                onWorkoutClick = { workoutId ->
                    selectedWorkoutId = workoutId
                    screen = RutaScreen.WORKOUT_DETAIL
                },
                onStartWalkClick = { startWorkout() },
                navBar = {
                    RutaNavBar(
                        selected = RutaDestination.History,
                        onSelect = { destination ->
                            when (destination) {
                                RutaDestination.Home -> screen = RutaScreen.HOME
                                RutaDestination.History -> Unit
                                RutaDestination.Stats -> screen = RutaScreen.STATS
                            }
                        },
                    )
                },
            )
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.WORKOUT_DETAIL,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            val workout = detailWorkout
            if (workout != null) {
                WorkoutDetailContent(
                    workout = workout,
                    routePoints = detailRoutePoints,
                    breakMarkers = detailBreaks,
                    manualMarkers = detailMarkers,
                    weightKg = settings.weightKg.takeIf { it > 0f } ?: 70f,
                    useKm = settings.useKm,
                    onNoteSave = { markerId, note ->
                        scope.launch { workoutRepository.updateMarkerNote(markerId, note) }
                    },
                    onBackClick = { screen = RutaScreen.HISTORY },
                    onExportGpxClick = { exportGpx() },
                    onExportKmlClick = { exportKml() },
                    routeEntities = detailRouteEntities,
                    shoes = settings.shoes,
                    onGearSelect = { gearId ->
                        scope.launch { workoutRepository.setWorkoutGear(workout.id, gearId) }
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.STATS,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            StatsContent(
            snapshot = stats,
            monthSteps = monthSteps,
            weekSteps = weekSteps,
            mondayEpochDay = monday.toEpochDay(),
            goalSteps = settings.goalSteps,
            strideMeters = settings.strideMeters,
            useKm = settings.useKm,
            shareEnabled = latestRoutePoints.size >= 2,
            onShareClick = { shareCard() },
            onBackClick = { screen = RutaScreen.HOME },
            monthOffset = statsMonthOffset,
            onMonthOffsetChange = { statsMonthOffset = it },
            prevMonthSteps = prevMonthSteps,
            yearSteps = yearSteps,
            manualDays = manualDays,
            monthlyWalkInputs = finishedWorkouts.map {
                com.omersusin.ruta.data.MonthlyChallenge.WalkInput(
                    it.startedAtMillis,
                    it.distanceMeters,
                )
            },
            todayHourlySteps = todayHourlySteps,
            insights = insights,
            onShareMonthClick = { shareMonthCard() },
            aiText = aiText ?: settings.aiCacheText.takeIf { it.isNotBlank() },
            aiGenerating = aiGenerating,
            hasAiKey = settings.aiKeyCipher.isNotBlank(),
            // SEC-06: consent is valid only for the current provider and
            // the current payload version. An old timestamp alone no
            // longer counts (existing installs re-consent once).
            aiConsentGiven = settings.aiConsentProvider == settings.aiProvider &&
                settings.aiConsentPayloadVersion ==
                com.omersusin.ruta.data.AiInsightsClient.PAYLOAD_VERSION,
            aiProviderName = com.omersusin.ruta.data.AiInsightsClient
                .providerById(settings.aiProvider).displayName,
            aiRetentionNote = com.omersusin.ruta.data.AiInsightsClient
                .providerById(settings.aiProvider).retentionNote,
            onGenerateAiClick = { generateAiInsight() },
            onAiConsent = {
                scope.launch {
                    settingsRepository.setAiConsent(
                        settings.aiProvider,
                        com.omersusin.ruta.data.AiInsightsClient.PAYLOAD_VERSION,
                        System.currentTimeMillis(),
                    )
                }
            },
            onOpenAiSettingsClick = { screen = RutaScreen.SETTINGS },
            onCorrectSteps = { epochDay, steps ->
                scope.launch {
                    stepRepository.correctDaySteps(
                        epochDay,
                        steps,
                        System.currentTimeMillis(),
                    )
                }
            },
            modeCounts = finishedWorkouts.groupingBy { it.mode }.eachCount(),
            weeklyGoalKm = settings.weeklyGoalKm,
            finishedWorkouts = finishedWorkouts,
            navBar = {
                RutaNavBar(
                    selected = RutaDestination.Stats,
                    onSelect = { destination ->
                        when (destination) {
                            RutaDestination.Home -> screen = RutaScreen.HOME
                            RutaDestination.History -> screen = RutaScreen.HISTORY
                            RutaDestination.Stats -> Unit
                        }
                    },
                )
            },
            )
        }

        AnimatedVisibility(
            visible = screen == RutaScreen.SETTINGS,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(1)),
        ) {
            SettingsContent(
            settings = settings,
            onBackClick = { screen = RutaScreen.HOME },
            onGoalChange = { goal -> scope.launch { settingsRepository.setGoalSteps(goal) } },
            onWeeklyGoalChange = { km ->
                scope.launch { settingsRepository.setWeeklyGoalKm(km) }
            },
            finishedWorkouts = finishedWorkouts,
            onAddShoe = { name, startingKm, limitKm ->
                scope.launch {
                    settingsRepository.addShoe(name, startingKm, limitKm)
                }
            },
            onUpdateShoe = { shoe ->
                scope.launch { settingsRepository.updateShoe(shoe) }
            },
            onRemoveShoe = { shoeId ->
                scope.launch {
                    settingsRepository.removeShoe(shoeId)
                    workoutRepository.clearGearAssignments(shoeId)
                }
            },
            onUseKmChange = { useKm -> scope.launch { settingsRepository.setUseKm(useKm) } },
            onStrideChange = { stride ->
                scope.launch { settingsRepository.setStrideMeters(stride) }
            },
            onTrackingChange = { enabled ->
                scope.launch { settingsRepository.setTrackingEnabled(enabled) }
            },
            onAutoPauseChange = { enabled ->
                scope.launch { settingsRepository.setAutoPauseEnabled(enabled) }
            },
            onVoiceCuesChange = { enabled ->
                scope.launch { settingsRepository.setVoiceCuesEnabled(enabled) }
            },
            onSmartDetectChange = { enabled ->
                scope.launch { settingsRepository.setSmartWalkDetectEnabled(enabled) }
            },
            onAutoRecordChange = { enabled ->
                scope.launch { settingsRepository.setAutoRecordEnabled(enabled) }
            },
            onAutoRecordDelayChange = { minutes ->
                scope.launch { settingsRepository.setAutoRecordDelayMinutes(minutes) }
            },
            onShowMarkerControlsChange = { shown ->
                scope.launch { settingsRepository.setShowMarkerControls(shown) }
            },
            onCalibrateClick = {
                calibrating = true
                startWorkout()
            },
            onHeightChange = { cm -> scope.launch { settingsRepository.setHeightCm(cm) } },
            onWeightChange = { kg -> scope.launch { settingsRepository.setWeightKg(kg) } },
            onShowNowPlayingChange = { shown ->
                scope.launch { settingsRepository.setShowNowPlaying(shown) }
            },
            onHourlyReminderChange = { enabled ->
                scope.launch { settingsRepository.setHourlyReminderEnabled(enabled) }
            },
            onRestModeChange = { enabled ->
                scope.launch { settingsRepository.setRestMode(enabled, today.toEpochDay()) }
            },
            nowPlayingAccessGranted = nowPlayingAccessGranted,
            onNowPlayingAccessClick = {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                )
            },
            stepSensorAvailable = stepSensorAvailable,
            batteryExempt = batteryExempt,
            onRequestBatteryExemptionClick = {
                // Reliability pack: ask the system battery exemption (Stepsy
                // pattern). Fall back to App info if the OEM settings
                // activity is missing. State refreshes on ON_RESUME.
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                            .setData(Uri.parse("package:${context.packageName}")),
                    )
                } catch (error: Exception) {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:${context.packageName}")),
                        )
                    } catch (ignored: Exception) {
                        // No settings surface on this ROM; Diagnostics row
                        // keeps showing Off honestly.
                    }
                }
            },
            activityGranted = hasActivityPermission,
            lastRawSensorValue = lastRawSensorValue,
            locationGranted = hasLocationPermission,
            onRequestLocationClick = {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            },
            onOpenSystemSettingsClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    },
                )
            },
            onExportBackupClick = { exportBackup() },
            onExportCsvClick = { exportCsv() },
            onImportClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            dataStatusText = dataStatusText,
            hcAvailable = hcAvailable,
            hcGranted = hcGranted,
            onHcConnectClick = {
                // Device finding DT-18: on this ROM the system permission
                // controller crash-loops when the Health Connect grant
                // screen opens. Ruta itself does not crash, but never
                // launch blind: check availability first and turn any
                // launch failure into a visible status line.
                if (!hcAvailable) {
                    hcStatusText = resources.getString(R.string.hc_unavailable_status)
                } else {
                    try {
                        hcPermissionLauncher.launch(
                            setOf(HealthPermission.getWritePermission(StepsRecord::class)),
                        )
                    } catch (error: Exception) {
                        hcStatusText = resources.getString(
                            R.string.hc_permission_failed,
                            error.message ?: resources.getString(R.string.common_unknown_error),
                        )
                    }
                }
            },
            onHcSyncClick = { syncHealthConnect() },
            hcStatusText = hcStatusText,
            aiProvider = settings.aiProvider,
            aiModel = settings.aiModel,
            hasAiKey = settings.aiKeyCipher.isNotBlank(),
            aiStatusText = aiStatusText,
            onAiSave = { provider, model, key -> saveAiConfig(provider, model, key) },
            onAiClear = { clearAiKey() },
            onAiTest = { provider, model, key -> testAiConnection(provider, model, key) },
            aiModels = aiModels,
            onAiFetchModels = { provider, key -> fetchAiModels(provider, key) },
            onThemeModeChange = { mode ->
                scope.launch { settingsRepository.setThemeMode(mode) }
            },
            )
        }
    }
}

