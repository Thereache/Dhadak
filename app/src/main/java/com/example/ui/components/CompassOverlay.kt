package com.example.ui.components

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.model.SimplePoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class MapCameraMode {
    NONE,
    FOLLOW,
    COMPASS
}

internal const val HEADING_DEADBAND_DEGREES = 2.5
internal const val GPS_BEARING_MIN_SPEED_MPS = 1.2
private const val HEADING_SMOOTH_ALPHA = 0.18
private const val DECLINATION_RECOMPUTE_MS = 5 * 60 * 1000L
private const val DECLINATION_RECOMPUTE_DEG = 0.05

internal fun normalizeDegrees(degrees: Double): Double {
    val mod = degrees % 360.0
    return if (mod < 0.0) mod + 360.0 else mod
}

internal fun shortestAngleDelta(fromDegrees: Double, toDegrees: Double): Double {
    var diff = (toDegrees - fromDegrees) % 360.0
    if (diff > 180.0) diff -= 360.0
    if (diff < -180.0) diff += 360.0
    return diff
}

internal fun cardinalDirectionLabel(headingDegrees: Double): String {
    val normalized = normalizeDegrees(headingDegrees)
    val index = ((normalized + 22.5) / 45.0).toInt() % 8
    return when (index) {
        0 -> "N"
        1 -> "NE"
        2 -> "E"
        3 -> "SE"
        4 -> "S"
        5 -> "SW"
        6 -> "W"
        else -> "NW"
    }
}

/**
 * Selects GPS bearing when moving above [minMovingSpeedMps], falling back to the
 * declination-corrected compass sensor azimuth when stationary or slow.
 */
internal fun selectHeadingDegrees(
    sensorTrueHeadingDegrees: Double?,
    gpsBearingDegrees: Double?,
    gpsSpeedMps: Double,
    minMovingSpeedMps: Double = GPS_BEARING_MIN_SPEED_MPS
): Double? {
    val validGpsBearing = gpsBearingDegrees?.takeIf { it.isFinite() }?.let(::normalizeDegrees)
    return if (validGpsBearing != null && gpsSpeedMps >= minMovingSpeedMps) {
        validGpsBearing
    } else {
        sensorTrueHeadingDegrees?.takeIf { it.isFinite() }?.let(::normalizeDegrees) ?: validGpsBearing
    }
}

/**
 * Smooths heading updates across the 359° -> 0° wrap boundary and suppresses jitter
 * smaller than [deadbandDegrees].
 */
internal class HeadingSmoother(
    private val alpha: Double = HEADING_SMOOTH_ALPHA,
    private val deadbandDegrees: Double = HEADING_DEADBAND_DEGREES
) {
    private var smoothed: Double? = null
    private var lastEmitted: Double? = null

    fun update(rawDegrees: Double): Double? {
        if (!rawDegrees.isFinite()) return null
        val normalized = normalizeDegrees(rawDegrees)
        val prevSmoothed = smoothed
        val nextSmoothed = if (prevSmoothed == null) {
            normalized
        } else {
            normalizeDegrees(prevSmoothed + shortestAngleDelta(prevSmoothed, normalized) * alpha)
        }
        smoothed = nextSmoothed

        val emitted = lastEmitted
        return if (emitted == null || abs(shortestAngleDelta(emitted, nextSmoothed)) >= deadbandDegrees) {
            lastEmitted = nextSmoothed
            nextSmoothed
        } else {
            null
        }
    }

    fun reset() {
        smoothed = null
        lastEmitted = null
    }
}

fun hasDeviceCompassSensor(context: Context): Boolean {
    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
    return sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
        (sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null &&
            sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null)
}

/**
 * Provides smoothed true heading in degrees [0, 360) for heading-up navigation:
 * - Uses GPS bearing when moving (>= 1.2 m/s) with a valid bearing.
 * - Uses the phone rotation vector sensor (with accelerometer + magnetometer fallback)
 *   when still or slow, corrected for screen rotation (via DisplayManager) and magnetic
 *   declination (via GeomagneticField when location is available).
 * - Registers hardware sensors ONLY while [enabled] is true and lifecycle is RESUMED.
 * - Safely falls back to GPS bearing only if no compass sensor exists on the device.
 */
