package com.omersusin.ruta.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.Calibration
import com.omersusin.ruta.data.IntervalPhase
import com.omersusin.ruta.data.IntervalPlan
import com.omersusin.ruta.data.IntervalSnapshot
import com.omersusin.ruta.service.LiveWorkoutState
import com.omersusin.ruta.service.NowPlayingUiState
import com.omersusin.ruta.ui.components.LocalRutaGlassBackdrop
import com.omersusin.ruta.ui.components.RutaButton
import com.omersusin.ruta.ui.components.RutaButtonVariant
import com.omersusin.ruta.ui.components.RutaGlassIconButton
import com.omersusin.ruta.ui.components.RutaGpsPill
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.RutaMapGlassPill
import com.omersusin.ruta.ui.components.RutaSheet
import com.omersusin.ruta.ui.components.RutaTextAction
import com.omersusin.ruta.ui.components.RutaTrio
import com.omersusin.ruta.ui.components.RutaTrioItem
import com.omersusin.ruta.ui.components.rememberRutaGlassBackdropState
import com.omersusin.ruta.ui.components.rememberRutaHaptics
import com.omersusin.ruta.ui.components.rutaPressable
import com.omersusin.ruta.ui.home.MapAttributionChip
import com.omersusin.ruta.ui.home.MapScaleChip
import com.omersusin.ruta.ui.home.RutaMap
import com.omersusin.ruta.ui.theme.JetBrainsMono
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import com.omersusin.ruta.ui.theme.rememberReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLng
import java.text.NumberFormat
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live, the cockpit (v5 pattern A). Map on top, rounded sheet overlapping
 * it by 28dp. One hero number is the live distance; coral is reserved for
 * the finish action and the live route dot.
 */
