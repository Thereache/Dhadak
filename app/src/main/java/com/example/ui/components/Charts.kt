package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.UnitSystem
import com.example.domain.model.DayActivitySummary
import com.example.domain.model.SimplePoint
import com.example.domain.model.WeeklyBucket
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.ui.theme.TelemetryStyleSmall
import kotlin.math.roundToInt

/** Lightweight route mini-preview rendered natively on Canvas for fast Home Feed scrolling. */
@Composable
fun RoutePreviewCanvas(
    encodedPath: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val points = remember(encodedPath) { GeoMath.decodePreviewPath(encodedPath) }
    val bgTop = MaterialTheme.colorScheme.surfaceContainerHigh
    val bgBottom = MaterialTheme.colorScheme.surfaceContainer
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val startDotColor = MaterialTheme.colorScheme.tertiary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle topographic grid lines
            val cols = 6
            val rows = 4
            for (c in 1 until cols) {
                val x = size.width * c / cols
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            }
            for (r in 1 until rows) {
                val y = size.height * r / rows
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }

            if (points.size >= 2) {
                val minLat = points.minOf { it.first }
                val maxLat = points.maxOf { it.first }
                val minLon = points.minOf { it.second }
                val maxLon = points.maxOf { it.second }
                val latSpan = (maxLat - minLat).coerceAtLeast(0.0005)
                val midLatRad = Math.toRadians((minLat + maxLat) / 2.0)
                val cosLat = kotlin.math.cos(midLatRad).coerceAtLeast(0.1)
                val lonSpan = ((maxLon - minLon) * cosLat).coerceAtLeast(0.0005)
                val pad = 18.dp.toPx()
                val availW = (size.width - pad * 2f).coerceAtLeast(10f)
                val availH = (size.height - pad * 2f).coerceAtLeast(10f)
                val scale = minOf(availW / lonSpan.toFloat(), availH / latSpan.toFloat())
                val offsetX = (size.width - lonSpan.toFloat() * scale) / 2f
                val offsetY = (size.height - latSpan.toFloat() * scale) / 2f

                fun toOffset(lat: Double, lon: Double): Offset = Offset(
                    x = offsetX + ((lon - minLon) * cosLat * scale).toFloat(),
                    y = offsetY + ((maxLat - lat) * scale).toFloat()
                )

                val path = Path().apply {
                    val first = toOffset(points.first().first, points.first().second)
                    moveTo(first.x, first.y)
                    for (i in 1 until points.size) {
                        val o = toOffset(points[i].first, points[i].second)
                        lineTo(o.x, o.y)
                    }
                }
                // Soft glow under trail
                drawPath(
                    path = path,
                    color = accentColor.copy(alpha = 0.25f),
                    style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = path,
                    color = accentColor,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                val s = toOffset(points.first().first, points.first().second)
                val e = toOffset(points.last().first, points.last().second)
                drawCircle(color = startDotColor, radius = 4.5.dp.toPx(), center = s)
                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = s)
                drawCircle(color = accentColor, radius = 5.dp.toPx(), center = e)
                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = e)
            }
        }
        if (points.size < 2) {
            Text(
                text = "GPS preview unavailable",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
fun GoalProgressRing(
    progress: Float,
    size: Dp = 88.dp,
    strokeWidth: Dp = 9.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "goal_ring"
    )
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        content()
    }
}

