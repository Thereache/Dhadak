package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Hiking
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.db.GearItemEntity
import com.example.data.logging.LocalErrorLogger
import com.example.data.map.MapStyle
import com.example.data.prefs.BackupSchedule
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.domain.model.GearCategory
import com.example.domain.util.Formatters
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.DataLoadState
import com.example.ui.viewmodel.MainViewModel

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
    onOpenOfflineMaps: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val gearState by viewModel.gearItemsState.collectAsStateWithLifecycle()
    val isGearLoading = gearState is DataLoadState.Loading
    val gearList = (gearState as? DataLoadState.Loaded)?.data.orEmpty()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    var showGearDialog by remember { mutableStateOf(false) }
    var editingGear by remember { mutableStateOf<GearItemEntity?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }
    var errorLogSizeBytes by remember { mutableStateOf(0L) }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingBackupSchedule by remember { mutableStateOf<BackupSchedule?>(null) }
    val appContext = context.applicationContext
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) {
        errorLogSizeBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            LocalErrorLogger.getLogSizeBytes(appContext)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(appContext, uri)
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    val backupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.setBackupFolder(appContext, uri)
            pendingBackupSchedule?.let { sched ->
                viewModel.setBackupSchedule(appContext, sched)
            }
        }
        pendingBackupSchedule = null
    }

    pendingRestoreUri?.let { uriToRestore ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore backup?") },
            text = {
                Text("This will replace all current workouts, routes, segments, personal records, and gear with the contents of the selected backup file.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        pendingRestoreUri = null
                        viewModel.restoreBackup(appContext, uriToRestore)
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Clean Athlete Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = prefs.athleteName.trim().firstOrNull()?.uppercase() ?: "A",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = prefs.athleteName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "On-device athlete · No account required",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { showNameDialog = true },
                    modifier = Modifier.testTag("edit_athlete_name_button")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit athlete name")
                }
            }
        }

        // Gear section
        item {
            SettingsSectionLabel("Gear")
            Spacer(Modifier.height(6.dp))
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
                        Text("Shoes & Bikes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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

                    if (isGearLoading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .testTag("profile_gear_loading"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.loading_gear),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (gearList.isEmpty()) {
                        Text(
                            "Add running shoes or bikes to automatically track wear mileage and replacement warnings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        gearList.forEachIndexed { idx, gear ->
                            val totalM = gear.initialDistanceMeters + gear.accumulatedDistanceMeters
                            val ratio = (totalM / gear.maxDistanceMeters.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                            val wornOut = ratio >= 0.85f
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            if (gear.categoryCode == GearCategory.BIKE.code) Icons.AutoMirrored.Filled.DirectionsBike else Icons.Outlined.Hiking,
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
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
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
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Preferences grouped section
        item {
            SettingsSectionLabel("Preferences")
            Spacer(Modifier.height(6.dp))
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text("Default Map Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        // Recording & GPS Accuracy section
        item {
            SettingsSectionLabel("Recording & GPS")
            Spacer(Modifier.height(6.dp))
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Pause & Resume", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("Pauses after 20 s stopped; resumes on steady movement", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = prefs.autoPauseEnabled, onCheckedChange = { viewModel.setAutoPause(it) })
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Voice Cues", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("Spoken splits every ${prefs.voiceCueIntervalKm} km (offline TTS)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Smart-Band Alerts", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("Mirrors split & turn cues to connected watches", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(checked = prefs.bandAlertsEnabled, onCheckedChange = { viewModel.setBandAlerts(it) })
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.off_route_alerts_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.off_route_alerts_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.offRouteAlertsEnabled,
                            onCheckedChange = { viewModel.setOffRouteAlerts(it) },
                            modifier = Modifier.testTag("off_route_alerts_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.lock_screen_setting_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.lock_screen_setting_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.showOnLockScreenEnabled,
                            onCheckedChange = { viewModel.setShowOnLockScreen(it) },
                            modifier = Modifier.testTag("show_on_lock_screen_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.GpsFixed, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            "GPS Accuracy Filter: ≤ ${prefs.minGpsAccuracyMeters.toInt()} m",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Text(
                        "Stationary drift lock holds your position steady when standing still.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = prefs.minGpsAccuracyMeters,
                        onValueChange = { viewModel.setMinGpsAccuracy(it) },
                        valueRange = 10f..60f,
                        steps = 9
                    )
                }
            }
        }

        // Data & Backup section
        item {
            SettingsSectionLabel("Data & Offline Maps")
            Spacer(Modifier.height(6.dp))
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenOfflineMaps)
                            .padding(vertical = 6.dp)
                            .testTag("profile_offline_maps_button"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Offline Maps", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(Formatters.formatBytes(cacheSizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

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
                        text = if (prefs.lastSuccessfulBackupAtMs > 0L) {
                            stringResource(
                                R.string.last_successful_backup_format,
                                Formatters.formatShortDate(prefs.lastSuccessfulBackupAtMs)
                            )
                        } else {
                            stringResource(R.string.last_successful_backup_never)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("last_successful_backup_text")
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Text(
                        text = stringResource(R.string.scheduled_backup_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.scheduled_backup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = prefs.backupFolderLabel
                                    ?: stringResource(R.string.scheduled_backup_no_folder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (prefs.backupFolderUri != null) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { backupFolderLauncher.launch(null) },
                            modifier = Modifier.testTag("choose_backup_folder_button")
                        ) {
                            Text(
                                stringResource(
                                    if (prefs.backupFolderUri == null) R.string.scheduled_backup_choose_folder
                                    else R.string.scheduled_backup_change_folder
                                )
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackupSchedule.entries.forEach { schedule ->
                            FilterChip(
                                selected = prefs.backupSchedule == schedule,
                                onClick = {
                                    if (schedule != BackupSchedule.OFF && prefs.backupFolderUri.isNullOrBlank()) {
                                        pendingBackupSchedule = schedule
                                        backupFolderLauncher.launch(null)
                                    } else {
                                        viewModel.setBackupSchedule(appContext, schedule)
                                    }
                                },
                                label = { Text(schedule.label) },
                                modifier = Modifier.testTag("backup_schedule_${schedule.name.lowercase()}")
                            )
                        }
                    }

                    if (!prefs.backupFolderUri.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { viewModel.runScheduledBackupNow(appContext) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("run_backup_now_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.scheduled_backup_run_now))
                        }
                    }

                    val lastSucceeded = prefs.lastBackupSucceeded
                    val statusText = when {
                        lastSucceeded == null || prefs.lastBackupAtMs <= 0L ->
                            stringResource(R.string.scheduled_backup_never)
                        lastSucceeded ->
                            stringResource(
                                R.string.scheduled_backup_success_format,
                                Formatters.formatShortDate(prefs.lastBackupAtMs),
                                prefs.lastBackupMessage.ifBlank { "OK" }
                            )
                        else ->
                            stringResource(
                                R.string.scheduled_backup_failed_format,
                                Formatters.formatShortDate(prefs.lastBackupAtMs),
                                prefs.lastBackupMessage.ifBlank { "Unknown error" }
                            )
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (lastSucceeded) {
                            true -> MaterialTheme.colorScheme.tertiary
                            false -> MaterialTheme.colorScheme.error
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.testTag("scheduled_backup_status_text")
                    )
                }
            }
        }

        // About & Support section
        item {
            val githubUrl = stringResource(R.string.about_github_url)
            val issuesUrl = stringResource(R.string.about_issues_url)
            val openLinkError = stringResource(R.string.about_open_link_error)
            val openExternalUrl: (String) -> Unit = { url ->
                runCatching { uriHandler.openUri(url) }
                    .onFailure { viewModel.emitMessage(openLinkError) }
            }

            SettingsSectionLabel(stringResource(R.string.about_section_title))
            Spacer(Modifier.height(6.dp))
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.about_version_format, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.about_tagline),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { openExternalUrl(githubUrl) }
                            .padding(vertical = 6.dp)
                            .testTag("about_github_support_button"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.about_github_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.about_github_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open GitHub repository",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { openExternalUrl(issuesUrl) }
                            .padding(vertical = 6.dp)
                            .testTag("about_github_issues_button"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.about_issues_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.about_issues_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open GitHub issues",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    val logClearedMsg = stringResource(R.string.error_log_cleared)
                    val logShareErrMsg = stringResource(R.string.error_log_share_error)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.error_log_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (errorLogSizeBytes > 0L) {
                                    stringResource(
                                        R.string.error_log_size_format,
                                        Formatters.formatBytes(errorLogSizeBytes)
                                    )
                                } else {
                                    stringResource(R.string.error_log_empty)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("error_log_status_text")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val shareIntent = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            runCatching { LocalErrorLogger.createShareIntent(appContext) }.getOrNull()
                                        }
                                        if (shareIntent != null) {
                                            runCatching { context.startActivity(shareIntent) }
                                                .onFailure { viewModel.emitMessage(logShareErrMsg) }
                                        } else {
                                            viewModel.emitMessage(logShareErrMsg)
                                        }
                                    }
                                },
                                enabled = errorLogSizeBytes > 0L,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("error_log_share_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.error_log_share))
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val updatedSize = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            LocalErrorLogger.clear(appContext)
                                            LocalErrorLogger.getLogSizeBytes(appContext)
                                        }
                                        errorLogSizeBytes = updatedSize
                                        viewModel.emitMessage(logClearedMsg)
                                    }
                                },
                                enabled = errorLogSizeBytes > 0L,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("error_log_clear_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.error_log_clear))
                            }
                        }
                    }
                }
            }
        }

        // Compact Privacy Footer
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Private by default: no account, no cloud sync, no ads, no analytics. All workouts and GPS tracks stay strictly on your device.",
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
        var initKm by remember {
            val v = (g?.initialDistanceMeters ?: 0.0) / 1000.0
            mutableStateOf(if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v))
        }
        var maxKm by remember {
            val v = (g?.maxDistanceMeters ?: category.defaultMaxKm * 1000.0) / 1000.0
            mutableStateOf(if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v))
        }
        var isDefault by remember { mutableStateOf(g?.isDefaultForSport ?: true) }
        var isRetired by remember { mutableStateOf(g?.isRetired ?: false) }
        val parsedInitKm = if (initKm.isBlank()) 0.0 else initKm.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
        val parsedMaxKm = maxKm.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 1.0 }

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
                        OutlinedTextField(
                            value = initKm,
                            onValueChange = { raw ->
                                val filtered = raw.filter { c -> c.isDigit() || c == '.' }
                                if (filtered.count { it == '.' } <= 1 && filtered.length <= 7) initKm = filtered
                            },
                            label = { Text("Start km") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxKm,
                            onValueChange = { raw ->
                                val filtered = raw.filter { c -> c.isDigit() || c == '.' }
                                if (filtered.count { it == '.' } <= 1 && filtered.length <= 7) maxKm = filtered
                            },
                            label = { Text("Max km") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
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
                    enabled = name.isNotBlank() && parsedInitKm != null && parsedMaxKm != null,
                    onClick = {
                        viewModel.saveGear(
                            id = g?.id ?: 0L,
                            name = name,
                            brandModel = brand,
                            category = category,
                            initialDistanceMeters = (parsedInitKm ?: 0.0) * 1000.0,
                            maxDistanceMeters = (parsedMaxKm ?: category.defaultMaxKm) * 1000.0,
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

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}
