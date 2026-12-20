package com.omersusin.ruta.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.Shoe
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType

/**
 * Single-select shoe picker shared by the finish sheet and run detail.
 * Choosing "No shoe" clears `workouts.gearId`.
 */
@Composable
fun GearPickerDialog(
    shoes: List<Shoe>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val nilSelected = selectedId == null || shoes.none { it.id == selectedId }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(RutaRadii.xl),
        containerColor = tokens.surface,
        titleContentColor = tokens.ink,
        textContentColor = tokens.ink,
        title = {
            Text(
                text = stringResource(R.string.gear_dialog_title),
                style = RutaType.heading,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (shoes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.gear_empty),
                        style = RutaType.small,
                        color = tokens.muted,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                GearOption(
                    label = stringResource(R.string.gear_none),
                    selected = nilSelected,
                    onClick = { onSelect(null) },
                )
                shoes.forEach { shoe ->
                    val label = if (shoe.retired) {
                        stringResource(R.string.gear_retired_name, shoe.name)
                    } else {
                        shoe.name
                    }
                    GearOption(
                        label = label,
                        selected = !nilSelected && selectedId == shoe.id,
                        onClick = { onSelect(shoe.id) },
                    )
                }
            }
        },
        confirmButton = {
            RutaTextAction(
                text = stringResource(R.string.common_close),
                onClick = onDismiss,
                color = tokens.ink,
            )
        },
    )
}

@Composable
private fun GearOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(RutaRadii.sm))
            .rutaPressable(
                tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = RutaType.body.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = tokens.ink,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            RutaIcon(
                key = RutaIconKey.Check,
                contentDescription = null,
                size = 18.dp,
                tint = tokens.ink,
            )
        }
    }
}