@Composable
fun WeeklyBarChart(
    buckets: List<WeeklyBucket>,
    metric: String, // "DISTANCE", "TIME", "ELEVATION"
    units: UnitSystem,
    modifier: Modifier = Modifier
) {
    val values = buckets.map { b ->
        when (metric) {
            "TIME" -> b.movingMillis / 60_000.0
            "ELEVATION" -> if (units == UnitSystem.METRIC) b.elevationGainMeters else b.elevationGainMeters * 3.28084
            else -> Formatters.metersToDisplayUnit(b.distanceMeters, units)
        }
    }
    val maxVal = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    var selectedIdx by remember(buckets, metric) { mutableStateOf(buckets.lastIndex.coerceAtLeast(0)) }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(modifier = modifier) {
        if (buckets.isNotEmpty()) {
            val selBucket = buckets[selectedIdx.coerceIn(0, buckets.lastIndex)]
            val selValue = values[selectedIdx.coerceIn(0, values.lastIndex)]
            val formattedVal = when (metric) {
                "TIME" -> "${selValue.roundToInt()} min"
                "ELEVATION" -> "${selValue.roundToInt()} ${units.elevationUnit}"
                else -> "%.1f %s".format(java.util.Locale.US, selValue, units.distanceUnit)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Week of ${selBucket.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$formattedVal · ${pluralStringResource(R.plurals.workout_count, selBucket.activityCount, selBucket.activityCount)}",
                    style = TelemetryStyleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .pointerInput(buckets) {
                    detectTapGestures { offset ->
                        if (buckets.isNotEmpty()) {
                            val idx = ((offset.x / size.width) * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
                            selectedIdx = idx
                        }
                    }
                }
        ) {
            if (buckets.isEmpty()) return@Canvas
            val barGap = 6.dp.toPx()
            val barWidth = ((size.width - barGap * (buckets.size - 1)) / buckets.size).coerceAtLeast(4f)
            values.forEachIndexed { idx, v ->
                val x = idx * (barWidth + barGap)
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                val h = ((v / maxVal) * size.height).toFloat().coerceIn(if (v > 0) 6.dp.toPx() else 0f, size.height)
                if (h > 0f) {
                    drawRoundRect(
                        color = if (idx == selectedIdx) activeColor else inactiveColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = buckets.firstOrNull()?.label.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "This week",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ActivityHeatmap(
    days: List<DayActivitySummary>,
    modifier: Modifier = Modifier
) {
    val maxDist = (days.maxOfOrNull { it.distanceMeters } ?: 0.0).coerceAtLeast(1000.0)
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val accent = MaterialTheme.colorScheme.primary

    val weeks = remember(days) { days.chunked(7) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { day ->
                    val intensity = if (day.activityCount == 0) 0f else (day.distanceMeters / maxDist).toFloat().coerceIn(0.28f, 1f)
                    val color = if (intensity == 0f) baseColor else accent.copy(alpha = intensity)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        if (day.activityCount > 0) {
                            Text(
                                text = day.activityCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (intensity > 0.55f) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                val missing = 7 - week.size
                if (missing > 0) {
                    repeat(missing) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Scrubbable elevation or speed chart that reports the selected index back to sync the map marker. */
@Composable
fun ScrubProfileChart(
    points: List<SimplePoint>,
    showSpeed: Boolean,
    accentColor: Color,
    units: UnitSystem,
    onPointSelected: (SimplePoint?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return
    val values = remember(points, showSpeed, units) {
        points.map { p ->
            if (showSpeed) {
                if (units == UnitSystem.METRIC) p.speedMps * 3.6 else p.speedMps * 2.23694
            } else {
                if (units == UnitSystem.METRIC) p.elevation else p.elevation * 3.28084
            }
        }
    }
    val minVal = values.minOrNull() ?: 0.0
    val maxVal = values.maxOrNull() ?: 1.0
    val range = (maxVal - minVal).coerceAtLeast(1.0)
    var scrubIndex by remember(points) { mutableStateOf<Int?>(null) }

    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val activeLabel = scrubIndex?.let { idx ->
                val v = values[idx]
                if (showSpeed) "%.1f %s".format(java.util.Locale.US, v, units.speedUnit)
                else "${v.roundToInt()} ${units.elevationUnit}"
            } ?: "Tap or drag to inspect"
            Text(
                text = if (showSpeed) "Speed profile" else "Elevation profile",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = activeLabel,
                style = TelemetryStyleSmall,
                color = accentColor
            )
        }
        Spacer(Modifier.height(8.dp))
        val latestOnPointSelected by androidx.compose.runtime.rememberUpdatedState(onPointSelected)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val idx = ((offset.x / size.width) * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                        scrubIndex = idx
                        latestOnPointSelected(points[idx])
                    }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures(
                        onDragEnd = { },
                        onHorizontalDrag = { change, _ ->
                            val idx = ((change.position.x / size.width) * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                            scrubIndex = idx
                            latestOnPointSelected(points[idx])
                        }
                    )
                }
        ) {
            val linePath = Path()
            val fillPath = Path()
            val stepX = size.width / (values.size - 1).coerceAtLeast(1)
            values.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = size.height - (((v - minVal) / range).toFloat() * (size.height - 16.dp.toPx())) - 8.dp.toPx()
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, size.height)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(size.width, size.height)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.02f)))
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            scrubIndex?.let { idx ->
                val x = idx * stepX
                val y = size.height - (((values[idx] - minVal) / range).toFloat() * (size.height - 16.dp.toPx())) - 8.dp.toPx()
                drawLine(accentColor.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                drawCircle(accentColor, radius = 5.dp.toPx(), center = Offset(x, y))
                drawCircle(Color.White, radius = 2.5.dp.toPx(), center = Offset(x, y))
            }
        }
    }
}

@Composable
fun SplitBarRow(
    splitNumber: Int,
    paceText: String,
    elevationDeltaText: String,
    ratio: Float,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = splitNumber.toString(),
            style = TelemetryStyleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(26.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(ratio.coerceIn(0.15f, 1f))
                    .clip(RoundedCornerShape(6.dp))
                    .background(accentColor.copy(alpha = 0.85f))
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = paceText,
            style = TelemetryStyleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = elevationDeltaText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(46.dp)
        )
    }
}
