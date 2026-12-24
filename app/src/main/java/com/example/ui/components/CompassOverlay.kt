package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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
 * Observes device azimuth heading in degrees [0, 360) using hardware rotation vector
 * (or accelerometer + magnetometer fallback), remapped for current display rotation.
 * Automatically pauses when the lifecycle leaves RESUMED and returns null when no
 * compass sensor is present on the device.
 */
@Composable
fun rememberDeviceHeadingDegrees(): Double? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    var heading by remember { mutableStateOf<Double?>(null) }

    DisposableEffect(context, lifecycleOwner, view) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationVector = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val canTrack = sensorManager != null &&
            (rotationVector != null || (accelerometer != null && magnetometer != null))

        if (!canTrack || sensorManager == null) {
            heading = null
            return@DisposableEffect onDispose {}
        }

        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasMag = false
        var smoothedAzimuth: Double? = null
        var registered = false

        fun pushRotationMatrix() {
            val displayRotation = view.display?.rotation ?: Surface.ROTATION_0
            val (axisX, axisY) = when (displayRotation) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
            SensorManager.getOrientation(remappedMatrix, orientationAngles)
            val rawDegrees = normalizeDegrees(Math.toDegrees(orientationAngles[0].toDouble()))
            val prev = smoothedAzimuth
            val next = if (prev == null) {
                rawDegrees
            } else {
                normalizeDegrees(prev + shortestAngleDelta(prev, rawDegrees) * 0.16)
            }
            smoothedAzimuth = next
            if (prev == null || abs(shortestAngleDelta(prev, next)) >= 0.6) {
                heading = next
            }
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
    if (abs(shortestAngleDelta(lastNormalized, normalized)) > 0.01) {
        val delta = shortestAngleDelta(lastNormalized, normalized)
        continuousTarget -= delta.toFloat()
        lastNormalized = normalized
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
        isCompassModeActive -> "Compass rotation active, facing $label. Tap to lock map north"
        isMapRotated -> "Compass facing $label. Tap to reset map north"
        else -> "Compass facing $label. Tap to rotate map with compass"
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
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerR = minOf(cx, cy) - 3.dp.toPx()

                rotate(degrees = animatedDialAngle, pivot = Offset(cx, cy)) {
                    // 24 radial bezel ticks every 15°, with crisp cardinal ticks every 90°
                    val tickCount = 24
                    for (i in 0 until tickCount) {
                        val deg = i * (360f / tickCount)
                        val isCardinal = i % 6 == 0
                        val isIntercardinal = i % 3 == 0
                        val isNorthTick = i == 0
                        val isSouthTick = i == 12
                        // Leave clean room for the North/South pointer triangles
                        if (isNorthTick || isSouthTick) continue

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

                    // Primary North triangle pointer at 0°
                    val northTipY = cy - outerR - 0.5.dp.toPx()
                    val northBaseY = cy - outerR + 5.dp.toPx()
                    val halfBase = 3.2.dp.toPx()
                    val northPath = Path().apply {
                        moveTo(cx, northTipY)
                        lineTo(cx - halfBase, northBaseY)
                        lineTo(cx + halfBase, northBaseY)
                        close()
                    }
                    drawPath(path = northPath, color = northColor)

                    // Subtle South triangle marker at 180°
                    val southTipY = cy + outerR + 0.5.dp.toPx()
                    val southBaseY = cy + outerR - 4.5.dp.toPx()
                    val southHalfBase = 2.6.dp.toPx()
                    val southPath = Path().apply {
                        moveTo(cx, southTipY)
                        lineTo(cx - southHalfBase, southBaseY)
                        lineTo(cx + southHalfBase, southBaseY)
                        close()
                    }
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
