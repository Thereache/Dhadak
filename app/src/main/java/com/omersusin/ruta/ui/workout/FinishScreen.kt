package com.omersusin.ruta.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.DistanceUnits
import com.omersusin.ruta.data.Shoe
import com.omersusin.ruta.ui.components.GearPickerDialog
import com.omersusin.ruta.ui.components.RutaButton
import com.omersusin.ruta.ui.components.LocalRutaGlassBackdrop
import com.omersusin.ruta.ui.components.RutaButtonVariant
import com.omersusin.ruta.ui.components.RutaGlassIconButton
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.RutaSquareButton
import com.omersusin.ruta.ui.components.RutaStamp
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
import com.omersusin.ruta.ui.theme.RutaMotion
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import com.omersusin.ruta.ui.theme.rememberReducedMotion
import org.maplibre.android.geometry.LatLng
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** Everything the finish sheet needs, captured once when the walk ends. */
data class FinishSummary(
    val workoutId: Long,
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val steps: Long,
    val distanceMeters: Double,
    val movingSeconds: Long,
    val totalSeconds: Long,
    val splitsSeconds: List<Long>,
    val routePoints: List<LatLng>,
    val title: String?,
    val note: String?,
    val mode: String,
    val gearId: String? = null,
)

/**
 * Finish, the receipt (v5 pattern A). Map with a saved stamp on top, rounded
 * sheet overlapping by 28dp: one hero distance, trio, splits, note box and
 * the share + Done row.
 */