@Composable
fun rememberNavigationHeadingDegrees(
    enabled: Boolean,
    location: SimplePoint? = null,
    gpsBearingDegrees: Double? = location?.bearingDegrees?.toDouble(),
    gpsSpeedMps: Double = location?.speedMps ?: 0.0
): Double? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val smoother = remember { HeadingSmoother() }
    var heading by remember { mutableStateOf<Double?>(null) }

    val currentLocation by rememberUpdatedState(location)
    val currentGpsBearing by rememberUpdatedState(gpsBearingDegrees)
    val currentGpsSpeed by rememberUpdatedState(gpsSpeedMps)

    // Cache magnetic declination so we don't instantiate GeomagneticField on every sensor tick.
    var cachedDeclination by remember { mutableFloatStateOf(0f) }
    var declLat by remember { mutableStateOf<Double?>(null) }
    var declLon by remember { mutableStateOf<Double?>(null) }
    var declTimeMs by remember { mutableStateOf(0L) }

    fun resolveDeclination(pt: SimplePoint?): Float {
        if (pt == null) return cachedDeclination
        val now = if (pt.timestampMs > 0L) pt.timestampMs else System.currentTimeMillis()
        val prevLat = declLat
        val prevLon = declLon
        val shouldRecompute = prevLat == null || prevLon == null ||
            abs(pt.latitude - prevLat) > DECLINATION_RECOMPUTE_DEG ||
            abs(pt.longitude - prevLon) > DECLINATION_RECOMPUTE_DEG ||
            (now - declTimeMs) > DECLINATION_RECOMPUTE_MS
        if (shouldRecompute) {
            cachedDeclination = runCatching {
                GeomagneticField(
                    pt.latitude.toFloat(),
                    pt.longitude.toFloat(),
                    pt.elevation.toFloat(),
                    now
                ).declination
            }.getOrDefault(0f)
            declLat = pt.latitude
            declLon = pt.longitude
            declTimeMs = now
        }
        return cachedDeclination
    }

    // Reset smoother whenever compass mode is disabled so re-entering snaps cleanly to current heading.
    LaunchedEffect(enabled) {
        if (!enabled) {
            smoother.reset()
            heading = null
        }
    }

    val hasSensor = remember(context) { hasDeviceCompassSensor(context) }

    // Push GPS bearing updates while enabled and moving (covers both normal movement and no-sensor devices).
    LaunchedEffect(enabled, gpsBearingDegrees, gpsSpeedMps, hasSensor) {
        if (!enabled) return@LaunchedEffect
        val validGps = gpsBearingDegrees?.takeIf { it.isFinite() } ?: return@LaunchedEffect
        if (gpsSpeedMps >= GPS_BEARING_MIN_SPEED_MPS || !hasSensor) {
            smoother.update(validGps)?.let { heading = it }
        }
    }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val displayManager = context.getSystemService(DisplayManager::class.java)
        val rotationVector = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val hasCompass = rotationVector != null || (accelerometer != null && magnetometer != null)

        if (sensorManager == null || !hasCompass) {
            return@DisposableEffect onDispose {}
        }

        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasMag = false
        var registered = false
        val cachedDisplayRotation = java.util.concurrent.atomic.AtomicInteger(
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        )
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    cachedDisplayRotation.set(
                        displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                    )
                }
            }
        }
        displayManager?.registerDisplayListener(displayListener, null)

        fun pushRotationMatrix() {
            val (axisX, axisY) = when (cachedDisplayRotation.get()) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
            SensorManager.getOrientation(remappedMatrix, orientationAngles)
            val magneticDeg = normalizeDegrees(Math.toDegrees(orientationAngles[0].toDouble()))
            val trueDeg = normalizeDegrees(magneticDeg + resolveDeclination(currentLocation))
            val selected = selectHeadingDegrees(
                sensorTrueHeadingDegrees = trueDeg,
                gpsBearingDegrees = currentGpsBearing,
                gpsSpeedMps = currentGpsSpeed
            ) ?: return
            smoother.update(selected)?.let { heading = it }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        pushRotationMatrix()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        val alpha = 0.25f
                        gravity[0] = if (hasGravity) gravity[0] + alpha * (event.values[0] - gravity[0]) else event.values[0]
                        gravity[1] = if (hasGravity) gravity[1] + alpha * (event.values[1] - gravity[1]) else event.values[1]
                        gravity[2] = if (hasGravity) gravity[2] + alpha * (event.values[2] - gravity[2]) else event.values[2]
                        hasGravity = true
                        if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                            pushRotationMatrix()
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val alpha = 0.25f
                        geomagnetic[0] = if (hasMag) geomagnetic[0] + alpha * (event.values[0] - geomagnetic[0]) else event.values[0]
                        geomagnetic[1] = if (hasMag) geomagnetic[1] + alpha * (event.values[1] - geomagnetic[1]) else event.values[1]
                        geomagnetic[2] = if (hasMag) geomagnetic[2] + alpha * (event.values[2] - geomagnetic[2]) else event.values[2]
                        hasMag = true
                        if (hasGravity && SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                            pushRotationMatrix()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun registerSensors() {
            if (registered) return
            if (rotationVector != null) {
                sensorManager.registerListener(listener, rotationVector, SensorManager.SENSOR_DELAY_UI)
            } else {
                sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
                sensorManager.registerListener(listener, magnetometer, SensorManager.SENSOR_DELAY_UI)
            }
            registered = true
        }

        fun unregisterSensors() {
            if (!registered) return
            sensorManager.unregisterListener(listener)
            registered = false
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensors()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensors()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> unregisterSensors()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterSensors()
        }
    }

    return heading
}

