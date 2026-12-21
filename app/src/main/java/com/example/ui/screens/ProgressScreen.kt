package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.PrCategory
import com.example.domain.model.SportType
import com.example.domain.util.Formatters
import com.example.ui.components.ActivityHeatmap
import com.example.ui.components.GoalProgressRing
import com.example.ui.components.StatBlock
import com.example.ui.components.WeeklyBarChart
import com.example.ui.components.sportAccent
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.MainViewModel

@Composable
fun ProgressScreen(
    viewModel: MainViewModel,
    onOpenActivity: (Long) -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val progress by viewModel.progressSnapshot.collectAsStateWithLifecycle()
    val prs by viewModel.personalRecords.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val allEfforts by viewModel.allSegmentEfforts.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var chartMetric by remember { mutableStateOf("DISTANCE") }
    var showGoalDialog by remember { mutableStateOf(false) }

    val effortsBySegment = remember(allEfforts) { allEfforts.groupBy { it.segmentId } }
    val goalMeters = (prefs.weeklyDistanceGoalKm * 1000.0).coerceAtLeast(1000.0)
    val goalProgress = (progress.weeklyDistanceMeters / goalMeters).toFloat().coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Progress", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${progress.totalActivities} total workouts · ${Formatters.formatDistance(progress.totalDistanceMeters, prefs.unitSystem, 1)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { showGoalDialog = true }, modifier = Modifier.testTag("edit_goals_button")) {
                Icon(Icons.Default.Edit, contentDescription = "Edit weekly goal")
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Stats") }, modifier = Modifier.testTag("progress_tab_stats"))
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("PRs (${prs.size})") }, modifier = Modifier.testTag("progress_tab_prs"))
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Segments (${segments.size})") }, modifier = Modifier.testTag("progress_tab_segments"))
        }

        when (selectedTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Weekly Goal + Streaks
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GoalProgressRing(
                                progress = goalProgress,
                                size = 90.dp,
                                strokeWidth = 9.dp
                            ) {
                                Text("${(goalProgress * 100).toInt()}%", style = TelemetryStyleSmall)
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Weekly Goal", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${Formatters.formatDistance(progress.weeklyDistanceMeters, prefs.unitSystem, 1)} of ${Formatters.formatDistance(goalMeters, prefs.unitSystem, 0)}",
                                    style = TelemetryStyleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("${progress.currentStreakDays}d active", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Text("Best: ${progress.longestStreakDays}d", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // 12-week Bar Chart
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("12-Week Training Volume", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("DISTANCE" to "Distance", "TIME" to "Time", "ELEVATION" to "Climb").forEach { (key, label) ->
                                    FilterChip(
                                        selected = chartMetric == key,
                                        onClick = { chartMetric = key },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            WeeklyBarChart(
                                buckets = progress.weeklyBuckets,
                                metric = chartMetric,
                                units = prefs.unitSystem
                            )
                        }
                    }
                }

                // 28-day Consistency Heatmap
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Last 28 Days", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(10.dp))
                            ActivityHeatmap(days = progress.recentMonthDays)
                        }
                    }
                }

                // Sport Breakdown
                if (progress.sportDistanceBreakdown.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Distance by Sport", style = MaterialTheme.typography.titleMedium)
                                val totalDist = progress.totalDistanceMeters.coerceAtLeast(1.0)
                                progress.sportDistanceBreakdown.entries.sortedByDescending { it.value }.forEach { (sport, dist) ->
                                    Column {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(sport.label, style = MaterialTheme.typography.labelLarge)
                                            Text(Formatters.formatDistance(dist, prefs.unitSystem, 1), style = TelemetryStyleSmall)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { (dist / totalDist).toFloat().coerceIn(0f, 1f) },
                                            color = sportAccent(sport),
                                            modifier = Modifier.fillMaxWidth().height(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Lifetime Stats
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatBlock("Total Time", Formatters.formatDuration(progress.totalMovingMillis), Modifier.weight(1f))
                            StatBlock("Total Climb", Formatters.formatElevation(progress.totalElevationMeters, prefs.unitSystem), Modifier.weight(1f))
                        }
                    }
                }
            }

            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (prs.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldMedal, modifier = Modifier.size(40.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No personal records yet", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Record runs, rides, or import GPX workouts to automatically unlock 400m, 1K, 5K, 10K, and longest distance trophies.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(prs, key = { it.categoryCode }) { pr ->
                        val cat = PrCategory.fromCode(pr.categoryCode)
                        val displayValue = when (cat) {
                            PrCategory.LONGEST_RUN, PrCategory.LONGEST_RIDE ->
                                Formatters.formatDistance(pr.valueMetric, prefs.unitSystem, 2)
                            PrCategory.MAX_ELEVATION ->
                                Formatters.formatElevation(pr.valueMetric, prefs.unitSystem)
                            else -> Formatters.formatDuration(pr.valueMetric.toLong())
                        }
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenActivity(pr.activityId) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldMedal, modifier = Modifier.size(28.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(cat?.label ?: pr.categoryCode, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${pr.activityTitle} · ${Formatters.formatShortDate(pr.achievedAtMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(displayValue, style = TelemetryStyleSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            2 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (segments.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.AddRoad, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No local segments yet", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Open any saved activity and tap \"New Segment\" to slice a favorite hill or sprint and track offline PR attempts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(segments, key = { it.id }) { seg ->
                        val efforts = effortsBySegment[seg.id].orEmpty().sortedBy { it.elapsedMillis }
                        val best = efforts.firstOrNull()
                        val sport = SportType.fromCode(seg.sportCode)
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(seg.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${sport.label} · ${Formatters.formatDistance(seg.distanceMeters, prefs.unitSystem)} · ${efforts.size} attempts",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteSegment(seg) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete segment")
                                    }
                                }
                                if (best != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenActivity(best.activityId) }
                                            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp))
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldMedal, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Best: ${best.activityTitle}", style = MaterialTheme.typography.labelLarge)
                                        }
                                        Text(Formatters.formatDuration(best.elapsedMillis), style = TelemetryStyleSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGoalDialog) {
        var distInput by remember { mutableStateOf(prefs.weeklyDistanceGoalKm.toInt().toString()) }
        var timeInput by remember { mutableStateOf(prefs.weeklyTimeGoalMinutes.toInt().toString()) }
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Weekly Training Goals") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = distInput,
                        onValueChange = { distInput = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Distance goal (km)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timeInput,
                        onValueChange = { timeInput = it.filter { c -> c.isDigit() } },
                        label = { Text("Time goal (minutes)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val d = distInput.toDoubleOrNull() ?: prefs.weeklyDistanceGoalKm
                    val t = timeInput.toDoubleOrNull() ?: prefs.weeklyTimeGoalMinutes
                    viewModel.setWeeklyGoals(d, t)
                    showGoalDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") }
            }
        )
    }
}