@Composable
fun FinishContent(
    summary: FinishSummary,
    useKm: Boolean,
    onClose: () -> Unit,
    onDone: () -> Unit,
    onTitleSave: (String?) -> Unit,
    onNoteSave: (String?) -> Unit,
    onAddPhoto: () -> Unit,
    onShare: () -> Unit,
    shoes: List<Shoe> = emptyList(),
    onGearSelect: (String?) -> Unit = {},
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val reduced = rememberReducedMotion()
    val fontScale = LocalDensity.current.fontScale
    val dataScale = fontScale.coerceAtMost(1.35f)
    val labelScale = min(11f * fontScale, 14f) / fontScale
    val heroScale = min(fontScale, 1.25f)

    fun dataSize(base: Float): TextUnit = (base * dataScale / fontScale).sp
    fun capped(base: Float, max: Float): TextUnit = (min(base * fontScale, max) / fontScale).sp

    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    val integerFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMMM EEEE", locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }

    val labelStyle = RutaType.label.copy(
        fontSize = labelScale.sp,
        lineHeight = (labelScale + 3f).sp,
    )
    val dataStyle = RutaType.data.copy(
        fontSize = dataSize(18f),
        lineHeight = dataSize(21f),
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
    val titleStyle = RutaType.title.copy(
        fontSize = capped(28f, 40f),
        lineHeight = capped(32f, 44f),
    )
    val smallMono = RutaType.label.copy(
        fontSize = capped(10.5f, 13f),
        lineHeight = capped(15f, 18f),
        letterSpacing = 0.2.sp,
    )

    val distanceValue = if (useKm) {
        DistanceUnits.metersToKm(summary.distanceMeters)
    } else {
        DistanceUnits.metersToMiles(summary.distanceMeters)
    }
    val unit = if (useKm) "km" else "mi"
    val paceSeconds = if (distanceValue > 0.05 && summary.movingSeconds > 0) {
        summary.movingSeconds / distanceValue
    } else {
        0.0
    }
    val start = Instant.ofEpochMilli(summary.startedAtMillis).atZone(ZoneId.systemDefault())
    val end = Instant.ofEpochMilli(summary.endedAtMillis).atZone(ZoneId.systemDefault())
    val modeLabel = stringResource(
        when (summary.mode) {
            "run" -> R.string.mode_run
            "dog" -> R.string.mode_dog
            "indoor" -> R.string.mode_indoor
            "wheelchair" -> R.string.mode_wheelchair
            else -> R.string.mode_walk
        },
    )

    val defaultTitle = when (summary.mode) {
        "run" -> stringResource(R.string.finish_title_run)
        "dog" -> stringResource(R.string.finish_title_dog)
        "indoor" -> stringResource(R.string.finish_title_indoor)
        "wheelchair" -> stringResource(R.string.finish_title_wheelchair)
        else -> when (start.hour) {
            in 5..10 -> stringResource(R.string.finish_title_morning)
            in 11..16 -> stringResource(R.string.finish_title_noon)
            in 17..21 -> stringResource(R.string.finish_title_evening)
            else -> stringResource(R.string.finish_title_night)
        }
    }
    var title by remember(summary.workoutId, summary.title) {
        mutableStateOf(summary.title?.takeIf { it.isNotBlank() } ?: defaultTitle)
    }
    var note by remember(summary.workoutId, summary.note) {
        mutableStateOf(summary.note?.takeIf { it.isNotBlank() })
    }
    var titleDialogOpen by remember { mutableStateOf(false) }
    var noteDialogOpen by remember { mutableStateOf(false) }
    var gearDialogOpen by remember { mutableStateOf(false) }

    val fullKms = summary.splitsSeconds.size
    val shownSplits = summary.splitsSeconds.takeLast(4)
    val splitStart = fullKms - shownSplits.size
    val remainderMeters = summary.distanceMeters - fullKms * 1000.0
    val remainderSeconds = summary.totalSeconds - summary.splitsSeconds.sum()
    val remainderDistance = if (useKm) remainderMeters / 1000.0 else remainderMeters / 1609.344
    val showRemainder = remainderMeters >= 50.0 && remainderSeconds > 0

    val mapHeight = if (fontScale >= 1.8f) 250.dp else 330.dp
    val stampScale = remember { Animatable(if (reduced) 1f else 1.12f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            stampScale.animateTo(1f, tween(RutaMotion.StampMs, easing = RutaMotion.Ease))
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(tokens.paper)) {
        Box(modifier = Modifier.fillMaxWidth().height(mapHeight)) {
            val glassBackdrop = rememberRutaGlassBackdropState()
            CompositionLocalProvider(LocalRutaGlassBackdrop provides glassBackdrop) {
            RutaMap(
                nowPoint = summary.routePoints.lastOrNull(),
                routePoints = summary.routePoints,
                fitBoundsPoints = summary.routePoints,
                followLocation = false,
                modifier = Modifier.fillMaxSize(),
            )

            RutaStamp(
                text = stringResource(R.string.finish_saved, timeFormat.format(end)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 32.dp)
                    .graphicsLayer {
                        scaleX = stampScale.value
                        scaleY = stampScale.value
                    },
            )

            RutaGlassIconButton(
                icon = RutaIconKey.X,
                contentDescription = stringResource(R.string.finish_close),
                onClick = {
                    haptics(RutaHaptic.Light)
                    onClose()
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 16.dp, top = 32.dp),
                iconSize = 19.dp,
            )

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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val overlapPx = RutaRadii.sheet.roundToPx()
                        val sheetHeight = constraints.maxHeight + overlapPx
                        val placeable = measurable.measure(
                            constraints.copy(
                                minHeight = sheetHeight,
                                maxHeight = sheetHeight,
                            ),
                        )
                        layout(placeable.width, constraints.maxHeight) {
                            placeable.place(0, -overlapPx)
                        }
                    },
                shape = RoundedCornerShape(
                    topStart = RutaRadii.sheet,
                    topEnd = RutaRadii.sheet,
                ),
                color = tokens.paper,
                contentColor = tokens.ink,
                shadowElevation = if (tokens.isDark) 0.dp else 10.dp,
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, top = 18.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = dateFormat.format(start).uppercase(locale),
                                style = labelStyle,
                                color = tokens.muted,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = modeLabel.uppercase(locale),
                                style = labelStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .rutaPressable(
                                    tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                                ) {
                                    haptics(RutaHaptic.Light)
                                    titleDialogOpen = true
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = title,
                                style = titleStyle,
                                color = tokens.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(2.dp))
                            RutaIcon(
                                key = RutaIconKey.Pencil,
                                contentDescription = stringResource(R.string.finish_edit_title),
                                size = 18.dp,
                                tint = tokens.muted,
                            )
                        }
                        Text(
                            text = "${timeFormat.format(start)} · ${timeFormat.format(end)}",
                            style = RutaType.small,
                            color = tokens.muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = decimalFormat.format(distanceValue),
                                style = heroStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = unit,
                                style = suffixStyle,
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = (if (fontScale < 1.8f) 8.dp else 2.dp)),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        RutaTrio(
                            items = listOf(
                                RutaTrioItem(
                                    icon = RutaIconKey.Footsteps,
                                    label = stringResource(R.string.finish_steps),
                                    value = integerFormat.format(summary.steps),
                                ),
                                RutaTrioItem(
                                    icon = RutaIconKey.Timer,
                                    label = stringResource(R.string.finish_duration),
                                    value = formatElapsed(summary.movingSeconds),
                                ),
                                RutaTrioItem(
                                    icon = RutaIconKey.Gauge,
                                    label = stringResource(R.string.finish_pace),
                                    value = formatPace(paceSeconds),
                                ),
                            ),
                        )

                        if (shownSplits.isNotEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.live_km_splits).uppercase(locale),
                                    style = labelStyle,
                                    color = tokens.muted,
                                )
                                if (fontScale < 1.8f) {
                                    Text(
                                        text = stringResource(R.string.finish_per_km).uppercase(locale),
                                        style = labelStyle,
                                        color = tokens.muted,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val fast = shownSplits.minOrNull() ?: 0L
                            val slow = shownSplits.maxOrNull() ?: fast
                            shownSplits.forEachIndexed { index, seconds ->
                                val isFast = seconds == fast
                                val fill = if (slow == fast) {
                                    1f
                                } else {
                                    (fast.toFloat() / seconds.coerceAtLeast(1L)).coerceIn(0.2f, 1f)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 27.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = (splitStart + index + 1).toString(),
                                        style = labelStyle,
                                        color = tokens.muted,
                                        maxLines = 1,
                                        modifier = Modifier.widthIn(min = 14.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(tokens.surface2),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(fill)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(
                                                    if (isFast) {
                                                        tokens.green
                                                    } else {
                                                        tokens.ink.copy(alpha = 0.30f)
                                                    },
                                                ),
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = formatPace(seconds.toDouble()),
                                        fontFamily = JetBrainsMono,
                                        fontWeight = if (isFast) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = dataSize(13f),
                                        lineHeight = dataSize(16f),
                                        color = if (isFast) tokens.greenText else tokens.ink,
                                        maxLines = 1,
                                        modifier = Modifier.widthIn(min = 66.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                    )
                                }
                            }
                            if (showRemainder) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(
                                        R.string.finish_remainder,
                                        decimalFormat.format(remainderDistance),
                                        if (useKm) "km" else "mi",
                                        formatElapsed(remainderSeconds),
                                    ),
                                    style = smallMono,
                                    color = tokens.muted,
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        val noteShape = RoundedCornerShape(RutaRadii.lg)
                        val rowTint = if (tokens.isDark) 0.06f else 0.045f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(noteShape)
                                .background(tokens.surface)
                                .border(1.dp, tokens.line, noteShape)
                                .padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .rutaPressable(tintAlpha = rowTint) {
                                        haptics(RutaHaptic.Light)
                                        noteDialogOpen = true
                                    }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = note?.takeIf { it.isNotBlank() }
                                        ?: stringResource(R.string.finish_note_placeholder),
                                    style = RutaType.small,
                                    color = if (note.isNullOrBlank()) tokens.muted else tokens.ink,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val iconShape = RoundedCornerShape(RutaRadii.sm)
                            val photoLabel = stringResource(R.string.finish_add_photo)
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(iconShape)
                                    .semantics { contentDescription = photoLabel }
                                    .rutaPressable(tintAlpha = rowTint) {
                                        haptics(RutaHaptic.Light)
                                        onAddPhoto()
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                RutaIcon(
                                    key = RutaIconKey.Camera,
                                    contentDescription = null,
                                    size = 19.dp,
                                    tint = tokens.muted,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(iconShape)
                                    .rutaPressable(tintAlpha = rowTint) {
                                        haptics(RutaHaptic.Light)
                                        noteDialogOpen = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                RutaIcon(
                                    key = RutaIconKey.Pencil,
                                    contentDescription = stringResource(R.string.finish_note),
                                    size = 19.dp,
                                    tint = tokens.muted,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val selectedShoe = shoes.firstOrNull { it.id == summary.gearId }
                        val gearShape = RoundedCornerShape(RutaRadii.lg)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(gearShape)
                                .background(tokens.surface)
                                .border(1.dp, tokens.line, gearShape)
                                .rutaPressable(tintAlpha = rowTint) {
                                    haptics(RutaHaptic.Light)
                                    gearDialogOpen = true
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RutaIcon(
                                key = RutaIconKey.Footsteps,
                                contentDescription = null,
                                size = 19.dp,
                                tint = tokens.muted,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.gear_label),
                                    style = RutaType.small,
                                    color = tokens.muted,
                                )
                                Text(
                                    text = selectedShoe?.name ?: stringResource(R.string.gear_none),
                                    style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selectedShoe == null) tokens.muted else tokens.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            RutaIcon(
                                key = RutaIconKey.Chev,
                                contentDescription = null,
                                size = 16.dp,
                                tint = tokens.muted,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RutaSquareButton(
                            icon = RutaIconKey.Share,
                            contentDescription = stringResource(R.string.finish_share),
                            onClick = {
                                haptics(RutaHaptic.Light)
                                onShare()
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            RutaButton(
                                text = stringResource(R.string.finish_done),
                                onClick = {
                                    haptics(RutaHaptic.Light)
                                    onDone()
                                },
                                variant = RutaButtonVariant.Ink,
                            )
                        }
                    }
                }
            }
        }
    }

    if (titleDialogOpen) {
        TextDialog(
            title = stringResource(R.string.finish_title_dialog),
            initial = title,
            placeholder = defaultTitle,
            confirmLabel = stringResource(R.string.finish_save),
            singleLine = true,
            onDismiss = { titleDialogOpen = false },
            onConfirm = { value ->
                titleDialogOpen = false
                val clean = value.trim()
                title = clean.ifBlank { defaultTitle }
                haptics(RutaHaptic.Heavy)
                onTitleSave(clean.ifBlank { null })
            },
        )
    }

    if (noteDialogOpen) {
        TextDialog(
            title = stringResource(R.string.finish_note),
            initial = note.orEmpty(),
            placeholder = stringResource(R.string.finish_note_placeholder),
            confirmLabel = stringResource(R.string.finish_save),
            singleLine = false,
            onDismiss = { noteDialogOpen = false },
            onConfirm = { value ->
                noteDialogOpen = false
                val clean = value.trim()
                note = clean.ifBlank { null }
                haptics(RutaHaptic.Heavy)
                onNoteSave(clean.ifBlank { null })
            },
        )
    }

    if (gearDialogOpen) {
        GearPickerDialog(
            shoes = shoes,
            selectedId = summary.gearId,
            onSelect = { gearId ->
                gearDialogOpen = false
                haptics(RutaHaptic.Light)
                onGearSelect(gearId)
            },
            onDismiss = { gearDialogOpen = false },
        )
    }
}

@Composable
private fun TextDialog(
    title: String,
    initial: String,
    placeholder: String,
    confirmLabel: String,
    singleLine: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(RutaRadii.xl),
        containerColor = tokens.surface,
        titleContentColor = tokens.ink,
        textContentColor = tokens.ink,
        title = { Text(text = title, style = RutaType.heading) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = placeholder,
                            style = RutaType.small,
                            color = tokens.muted,
                        )
                    },
                    textStyle = RutaType.body.copy(color = tokens.ink),
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else 3,
                    maxLines = if (singleLine) 1 else 6,
                    shape = RoundedCornerShape(RutaRadii.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tokens.ink,
                        unfocusedTextColor = tokens.ink,
                        disabledTextColor = tokens.muted,
                        focusedBorderColor = tokens.ink,
                        unfocusedBorderColor = tokens.line,
                        disabledBorderColor = tokens.line,
                        errorBorderColor = tokens.coralText,
                        cursorColor = tokens.ink,
                        errorCursorColor = tokens.coralText,
                        focusedPlaceholderColor = tokens.muted,
                        unfocusedPlaceholderColor = tokens.muted,
                        disabledPlaceholderColor = tokens.muted,
                        errorPlaceholderColor = tokens.coralText,
                        focusedContainerColor = tokens.surface,
                        unfocusedContainerColor = tokens.surface,
                        disabledContainerColor = tokens.surface,
                        errorContainerColor = tokens.surface,
                    ),
                )
            }
        },
        confirmButton = {
            RutaTextAction(
                text = confirmLabel,
                onClick = { onConfirm(value) },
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