/**
 * Circular live compass dial with rotating 24-tick bezel, primary North pointer triangle,
 * subtle South marker, and centered cardinal/intercardinal heading label.
 * Tracks unwrapped rotation angles so crossing 359° <-> 0° never spins backward.
 */
@Composable
fun MapCompassBadge(
    bearingDegrees: Double,
    onResetNorth: () -> Unit,
    modifier: Modifier = Modifier,
    isMapRotated: Boolean = abs(shortestAngleDelta(0.0, bearingDegrees)) > 2.0,
    isCompassModeActive: Boolean = false
) {
    val normalized = normalizeDegrees(bearingDegrees)
    var continuousTarget by remember { mutableFloatStateOf((-normalized).toFloat()) }
    var lastNormalized by remember { mutableStateOf(normalized) }
    LaunchedEffect(normalized) {
        val delta = shortestAngleDelta(lastNormalized, normalized)
        if (abs(delta) > 0.01) {
            continuousTarget -= delta.toFloat()
            lastNormalized = normalized
        }
    }

    val animatedDialAngle by animateFloatAsState(
        targetValue = continuousTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "compass_dial_rotation"
    )

    val label = cardinalDirectionLabel(normalized)
    val northColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val majorTickColor = onSurface.copy(alpha = 0.85f)
    val minorTickColor = onSurface.copy(alpha = 0.36f)
    val containerColor = if (isCompassModeActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
    }
    val borderColor = when {
        isCompassModeActive -> northColor
        isMapRotated -> northColor.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
    }
    val accessibilityText = when {
        isCompassModeActive -> "Compass mode active, facing $label. Tap to reset north and exit compass mode"
        isMapRotated -> "Compass facing $label. Tap to reset map north"
        else -> "Compass facing $label. Map is north up"
    }

    Surface(
        onClick = onResetNorth,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(
            width = if (isCompassModeActive || isMapRotated) 1.5.dp else 1.dp,
            color = borderColor
        ),
        shadowElevation = 4.dp,
        modifier = modifier
            .size(48.dp)
            .testTag("map_compass_button")
            .semantics { contentDescription = accessibilityText }
    ) {
        Box(contentAlignment = Alignment.Center) {
            val northPath = remember { Path() }
            val southPath = remember { Path() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerR = minOf(cx, cy) - 3.dp.toPx()

                rotate(degrees = animatedDialAngle, pivot = Offset(cx, cy)) {
                    val tickCount = 24
                    for (i in 0 until tickCount) {
                        val deg = i * (360f / tickCount)
                        val isCardinal = i % 6 == 0
                        val isIntercardinal = i % 3 == 0
                        if (i == 0 || i == 12) continue

                        val rad = Math.toRadians((deg - 90f).toDouble())
                        val innerR = when {
                            isCardinal -> outerR - 4.5.dp.toPx()
                            isIntercardinal -> outerR - 3.5.dp.toPx()
                            else -> outerR - 2.6.dp.toPx()
                        }
                        val sx = cx + cos(rad).toFloat() * innerR
                        val sy = cy + sin(rad).toFloat() * innerR
                        val ex = cx + cos(rad).toFloat() * outerR
                        val ey = cy + sin(rad).toFloat() * outerR

                        drawLine(
                            color = if (isCardinal) majorTickColor else minorTickColor,
                            start = Offset(sx, sy),
                            end = Offset(ex, ey),
                            strokeWidth = if (isCardinal) 1.8.dp.toPx() else 1.1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    val northTipY = cy - outerR - 0.5.dp.toPx()
                    val northBaseY = cy - outerR + 5.dp.toPx()
                    val halfBase = 3.2.dp.toPx()
                    northPath.reset()
                    northPath.moveTo(cx, northTipY)
                    northPath.lineTo(cx - halfBase, northBaseY)
                    northPath.lineTo(cx + halfBase, northBaseY)
                    northPath.close()
                    drawPath(path = northPath, color = northColor)

                    val southTipY = cy + outerR + 0.5.dp.toPx()
                    val southBaseY = cy + outerR - 4.5.dp.toPx()
                    val southHalfBase = 2.6.dp.toPx()
                    southPath.reset()
                    southPath.moveTo(cx, southTipY)
                    southPath.lineTo(cx - southHalfBase, southBaseY)
                    southPath.lineTo(cx + southHalfBase, southBaseY)
                    southPath.close()
                    drawPath(path = southPath, color = majorTickColor)
                }
            }

            Text(
                text = label,
                fontSize = if (label.length == 1) 12.sp else 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = onSurface,
                lineHeight = 12.sp,
                maxLines = 1
            )
        }
    }
}
