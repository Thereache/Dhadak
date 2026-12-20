package com.omersusin.ruta.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.ui.theme.InstrumentSans
import com.omersusin.ruta.ui.theme.JetBrainsMono
import com.omersusin.ruta.ui.theme.RutaMotion
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import com.omersusin.ruta.ui.theme.rememberReducedMotion
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** Labels stop at 14sp even at 200% font, as in the kit. */
@Composable
fun rutaLabelStyle(): androidx.compose.ui.text.TextStyle {
    val fontScale = LocalDensity.current.fontScale
    val size = min(11f * fontScale, 14f) / fontScale
    return RutaType.label.copy(fontSize = size.sp, lineHeight = (size + 3f).sp)
}

/** Data values grow to 1.35x at most, like the kit's --fsd. */
@Composable
fun rutaDataStyle(size: Float = 18f): androidx.compose.ui.text.TextStyle {
    val fontScale = LocalDensity.current.fontScale
    val scale = min(fontScale, 1.35f)
    return RutaType.data.copy(
        fontSize = (size * scale / fontScale).sp,
        lineHeight = (size * scale / fontScale + 3f).sp,
    )
}

/** Uppercase mono label with the device locale. */
@Composable
fun RutaLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines: Int = 1,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Text(
        text = text.uppercase(locale),
        style = rutaLabelStyle(),
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** Surface + hairline + r-lg. Cards never nest. */
@Composable
fun RutaCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(RutaRadii.lg),
    color: Color = RutaThemeTokens.extended.surface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val border = BorderStroke(1.dp, tokens.line)
    if (onClick != null) {
        RutaPressSurface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = color,
            border = border,
            elevation = 2.dp,
            contentAlignment = Alignment.TopStart,
        ) {
            Box(Modifier.padding(contentPadding)) { content() }
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = tokens.ink,
            border = border,
            shadowElevation = if (tokens.isDark) 0.dp else 2.dp,
        ) {
            Box(Modifier.padding(contentPadding)) { content() }
        }
    }
}

/** Rounds the top corners of a map sheet and pulls it 28dp over the map. */
fun Modifier.sheetOverlap(overlap: Dp = RutaRadii.sheet): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overlapPx = overlap.roundToPx()
    layout(placeable.width, (placeable.height - overlapPx).coerceAtLeast(0)) {
        placeable.place(0, -overlapPx)
    }
}

/** Map sheet: paper surface, top rounded 28dp, sheet shadow, overlapping the map. */
@Composable
fun RutaSheet(
    modifier: Modifier = Modifier,
    overlap: Dp = RutaRadii.sheet,
    content: @Composable () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .sheetOverlap(overlap),
        shape = RoundedCornerShape(topStart = RutaRadii.sheet, topEnd = RutaRadii.sheet),
        color = tokens.paper,
        contentColor = tokens.ink,
        shadowElevation = if (tokens.isDark) 0.dp else 10.dp,
        content = content,
    )
}