@Composable
fun LiveWorkoutContent(
    routePoints: List<LatLng>,
    nowPoint: LatLng?,
    state: LiveWorkoutState,
    splitsSeconds: List<Long>,
    onPauseResumeClick: () -> Unit,
    onFinishClick: () -> Unit,
    onBackClick: () -> Unit,
    weightKg: Float = 70f,
    strideMeters: Float = 0.74f,
    useKm: Boolean = true,
    breakPoints: List<LatLng> = emptyList(),
    markerPoints: List<LatLng> = emptyList(),
    showMarkerControls: Boolean = true,
    calibrating: Boolean = false,
    onMarkerClick: () -> Unit = {},
    onCameraClick: () -> Unit = {},
    onMusicPreviousClick: () -> Unit = {},
    onMusicPlayPauseClick: () -> Unit = {},
    onMusicNextClick: () -> Unit = {},
    nowPlaying: NowPlayingUiState = NowPlayingUiState(),
    showNowPlaying: Boolean = false,
    onStartIntervals: (IntervalPlan) -> Unit = {},
    onStopIntervals: () -> Unit = {},
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    val integerFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val fontScale = LocalDensity.current.fontScale
    val dataScale = fontScale.coerceAtMost(1.35f)
    val labelScale = min(11f * fontScale, 14f) / fontScale
    val heroScale = min(fontScale, 1.25f)

    val labelStyle = RutaType.label.copy(
        fontSize = labelScale.sp,
        lineHeight = (labelScale + 3f).sp,
    )
    val dataStyle = RutaType.data.copy(
        fontSize = (14f * dataScale / fontScale).sp,
        lineHeight = (17f * dataScale / fontScale).sp,
    )
    val heroStyle = RutaType.hero.copy(
        fontSize = (64f * heroScale / fontScale).sp,
        lineHeight = (58f * heroScale / fontScale).sp,
        letterSpacing = (-2.6 * heroScale / fontScale).sp,
    )
    val suffixStyle = RutaType.suffix.copy(
        fontSize = (17f * dataScale / fontScale).sp,
        lineHeight = (20f * dataScale / fontScale).sp,
    )

    // Indoor distance is stride times steps; GPS metres are fiction indoors.
    val effectiveDistanceMeters = if (state.mode == "indoor") {
        state.steps * strideMeters.toDouble()
    } else {
        state.distanceMeters
    }
    val displayDistance = if (useKm) {
        effectiveDistanceMeters / 1000.0
    } else {
        effectiveDistanceMeters / 1609.344
    }
    val distanceText = if (displayDistance >= 0.05) {
        decimalFormat.format(displayDistance)
    } else {
        "0"
    }
    val distanceUnit = if (useKm) "km" else "mi"
    val seconds = state.movingSeconds
    val paceSeconds = if (effectiveDistanceMeters >= 100.0 && seconds > 0L) {
        seconds / (effectiveDistanceMeters / 1000.0)
    } else {
        null
    }
    val paceText = paceSeconds?.let { formatPace(if (useKm) it else it * 1.609344) } ?: "0′00″"

    val waiting = nowPoint == null && state.distanceMeters < 1.0
    val tagLabel = when {
        waiting -> stringResource(R.string.live_waiting_location)
        state.isPaused -> stringResource(R.string.live_paused)
        else -> stringResource(R.string.live_recording)
    }
    val reduced = rememberReducedMotion()
    val pulseTransition = rememberInfiniteTransition(label = "liveDotPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "liveDotAlpha",
    )
    val live = !state.isPaused && !waiting
    val dotAlpha = if (reduced || !live) 1f else pulseAlpha

    var intervalDialogOpen by remember { mutableStateOf(false) }
    var recenterSignal by remember { mutableStateOf(0) }
    val intervalSnapshot = state.interval
    val intervalActive = intervalSnapshot != null && !intervalSnapshot.isComplete

    val hasMusicSession = showNowPlaying &&
        (nowPlaying.isPlaying || nowPlaying.title.isNotBlank() || nowPlaying.artwork != null)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val panelMaxHeight = maxHeight * 0.70f
        Column(modifier = Modifier.fillMaxSize().background(tokens.paper)) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val glassBackdrop = rememberRutaGlassBackdropState()
                CompositionLocalProvider(LocalRutaGlassBackdrop provides glassBackdrop) {
                RutaMap(
                    nowPoint = nowPoint,
                    routePoints = routePoints,
                    breakPoints = breakPoints,
                    markerPoints = markerPoints,
                    followLocation = true,
                    recenterSignal = recenterSignal,
                    modifier = Modifier.fillMaxSize(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    RutaMapGlassPill {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (live) tokens.coral.copy(alpha = dotAlpha) else tokens.muted,
                                ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = tagLabel.uppercase(locale),
                            style = labelStyle,
                            color = tokens.ink,
                            maxLines = 1,
                        )
                        if (!waiting) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = formatElapsed(seconds),
                                style = dataStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    RutaGlassIconButton(
                        icon = RutaIconKey.Target,
                        contentDescription = stringResource(R.string.live_recenter),
                        onClick = { recenterSignal += 1 },
                        round = true,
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

            RutaSheet {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = panelMaxHeight)
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.live_today_walk).uppercase(locale),
                            style = labelStyle,
                            color = tokens.muted,
                        )
                        Spacer(Modifier.weight(1f))
                        val accuracy = state.accuracyMeters
                        if (accuracy != null && !waiting) {
                            RutaGpsPill(accuracyMeters = accuracy.roundToInt())
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val lastSplit = splitsSeconds.lastOrNull()
                    val heroBlock: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = distanceText,
                                style = heroStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = distanceUnit,
                                style = suffixStyle,
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = (if (fontScale < 1.8f) 8.dp else 2.dp)),
                            )
                        }
                    }
                    val lastSplitBlock: @Composable () -> Unit = {
                        if (lastSplit != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.live_last_km).uppercase(locale),
                                    style = labelStyle,
                                    color = tokens.muted,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = formatPace(lastSplit.toDouble()),
                                    style = dataStyle,
                                    color = tokens.ink,
                                )
                            }
                        }
                    }
                    if (fontScale >= 1.8f) {
                        Column {
                            heroBlock()
                            Spacer(Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                lastSplitBlock()
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            heroBlock()
                            Spacer(Modifier.weight(1f))
                            Box(modifier = Modifier.padding(bottom = 6.dp)) { lastSplitBlock() }
                        }
                    }
                    if (calibrating) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.live_calibration,
                                state.steps.coerceAtMost(Calibration.TARGET_STEPS),
                                Calibration.TARGET_STEPS,
                            ),
                            style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    RutaTrio(
                        items = listOf(
                            RutaTrioItem(
                                icon = RutaIconKey.Footsteps,
                                label = stringResource(R.string.live_steps),
                                value = integerFormat.format(state.steps),
                            ),
                            RutaTrioItem(
                                icon = RutaIconKey.Timer,
                                label = stringResource(R.string.live_time),
                                value = formatElapsed(seconds),
                            ),
                            RutaTrioItem(
                                icon = RutaIconKey.Gauge,
                                label = stringResource(R.string.live_pace),
                                value = paceText,
                            ),
                        ),
                    )

                    if (intervalSnapshot != null) {
                        Spacer(Modifier.height(14.dp))
                        IntervalLiveCard(
                            snapshot = intervalSnapshot,
                            onStop = {
                                haptics(RutaHaptic.Light)
                                onStopIntervals()
                            },
                        )
                    }

                    if (useKm && splitsSeconds.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Splits(splitsSeconds = splitsSeconds)
                    }

                    Spacer(Modifier.height(14.dp))
                    ToolsRow(
                        showMarker = showMarkerControls,
                        intervalOn = intervalActive,
                        onMarkerClick = onMarkerClick,
                        onCameraClick = onCameraClick,
                        onIntervalClick = {
                            haptics(RutaHaptic.Light)
                            intervalDialogOpen = true
                        },
                    )

                    if (hasMusicSession) {
                        Spacer(Modifier.height(10.dp))
                        MusicStrip(
                            nowPlaying = nowPlaying,
                            onPreviousClick = onMusicPreviousClick,
                            onPlayPauseClick = onMusicPlayPauseClick,
                            onNextClick = onMusicNextClick,
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(RutaRadii.xl))
                                .background(tokens.surface)
                                .border(1.5.dp, tokens.ink, RoundedCornerShape(RutaRadii.xl))
                                .rutaPressable(
                                    tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                                ) {
                                    haptics(RutaHaptic.Light)
                                    onPauseResumeClick()
                                }
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RutaIcon(
                                key = if (state.isPaused) RutaIconKey.Play else RutaIconKey.Pause,
                                contentDescription = null,
                                size = 22.dp,
                                tint = tokens.ink,
                            )
                            Spacer(Modifier.width(10.dp))
                            val pauseSize = min(19f * fontScale, 24f) / fontScale
                            Text(
                                text = stringResource(
                                    if (state.isPaused) R.string.live_resume else R.string.live_pause,
                                ),
                                style = RutaType.button.copy(
                                    fontSize = pauseSize.sp,
                                    lineHeight = (pauseSize + 2f).sp,
                                ),
                                color = tokens.ink,
                                maxLines = 1,
                            )
                        }
                        FinishButton(
                            onFinishClick = onFinishClick,
                            haptics = haptics,
                            label = stringResource(R.string.live_finish),
                            modifier = Modifier.weight(1.25f),
                        )
                    }
                    if (fontScale < 1.8f) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.live_finish_hold_hint).uppercase(locale),
                            style = labelStyle.copy(fontSize = (min(10.5f * fontScale, 14f) / fontScale).sp),
                            color = tokens.muted,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                        )
                    }
                }
            }
        }
    }

    if (intervalDialogOpen) {
        IntervalSetupDialog(
            activeSnapshot = intervalSnapshot,
            onStart = { plan ->
                intervalDialogOpen = false
                haptics(RutaHaptic.Heavy)
                onStartIntervals(plan)
            },
            onStop = {
                intervalDialogOpen = false
                haptics(RutaHaptic.Light)
                onStopIntervals()
            },
            onDismiss = { intervalDialogOpen = false },
        )
    }
}

