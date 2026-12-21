package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.ui.components.ActivityShareCardGenerator
import com.example.ui.components.OsmMapView
import com.example.ui.components.ScrubProfileChart
import com.example.ui.components.ShareCardStyle
import com.example.ui.components.SplitBarRow
import com.example.ui.components.StatBlock
import com.example.ui.components.sportAccent
import com.example.ui.components.sportIcon
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDetailScreen(
    activityId: Long,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity by viewModel.observeActivity(activityId).collectAsStateWithLifecycle(initialValue = null)
    val trackEntities by viewModel.observeTrackPoints(activityId).collectAsStateWithLifecycle(initialValue = emptyList())
    val splits by viewModel.observeSplits(activityId).collectAsStateWithLifecycle(initialValue = emptyList())
    val efforts by viewModel.observeEffortsForActivity(activityId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allSegments by viewModel.segments.collectAsStateWithLifecycle()
    val gearList by viewModel.gearItems.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var chartModeSpeed by remember { mutableStateOf(false) }
    var highlightPoint by remember { mutableStateOf<SimplePoint?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSegmentDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }

    val exportGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        if (uri != null) {
            viewModel.exportActivityGpx(context, activityId, uri)
        }
    }

    val act = activity
    val points = remember(trackEntities) {
        trackEntities.map {
            SimplePoint(
                latitude = it.latitude,
                longitude = it.longitude,
                elevation = it.elevation,
                timestampMs = it.timestampMs,
                accuracy = it.accuracy,
                speedMps = it.speedMps,
                isPausedSegment = it.isPausedSegment
            )
        }
    }
    val segmentMap = remember(allSegments) { allSegments.associateBy { it.id } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = act?.title ?: "Workout",
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (act != null) {
                        IconButton(onClick = { showShareDialog = true }, modifier = Modifier.testTag("detail_share_button")) {
                            Icon(Icons.Default.Share, contentDescription = "Share workout")
                        }
                        IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("detail_edit_button")) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit workout")
                        }
                        IconButton(onClick = {
                            val fileName = "${act.title.replace(" ", "_")}.gpx"
                            exportGpxLauncher.launch(fileName)
                        }, modifier = Modifier.testTag("detail_export_gpx_button")) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Export GPX")
                        }
                        IconButton(onClick = { showDeleteDialog = true }, modifier = Modifier.testTag("detail_delete_button")) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete workout")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (act == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Workout not found", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val sport = SportType.fromCode(act.sportCode)
        val accent = sportAccent(sport)
        val gear = act.gearId?.let { gid -> gearList.firstOrNull { it.id == gid } }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Route Map Card
            if (points.size >= 2) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                    ) {
                        OsmMapView(
                            modifier = Modifier.fillMaxSize(),
                            themeMode = prefs.themeMode,
                            mapStyle = prefs.mapStyle,
                            primaryPolyline = points,
                            primaryColorArgb = accent.toArgb(),
                            highlightPoint = highlightPoint,
                            fitBoundsOnData = true
                        )
                    }
                }
            }

            // Summary Stats Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(sportIcon(sport), contentDescription = sport.label, tint = accent)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(Formatters.formatDateTime(act.startTimeMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${sport.label} · Effort ${act.effortRating}/10 · ${act.source.replace("_", " ")}", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (act.notes.isNotBlank()) {
                            Text(act.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatBlock("Distance", Formatters.formatDistance(act.distanceMeters, prefs.unitSystem), Modifier.weight(1f))
                            StatBlock("Moving Time", Formatters.formatDuration(act.movingMillis), Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatBlock(
                                if (sport.usesPace) "Avg Pace" else "Avg Speed",
                                Formatters.formatPaceOrSpeed(act.avgSpeedMps, sport, prefs.unitSystem),
                                Modifier.weight(1f)
                            )
                            StatBlock("Elevation Gain", Formatters.formatElevation(act.elevationGainMeters, prefs.unitSystem), Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatBlock("Elapsed Time", Formatters.formatDuration(act.elapsedMillis), Modifier.weight(1f))
                            StatBlock("Calories", "${act.calories} kcal", Modifier.weight(1f))
                        }
                        if (gear != null) {
                            Text(
                                text = "Gear: ${gear.name} (${Formatters.formatDistance(gear.initialDistanceMeters + gear.accumulatedDistanceMeters, prefs.unitSystem, 0)} total)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Actions Row
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.saveActivityAsRoute(act) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("detail_save_route_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Route", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showSegmentDialog = true },
                        enabled = points.size >= 4,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("detail_create_segment_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AddRoad, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Segment", maxLines = 1)
                    }
                }
            }

            // Scrubbable Chart
            if (points.size >= 2) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !chartModeSpeed,
                                    onClick = { chartModeSpeed = false },
                                    label = { Text("Elevation") }
                                )
                                FilterChip(
                                    selected = chartModeSpeed,
                                    onClick = { chartModeSpeed = true },
                                    label = { Text("Speed") }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            ScrubProfileChart(
                                points = points,
                                showSpeed = chartModeSpeed,
                                accentColor = accent,
                                units = prefs.unitSystem,
                                onPointSelected = { highlightPoint = it }
                            )
                        }
                    }
                }
            }

            // Splits
            if (splits.isNotEmpty()) {
                item {
                    val maxSpeed = splits.maxOfOrNull { it.avgSpeedMps }?.coerceAtLeast(0.5) ?: 1.0
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Splits (per km)", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            splits.forEach { sp ->
                                val ratio = (sp.avgSpeedMps / maxSpeed).toFloat()
                                val elevSign = if (sp.elevationDeltaMeters >= 0) "+" else ""
                                SplitBarRow(
                                    splitNumber = sp.splitNumber,
                                    paceText = if (sport.usesPace) Formatters.formatPaceCompact(sp.avgSpeedMps, prefs.unitSystem)
                                    else Formatters.formatSpeed(sp.avgSpeedMps, prefs.unitSystem),
                                    elevationDeltaText = "$elevSign${sp.elevationDeltaMeters.toInt()}m",
                                    ratio = ratio,
                                    accentColor = accent
                                )
                            }
                        }
                    }
                }
            }

            // Matched Segment Efforts
            if (efforts.isNotEmpty()) {
                item {
                    Text("Matched Local Segments", style = MaterialTheme.typography.titleMedium)
                }
                items(efforts, key = { it.id }) { effort ->
                    val segName = segmentMap[effort.segmentId]?.name ?: "Local Segment"
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    Icons.Default.EmojiEvents,
                                    contentDescription = null,
                                    tint = if (effort.isPersonalBest) GoldMedal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(segName, style = MaterialTheme.typography.titleSmall)
                                    if (effort.isPersonalBest) {
                                        Text("Personal Best!", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            Text(Formatters.formatDuration(effort.elapsedMillis), style = TelemetryStyleSmall)
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && act != null) {
        var title by remember { mutableStateOf(act.title) }
        var notes by remember { mutableStateOf(act.notes) }
        var effort by remember { mutableFloatStateOf(act.effortRating.toFloat()) }
        var editGearId by remember { mutableStateOf(act.gearId) }
        val sport = SportType.fromCode(act.sportCode)
        val matchingGear = gearList.filter { !it.isRetired && it.categoryCode == sport.defaultGearCategory.code }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Workout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    Text("Effort: ${effort.toInt()}/10", style = MaterialTheme.typography.labelMedium)
                    Slider(value = effort, onValueChange = { effort = it }, valueRange = 1f..10f, steps = 8)
                    if (matchingGear.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            matchingGear.forEach { g ->
                                FilterChip(selected = editGearId == g.id, onClick = { editGearId = g.id }, label = { Text(g.name) })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showEditDialog = false
                    viewModel.updateActivity(act.copy(title = title.trim().ifEmpty { act.title }, notes = notes.trim(), effortRating = effort.toInt(), gearId = editGearId))
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog && act != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete workout?") },
            text = { Text("This will permanently remove \"${act.title}\" and recalculate your gear mileage and personal records.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteActivity(act.id, onDeleted = onBack)
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSegmentDialog && act != null && points.size >= 4) {
        var segName by remember { mutableStateOf("${act.title} Sprint") }
        var range by remember { mutableStateOf(0.15f..0.75f) }

        AlertDialog(
            onDismissRequest = { showSegmentDialog = false },
            title = { Text("Create Local Segment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = segName,
                        onValueChange = { segName = it },
                        label = { Text("Segment name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Slice: ${(range.start * 100).toInt()}% – ${(range.endInclusive * 100).toInt()}% of route",
                        style = MaterialTheme.typography.labelMedium
                    )
                    RangeSlider(
                        value = range,
                        onValueChange = { if (it.endInclusive - it.start >= 0.08f) range = it },
                        valueRange = 0f..1f
                    )
                    Text(
                        "Future workouts passing through these start & finish points are matched automatically offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSegmentDialog = false
                    viewModel.createSegmentFromActivity(segName, act, range.start, range.endInclusive)
                }) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSegmentDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showShareDialog && act != null) {
        var selectedStyle by remember { mutableStateOf(ShareCardStyle.DARK) }
        val cardBitmap = remember(act, points, prefs.unitSystem, selectedStyle) {
            ActivityShareCardGenerator.renderBitmap(act, points, prefs.unitSystem, selectedStyle)
        }

        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share Activity") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        bitmap = cardBitmap.asImageBitmap(),
                        contentDescription = "Share card preview for ${act.title}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShareCardStyle.entries.forEach { st ->
                            FilterChip(
                                selected = selectedStyle == st,
                                onClick = { selectedStyle = st },
                                label = { Text(st.label) },
                                modifier = Modifier.testTag("share_style_${st.name.lowercase()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showShareDialog = false
                                ActivityShareCardGenerator.shareGpxFile(context, act, points)
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("share_gpx_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Share GPX", maxLines = 1)
                        }
                        Button(
                            onClick = {
                                showShareDialog = false
                                ActivityShareCardGenerator.shareCardImage(context, act, cardBitmap, prefs.unitSystem)
                            },
                            modifier = Modifier.weight(1.2f).height(48.dp).testTag("share_image_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share Card", maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showShareDialog = false }) { Text("Close") }
            }
        )
    }
}