/** 51-tick goal ruler. Filled ticks are ink, the leading edge is a 3dp tall tick. */
@Composable
fun RutaGoalRuler(
    fraction: Float,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val value = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val n = 51
        val head = (value * (n - 1)).roundToInt()
        val full = value >= 0.999f
        val baseTick = 2.dp.toPx()
        for (i in 0 until n) {
            val isMajor = i % 5 == 0
            val isEnd = i == n - 1
            val isCur = i == head && value > 0f && !full
            val tickWidth = if (isEnd || isCur) 3.dp.toPx() else baseTick
            val height = when {
                isEnd || isCur -> 26.dp.toPx()
                isMajor -> 18.dp.toPx()
                else -> 12.dp.toPx()
            }
            val filled = (i <= head && value > 0f) || isEnd
            val color = if (filled) tokens.ink else tokens.lineStrong
            val centerX = tickWidth / 2f + (size.width - tickWidth) * i / (n - 1)
            drawLine(
                color = color,
                start = Offset(centerX, size.height),
                end = Offset(centerX, size.height - height),
                strokeWidth = tickWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Caption row under the ruler: "1,588 steps left" left, "84%" right. */
@Composable
fun RutaGoalCaption(
    remainingText: String,
    percentText: String,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val remainingSize = cappedText(13f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = remainingText,
            style = RutaType.small.copy(
                fontSize = remainingSize.sp,
                lineHeight = (remainingSize + 5f).sp,
            ),
            color = tokens.muted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = percentText,
            style = RutaType.data.copy(
                fontSize = cappedDataText(13f).sp,
                lineHeight = cappedDataText(16f).sp,
            ),
            color = tokens.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun cappedText(base: Float): Float {
    val fontScale = LocalDensity.current.fontScale
    return (base * fontScale).coerceAtMost(base * 1.6f) / fontScale
}

@Composable
private fun cappedDataText(base: Float): Float {
    val fontScale = LocalDensity.current.fontScale
    val scale = min(fontScale, 1.35f)
    return base * scale / fontScale
}

data class RutaTrioItem(
    val icon: RutaIconKey,
    val label: String,
    val value: String,
    val unit: String? = null,
)

/** Three equal metrics in one card; stacks at large font sizes. */
@Composable
fun RutaTrio(
    items: List<RutaTrioItem>,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val stacked = LocalDensity.current.fontScale >= 1.8f
    RutaCard(modifier = modifier.fillMaxWidth()) {
        if (stacked) {
            Column {
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.line))
                    }
                    TrioCell(item = item, stacked = true)
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(tokens.line),
                        )
                    }
                    TrioCell(item = item, stacked = false, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TrioCell(
    item: RutaTrioItem,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val labelStyle = rutaLabelStyle()
    val valueStyle = rutaDataStyle(18f)
    val base = if (stacked) {
        modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp)
    } else {
        modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 11.dp)
    }
    if (stacked) {
        Row(
            modifier = base,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrioLabel(item = item, labelStyle = labelStyle)
            Spacer(Modifier.weight(1f))
            TrioValue(item = item, valueStyle = valueStyle)
        }
    } else {
        Column(modifier = base) {
            TrioLabel(item = item, labelStyle = labelStyle)
            Spacer(Modifier.height(6.dp))
            TrioValue(item = item, valueStyle = valueStyle)
        }
    }
}

@Composable
private fun TrioLabel(
    item: RutaTrioItem,
    labelStyle: androidx.compose.ui.text.TextStyle,
) {
    val tokens = RutaThemeTokens.extended
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically) {
        RutaIcon(
            key = item.icon,
            contentDescription = null,
            size = 13.dp,
            tint = tokens.muted,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = item.label.uppercase(locale),
            style = labelStyle,
            color = tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TrioValue(
    item: RutaTrioItem,
    valueStyle: androidx.compose.ui.text.TextStyle,
) {
    val tokens = RutaThemeTokens.extended
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = item.value,
            style = valueStyle,
            color = tokens.ink,
            maxLines = 1,
        )
        if (item.unit != null) {
            Spacer(Modifier.width(3.dp))
            Text(
                text = item.unit,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = valueStyle.fontSize * 0.62f,
                lineHeight = valueStyle.lineHeight,
                color = tokens.muted,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 1.dp),
            )
        }
    }
}

/** 7-day bar strip: goal day ink, under-goal ink .24, today coral. */
@Composable
fun RutaWeekStrip(
    weekSteps: Map<Long, Long>,
    todayEpochDay: Long,
    goalSteps: Int,
    dayFormat: DateTimeFormatter,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val goal = goalSteps.coerceAtLeast(1)
    val days = remember(todayEpochDay) { (0 until 7).map { todayEpochDay - 6 + it } }
    val fontScale = LocalDensity.current.fontScale
    val labelSize = min(10.5f * fontScale, 13f) / fontScale
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            days.forEach { epochDay ->
                val steps = weekSteps[epochDay] ?: 0L
                val reached = steps >= goal
                val ratio = (steps.toFloat() / goal).coerceIn(0f, 1f)
                val barHeight = when {
                    steps <= 0L -> 0.dp
                    reached -> 28.dp
                    else -> maxOf(28.dp * ratio, 3.dp)
                }
                Box(
                    modifier = Modifier.weight(1f).height(28.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (barHeight > 0.dp) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(barHeight)
                                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                .background(
                                    when {
                                        epochDay == todayEpochDay -> tokens.coral
                                        reached -> tokens.ink
                                        else -> tokens.ink.copy(alpha = 0.24f)
                                    },
                                ),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.lineStrong))
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            days.forEach { epochDay ->
                val today = epochDay == todayEpochDay
                Text(
                    text = LocalDate.ofEpochDay(epochDay).format(dayFormat),
                    fontFamily = JetBrainsMono,
                    fontWeight = if (today) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = labelSize.sp,
                    lineHeight = (labelSize + 2.5f).sp,
                    color = if (today) tokens.coralText else tokens.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 24dp streak pill with flame icon. */
@Composable
fun RutaStreakPill(
    days: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val textSize = min(11f * fontScale, 14f) / fontScale
    Row(
        modifier = modifier
            .heightIn(min = 24.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(tokens.surface2)
            .padding(start = 8.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RutaIcon(
            key = RutaIconKey.Flame,
            contentDescription = null,
            size = 13.dp,
            tint = tokens.ink,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.home_streak, days),
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = textSize.sp,
            lineHeight = (textSize + 3f).sp,
            letterSpacing = 0.4.sp,
            color = tokens.ink,
            maxLines = 1,
        )
    }
}

/** GPS accuracy pill: green soft background, dot and mono label. */
@Composable
fun RutaGpsPill(
    accuracyMeters: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val size = min(11f * fontScale, 14f) / fontScale
    Row(
        modifier = modifier
            .height(22.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(tokens.greenSoft)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(tokens.green),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.live_gps_accuracy, accuracyMeters),
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = size.sp,
            lineHeight = (size + 3f).sp,
            letterSpacing = 0.4.sp,
            color = tokens.greenText,
            maxLines = 1,
        )
    }
}

/** Delta pill: trend icon + "+%6". Green when positive. */
@Composable
fun RutaDeltaPill(
    text: String,
    positive: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val size = min(12f * fontScale, 15f) / fontScale
    val bg = if (positive) tokens.greenSoft else tokens.surface2
    val fg = if (positive) tokens.greenText else tokens.muted
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .padding(start = 9.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RutaIcon(
            key = RutaIconKey.Trendup,
            contentDescription = null,
            size = 15.dp,
            tint = fg,
            modifier = if (positive) Modifier else Modifier.rotate(180f),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = size.sp,
            lineHeight = (size + 3f).sp,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 32dp icon tile, r-sm, surface-2 fill. */
@Composable
fun RutaIconTile(
    icon: RutaIconKey,
    modifier: Modifier = Modifier,
    iconSize: Dp = 17.dp,
    tint: Color = RutaThemeTokens.extended.ink,
    background: Color = RutaThemeTokens.extended.surface2,
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(RoundedCornerShape(RutaRadii.sm))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(key = icon, contentDescription = null, size = iconSize, tint = tint)
    }
}

/** Grouped settings row: 58dp, icon tile, label, mono value, chevron. */
@Composable
fun RutaSettingsRow(
    icon: RutaIconKey,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color? = null,
    dividerAbove: Boolean = false,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val valueSize = min(12.5f * fontScale, 14f) / fontScale
    val pressedTint = if (tokens.isDark) 0.06f else 0.045f
    val showIcon = fontScale < 1.8f
    val hasSubtitle = subtitle != null
    val subtitleMaxLines = if (fontScale >= 1.5f) 4 else 2
    Column(modifier.fillMaxWidth()) {
        if (dividerAbove) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (showIcon) 56.dp else 0.dp)
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .then(
                    if (onClick != null) {
                        Modifier.rutaPressable(tintAlpha = pressedTint, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(
                    start = 12.dp,
                    end = 14.dp,
                    top = if (hasSubtitle) 12.dp else 0.dp,
                    bottom = if (hasSubtitle) 12.dp else 0.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIcon) {
                RutaIconTile(
                    icon = icon,
                    tint = if (danger) tokens.coralText else tokens.ink,
                    background = if (danger) tokens.coralSoft else tokens.surface2,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = RutaType.body.copy(fontWeight = FontWeight.Medium),
                    color = if (danger) tokens.coralText else tokens.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = RutaType.small,
                        color = tokens.muted,
                        maxLines = subtitleMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = value,
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = valueSize.sp,
                    lineHeight = (valueSize + 3f).sp,
                    letterSpacing = (-0.1).sp,
                    color = valueColor ?: tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
            if (onClick != null && trailing == null) {
                Spacer(Modifier.width(10.dp))
                RutaIcon(
                    key = RutaIconKey.Chev,
                    contentDescription = null,
                    size = 16.dp,
                    tint = tokens.muted,
                )
            }
        }
    }
}

/** 72dp walk row with 52dp route thumbnail, mono steps, chevron. */
@Composable
fun RutaWalkRow(
    title: String,
    meta: String,
    stepsText: String,
    stepsUnit: String,
    modifier: Modifier = Modifier,
    dividerAbove: Boolean = false,
    onClick: () -> Unit,
    thumbnail: @Composable () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val pressedTint = if (tokens.isDark) 0.06f else 0.045f
    Column(modifier.fillMaxWidth()) {
        if (dividerAbove) {
            Box(
                Modifier
                    .padding(start = 64.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .rutaPressable(tintAlpha = pressedTint, onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(RutaRadii.md))
                    .background(tokens.mapBg)
                    .border(1.dp, tokens.lineStrong, RoundedCornerShape(RutaRadii.md)),
            ) {
                thumbnail()
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stepsText,
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    color = tokens.ink,
                    maxLines = 1,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stepsUnit.uppercase(locale),
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    letterSpacing = 0.5.sp,
                    color = tokens.muted,
                    maxLines = 1,
                )
            }
            RutaIcon(
                key = RutaIconKey.Chev,
                contentDescription = null,
                size = 16.dp,
                tint = tokens.muted,
            )
        }
    }
}

/** 44dp glass icon button used on the map. */
@Composable
fun RutaGlassIconButton(
    icon: RutaIconKey,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 20.dp,
    round: Boolean = false,
) {
    val tokens = RutaThemeTokens.extended
    val shape = if (round) CircleShape else RoundedCornerShape(RutaRadii.md)
    RutaPressSurface(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = shape,
        color = tokens.glass,
        border = BorderStroke(if (round) 1.5.dp else 1.dp, tokens.lineStrong),
        elevation = 4.dp,
        frosted = true,
    ) {
        RutaIcon(key = icon, contentDescription = null, size = iconSize, tint = tokens.ink)
    }
}

/**
 * Glass surface with its drop shadow on a separate sibling layer.
 * Keeping elevation off the translucent layer avoids the lighter inner
 * rectangle that hardware shadows draw over glass content on Android 17.
 */
@Composable
internal fun RutaGlassLayer(
    shape: Shape,
    border: BorderStroke,
    elevation: Dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    var glassBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = modifier.onGloballyPositioned { glassBounds = it.boundsInRoot() },
        propagateMinConstraints = true,
        contentAlignment = contentAlignment,
    ) {
        if (!tokens.isDark && elevation > 0.dp) {
            Box(Modifier.matchParentSize().shadow(elevation, shape, clip = false))
        }
        CompositionLocalProvider(LocalContentColor provides tokens.ink) {
            Box(
                modifier = Modifier.clip(shape),
                propagateMinConstraints = true,
                contentAlignment = contentAlignment,
            ) {
                RutaGlassBackdropLayer(
                    bounds = glassBounds,
                    modifier = Modifier.matchParentSize(),
                )
                Box(Modifier.matchParentSize().background(tokens.glass))
                content()
                Box(Modifier.matchParentSize().border(border, shape))
            }
        }
    }
}

/** Glass pill floating on the map (weather, live timer). Height 44, r-md. */
@Composable
fun RutaMapGlassPill(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    RutaGlassLayer(
        shape = RoundedCornerShape(RutaRadii.md),
        border = BorderStroke(1.dp, tokens.lineStrong),
        elevation = 4.dp,
        modifier = modifier.height(44.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = { content() },
        )
    }
}

/** Rotated "SAVED 14:50" stamp on the finish map. */
@Composable
fun RutaStamp(
    text: String,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val size = min(10.5f * fontScale, 13f) / fontScale
    RutaGlassLayer(
        shape = RoundedCornerShape(RutaRadii.sm),
        border = BorderStroke(1.5.dp, tokens.ink),
        elevation = 4.dp,
        modifier = modifier.rotate(-1.6f),
    ) {
        Row(
            modifier = Modifier.padding(start = 9.dp, end = 12.dp, top = 8.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RutaIcon(
                key = RutaIconKey.Check,
                contentDescription = null,
                size = 14.dp,
                tint = tokens.green,
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = text.uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = size.sp,
                lineHeight = size.sp,
                letterSpacing = 1.1.sp,
                color = tokens.ink,
                maxLines = 1,
            )
        }
    }
}

/** Custom switch: 54x48 target, 32 track, 24 knob, travel 22, 180ms. */
@Composable
fun RutaV5Switch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val tokens = RutaThemeTokens.extended
    val reduced = rememberReducedMotion()
    val haptics = rememberRutaHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) RutaMotion.PressScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) RutaMotion.PressDownMs else RutaMotion.PressUpMs,
            easing = RutaMotion.Ease,
        ),
        label = "rutaSwitchPress",
    )
    val offset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(durationMillis = if (reduced) 0 else 180),
        label = "rutaSwitchKnob",
    )
    Box(
        modifier = modifier
            .size(width = 54.dp, height = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    haptics(RutaHaptic.Light)
                    onCheckedChange(it)
                },
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(if (checked) tokens.ink else tokens.surface2)
                .then(
                    if (!checked) {
                        Modifier.border(1.dp, tokens.lineStrong, RoundedCornerShape(percent = 50))
                    } else {
                        Modifier
                    },
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(start = offset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (checked) tokens.paper else tokens.muted),
            )
        }
    }
}

/** 56dp square secondary action with paper/surface face. */
@Composable
fun RutaSquareButton(
    icon: RutaIconKey,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    RutaPressSurface(
        onClick = onClick,
        modifier = modifier
            .size(56.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = RoundedCornerShape(RutaRadii.lg),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.lineStrong),
        elevation = 2.dp,
    ) {
        RutaIcon(key = icon, contentDescription = null, size = 21.dp, tint = tokens.ink)
    }
}

/** 56dp mode selector beside the coral start action. Label hides at 200% font. */
@Composable
fun RutaModeButton(
    icon: RutaIconKey,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val showLabel = fontScale < 1.8f
    RutaPressSurface(
        onClick = onClick,
        modifier = modifier
            .height(56.dp)
            .then(
                if (showLabel) {
                    Modifier
                } else {
                    Modifier.semantics { this.contentDescription = contentDescription }
                },
            ),
        shape = RoundedCornerShape(RutaRadii.lg),
        color = tokens.surface,
        border = BorderStroke(1.dp, tokens.lineStrong),
        elevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RutaIcon(key = icon, contentDescription = null, size = 20.dp, tint = tokens.ink)
            if (showLabel) {
                Text(
                    text = label,
                    style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.ink,
                    maxLines = 1,
                )
            }
            RutaIcon(key = RutaIconKey.Chevdown, contentDescription = null, size = 16.dp, tint = tokens.muted)
        }
    }
}

/** Text action used in dialogs and inline banners. 44dp target, no ripple. */
@Composable
fun RutaTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    style: TextStyle = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
    maxLines: Int = 1,
) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.sm)
    val pressedTint = if (tokens.isDark) 0.06f else 0.045f
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .rutaPressable(tintAlpha = pressedTint, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = style,
            color = color ?: tokens.ink,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Press-scale surface without Material ripple artifacts. */
@Composable
private fun RutaPressSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape,
    color: Color,
    border: BorderStroke?,
    elevation: Dp,
    frosted: Boolean = false,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val tokens = RutaThemeTokens.extended
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) RutaMotion.PressScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) RutaMotion.PressDownMs else RutaMotion.PressUpMs,
            easing = RutaMotion.Ease,
        ),
        label = "rutaPressSurface",
    )
    var glassBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = modifier
            .then(
                if (frosted) {
                    Modifier.onGloballyPositioned { glassBounds = it.boundsInRoot() }
                } else {
                    Modifier
                },
            )
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        propagateMinConstraints = true,
        contentAlignment = contentAlignment,
    ) {
        if (!tokens.isDark && elevation > 0.dp) {
            Box(Modifier.matchParentSize().shadow(elevation, shape, clip = false))
        }
        if (frosted) {
            Box(
                modifier = Modifier.clip(shape),
                contentAlignment = contentAlignment,
            ) {
                RutaGlassBackdropLayer(
                    bounds = glassBounds,
                    modifier = Modifier.matchParentSize(),
                )
                Box(Modifier.matchParentSize().background(color))
                content()
                if (border != null) {
                    Box(Modifier.matchParentSize().border(border, shape))
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(color)
                    .then(if (border != null) Modifier.border(border, shape) else Modifier),
                contentAlignment = contentAlignment,
                content = content,
            )
        }
    }
}

/** Small press-scale wrapper for tappable surfaces that are not buttons. */
@Composable
fun rutaPressScale(interaction: MutableInteractionSource): Float {
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    return if (pressed && !reduced) RutaMotion.PressScale else 1f
}

/**
 * Kit press feedback without Material ripple: optional subtle ink tint
 * on an already clipped surface. Keeps dark mode free of white washes.
 */
@Composable
fun Modifier.rutaPressable(
    role: Role? = Role.Button,
    enabled: Boolean = true,
    tintAlpha: Float = 0f,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tokens = RutaThemeTokens.extended
    val tint = if (pressed && enabled && tintAlpha > 0f) {
        tokens.ink.copy(alpha = tintAlpha)
    } else {
        Color.Transparent
    }
    return this
        .then(if (tintAlpha > 0f) Modifier.background(tint) else Modifier)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}