@Composable
private fun IntervalLiveCard(
    snapshot: IntervalSnapshot,
    onStop: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val phaseRes = when (snapshot.phase) {
        IntervalPhase.WORK -> R.string.interval_run
        IntervalPhase.REST -> R.string.interval_rest
        IntervalPhase.DONE -> R.string.interval_done
    }
    val phaseColor = when (snapshot.phase) {
        IntervalPhase.WORK -> tokens.ink
        IntervalPhase.REST -> tokens.greenText
        IntervalPhase.DONE -> tokens.greenText
    }
    val shape = RoundedCornerShape(RutaRadii.lg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tokens.surface)
            .border(1.dp, tokens.line, shape)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        R.string.interval_round_of,
                        snapshot.round,
                        snapshot.plan.rounds,
                    ).uppercase(locale),
                    style = RutaType.label,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(phaseRes).uppercase(locale),
                    style = RutaType.heading,
                    color = phaseColor,
                    maxLines = 1,
                )
            }
            if (!snapshot.isComplete) {
                Text(
                    text = formatCountdown(snapshot.remainingSeconds),
                    style = RutaType.data,
                    color = tokens.ink,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(4.dp))
            RutaTextAction(
                text = stringResource(
                    if (snapshot.isComplete) R.string.interval_clear else R.string.interval_stop_short,
                ),
                onClick = onStop,
                color = tokens.muted,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(tokens.line),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(
                        if (snapshot.isComplete) 1f else snapshot.phaseFraction.coerceIn(0f, 1f),
                    )
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (snapshot.phase == IntervalPhase.REST) tokens.green else tokens.ink),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(
                R.string.interval_overall,
                "${formatCountdown(snapshot.elapsedSeconds)} / ${formatCountdown(snapshot.totalSeconds)}",
            ),
            style = RutaType.small,
            color = tokens.muted,
            maxLines = 1,
            modifier = Modifier.padding(end = 8.dp),
        )
    }
}

