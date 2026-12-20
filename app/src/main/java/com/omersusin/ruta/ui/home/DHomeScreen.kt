package com.omersusin.ruta.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.StepProgress
import com.omersusin.ruta.data.DistanceUnits
import com.omersusin.ruta.ui.components.AnimatedCountText
import com.omersusin.ruta.ui.components.Eyebrow
import com.omersusin.ruta.ui.components.RutaCircleButton
import com.omersusin.ruta.ui.theme.RutaCoral
import com.omersusin.ruta.ui.theme.RutaCoralDeep
import com.omersusin.ruta.ui.theme.RutaFrost
import com.omersusin.ruta.ui.theme.RutaHairline
import com.omersusin.ruta.ui.theme.RutaInk
import com.omersusin.ruta.ui.theme.RutaMuted
import com.omersusin.ruta.ui.theme.RutaPaceSlow
import com.omersusin.ruta.ui.theme.RutaSheet
import com.omersusin.ruta.ui.theme.RutaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import kotlin.math.roundToInt
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import org.maplibre.android.geometry.LatLng

private val ProgressTrack = Color(0xFFEFE9DB)

/**
 * One-shot Open-Meteo temperature for the date pill; null = show date only.
 * SEC-02: coordinates are rounded to 2 decimals (about 1 km) before they
 * leave the device. Callers key their effects on the rounded cell, so
 * GPS jitter no longer refetches per fix.
 */
private suspend fun fetchTemperatureC(latitude: Double, longitude: Double): Int? =
    runCatching {
        withContext(Dispatchers.IO) {
            val roundedLat = String.format(Locale.US, "%.2f", latitude)
            val roundedLon = String.format(Locale.US, "%.2f", longitude)
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$roundedLat" +
                "&longitude=$roundedLon&current=temperature_2m"
            val text = URL(url).openStream().bufferedReader().use { it.readText() }
            JSONObject(text).getJSONObject("current").getDouble("temperature_2m").roundToInt()
        }
    }.getOrNull()

