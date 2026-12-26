package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.data.prefs.UnitSystem
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import com.example.R
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.ui.components.FloatingMapControlStack
import com.example.ui.components.MapAttributionIconButton
import com.example.ui.components.MapCompassBadge
import com.example.ui.components.MapLayersBottomSheet
import com.example.ui.components.OsmMapView
import com.example.ui.components.ScrubProfileChart
import com.example.ui.components.ShareStudioDialog
import com.example.ui.components.SplitBarRow
import com.example.ui.components.StatBlock
import com.example.ui.components.sportAccent
import com.example.ui.components.sportIcon
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel
import kotlin.math.abs

private enum class DetailSheetTab(val label: String) {
    OVERVIEW("Overview"),
    SPLITS("Splits"),
    CHARTS("Charts")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDetailScreen(
    activityId: Long,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activityState by viewModel.observeActivity(activityId)
        .map<com.example.data.db.ActivityEntity?, com.example.ui.viewmodel.DataLoadState<com.example.data.db.ActivityEntity?>> {
            com.example.ui.viewmodel.DataLoadState.Loaded(it)
        }
        .collectAsStateWithLifecycle(initialValue = com.example.ui.viewmodel.DataLoadState.Loading)
    val trackEntities by viewModel.observeTrackPoints(activityId).collectAsStateWithLifecycle(initialValue = emptyList())
    val splitsState by viewModel.observeSplits(activityId).collectAsStateWithLifecycle(initialValue = null)
    val splits = splitsState.orEmpty()
    val efforts by viewModel.observeEffortsForActivity(activityId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allSegments by viewModel.segments.collectAsStateWithLifecycle()
    val gearList by viewModel.gearItems.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var chartModeSpeed by remember { mutableStateOf(false) }
    var highlightPoint by remember { mutableStateOf<SimplePoint?>(null) }
    var is3DEnabled by remember { mutableStateOf(false) }
    var mapBearing by remember { mutableDoubleStateOf(0.0) }
    var bearingResetSignal by remember { mutableIntStateOf(0) }
    var isSheetExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(DetailSheetTab.OVERVIEW) }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showLayersSheet by remember { mutableStateOf(false) }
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

    val act = (activityState as? com.example.ui.viewmodel.DataLoadState.Loaded)?.data
    val points by androidx.compose.runtime.produceState(initialValue = emptyList<SimplePoint>(), key1 = trackEntities) {
        value = if (trackEntities.size <= 250) {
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
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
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
        }
    }
    val maxElevationMeters = remember(points) { points.maxOfOrNull { it.elevation } }
    val segmentMap = remember(allSegments) { allSegments.associateBy { it.id } }

    if (activityState is com.example.ui.viewmodel.DataLoadState.Loading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }

    if (act == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
                    .size(48.dp)
                    .testTag("detail_back_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Text("Workout not found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val sport = SportType.fromCode(act.sportCode)
    val accent = sportAccent(sport)
    val gear = act.gearId?.let { gid -> gearList.firstOrNull { it.id == gid } }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val collapsedHeight = min(408.dp, maxHeight * 0.56f)
        val expandedHeight = if (selectedTab == DetailSheetTab.CHARTS) maxHeight * 0.62f else maxHeight * 0.90f
        val sheetHeight by animateDpAsState(
            targetValue = if (isSheetExpanded) expandedHeight else collapsedHeight,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "detail_sheet_height"
        )
        var dragAccumulatedPx by remember { mutableFloatStateOf(0f) }

        // Full-bleed interactive route map occupying area above the sheet
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height((maxHeight - collapsedHeight + 28.dp).coerceAtLeast(220.dp))
                .align(Alignment.TopCenter)
        ) {
            if (points.size >= 2) {
                OsmMapView(
                    modifier = Modifier.fillMaxSize(),
                    themeMode = prefs.themeMode,
                    mapStyle = prefs.mapStyle,
                    primaryPolyline = points,
                    primaryColorArgb = accent.toArgb(),
                    highlightPoint = highlightPoint,
                    fitBoundsOnData = true,
                    tiltDegrees = if (is3DEnabled) 50.0 else 0.0,
                    bearingResetSignal = bearingResetSignal,
                    showAttributionChip = false,
                    onBearingChanged = { mapBearing = it }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = sportIcon(sport),
                            contentDescription = sport.label,
                            tint = accent.copy(alpha = 0.75f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No GPS route recorded",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Bottom-left attribution icon above the sheet
            if (points.size >= 2) {
                MapAttributionIconButton(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 36.dp)
                )
            }
        }

        // Floating top bar controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingCircleButton(
                onClick = onBack,
                testTag = "detail_back_button",
                contentDescription = "Back"
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(22.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FloatingCircleButton(
                    onClick = {
                        if (points.size >= 2) {
                            viewModel.saveActivityAsRoute(act)
                        } else {
                            viewModel.emitMessage("Not enough GPS points to save a route.")
                        }
                    },
                    testTag = "detail_save_route_button",
                    contentDescription = "Save as route"
                ) {
                    Icon(Icons.Default.BookmarkBorder, contentDescription = null, modifier = Modifier.size(22.dp))
                }

                Box {
                    FloatingCircleButton(
                        onClick = { showOverflowMenu = true },
                        testTag = "detail_more_button",
                        contentDescription = "More options"
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = null, modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Save Route") },
                            leadingIcon = { Icon(Icons.Default.Route, contentDescription = null) },
                            enabled = points.size >= 2,
                            onClick = {
                                showOverflowMenu = false
                                viewModel.saveActivityAsRoute(act)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("New Segment") },
                            leadingIcon = { Icon(Icons.Default.AddRoad, contentDescription = null) },
                            enabled = points.size >= 4,
                            onClick = {
                                showOverflowMenu = false
                                showSegmentDialog = true
                            },
                            modifier = Modifier.testTag("detail_create_segment_button")
                        )
                        DropdownMenuItem(
                            text = { Text("Export GPX") },
                            leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                            enabled = points.size >= 2,
                            onClick = {
                                showOverflowMenu = false
                                val fileName = "${Formatters.sanitizeFileName(act.title, "workout")}.gpx"
                                exportGpxLauncher.launch(fileName)
                            },
                            modifier = Modifier.testTag("detail_export_gpx_button")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Workout") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showEditDialog = true
                            },
                            modifier = Modifier.testTag("detail_edit_button")
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete Workout", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                showOverflowMenu = false
                                showDeleteDialog = true
                            },
                            modifier = Modifier.testTag("detail_delete_button")
                        )
                    }
                }
            }
        }