@Composable
private fun IntervalSetupDialog(
    activeSnapshot: IntervalSnapshot?,
    onStart: (IntervalPlan) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val initialPlan = activeSnapshot?.plan ?: IntervalPlan.PRESETS.first()
    var workSeconds by remember(initialPlan) { mutableStateOf(initialPlan.workSeconds) }
    var restSeconds by remember(initialPlan) { mutableStateOf(initialPlan.restSeconds) }
    var rounds by remember(initialPlan) { mutableStateOf(initialPlan.rounds) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(RutaRadii.xl),
        containerColor = tokens.surface,
        titleContentColor = tokens.ink,
        textContentColor = tokens.ink,
        title = {
            Text(
                text = stringResource(R.string.interval_setup_title),
                style = RutaType.heading,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (activeSnapshot != null && !activeSnapshot.isComplete) {
                    Text(
                        text = stringResource(R.string.interval_active_title),
                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.interval_summary,
                            formatCountdown(activeSnapshot.plan.workSeconds.toLong()),
                            formatCountdown(activeSnapshot.plan.restSeconds.toLong()),
                            activeSnapshot.plan.rounds,
                        ),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(10.dp))
                    RutaButton(
                        text = stringResource(R.string.interval_stop),
                        onClick = onStop,
                        variant = RutaButtonVariant.Outline,
                    )
                    Spacer(Modifier.height(14.dp))
                }
                Text(
                    text = stringResource(R.string.interval_presets).uppercase(locale),
                    style = RutaType.label,
                    color = tokens.muted,
                )
                Spacer(Modifier.height(6.dp))
                IntervalPlan.PRESETS.forEach { preset ->
                    val selected = preset.workSeconds == workSeconds &&
                        preset.restSeconds == restSeconds &&
                        preset.rounds == rounds
                    val presetShape = RoundedCornerShape(RutaRadii.sm)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(presetShape)
                            .background(if (selected) tokens.ink else tokens.surface)
                            .border(1.dp, if (selected) tokens.ink else tokens.line, presetShape)
                            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                haptics(RutaHaptic.Light)
                                workSeconds = preset.workSeconds
                                restSeconds = preset.restSeconds
                                rounds = preset.rounds
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.interval_summary,
                                formatCountdown(preset.workSeconds.toLong()),
                                formatCountdown(preset.restSeconds.toLong()),
                                preset.rounds,
                            ),
                            style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) tokens.paper else tokens.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.interval_custom).uppercase(locale),
                    style = RutaType.label,
                    color = tokens.muted,
                )
                Spacer(Modifier.height(4.dp))
                IntervalStepper(
                    label = stringResource(R.string.interval_work),
                    value = formatCountdown(workSeconds.toLong()),
                    decreaseDescription = stringResource(R.string.interval_decrease_work),
                    increaseDescription = stringResource(R.string.interval_increase_work),
                    onMinus = {
                        workSeconds = (workSeconds - 15).coerceAtLeast(IntervalPlan.MIN_SECONDS)
                    },
                    onPlus = {
                        workSeconds = (workSeconds + 15).coerceAtMost(IntervalPlan.MAX_SECONDS)
                    },
                )
                IntervalStepper(
                    label = stringResource(R.string.interval_rest_label),
                    value = formatCountdown(restSeconds.toLong()),
                    decreaseDescription = stringResource(R.string.interval_decrease_rest),
                    increaseDescription = stringResource(R.string.interval_increase_rest),
                    onMinus = {
                        restSeconds = (restSeconds - 15).coerceAtLeast(IntervalPlan.MIN_SECONDS)
                    },
                    onPlus = {
                        restSeconds = (restSeconds + 15).coerceAtMost(IntervalPlan.MAX_SECONDS)
                    },
                )
                IntervalStepper(
                    label = stringResource(R.string.interval_rounds),
                    value = rounds.toString(),
                    decreaseDescription = stringResource(R.string.interval_decrease_rounds),
                    increaseDescription = stringResource(R.string.interval_increase_rounds),
                    onMinus = {
                        rounds = (rounds - 1).coerceAtLeast(IntervalPlan.MIN_ROUNDS)
                    },
                    onPlus = {
                        rounds = (rounds + 1).coerceAtMost(IntervalPlan.MAX_ROUNDS)
                    },
                )
            }
        },
        confirmButton = {
            RutaTextAction(
                text = stringResource(R.string.interval_start),
                onClick = {
                    onStart(IntervalPlan.custom(workSeconds, restSeconds, rounds))
                },
                color = tokens.ink,
            )
        },
        dismissButton = {
            RutaTextAction(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
                color = tokens.muted,
            )
        },
    )
}

