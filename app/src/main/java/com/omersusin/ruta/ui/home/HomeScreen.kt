package com.omersusin.ruta.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.Calibration
import com.omersusin.ruta.data.DistanceUnits
import com.omersusin.ruta.ui.components.RutaButton
import com.omersusin.ruta.ui.components.RutaDestination
import com.omersusin.ruta.ui.components.RutaGlassIconButton
import com.omersusin.ruta.ui.components.RutaGoalCaption
import com.omersusin.ruta.ui.components.RutaGoalRuler
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.LocalRutaGlassBackdrop
import com.omersusin.ruta.ui.components.RutaLabel
import com.omersusin.ruta.ui.components.RutaMapGlassPill
import com.omersusin.ruta.ui.components.RutaModeButton
import com.omersusin.ruta.ui.components.RutaNavBar
import com.omersusin.ruta.ui.components.RutaSheet
import com.omersusin.ruta.ui.components.RutaStreakPill
import com.omersusin.ruta.ui.components.RutaTextAction
import com.omersusin.ruta.ui.components.RutaTrio
import com.omersusin.ruta.ui.components.RutaTrioItem
import com.omersusin.ruta.ui.components.RutaWeekStrip
import com.omersusin.ruta.ui.components.rememberRutaGlassBackdropState
import com.omersusin.ruta.ui.components.rememberRutaHaptics
import com.omersusin.ruta.ui.theme.InstrumentSans
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.geometry.LatLng
import java.net.URL
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Steps per minute used for the estimated active time on Home. The number
 * is a calm walking cadence, not a health claim: it turns the day's steps
 * into the two fields the ledger shows beside distance.
 */
private const val STEPS_PER_MINUTE = 117.0

private val ModeKeys = listOf(
    "walk" to R.string.mode_walk,
    "run" to R.string.mode_run,
    "dog" to R.string.mode_dog,
    "indoor" to R.string.mode_indoor,
    "wheelchair" to R.string.mode_wheelchair,
)

private fun modeIcon(key: String): RutaIconKey = when (key) {
    "run" -> RutaIconKey.Gauge
    "dog" -> RutaIconKey.Dog
    "indoor" -> RutaIconKey.House
    "wheelchair" -> RutaIconKey.Heartpulse
    else -> RutaIconKey.Footsteps
}

/**
 * Home, the ledger (v5 pattern A): map on top, rounded sheet overlapping it
 * by 28dp, one hero step number, the 51 tick goal ruler, trio card, week
 * strip and the start action with the mode selector. Nav stays in the sheet.
 */
