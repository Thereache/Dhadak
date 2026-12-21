package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.SavedRouteEntity
import com.example.data.map.MapBoundingBox
import com.example.data.map.MapStyle
import com.example.data.prefs.ThemeMode
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.domain.util.GeoMath
import com.example.ui.components.OsmMapView
import com.example.ui.components.sportIcon
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel

@Composable
fun MapsScreen(
    viewModel: MainViewModel,
    initialTab: Int = 0,
    onFollowRoute: (SavedRouteEntity) -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val routes by viewModel.routes.collectAsStateWithLifecycle()
    val regions by viewModel.offlineRegions.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.tileDownloadProgress.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var currentBox by remember { mutableStateOf<MapBoundingBox?>(null) }
    var currentZoom by remember { mutableStateOf(13.5) }
    val isDark = when (prefs.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    var previewRoute by remember { mutableStateOf<SavedRouteEntity?>(null) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var exportRouteTarget by remember { mutableStateOf<SavedRouteEntity?>(null) }

    val importRouteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importGpxUri(context, uri, saveAsRouteOnly = true)
        }
    }

    val exportRouteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri ->
        val target = exportRouteTarget
        if (uri != null && target != null) {
            viewModel.exportRouteGpx(context, target, uri)
        }
        exportRouteTarget = null
    }

    val previewPoints = remember(previewRoute) {
        previewRoute?.let { GeoMath.jsonToPoints(it.pointsJson) }.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Maps & Routes",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "OpenStreetMap · Cache ${Formatters.formatBytes(cacheSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { importRouteLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("maps_import_gpx_button")
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("GPX")
            }
        }

        // Interactive OSM Map Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .padding(horizontal = 16.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = MaterialTheme.shapes.large,
                tonalElevation = 2.dp
            ) {
                OsmMapView(
                    modifier = Modifier.fillMaxSize(),
                    themeMode = prefs.themeMode,
                    mapStyle = prefs.mapStyle,
                    primaryPolyline = previewPoints,
                    showMyLocation = true,
                    fitBoundsOnData = previewPoints.size >= 2,
                    onBoundsChanged = { box, zoom ->
                        currentBox = box
                        currentZoom = zoom
                    }
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "Zoom %.1f · Auto-caching".format(java.util.Locale.US, currentZoom),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Button(
                onClick = { showDownloadDialog = true },
                enabled = !downloadProgress.isDownloading,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .height(48.dp)
                    .testTag("save_offline_area_button")
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Area")
            }
        }

        // Quick Map Style Selector (switch between OSM layers / Topo / World Street anytime)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MapStyle.entries.forEach { style ->
                FilterChip(
                    selected = prefs.mapStyle == style,
                    onClick = { viewModel.setMapStyle(style) },
                    label = { Text(style.label) },
                    modifier = Modifier.testTag("map_style_${style.name.lowercase()}")
                )
            }
        }

        if (downloadProgress.isDownloading) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Downloading ${downloadProgress.regionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(onClick = { viewModel.cancelOfflineDownload() }) {
                            Text("Cancel")
                        }
                    }
                    val fraction = if (downloadProgress.totalTiles > 0) {
                        downloadProgress.completedTiles.toFloat() / downloadProgress.totalTiles
                    } else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${downloadProgress.completedTiles} / ${downloadProgress.totalTiles} tiles · ${Formatters.formatBytes(downloadProgress.bytesDownloaded)}",
                        style = TelemetryStyleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Saved Routes (${routes.size})") },
                modifier = Modifier.testTag("maps_tab_routes")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Offline Areas (${regions.size})") },
                modifier = Modifier.testTag("maps_tab_offline")
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (routes.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Route,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("No saved routes yet", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Import a GPX file or convert any past workout into a followable route with turn alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(routes, key = { it.id }) { route ->
                        val sport = SportType.fromCode(route.sportCode)
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            onClick = { previewRoute = route }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(sportIcon(sport), contentDescription = sport.label, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(route.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                            Text(
                                                "${Formatters.formatDistance(route.distanceMeters, prefs.unitSystem)} · Gain ${Formatters.formatElevation(route.elevationGainMeters, prefs.unitSystem)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(onClick = {
                                        exportRouteTarget = route
                                        exportRouteLauncher.launch("${route.name.replace(" ", "_")}.gpx")
                                    }) {
                                        Icon(Icons.Default.FileDownload, contentDescription = "Export route GPX")
                                    }
                                    IconButton(onClick = { viewModel.deleteRoute(route) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete route")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { onFollowRoute(route) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("follow_route_${route.id}"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Follow Route", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedButton(
                        onClick = { viewModel.clearTileCache() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("clear_tile_cache_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Cached Tiles (${Formatters.formatBytes(cacheSizeBytes)})")
                    }
                }
                if (regions.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.CloudDownload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("No downloaded areas", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Pan and zoom the map above, then tap \"Save Area\" to download OpenStreetMap tiles for offline hikes and rides.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(regions, key = { it.id }) { region ->
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(region.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Zoom ${region.minZoom}–${region.maxZoom} · ${region.estimatedTiles} tiles · ${Formatters.formatBytes(region.downloadedBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "${region.status} · ${Formatters.formatShortDate(region.createdAtMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteOfflineRegion(region) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove region")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDownloadDialog) {
        var regionName by remember { mutableStateOf("Home Area") }
        var minZoom by remember { mutableStateOf(12f) }
        var maxZoom by remember { mutableStateOf(15f) }
        val activeBox = currentBox ?: MapBoundingBox(north = 23.08, east = 72.64, south = 22.96, west = 72.50)
        val estimated = remember(activeBox, minZoom, maxZoom) {
            GeoMath.estimateOsmTiles(
                activeBox.north,
                activeBox.south,
                activeBox.east,
                activeBox.west,
                minZoom.toInt(),
                maxZoom.toInt().coerceAtLeast(minZoom.toInt())
            )
        }
        AlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = { Text("Download Offline Map") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = regionName,
                        onValueChange = { regionName = it },
                        label = { Text("Area name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Min zoom: ${minZoom.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = minZoom,
                        onValueChange = {
                            minZoom = it
                            if (maxZoom < it) maxZoom = it
                        },
                        valueRange = 10f..16f,
                        steps = 5
                    )
                    Text("Max zoom: ${maxZoom.toInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = maxZoom,
                        onValueChange = { maxZoom = it.coerceAtLeast(minZoom) },
                        valueRange = 11f..17f,
                        steps = 5
                    )
                    Text(
                        "Estimated: ${estimated.coerceAtMost(600)} tiles (~${Formatters.formatBytes(estimated.coerceAtMost(600) * 18_000L)}). Stored privately with no storage permission needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showDownloadDialog = false
                    selectedTab = 1
                    viewModel.downloadOfflineRegion(
                        name = regionName.trim().ifEmpty { "Offline Region" },
                        box = activeBox,
                        minZoom = minZoom.toInt(),
                        maxZoom = maxZoom.toInt().coerceAtLeast(minZoom.toInt()),
                        isDark = isDark
                    )
                }) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDialog = false }) { Text("Cancel") }
            }
        )
    }
}