@Composable
private fun IntervalStepper(
    label: String,
    value: String,
    decreaseDescription: String,
    increaseDescription: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val buttonShape = RoundedCornerShape(RutaRadii.md)
    val pressedTint = if (tokens.isDark) 0.06f else 0.045f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = RutaType.body.copy(fontWeight = FontWeight.Medium),
            color = tokens.ink,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(buttonShape)
                .background(tokens.surface)
                .border(1.dp, tokens.lineStrong, buttonShape)
                .rutaPressable(tintAlpha = pressedTint) {
                    haptics(RutaHaptic.Light)
                    onMinus()
                }
                .semantics { contentDescription = decreaseDescription },
            contentAlignment = Alignment.Center,
        ) {
            RutaIcon(key = RutaIconKey.Minus, contentDescription = null, size = 18.dp, tint = tokens.ink)
        }
        Text(
            text = value,
            style = RutaType.data,
            color = tokens.ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 6.dp),
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(buttonShape)
                .background(tokens.surface)
                .border(1.dp, tokens.lineStrong, buttonShape)
                .rutaPressable(tintAlpha = pressedTint) {
                    haptics(RutaHaptic.Light)
                    onPlus()
                }
                .semantics { contentDescription = increaseDescription },
            contentAlignment = Alignment.Center,
        ) {
            RutaIcon(key = RutaIconKey.Plus, contentDescription = null, size = 18.dp, tint = tokens.ink)
        }
    }
}

private fun formatCountdown(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val minutes = safe / 60L
    val secs = safe % 60L
    return String.format(java.util.Locale.ROOT, "%d:%02d", minutes, secs)
}

