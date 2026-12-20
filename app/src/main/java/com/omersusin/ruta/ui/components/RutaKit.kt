package com.omersusin.ruta.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.ui.theme.RutaMotion
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaType
import com.omersusin.ruta.ui.theme.rememberReducedMotion

/**
 * Button label: 18 bold at 1x, grows to 24 at most so the longest
 * action still fits on one line at font scale 2.
 */
@Composable
private fun buttonTextStyle(): TextStyle {
    val fontScale = LocalDensity.current.fontScale
    val scale = fontScale.coerceAtMost(1.3f)
    val size = minOf(19f * scale, 24f) / fontScale
    return RutaType.button.copy(
        fontSize = size.sp,
        lineHeight = (size + 2f).sp,
    )
}

private val ChipText = RutaType.small.copy(
    fontWeight = FontWeight.SemiBold,
    fontSize = 12.sp,
    lineHeight = 16.sp,
)

enum class RutaButtonVariant {
    /** The one coral action on the screen. */
    Primary,

    /** Ink filled action, used when coral already marks something else. */
    Ink,

    /** 1dp ink border, paper fill. Secondary actions. */
    Outline,
}

/**
 * Text button, 6 or 8dp corners, never a pill. Press scale is the only
 * motion; the action itself decides its haptic.
 */
@Composable
fun RutaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: RutaButtonVariant = RutaButtonVariant.Primary,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val container = when (variant) {
        RutaButtonVariant.Primary ->
            if (enabled) colors.primary else colors.surfaceContainerHigh
        RutaButtonVariant.Ink ->
            if (enabled) colors.onBackground else colors.surfaceContainerHigh
        RutaButtonVariant.Outline -> Color.Transparent
    }
    val content = when (variant) {
        RutaButtonVariant.Primary ->
            if (enabled) colors.onPrimary else colors.onSurfaceVariant
        RutaButtonVariant.Ink ->
            if (enabled) colors.background else colors.onSurfaceVariant
        RutaButtonVariant.Outline ->
            if (enabled) colors.onBackground else colors.onSurfaceVariant
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) RutaMotion.PressScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) RutaMotion.PressDownMs else RutaMotion.PressUpMs,
            easing = RutaMotion.Ease,
        ),
        label = "rutaButtonPress",
    )
    val labelStyle = buttonTextStyle()
    val shape = RoundedCornerShape(RutaRadii.lg)
    Box(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.widthIn(min = 96.dp))
            .defaultMinSize(minHeight = 56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(
                if (variant == RutaButtonVariant.Primary && enabled) {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = colors.primary.copy(alpha = 0.62f),
                        spotColor = colors.primary.copy(alpha = 0.62f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(container)
            .then(
                if (variant == RutaButtonVariant.Outline) {
                    Modifier.border(BorderStroke(1.dp, colors.outline), shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leading != null) {
                CompositionLocalProvider(LocalContentColor provides content) {
                    leading()
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                style = labelStyle,
                color = content,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Square 6dp icon control with a 48dp floor. Set [round] for the live
 * recenter control only. The caller supplies the 24dp glyph.
 */
@Composable
fun RutaIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    round: Boolean = false,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) RutaMotion.PressScale else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) RutaMotion.PressDownMs else RutaMotion.PressUpMs,
            easing = RutaMotion.Ease,
        ),
        label = "rutaIconButtonPress",
    )
    val shape = if (round) CircleShape else RoundedCornerShape(RutaRadii.sm)
    val description = contentDescription
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(colors.background)
            .border(BorderStroke(1.dp, colors.outline), shape)
            .semantics { this.contentDescription = description }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 32dp filter chip with a 48dp touch floor. */
@Composable
fun RutaChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(percent = 50)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(32.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.38f }
            .clip(shape)
            .background(if (selected) colors.onBackground else Color.Transparent)
            .border(BorderStroke(1.dp, colors.outline), shape)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = ChipText,
            color = if (selected) colors.background else colors.onBackground,
            maxLines = 1,
        )
    }
}

/**
 * Two to four mono segments in one framed row, 46dp. Selection is ink
 * fill, not coral.
 */
@Composable
fun <T> RutaSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val outer = RoundedCornerShape(16.dp)
    val cell = RoundedCornerShape(13.dp)
    val textStyle = RutaType.small.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    )
    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(outer)
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.outlineVariant), outer)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(cell)
                    .background(if (isSelected) colors.onBackground else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    style = textStyle,
                    color = if (isSelected) colors.background else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Label plus mono value. Columns are separated by the caller. */
@Composable
fun RutaStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(locale),
            style = RutaType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = RutaType.data,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = RutaType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}

/**
 * 56dp line separated row. The trailing slot carries a value, chevron
 * or switch. The 1dp line is drawn by the row so lists stay aligned.
 */
@Composable
fun RutaListRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val base = modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
    Column(base) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 24.dp)
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = RutaType.body,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Text(
                    text = value,
                    style = RutaType.data.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                    color = colors.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.outlineVariant),
            )
        }
    }
}

/** Ink track when on, paper thumb. Delegates to the kit switch (no ripple). */
@Composable
fun RutaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    RutaV5Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

/** 1dp rule with an optional mono section label on the left. */
@Composable
fun RutaRule(
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label.uppercase(locale),
                style = RutaType.label,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant),
        )
    }
}
