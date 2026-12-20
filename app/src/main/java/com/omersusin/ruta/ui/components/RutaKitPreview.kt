package com.omersusin.ruta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.omersusin.ruta.ui.theme.RutaTheme
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType

private enum class PreviewMode { Walk, Run, Wheelchair }

@Composable
private fun KitSample() {
    var mode by remember { mutableStateOf(PreviewMode.Walk) }
    var enabled by remember { mutableStateOf(true) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RutaThemeTokens.extended.paper)
            .padding(24.dp),
    ) {
        RutaButton(text = "Start run", onClick = {})
        Spacer(Modifier.height(12.dp))
        RutaButton(text = "Finish, hold", onClick = {}, variant = RutaButtonVariant.Ink)
        Spacer(Modifier.height(12.dp))
        RutaButton(text = "Cancel", onClick = {}, variant = RutaButtonVariant.Outline)
        Spacer(Modifier.height(20.dp))
        Row {
            RutaChip(text = "Today", onClick = {}, selected = true)
            Spacer(Modifier.width(8.dp))
            RutaChip(text = "This week", onClick = {})
        }
        Spacer(Modifier.height(20.dp))
        RutaSegmented(
            options = PreviewMode.entries,
            selected = mode,
            onSelect = { mode = it },
            label = {
                when (it) {
                    PreviewMode.Walk -> "Walk"
                    PreviewMode.Run -> "Run"
                    PreviewMode.Wheelchair -> "Wheelchair"
                }
            },
        )
        Spacer(Modifier.height(24.dp))
        Row {
            RutaStat(label = "Steps", value = "5,680", modifier = Modifier.weight(1f))
            RutaStat(label = "Duration", value = "48:12", modifier = Modifier.weight(1f))
            RutaStat(label = "Pace", value = "11′29″", unit = "min/km", modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(24.dp))
        RutaListRow(label = "Auto record", trailing = { RutaSwitch(true, { _ -> }) })
        RutaListRow(label = "Daily goal", value = "10,000", onClick = {})
        RutaListRow(label = "Silent mode", trailing = { RutaSwitch(enabled, { enabled = it }) })
        Spacer(Modifier.height(20.dp))
        RutaTextSample()
    }
}

@Composable
private fun RutaTextSample() {
    androidx.compose.material3.Text(
        text = "137,100",
        style = RutaType.dataLg,
        color = RutaThemeTokens.extended.ink,
    )
    androidx.compose.material3.Text(
        text = "TUESDAY, 15 DECEMBER",
        style = RutaType.label,
        color = RutaThemeTokens.extended.muted,
    )
}

@Preview(name = "Kit light 1x", widthDp = 393, heightDp = 873, fontScale = 1f)
@Composable
private fun RutaKitLightPreview() {
    RutaTheme {
        KitSample()
    }
}

@Preview(name = "Kit light 2x", widthDp = 393, heightDp = 873, fontScale = 2f)
@Composable
private fun RutaKitLight2xPreview() {
    RutaTheme {
        KitSample()
    }
}

@Preview(name = "Kit dark 1x", widthDp = 393, heightDp = 873, fontScale = 1f)
@Composable
private fun RutaKitDarkPreview() {
    RutaTheme(darkTheme = true) {
        KitSample()
    }
}

@Preview(name = "Kit dark 2x", widthDp = 393, heightDp = 873, fontScale = 2f)
@Composable
private fun RutaKitDark2xPreview() {
    RutaTheme(darkTheme = true) {
        KitSample()
    }
}