@Composable
private fun Splits(splitsSeconds: List<Long>) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val fontScale = LocalDensity.current.fontScale
    val labelSize = min(11f * fontScale, 14f) / fontScale
    val shown = splitsSeconds.takeLast(4)
    val best = shown.minOrNull() ?: return
    val worst = shown.maxOrNull() ?: best
    val maxBar = 36.dp
    val splitLabelStyle = RutaType.label.copy(
        fontSize = (min(10.5f * fontScale, 14f) / fontScale).sp,
        lineHeight = (min(12.5f * fontScale, 16f) / fontScale).sp,
        letterSpacing = 0.sp,
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.live_km_splits).uppercase(locale),
                style = RutaType.label.copy(fontSize = labelSize.sp, lineHeight = (labelSize + 3f).sp),
                color = tokens.muted,
            )
            Text(
                text = stringResource(R.string.live_best, formatPace(best.toDouble())).uppercase(locale),
                style = RutaType.label.copy(fontSize = labelSize.sp, lineHeight = (labelSize + 3f).sp),
                color = tokens.greenText,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(38.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            shown.forEach { seconds ->
                val ratio = seconds.toFloat() / worst.coerceAtLeast(1L)
                Box(
                    modifier = Modifier.weight(1f).height(38.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(maxOf(maxBar * ratio, 4.dp))
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            .background(
                                if (seconds == best) tokens.green else tokens.ink.copy(alpha = 0.26f),
                            ),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.lineStrong))
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            shown.forEach { seconds ->
                Text(
                    text = formatPace(seconds.toDouble()),
                    style = splitLabelStyle,
                    color = if (seconds == best) tokens.greenText else tokens.muted,
                    fontWeight = if (seconds == best) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ToolsRow(
    showMarker: Boolean,
    intervalOn: Boolean,
    onMarkerClick: () -> Unit,
    onCameraClick: () -> Unit,
    onIntervalClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val showLabels = fontScale < 1.8f
    val labelStyle = RutaType.body.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = (min(12.5f * fontScale, 17f) / fontScale).sp,
        lineHeight = (min(17f * fontScale, 22f) / fontScale).sp,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val cells = buildList {
            if (showMarker) add(Triple(RutaIconKey.Pin, R.string.live_marker, onMarkerClick))
            add(Triple(RutaIconKey.Camera, R.string.live_photo, onCameraClick))
            add(Triple(RutaIconKey.Route, R.string.live_interval, onIntervalClick))
        }
        cells.forEach { (icon, labelRes, action) ->
            val isInterval = icon == RutaIconKey.Route
            val on = isInterval && intervalOn
            val label = stringResource(labelRes)
            val intervalOnLabel = stringResource(R.string.live_interval_on)
            val shape = RoundedCornerShape(RutaRadii.md)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(if (on) tokens.ink else tokens.surface)
                    .border(1.dp, tokens.line, shape)
                    .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = action)
                    .then(
                        if (!showLabels) {
                            Modifier.semantics {
                                contentDescription = if (on) intervalOnLabel else label
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                RutaIcon(
                    key = icon,
                    contentDescription = if (showLabels && on) intervalOnLabel else null,
                    size = 18.dp,
                    tint = if (on) tokens.paper else tokens.ink,
                )
                if (showLabels) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = labelStyle,
                        color = if (on) tokens.paper else tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicStrip(
    nowPlaying: NowPlayingUiState,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val coverSize = if (fontScale >= 1.5f) 44.dp else 36.dp
    val titleSize = min(13f * fontScale, 18f) / fontScale
    val artistSize = min(11f * fontScale, 14f) / fontScale
    val titleStyle = RutaType.body.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = titleSize.sp,
        lineHeight = (titleSize + 3f).sp,
    )
    val artistStyle = RutaType.small.copy(
        fontSize = artistSize.sp,
        lineHeight = (artistSize + 3f).sp,
    )
    val titleText = if (nowPlaying.title.isBlank()) {
        stringResource(R.string.live_music_unknown)
    } else {
        nowPlaying.title
    }
    val shape = RoundedCornerShape(RutaRadii.lg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(tokens.surface)
            .border(1.dp, tokens.line, shape)
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val artwork = nowPlaying.artwork
        Box(
            modifier = Modifier
                .size(coverSize)
                .clip(RoundedCornerShape(RutaRadii.sm))
                .background(tokens.ink),
            contentAlignment = Alignment.Center,
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                RutaIcon(
                    key = RutaIconKey.Music,
                    contentDescription = null,
                    size = 20.dp,
                    tint = tokens.paper,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titleText,
                style = titleStyle,
                color = tokens.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (nowPlaying.artist.isNotBlank() && fontScale < 1.8f) {
                Text(
                    text = nowPlaying.artist,
                    style = artistStyle,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        MusicControlButton(
            icon = RutaIconKey.Back,
            description = stringResource(R.string.live_music_previous),
            onClick = onPreviousClick,
        )
        MusicControlButton(
            icon = if (nowPlaying.isPlaying) RutaIconKey.Pause else RutaIconKey.Play,
            description = if (nowPlaying.isPlaying) {
                stringResource(R.string.live_music_pause)
            } else {
                stringResource(R.string.live_music_play)
            },
            onClick = onPlayPauseClick,
        )
        MusicControlButton(
            icon = RutaIconKey.Next,
            description = stringResource(R.string.live_music_next),
            onClick = onNextClick,
        )
    }
}

@Composable
private fun MusicControlButton(
    icon: RutaIconKey,
    description: String,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.md)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(
            key = icon,
            contentDescription = null,
            size = 18.dp,
            tint = tokens.ink,
        )
    }
}

@Composable
private fun FinishButton(
    onFinishClick: () -> Unit,
    haptics: (RutaHaptic) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val onCoral = MaterialTheme.colorScheme.onPrimary
    val progress = remember { Animatable(0f) }
    var completed by remember { mutableStateOf(false) }
    var animationJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val fontScale = LocalDensity.current.fontScale
    val shape = RoundedCornerShape(RutaRadii.xl)
    Box(
        modifier = modifier
            .height(64.dp)
            .clip(shape)
            .background(tokens.coral)
            .semantics {
                onClick(label = label) {
                    onFinishClick()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    completed = false
                    animationJob?.cancel()
                    animationJob = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(600, easing = LinearEasing),
                        )
                        if (progress.value >= 1f) {
                            completed = true
                            haptics(RutaHaptic.Heavy)
                            onFinishClick()
                        }
                    }
                    waitForUpOrCancellation()
                    if (!completed) {
                        animationJob?.cancel()
                        animationJob = scope.launch {
                            progress.animateTo(0f, tween(120))
                        }
                    }
                }
            }
            .drawBehind {
                if (progress.value > 0f) {
                    val h = 3.dp.toPx()
                    drawRect(
                        color = onCoral.copy(alpha = 0.35f),
                        topLeft = Offset(0f, size.height - h),
                        size = Size(size.width * progress.value, h),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            RutaIcon(
                key = RutaIconKey.Stop,
                contentDescription = null,
                size = 22.dp,
                tint = onCoral,
            )
            Spacer(Modifier.width(10.dp))
            val finishSize = min(19f * fontScale, 24f) / fontScale
            Text(
                text = stringResource(R.string.live_finish_short),
                style = RutaType.button.copy(
                    fontSize = finishSize.sp,
                    lineHeight = (finishSize + 2f).sp,
                ),
                color = onCoral,
                maxLines = 1,
            )
        }
    }
}

private fun formatElapsed(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0L)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainder = seconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, remainder)
    } else {
        "%d:%02d".format(minutes, remainder)
    }
}

private fun formatPace(secondsPerUnit: Double): String {
    if (secondsPerUnit <= 0.0 || !secondsPerUnit.isFinite()) return "0′00″"
    val total = secondsPerUnit.roundToInt()
    return "${total / 60}′${(total % 60).toString().padStart(2, '0')}″"
}