@Composable
fun HomeContent(
    stepsToday: Long,
    goalSteps: Int,
    weekSteps: Map<Long, Long>,
    todayEpochDay: Long,
    streakDays: Int,
    nowPoint: LatLng?,
    routePoints: List<LatLng>,
    breakPoints: List<LatLng>,
    markerPoints: List<LatLng>,
    isRecording: Boolean,
    selectedWalkMode: String,
    onWalkModeSelected: (String) -> Unit,
    onSettingsClick: () -> Unit,
    onStartWalkClick: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    showActivityPermissionBanner: Boolean,
    onGrantActivityClick: () -> Unit,
    showCalibrationBanner: Boolean,
    onCalibrateClick: () -> Unit,
    onCalibrateDismiss: () -> Unit,
    useKm: Boolean,
    strideMeters: Float,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = remember { Locale.getDefault() }
    val integerFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    val dayFormat = remember(locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMMM EEEE", locale) }

    val fontScale = LocalDensity.current.fontScale
    val dataScale = fontScale.coerceAtMost(1.35f)
    val metricsScale = min(11f * fontScale, 14f) / fontScale
    val heroScale = min(fontScale, 1.25f)
    val heroStyle = RutaType.hero.copy(
        fontSize = (64f * heroScale / fontScale).sp,
        lineHeight = (58f * heroScale / fontScale).sp,
        letterSpacing = (-2.6 * heroScale / fontScale).sp,
    )
    val suffixStyle = RutaType.suffix.copy(
        fontSize = (17f * dataScale / fontScale).sp,
        lineHeight = (20f * dataScale / fontScale).sp,
    )
    val dataStyle = RutaType.data.copy(
        fontSize = (18f * dataScale / fontScale).sp,
        lineHeight = (21f * dataScale / fontScale).sp,
    )
    val labelStyle = RutaType.label.copy(
        fontSize = metricsScale.sp,
        lineHeight = (metricsScale + 3f).sp,
    )

    val distanceMeters = DistanceUnits.estimatedMeters(stepsToday, strideMeters)
    val distanceValue = if (useKm) {
        DistanceUnits.metersToKm(distanceMeters)
    } else {
        DistanceUnits.metersToMiles(distanceMeters)
    }
    val distanceUnit = if (useKm) "km" else "mi"
    val minutes = (stepsToday / STEPS_PER_MINUTE).roundToInt()
    val paceSeconds = if (distanceValue > 0.05 && minutes > 0) {
        (minutes * 60.0 / distanceValue).roundToInt()
    } else {
        0
    }
    val paceText = if (paceSeconds > 0) {
        "${paceSeconds / 60}′${(paceSeconds % 60).toString().padStart(2, '0')}″"
    } else {
        "-"
    }
    val fraction = if (goalSteps > 0) {
        (stepsToday.toFloat() / goalSteps).coerceIn(0f, 1f)
    } else {
        0f
    }
    val remainingSteps = (goalSteps - stepsToday).coerceAtLeast(0L)
    val goalPercent = if (goalSteps > 0) {
        (stepsToday * 100.0 / goalSteps).roundToInt().coerceAtLeast(0)
    } else {
        0
    }

    var weatherC by remember { mutableStateOf<Int?>(null) }
    val weatherLat = nowPoint?.let { (it.latitude * 100).roundToInt() / 100.0 }
    val weatherLon = nowPoint?.let { (it.longitude * 100).roundToInt() / 100.0 }
    LaunchedEffect(weatherLat, weatherLon) {
        val lat = weatherLat ?: return@LaunchedEffect
        val lon = weatherLon ?: return@LaunchedEffect
        weatherC = fetchTemperatureC(lat, lon) ?: weatherC
    }

    var modeDialogOpen by remember { mutableStateOf(false) }
    val modeLabel = stringResource(
        ModeKeys.firstOrNull { it.first == selectedWalkMode }?.second ?: R.string.mode_walk,
    )
    val modeA11y = stringResource(R.string.home_mode_a11y, modeLabel)
    val dateText = dateFormat.format(LocalDate.ofEpochDay(todayEpochDay))

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val panelMaxHeight = maxHeight * 0.62f
        Column(modifier = Modifier.fillMaxSize().background(tokens.paper)) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val glassBackdrop = rememberRutaGlassBackdropState()
                CompositionLocalProvider(LocalRutaGlassBackdrop provides glassBackdrop) {
                RutaMap(
                    nowPoint = nowPoint,
                    routePoints = routePoints,
                    breakPoints = breakPoints,
                    markerPoints = markerPoints,
                    followLocation = false,
                    modifier = Modifier.fillMaxSize(),
                )
                HomeMapLabels(
                    dateText = dateText,
                    weatherC = weatherC,
                    onSettingsClick = onSettingsClick,
                )
                AnimatedMessage(
                    visible = showActivityPermissionBanner,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 76.dp),
                ) {
                    MessageCard(
                        title = stringResource(R.string.home_permission_title),
                        body = stringResource(R.string.home_permission_body),
                        actionLabel = stringResource(R.string.home_allow),
                        onAction = onGrantActivityClick,
                    )
                }
                AnimatedMessage(
                    visible = showCalibrationBanner && !showActivityPermissionBanner,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 76.dp),
                ) {
                    MessageCard(
                        title = stringResource(R.string.home_calibration_title),
                        body = stringResource(
                            R.string.home_calibration_body,
                            Calibration.TARGET_STEPS,
                        ),
                        actionLabel = stringResource(R.string.home_calibration_start),
                        onAction = onCalibrateClick,
                        secondaryLabel = stringResource(R.string.home_calibration_skip),
                        onSecondary = onCalibrateDismiss,
                    )
                }
                }
            }

            RutaSheet {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = panelMaxHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.home_today).uppercase(locale),
                                style = labelStyle,
                                color = tokens.muted,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = stringResource(R.string.home_goal).uppercase(locale),
                                style = labelStyle,
                                color = tokens.muted,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = integerFormat.format(goalSteps.toLong()),
                                style = RutaType.data.copy(
                                    fontSize = (14f * dataScale / fontScale).sp,
                                    lineHeight = (17f * dataScale / fontScale).sp,
                                ),
                                color = tokens.ink,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = integerFormat.format(stepsToday),
                                style = heroStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.home_steps_unit),
                                style = suffixStyle,
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = (if (fontScale < 1.8f) 8.dp else 2.dp)),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        RutaGoalRuler(
                            fraction = fraction,
                            contentDescription = stringResource(
                                R.string.home_goal_progress_a11y,
                                goalPercent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        RutaGoalCaption(
                            remainingText = if (remainingSteps == 0L) {
                                stringResource(R.string.home_goal_reached)
                            } else {
                                stringResource(
                                    R.string.home_steps_left,
                                    integerFormat.format(remainingSteps),
                                )
                            },
                            percentText = stringResource(R.string.home_percent, goalPercent),
                        )
                        Spacer(Modifier.height(12.dp))
                        RutaTrio(
                            items = listOf(
                                RutaTrioItem(
                                    icon = RutaIconKey.Route,
                                    label = stringResource(R.string.home_distance),
                                    value = decimalFormat.format(distanceValue),
                                    unit = distanceUnit,
                                ),
                                RutaTrioItem(
                                    icon = RutaIconKey.Timer,
                                    label = stringResource(R.string.home_duration),
                                    value = minutes.toString(),
                                    unit = stringResource(R.string.home_minutes_unit),
                                ),
                                RutaTrioItem(
                                    icon = RutaIconKey.Gauge,
                                    label = stringResource(R.string.home_pace),
                                    value = paceText,
                                ),
                            ),
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.home_last_seven_days).uppercase(locale),
                                style = labelStyle,
                                color = tokens.muted,
                            )
                            Spacer(Modifier.weight(1f))
                            if (streakDays > 0) {
                                RutaStreakPill(days = streakDays)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        RutaWeekStrip(
                            weekSteps = weekSteps,
                            todayEpochDay = todayEpochDay,
                            goalSteps = goalSteps,
                            dayFormat = dayFormat,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RutaModeButton(
                                icon = modeIcon(selectedWalkMode),
                                label = modeLabel,
                                contentDescription = modeA11y,
                                onClick = { modeDialogOpen = true },
                            )
                            Spacer(Modifier.width(10.dp))
                            RutaButton(
                                text = stringResource(
                                    if (isRecording) R.string.home_recording else R.string.home_start_walk,
                                ),
                                onClick = {
                                    haptics(if (isRecording) RutaHaptic.Light else RutaHaptic.Double)
                                    onStartWalkClick()
                                },
                                modifier = Modifier.weight(1f),
                                leading = {
                                    RutaIcon(
                                        key = RutaIconKey.Play,
                                        contentDescription = null,
                                        size = 18.dp,
                                        filled = true,
                                    )
                                },
                            )
                        }
                    }
                    RutaNavBar(
                        selected = RutaDestination.Home,
                        onSelect = { destination ->
                            when (destination) {
                                RutaDestination.Home -> Unit
                                RutaDestination.History -> onOpenHistory()
                                RutaDestination.Stats -> onOpenStats()
                            }
                        },
                    )
                }
            }
        }
    }

    if (modeDialogOpen) {
        AlertDialog(
            onDismissRequest = { modeDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.home_mode_title),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ModeKeys.forEach { (key, labelRes) ->
                        val selected = key == selectedWalkMode
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val overlay = tokens.ink.copy(alpha = if (tokens.isDark) 0.06f else 0.045f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(if (pressed) overlay else Color.Transparent)
                                .selectable(
                                    selected = selected,
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptics(RutaHaptic.Light)
                                        onWalkModeSelected(key)
                                        modeDialogOpen = false
                                    },
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = RutaType.body,
                                color = tokens.ink,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                RutaIcon(
                                    key = RutaIconKey.Check,
                                    contentDescription = stringResource(R.string.home_mode_selected),
                                    size = 20.dp,
                                    tint = tokens.ink,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_close),
                    onClick = { modeDialogOpen = false },
                    color = tokens.ink,
                )
            },
        )
    }
}