/**
 * Locked design D home ("Map Today"): full-bleed map, floating
 * date+weather and settings controls, floating start pill, bottom sheet
 * with today's real steps and the week dots. See DESIGN.md in repo root.
 *
 * Weather comes from Open-Meteo for the map center and disappears silently
 * when unavailable — never sample data.
 * TODO(streak): the sheet's streak label arrives with streak rules.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DHomeContent(
    stepsToday: Long,
    weekSteps: Map<Long, Long>,
    mondayEpochDay: Long,
    todayEpochDay: Long,
    nowPoint: LatLng?,
    onSettingsClick: () -> Unit,
    onStartWalkClick: () -> Unit,
    goalSteps: Int = 10_000,
    routePoints: List<LatLng> = emptyList(),
    breakPoints: List<LatLng> = emptyList(),
    markerPoints: List<LatLng> = emptyList(),
    startPillText: String = "Start run",
    showCalibrationBanner: Boolean = false,
    onCalibrateClick: () -> Unit = {},
    onCalibrateDismiss: () -> Unit = {},
    onStatsClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onMapClick: () -> Unit = {},
    showActivityPermissionBanner: Boolean = false,
    onGrantActivityClick: () -> Unit = {},
    useKm: Boolean = true,
    strideMeters: Float = 0.74f,
    isRecording: Boolean = false,
    sundayLetter: String? = null,
    selectedWalkMode: String = "walk",
    onWalkModeSelected: (String) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val numberFormat = NumberFormat.getInstance(Locale.ENGLISH)
    val fraction = StepProgress.fraction(stepsToday.toInt(), goalSteps)
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(600),
        label = "goalProgress",
    )
    val remaining = (goalSteps - stepsToday).coerceAtLeast(0L)
    val estimatedMeters = DistanceUnits.estimatedMeters(stepsToday, strideMeters)
    val distanceText = if (useKm) {
        "${String.format(Locale.ENGLISH, "%.1f", DistanceUnits.metersToKm(estimatedMeters))} km"
    } else {
        "${String.format(Locale.ENGLISH, "%.1f", DistanceUnits.metersToMiles(estimatedMeters))} mi"
    }
    val dateText = DateTimeFormatter.ofPattern("d MMMM EEEE", Locale.ENGLISH)
        .format(LocalDate.now())
    var weatherC by remember { mutableStateOf<Int?>(null) }
    // Keyed on the rounded 2-decimal cell (about 1 km): refetch only when
    // the user actually moves to another cell, not on every GPS fix.
    val weatherCellLat = nowPoint?.let { (it.latitude * 100).roundToInt() / 100.0 }
    val weatherCellLon = nowPoint?.let { (it.longitude * 100).roundToInt() / 100.0 }
    LaunchedEffect(weatherCellLat, weatherCellLon) {
        val lat = weatherCellLat ?: return@LaunchedEffect
        val lon = weatherCellLon ?: return@LaunchedEffect
        weatherC = fetchTemperatureC(lat, lon) ?: weatherC
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        RutaMap(
            nowPoint = nowPoint,
            routePoints = routePoints,
            breakPoints = breakPoints,
            markerPoints = markerPoints,
            followLocation = false,
            modifier = Modifier.fillMaxSize(),
        )

        // Soft scrim where the map meets the sheet: depth without a hard cut.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(150.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, RutaInk.copy(alpha = 0.16f)),
                    ),
                ),
        )

        // Date + weather pill (top-left, floats on the map).
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 20.dp, top = 12.dp),
            shape = RoundedCornerShape(50.dp),
            color = RutaFrost,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, RutaHairline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (weatherC != null) {
                    WeatherSunIcon()
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (weatherC != null) "$dateText · $weatherC°" else dateText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = RutaInk,
                )
            }
        }

        // Settings button (top-right, sliders/"Tune" glyph like the mockup).
        RutaCircleButton(
            onClick = onSettingsClick,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 20.dp, top = 8.dp),
            size = 44.dp,
        ) {
            SlidersIcon(modifier = Modifier.size(20.dp), color = RutaInk)
        }

        // One banner slot at a time: missing activity permission first
        // (steps cannot count without it), then stride calibration.
        AnimatedVisibility(
            visible = showActivityPermissionBanner,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 48.dp),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = RutaSheet,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Step access needed",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = RutaInk,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Ruta needs activity access to count steps in the background.",
                            fontSize = 11.sp,
                            color = RutaMuted,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Surface(
                        modifier = Modifier.clickable(onClick = onGrantActivityClick),
                        shape = RoundedCornerShape(50.dp),
                        color = RutaInk,
                    ) {
                        Text(
                            text = "Allow",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showCalibrationBanner && !showActivityPermissionBanner,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 48.dp),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            // Stride calibration prompt (first run, until stride is measured).
            Surface(
                modifier = Modifier
                    .fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = RutaSheet,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Calibrate your stride",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = RutaInk,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Walk 100 meters; your stride is saved automatically.",
                            fontSize = 11.sp,
                            color = RutaMuted,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(
                            modifier = Modifier.clickable(onClick = onCalibrateClick),
                            shape = RoundedCornerShape(50.dp),
                            color = RutaInk,
                        ) {
                            Text(
                                text = "Start",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                        Text(
                            text = "Skip",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RutaCoral,
                            modifier = Modifier
                                .clickable(onClick = onCalibrateDismiss)
                                .padding(top = 6.dp, end = 4.dp),
                        )
                    }
                }
            }
        }

        // Bottom stack (Pass 2): one bottom-anchored column whose height is
        // a fraction of the real window. Mode chips, start pill, sheet, and
        // the pinned nav all live in this flow, so no fixed dp offset from
        // the screen bottom can desync them at any font scale, navigation
        // mode, or window height (device findings DT-01, DT-02, DT-03).
        val bottomStackFraction = if (maxHeight < 500.dp) 0.88f else 0.64f
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(bottomStackFraction),
        ) {
            // Intent-mode chips (P4b): walk / dog / indoor / wheelchair.
            // Minimum 48dp targets.
            // FlowRow: chips wrap to a second line when font scale makes
            // them wider than the window, instead of hiding off-screen.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                    listOf(
                        "walk" to "Walk",
                        "dog" to "Dog",
                        "indoor" to "Indoor",
                        "wheelchair" to "Wheelchair",
                    ).forEach { (mode, label) ->
                        val selected = mode == selectedWalkMode
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onWalkModeSelected(mode)
                                },
                            shape = RoundedCornerShape(50.dp),
                            color = if (selected) RutaInk else RutaFrost,
                            shadowElevation = 3.dp,
                            border = BorderStroke(1.dp, RutaHairline),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else RutaInk,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Start-walk pill, end aligned in the flow above the sheet.
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 20.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Surface(
                    modifier = Modifier
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartWalkClick()
                        },
                    shape = RoundedCornerShape(50.dp),
                    color = RutaInk,
                    shadowElevation = 8.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isRecording) {
                            val pulseAlpha by rememberInfiniteTransition(label = "recordingPulse")
                                .animateFloat(
                                    initialValue = 0.35f,
                                    targetValue = 1f,
                                    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                                    label = "recordingPulseAlpha",
                                )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(RutaCoral.copy(alpha = pulseAlpha)),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        PlayIcon(modifier = Modifier.size(20.dp), color = RutaCoral)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = startPillText,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // Bottom sheet: fills the remaining stack height. Its content
            // scrolls inside; BottomNav is pinned below the scroll region
            // inside the same column and can never be pushed off the sheet.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(RutaSheet),
            ) {
                // Hairline at the sheet top edge: external review found the
                // light map and white sheet blending together (DT-22).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(RutaHairline),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp)
                            .size(width = 40.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50.dp))
                            .background(Color(0xFFDDDDD6)),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        // FlowRow: at large font scales the two eyebrows wrap
                        // onto separate lines instead of colliding (DT-03).
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Eyebrow("Steps today")
                            Eyebrow("Goal ${numberFormat.format(goalSteps.toLong())}")
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            AnimatedCountText(
                                value = stepsToday,
                                format = { numberFormat.format(it) },
                                style = MaterialTheme.typography.displayLarge,
                                color = RutaInk,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "steps",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = RutaMuted,
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${numberFormat.format(remaining)} left",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = RutaInk,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50.dp))
                                .background(ProgressTrack),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFraction)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(RutaCoral, RutaCoralDeep),
                                        ),
                                    ),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        // Goal-crossing encouragement at quartiles (Stride-style
                        // microcopy, own wording): quiet below 25 percent.
                        val goalCheer = when {
                            fraction >= 0.75f -> "You are close to your goal. You will make it."
                            fraction >= 0.50f -> "You are past halfway. Good pace, keep going."
                            fraction >= 0.25f -> "You are warmed up. You found a rhythm, keep going."
                            else -> null
                        }
                        if (goalCheer != null) {
                            Text(
                                text = goalCheer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = RutaCoralDeep,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = "≈ ", fontSize = 13.sp, color = RutaMuted)
                            Text(
                                text = distanceText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = RutaInk,
                            )
                            Text(text = " estimated distance", fontSize = 13.sp, color = RutaMuted)
                        }
                        if (sundayLetter != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            // Tappable: the letter is a teaser into Stats insights.
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.clickable(onClick = onStatsClick),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(RutaCoral),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    // External review caught this: on Monday the
                                    // letter is a weekend wrap-up, so labelling it
                                    // "Sunday letter" reads as a date bug. The
                                    // title follows the actual weekday.
                                    val isSunday = LocalDate.ofEpochDay(todayEpochDay)
                                        .dayOfWeek == java.time.DayOfWeek.SUNDAY
                                    Eyebrow(if (isSunday) "Sunday letter" else "Week summary")
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sundayLetter,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = Color(0xFF3A4149),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = RutaHairline)
                        Spacer(modifier = Modifier.height(10.dp))
                        Eyebrow("This week")
                        Spacer(modifier = Modifier.height(8.dp))
                        WeekDots(
                            weekSteps = weekSteps,
                            mondayEpochDay = mondayEpochDay,
                            todayEpochDay = todayEpochDay,
                            goalSteps = goalSteps,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    HorizontalDivider(color = RutaHairline)
                    BottomNav(
                        onStatsClick = onStatsClick,
                        onHistoryClick = onHistoryClick,
                        onMapClick = onMapClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekDots(
    weekSteps: Map<Long, Long>,
    mondayEpochDay: Long,
    todayEpochDay: Long,
    goalSteps: Int,
) {
    // Three-letter codes keep the weekday labels distinct.
    val letters = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    Row(modifier = Modifier.fillMaxWidth()) {
        letters.forEachIndexed { index, letter ->
            val epochDay = mondayEpochDay + index
            val isToday = epochDay == todayEpochDay
            val dayFraction = StepProgress.fraction(
                (weekSteps[epochDay] ?: 0L).toInt(),
                goalSteps,
            )
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Today is the filled coral dot with no number inside:
                // progress already has one bar and one remaining count.
                Box(
                    modifier = Modifier
                        .size(if (isToday) 38.dp else 32.dp)
                        .clip(CircleShape)
                        .background(
                            if (isToday) RutaCoral
                            else RutaInk.copy(alpha = 0.14f + 0.52f * dayFraction),
                        ),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = letter,
                    fontSize = 10.sp,
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isToday) RutaCoral else RutaMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

private enum class NavIconKind { HOME, HISTORY, MAP, STATS }

@Composable
private fun BottomNav(
    onStatsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onMapClick: () -> Unit = {},
) {
    // Grows with font scale instead of clipping labels: minimum height,
    // and each label uses a theme style whose lineHeight matches its
    // font size (the old fixed 82dp row squeezed a 24sp inherited
    // lineHeight into 66dp, clipping labels at every scale, DT-01).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItem(NavIconKind.HOME, "Today", active = true, onClick = {}, modifier = Modifier.weight(1f))
        NavItem(NavIconKind.HISTORY, "History", active = false, onClick = onHistoryClick, modifier = Modifier.weight(1f))
        NavItem(NavIconKind.MAP, "Map", active = false, onClick = onMapClick, modifier = Modifier.weight(1f))
        // Settings lives ONLY on the top-right sliders button (above);
        // this slot is Stats, so there is exactly one way into Settings.
        NavItem(NavIconKind.STATS, "Stats", active = false, onClick = onStatsClick, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun NavItem(
    kind: NavIconKind,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (active) RutaCoral else RutaMuted
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        // Fixed-size indicator pill (transparent when inactive) so the
        // active item never shifts the row height.
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 38.dp)
                .clip(RoundedCornerShape(50.dp))
                .background(if (active) RutaCoral.copy(alpha = 0.16f) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            NavGlyph(kind = kind, color = tint, modifier = Modifier.size(26.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        // Label size is capped against font scale: four destinations must
        // fit compact widths even at 2.0 scale, where a full 24sp
        // "History" is wider than its quarter column. Body text
        // elsewhere scales fully; nav labels trade a little scaling
        // for never truncating (device finding DT-03 at font 2.0).
        val fontScale = LocalDensity.current.fontScale
        val cappedScale = fontScale.coerceAtMost(1.5f)
        Text(
            text = label,
            fontSize = (12f / cappedScale).sp,
            lineHeight = (16f / cappedScale).sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}

/** Line glyphs in a 24-unit space, matching the D mockup's thin icons. */
@Composable
private fun NavGlyph(kind: NavIconKind, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.width / 24f
        fun o(x: Float, y: Float) = Offset(x * s, y * s)
        val stroke = Stroke(width = 2.0f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            NavIconKind.HOME -> {
                val house = Path().apply {
                    moveTo(o(4f, 11f).x, o(4f, 11f).y)
                    lineTo(o(12f, 4f).x, o(12f, 4f).y)
                    lineTo(o(20f, 11f).x, o(20f, 11f).y)
                    moveTo(o(5.5f, 9.5f).x, o(5.5f, 9.5f).y)
                    lineTo(o(5.5f, 20f).x, o(5.5f, 20f).y)
                    lineTo(o(18.5f, 20f).x, o(18.5f, 20f).y)
                    lineTo(o(18.5f, 9.5f).x, o(18.5f, 9.5f).y)
                    moveTo(o(10f, 20f).x, o(10f, 20f).y)
                    lineTo(o(10f, 14.5f).x, o(10f, 14.5f).y)
                    lineTo(o(14f, 14.5f).x, o(14f, 14.5f).y)
                    lineTo(o(14f, 20f).x, o(14f, 20f).y)
                }
                drawPath(house, color = color, style = stroke)
            }
            NavIconKind.HISTORY -> {
                drawCircle(color = color, radius = 7.5f * s, center = o(12f, 12f), style = stroke)
                drawLine(color, o(12f, 12f), o(12f, 7.8f), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
                drawLine(color, o(12f, 12f), o(15.4f, 14f), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
            }
            NavIconKind.MAP -> {
                val folded = Path().apply {
                    moveTo(o(3f, 6f).x, o(3f, 6f).y)
                    lineTo(o(9f, 3.5f).x, o(9f, 3.5f).y)
                    lineTo(o(15f, 6f).x, o(15f, 6f).y)
                    lineTo(o(21f, 3.5f).x, o(21f, 3.5f).y)
                    lineTo(o(21f, 18f).x, o(21f, 18f).y)
                    lineTo(o(15f, 20.5f).x, o(15f, 20.5f).y)
                    lineTo(o(9f, 18f).x, o(9f, 18f).y)
                    lineTo(o(3f, 20.5f).x, o(3f, 20.5f).y)
                    close()
                    moveTo(o(9f, 3.5f).x, o(9f, 3.5f).y)
                    lineTo(o(9f, 18f).x, o(9f, 18f).y)
                    moveTo(o(15f, 6f).x, o(15f, 6f).y)
                    lineTo(o(15f, 20.5f).x, o(15f, 20.5f).y)
                }
                drawPath(folded, color = color, style = stroke)
            }
            NavIconKind.STATS -> {
                // Three ascending bars from a shared baseline.
                val bars = listOf(8f, 13f, 10f)
                bars.forEachIndexed { index, height ->
                    val left = (5f + index * 5.5f) * s
                    drawRect(
                        color = color,
                        topLeft = Offset(left, (20f - height) * s),
                        size = androidx.compose.ui.geometry.Size(3.5f * s, height * s),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlidersIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawSliders(color)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSliders(color: Color) {
    val s = size.width / 24f
    fun o(x: Float, y: Float) = Offset(x * s, y * s)
    val tracks = listOf(6f to 14f, 12f to 9f, 18f to 16f)
    for ((y, knobX) in tracks) {
        drawLine(color, o(4f, y), o(20f, y), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
        drawCircle(
            color = Color.White,
            radius = 2.3f * s,
            center = o(knobX, y),
        )
        drawCircle(
            color = color,
            radius = 2.3f * s,
            center = o(knobX, y),
            style = Stroke(width = 1.5f * s),
        )
    }
}

@Composable
private fun PlayIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.width / 24f
        fun o(x: Float, y: Float) = Offset(x * s, y * s)
        val triangle = Path().apply {
            moveTo(o(8f, 5f).x, o(8f, 5f).y)
            lineTo(o(19f, 12f).x, o(19f, 12f).y)
            lineTo(o(8f, 19f).x, o(8f, 19f).y)
            close()
        }
        drawPath(triangle, color = color)
    }
}

@Composable
private fun WeatherSunIcon() {
    Canvas(modifier = Modifier.size(16.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val dotRadius = size.minDimension * 0.2f
        val rayInner = size.minDimension * 0.32f
        val rayOuter = size.minDimension * 0.46f
        for (i in 0 until 8) {
            val angle = (i * 45.0) * (Math.PI / 180.0)
            drawLine(
                color = RutaPaceSlow,
                start = Offset(
                    center.x + (rayInner * cos(angle)).toFloat(),
                    center.y + (rayInner * sin(angle)).toFloat(),
                ),
                end = Offset(
                    center.x + (rayOuter * cos(angle)).toFloat(),
                    center.y + (rayOuter * sin(angle)).toFloat(),
                ),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(color = RutaPaceSlow, radius = dotRadius, center = center)
    }
}

@Preview(showBackground = true)
@Composable
private fun DHomeContentPreview() {
    RutaTheme {
        val today = LocalDate.now()
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        DHomeContent(
            stepsToday = 8412L,
            weekSteps = mapOf(
                monday.toEpochDay() to 5200L,
                monday.plusDays(1).toEpochDay() to 6800L,
                monday.plusDays(2).toEpochDay() to 4500L,
                monday.plusDays(3).toEpochDay() to 8400L,
                monday.plusDays(4).toEpochDay() to 6100L,
                today.toEpochDay() to 8412L,
            ),
            mondayEpochDay = monday.toEpochDay(),
            todayEpochDay = today.toEpochDay(),
            nowPoint = null,
            onSettingsClick = {},
            onStartWalkClick = {},
        )
    }
}