        // Right-side map overlay controls (Layers / 3D / Compass)
        if (points.size >= 2 && !isSheetExpanded) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 68.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FloatingMapControlStack(
                    is3DEnabled = is3DEnabled,
                    isFollowingUser = false,
                    onOpenLayers = { showLayersSheet = true },
                    onToggle3D = { is3DEnabled = !is3DEnabled },
                    onRecenter = {},
                    showRecenter = false
                )
                MapCompassBadge(
                    bearingDegrees = mapBearing,
                    isMapRotated = abs(mapBearing) > 2.0,
                    onResetNorth = { bearingResetSignal++ }
                )
            }
        }

        // Smooth draggable/expandable detail sheet
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                // Drag handle & header summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta -> dragAccumulatedPx += delta },
                            onDragStopped = { velocity ->
                                val thresholdPx = with(density) { 40.dp.toPx() }
                                if (velocity < -600f || dragAccumulatedPx < -thresholdPx) {
                                    isSheetExpanded = true
                                } else if (velocity > 600f || dragAccumulatedPx > thresholdPx) {
                                    isSheetExpanded = false
                                }
                                dragAccumulatedPx = 0f
                            }
                        )
                        .padding(horizontal = 20.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = accent.copy(alpha = 0.16f),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = sportIcon(sport),
                                    contentDescription = sport.label,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = "${sport.label} · ${Formatters.formatDateTime(act.startTimeMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = act.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(14.dp))

                    // Clean 2-column core stats grid
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatBlock(
                            label = "Distance",
                            value = Formatters.formatDistance(act.distanceMeters, prefs.unitSystem),
                            modifier = Modifier.weight(1f)
                        )
                        StatBlock(
                            label = if (sport.usesPace) "Avg Pace" else "Avg Speed",
                            value = Formatters.formatPaceOrSpeed(act.avgSpeedMps, sport, prefs.unitSystem),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatBlock(
                            label = "Moving Time",
                            value = Formatters.formatDuration(act.movingMillis),
                            modifier = Modifier.weight(1f)
                        )
                        StatBlock(
                            label = "Elevation Gain",
                            value = Formatters.formatElevation(act.elevationGainMeters, prefs.unitSystem),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (maxElevationMeters != null) {
                        Spacer(Modifier.height(12.dp))
                        StatBlock(
                            label = "Max Elevation",
                            value = Formatters.formatElevation(maxElevationMeters, prefs.unitSystem),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Sleek primary action row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { showShareDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_share_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Share", fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            onClick = { isSheetExpanded = !isSheetExpanded },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_expand_sheet_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = if (isSheetExpanded) "Collapse" else "Details",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (isSheetExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                    contentDescription = if (isSheetExpanded) "Collapse details" else "Expand details",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Expanded details tabs & scrollable content
                AnimatedVisibility(visible = isSheetExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 14.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DetailSheetTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = selectedTab == tab,
                                    onClick = {
                                        selectedTab = tab
                                        if (tab != DetailSheetTab.CHARTS) highlightPoint = null
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("detail_tab_${tab.name.lowercase()}")
                                )
                            }
                        }

                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "detail_tab_content",
                            modifier = Modifier.weight(1f)
                        ) { tab ->
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                when (tab) {
                                    DetailSheetTab.OVERVIEW -> {
                                        item {
                                            Card(
                                                shape = MaterialTheme.shapes.medium,
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Row(modifier = Modifier.fillMaxWidth()) {
                                                        StatBlock("Elapsed Time", Formatters.formatDuration(act.elapsedMillis), Modifier.weight(1f))
                                                        StatBlock("Calories", "${act.calories} kcal", Modifier.weight(1f))
                                                    }
                                                    Row(modifier = Modifier.fillMaxWidth()) {
                                                        StatBlock("Effort", "${act.effortRating}/10", Modifier.weight(1f))
                                                        StatBlock("Source", act.source.replace("_", " "), Modifier.weight(1f))
                                                    }
                                                    if (gear != null) {
                                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                        Text(
                                                            text = "Gear: ${gear.name} (${Formatters.formatDistance(gear.initialDistanceMeters + gear.accumulatedDistanceMeters, prefs.unitSystem, 0)} total)",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                    if (act.notes.isNotBlank()) {
                                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                        Text(
                                                            text = act.notes,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (efforts.isNotEmpty()) {
                                            item {
                                                Text(
                                                    text = "Matched Local Segments",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            items(efforts, key = { it.id }) { effort ->
                                                val segName = segmentMap[effort.segmentId]?.name ?: "Local Segment"
                                                Card(
                                                    shape = MaterialTheme.shapes.medium,
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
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
                                                                    Text(
                                                                        "Personal Best",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = MaterialTheme.colorScheme.primary
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Text(Formatters.formatDuration(effort.elapsedMillis), style = TelemetryStyleSmall)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    DetailSheetTab.SPLITS -> {
                                        if (splitsState == null) {
                                            item {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 24.dp)
                                                        .testTag("detail_splits_loading"),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                    Spacer(Modifier.width(10.dp))
                                                    Text(
                                                        text = stringResource(R.string.loading_splits),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        } else if (splits.isEmpty()) {
                                            item {
                                                Text(
                                                    text = "No full splits recorded for this workout.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(vertical = 24.dp)
                                                )
                                            }
                                        } else {
                                            item {
                                                val maxSpeed = splits.map { it.avgSpeedMps }.filter { it.isFinite() }.maxOrNull()?.coerceAtLeast(0.5) ?: 1.0
                                                val headerLabel = when {
                                                    sport.usesPace && prefs.unitSystem == UnitSystem.METRIC -> "Splits (km pace)"
                                                    sport.usesPace -> "Splits (1 km · pace/${prefs.unitSystem.distanceUnit})"
                                                    else -> "Splits (1 km · ${prefs.unitSystem.speedUnit})"
                                                }
                                                Card(
                                                    shape = MaterialTheme.shapes.medium,
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                                ) {
                                                    Column(modifier = Modifier.padding(16.dp)) {
                                                        Text(
                                                            text = headerLabel,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Spacer(Modifier.height(10.dp))
                                                        splits.forEach { sp ->
                                                            val rawRatio = (sp.avgSpeedMps / maxSpeed).toFloat()
                                                            val ratio = if (rawRatio.isFinite()) rawRatio.coerceIn(0.15f, 1f) else 0.15f
                                                            val elevSign = if (sp.elevationDeltaMeters >= 0) "+" else ""
                                                            SplitBarRow(
                                                                splitNumber = sp.splitNumber,
                                                                paceText = if (sport.usesPace) {
                                                                    Formatters.formatPaceCompact(sp.avgSpeedMps, prefs.unitSystem)
                                                                } else {
                                                                    Formatters.formatSpeed(sp.avgSpeedMps, prefs.unitSystem)
                                                                },
                                                                elevationDeltaText = "$elevSign${Formatters.formatElevation(sp.elevationDeltaMeters, prefs.unitSystem)}",
                                                                ratio = ratio,
                                                                accentColor = accent
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    DetailSheetTab.CHARTS -> {
                                        if (points.size < 2) {
                                            item {
                                                Text(
                                                    text = "Not enough GPS data to draw charts.",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(vertical = 24.dp)
                                                )
                                            }
                                        } else {
                                            item {
                                                Card(
                                                    shape = MaterialTheme.shapes.medium,
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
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
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLayersSheet) {
        MapLayersBottomSheet(
            selectedStyle = prefs.mapStyle,
            onSelectStyle = { viewModel.setMapStyle(it) },
            onDismiss = { showLayersSheet = false }
        )
    }

    if (showEditDialog) {
        var title by remember { mutableStateOf(act.title) }
        var notes by remember { mutableStateOf(act.notes) }
        var effort by remember { mutableFloatStateOf(act.effortRating.toFloat()) }
        var editGearId by remember { mutableStateOf(act.gearId) }
        val matchingGear = gearList.filter { !it.isRetired && it.categoryCode == sport.defaultGearCategory.code }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Workout") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    Text("Effort: ${effort.toInt()}/10", style = MaterialTheme.typography.labelMedium)
                    Slider(value = effort, onValueChange = { effort = it }, valueRange = 1f..10f, steps = 8)
                    if (matchingGear.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            matchingGear.forEach { g ->
                                FilterChip(
                                    selected = editGearId == g.id,
                                    onClick = { editGearId = if (editGearId == g.id) null else g.id },
                                    label = { Text(g.name) }
                                )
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

    if (showDeleteDialog) {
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

    if (showSegmentDialog && points.size >= 4) {
        var segName by remember { mutableStateOf("${act.title} Sprint") }
        var range by remember { mutableStateOf(0.15f..0.75f) }

        AlertDialog(
            onDismissRequest = { showSegmentDialog = false },
            title = { Text("Create Local Segment") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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

    if (showShareDialog) {
        ShareStudioDialog(
            activity = act,
            points = points,
            splits = splits,
            unitSystem = prefs.unitSystem,
            onDismiss = { showShareDialog = false },
            onError = { viewModel.emitMessage(it) }
        )
    }
}

@Composable
private fun FloatingCircleButton(
    onClick: () -> Unit,
    testTag: String,
    contentDescription: String,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .size(48.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.clip(CircleShape)
        ) {
            content()
        }
    }
}