@Composable
private fun HomeMapLabels(
    dateText: String,
    weatherC: Int?,
    onSettingsClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val settings = stringResource(R.string.home_settings_description)
    val fontScale = LocalDensity.current.fontScale
    val dateSize = minOf(10.5f * fontScale, 13f) / fontScale
    val weatherSize = minOf(14f * fontScale, 16f) / fontScale
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                RutaMapGlassPill {
                    Text(
                        text = dateText.uppercase(locale),
                        style = RutaType.label.copy(
                            fontSize = dateSize.sp,
                            lineHeight = (dateSize + 2.5f).sp,
                        ),
                        color = tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (weatherC != null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(tokens.lineStrong),
                        )
                        Spacer(Modifier.width(8.dp))
                        RutaIcon(
                            key = RutaIconKey.WeatherClear,
                            contentDescription = null,
                            size = 16.dp,
                            tint = tokens.ink,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "$weatherC°",
                            fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = weatherSize.sp,
                            lineHeight = (weatherSize + 3f).sp,
                            color = tokens.ink,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            RutaGlassIconButton(
                icon = RutaIconKey.Sliders,
                contentDescription = settings,
                onClick = onSettingsClick,
            )
        }
        MapScaleChip(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 38.dp),
        )
        MapAttributionChip(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 24.dp),
        )
    }
}

@Composable
private fun MessageCard(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val tokens = RutaThemeTokens.extended
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(RutaRadii.lg),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.lineStrong),
        shadowElevation = if (tokens.isDark) 0.dp else 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = body,
                    style = RutaType.small,
                    color = tokens.muted,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                RutaTextAction(
                    text = actionLabel,
                    onClick = onAction,
                    color = tokens.ink,
                    style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                )
                if (secondaryLabel != null && onSecondary != null) {
                    RutaTextAction(
                        text = secondaryLabel,
                        onClick = onSecondary,
                        color = tokens.muted,
                        style = RutaType.small,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedMessage(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = androidx.compose.animation.fadeIn() +
            androidx.compose.animation.expandVertically(),
        exit = androidx.compose.animation.fadeOut() +
            androidx.compose.animation.shrinkVertically(),
    ) {
        content()
    }
}

/**
 * One-shot Open-Meteo temperature. Coordinates stay rounded to two decimals
 * (about 1 km) before they leave the device; the effect keys on that cell,
 * so GPS jitter never refetches per fix.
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
