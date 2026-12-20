package com.omersusin.ruta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.ui.theme.InstrumentSans
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens

/** The three destinations. Settings, Live, Finish and Detail are pushed. */
enum class RutaDestination {
    Home,
    History,
    Stats,
}

private fun RutaDestination.labelRes(): Int = when (this) {
    RutaDestination.Home -> R.string.nav_home
    RutaDestination.History -> R.string.nav_history
    RutaDestination.Stats -> R.string.nav_stats
}

private fun RutaDestination.iconKey(): RutaIconKey = when (this) {
    RutaDestination.Home -> RutaIconKey.Map
    RutaDestination.History -> RutaIconKey.Clock
    RutaDestination.Stats -> RutaIconKey.Chart
}

/**
 * v5 bottom nav: 72dp paper bar with a hairline top, three equal cells and
 * a 60x32 ink pill behind the active icon. Labels stay visible and stop
 * growing at 13sp so three labels fit at font scale 2.
 */
@Composable
fun RutaNavBar(
    selected: RutaDestination,
    onSelect: (RutaDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.paper)
            .navigationBarsPadding(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(tokens.line),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 71.dp)
                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fontScale = LocalDensity.current.fontScale
            val capped = if (fontScale > 13f / 11.5f) 13f / fontScale else 11.5f
            RutaDestination.entries.forEach { destination ->
                val active = destination == selected
                val label = stringResource(destination.labelRes())
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val overlay = tokens.ink.copy(alpha = if (tokens.isDark) 0.06f else 0.045f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 57.dp)
                        .background(if (pressed) overlay else Color.Transparent)
                        .selectable(
                            selected = active,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (!active) {
                                    haptics(RutaHaptic.Light)
                                    onSelect(destination)
                                }
                            },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .width(60.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(
                                if (active) tokens.ink else Color.Transparent,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        RutaIcon(
                            key = destination.iconKey(),
                            contentDescription = null,
                            active = active,
                            tint = if (active) tokens.paper else tokens.muted,
                            size = 22.dp,
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = label,
                        fontFamily = InstrumentSans,
                        fontSize = capped.sp,
                        lineHeight = (capped + 2.5f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) tokens.ink else tokens.muted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
