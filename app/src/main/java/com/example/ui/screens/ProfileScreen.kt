package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.outlined.Hiking
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.GearItemEntity
import com.example.data.map.MapStyle
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.domain.model.GearCategory
import com.example.domain.util.Formatters
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
    onOpenOfflineMaps: () -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val gearList by viewModel.gearItems.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    var showGearDialog by remember { mutableStateOf(false) }
    var editingGear by remember { mutableStateOf<GearItemEntity?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(context, uri)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.restoreBackup(context, uri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header / Athlete Card
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(prefs.athleteName, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "No account · No cloud sync · No analytics",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showNameDialog = true }, modifier = Modifier.testTag("edit_athlete_name_button")) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit athlete name")
                    }
                }
            }
        }

        // Ruta-style Privacy Guarantee
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Private by Default", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("No account", "No cloud backup", "No ads", "No analytics", "HTTPS only").forEach { badge ->
                            FilterChip(
                                selected = true,
                                onClick = {},
                                enabled = false,
                                label = { Text(badge, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Text(
                        "All workouts, GPS tracks, splits, gear, and settings stay strictly on your device. Map tiles load from OpenFreeMap over HTTPS only when viewing uncached areas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Gear Tracker Section
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gear Tracker", style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            onClick = {
                                editingGear = null
                                showGearDialog = true
                            },
                            modifier = Modifier.testTag("add_gear_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Gear")
                        }
                    }

                    if (gearList.isEmpty()) {
                        Text(
                            "Add running shoes or bikes to automatically track wear mileage and retirement warnings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        gearList.forEachIndexed { idx, gear ->
                            val totalM = gear.initialDistanceMeters + gear.accumulatedDistanceMeters
                            val ratio = (totalM / gear.maxDistanceMeters.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                            val wornOut = ratio >= 0.85f
                            if (idx > 0) HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            if (gear.categoryCode == GearCategory.BIKE.code) Icons.Default.DirectionsBike else Icons.Outlined.Hiking,
                                            contentDescription = gear.categoryCode,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                buildString {
                                                    append(gear.name)
                                                    if (gear.isDefaultForSport) append(" ★")
                                                    if (gear.isRetired) append(" (Retired)")
                                                },
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            if (gear.brandModel.isNotBlank()) {
                                                Text(gear.brandModel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    IconButton(onClick = {
                                        editingGear = gear
                                        showGearDialog = true
                                    }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit gear", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { viewModel.deleteGear(gear) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete gear", modifier = Modifier.size(18.dp))
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "${Formatters.formatDistance(totalM, prefs.unitSystem, 0)} / ${Formatters.formatDistance(gear.maxDistanceMeters, prefs.unitSystem, 0)}",
                                        style = TelemetryStyleSmall
                                    )
                                    if (wornOut && !gear.isRetired) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Warning, contentDescription = "High wear", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text("Replace soon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = if (wornOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth().height(7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Appearance & Units
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance & Units", style = MaterialTheme.typography.titleMedium)
                    Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                            )
                        }
                    }
                    Text("Units", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnitSystem.entries.forEach { unit ->
                            FilterChip(
                                selected = prefs.unitSystem == unit,
                                onClick = { viewModel.setUnitSystem(unit) },
                                label = { Text(unit.label) },
                                modifier = Modifier.testTag("unit_${unit.name.lowercase()}")
                            )
                        }
                    }
                    Text("Map Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MapStyle.entries.forEach { style ->
                            FilterChip(
                                selected = prefs.mapStyle == style,
                                onClick = { viewModel.setMapStyle(style) },
                                label = { Text(style.label) },
                                modifier = Modifier.testTag("profile_map_style_${style.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // Tracking, Voice Cues & Ruta-Style Smart-Band Alerts
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recording & Smart Alerts", style = MaterialTheme.typography.titleMedium)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Pause & Auto-Resume", style = MaterialTheme.typography.bodyLarge)
                            Text("Drops break markers after 20 s stopped; auto-resumes when moving 12 m+ away", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = prefs.autoPauseEnabled, onCheckedChange = { viewModel.setAutoPause(it) })
                    }

                    HorizontalDivider()

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Voice Cues (Offline TTS)", style = MaterialTheme.typography.bodyLarge)
                            Text("Spoken distance, time & pace every ${prefs.voiceCueIntervalKm} km", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = prefs.voiceCuesEnabled, onCheckedChange = { viewModel.setVoiceCues(it) })
                    }

                    if (prefs.voiceCuesEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0.5, 1.0, 2.0, 5.0).forEach { km ->
                                FilterChip(
                                    selected = prefs.voiceCueIntervalKm == km,
                                    onClick = { viewModel.setVoiceCues(true, km) },
                                    label = { Text("$km km") }
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Smart-Band Alerts", style = MaterialTheme.typography.bodyLarge)
                                Text("Ruta-style split & turn cues mirrored to watches/bands", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(checked = prefs.bandAlertsEnabled, onCheckedChange = { viewModel.setBandAlerts(it) })
                    }

                    HorizontalDivider()

                    Text("GPS Accuracy Filter: ≤ ${prefs.minGpsAccuracyMeters.toInt()} m (65 m indoor fallback)", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = prefs.minGpsAccuracyMeters,
                        onValueChange = { viewModel.setMinGpsAccuracy(it) },
                        valueRange = 10f..60f,
                        steps = 9
                    )
                }
            }
        }

        // Offline Data, Maps & Backup
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Offline Data & Backup", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = onOpenOfflineMaps,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_offline_maps_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Manage Offline Maps (${Formatters.formatBytes(cacheSizeBytes)})")
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { exportBackupLauncher.launch("dhadak_backup.json") },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup")
                        }
                        OutlinedButton(
                            onClick = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("restore_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                    Text(
                        "Backups save workouts, GPS tracks, splits, routes, segments, gear, and settings locally using Android's file picker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showNameDialog) {
        var name by remember { mutableStateOf(prefs.athleteName) }
        AlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { Text("Athlete Name") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.setAthleteName(name)
                    showNameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showGearDialog) {
        val g = editingGear
        var name by remember { mutableStateOf(g?.name ?: "") }
        var brand by remember { mutableStateOf(g?.brandModel ?: "") }
        var category by remember { mutableStateOf(if (g != null) GearCategory.fromCode(g.categoryCode) else GearCategory.SHOES) }
        var initKm by remember { mutableStateOf(((g?.initialDistanceMeters ?: 0.0) / 1000.0).toInt().toString()) }
        var maxKm by remember { mutableStateOf(((g?.maxDistanceMeters ?: category.defaultMaxKm * 1000.0) / 1000.0).toInt().toString()) }
        var isDefault by remember { mutableStateOf(g?.isDefaultForSport ?: true) }
        var isRetired by remember { mutableStateOf(g?.isRetired ?: false) }

        AlertDialog(
            onDismissRequest = { showGearDialog = false },
            title = { Text(if (g == null) "Add Gear" else "Edit Gear") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GearCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = {
                                    category = cat
                                    if (g == null) maxKm = cat.defaultMaxKm.toInt().toString()
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nickname (e.g. Pegasus 41)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text("Brand / Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = initKm, onValueChange = { initKm = it.filter { c -> c.isDigit() } }, label = { Text("Start km") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = maxKm, onValueChange = { maxKm = it.filter { c -> c.isDigit() } }, label = { Text("Max km") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                        Text("Default for ${if (category == GearCategory.BIKE) "rides" else "runs & walks"}")
                    }
                    if (g != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isRetired, onCheckedChange = { isRetired = it })
                            Text("Retired")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.saveGear(
                            id = g?.id ?: 0L,
                            name = name,
                            brandModel = brand,
                            category = category,
                            initialDistanceMeters = (initKm.toDoubleOrNull() ?: 0.0) * 1000.0,
                            maxDistanceMeters = (maxKm.toDoubleOrNull() ?: category.defaultMaxKm) * 1000.0,
                            isDefault = isDefault,
                            isRetired = isRetired,
                            notes = ""
                        )
                        showGearDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showGearDialog = false }) { Text("Cancel") }
            }
        )
    }
}
