package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.prefs.UnitSystem
import com.example.domain.model.DayActivitySummary
import com.example.domain.model.PrCategory
import com.example.domain.model.SportType
import com.example.domain.model.WeeklyBucket
import com.example.domain.util.Formatters
import com.example.ui.components.ActivityHeatmap
import com.example.ui.components.GoalProgressRing
import com.example.ui.components.StatBlock
import com.example.ui.components.sportAccent
import com.example.ui.theme.GoldMedal
import com.example.ui.theme.TelemetryStyleSmall
import com.example.ui.viewmodel.DataLoadState
import com.example.ui.viewmodel.MainViewModel
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun ProgressScreen(
    viewModel: MainViewModel,
    onOpenActivity: (Long) -> Unit
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val progress by viewModel.progressSnapshot.collectAsStateWithLifecycle()
    val prsState by viewModel.personalRecordsState.collectAsStateWithLifecycle()
    val isPrsLoading = prsState is DataLoadState.Loading
    val prs = (prsState as? DataLoadState.Loaded)?.data.orEmpty()
    val segmentsState by viewModel.segmentsState.collectAsStateWithLifecycle()
    val isSegmentsLoading = segmentsState is DataLoadState.Loading
    val segments = (segmentsState as? DataLoadState.Loaded)?.data.orEmpty()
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
        // Clean athlete progress header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Progress",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${pluralStringResource(R.plurals.workout_count, progress.totalActivities, progress.totalActivities)} · ${Formatters.formatDistance(progress.totalDistanceMeters, prefs.unitSystem, 1)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { showGoalDialog = true },
                modifier = Modifier.testTag("edit_goals_button")
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Edit weekly goal")
            }
        }

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text("Progress", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal) },
                modifier = Modifier.testTag("progress_tab_stats")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(if (isPrsLoading) "PRs" else "PRs (${prs.size})", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal) },
                modifier = Modifier.testTag("progress_tab_prs")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = { Text(if (isSegmentsLoading) "Segments" else "Segments (${segments.size})", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal) },
                modifier = Modifier.testTag("progress_tab_segments")
            )
        }

        when (selectedTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // "This week" summary + 12-week orange line/area chart
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "This week",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = pluralStringResource(R.plurals.activity_count, progress.weeklyCount, progress.weeklyCount),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                StatBlock(
                                    label = "Distance",
                                    value = Formatters.formatDistance(progress.weeklyDistanceMeters, prefs.unitSystem, 1),
                                    modifier = Modifier.weight(1f)
                                )
                                StatBlock(
                                    label = "Time",
                                    value = Formatters.formatDuration(progress.weeklyMovingMillis),
                                    modifier = Modifier.weight(1f)
                                )
                                StatBlock(
                                    label = "Elev Gain",
                                    value = Formatters.formatElevation(progress.weeklyElevationMeters, prefs.unitSystem),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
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
                            Text(
                                text = "Past 12 weeks",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            WeeklyAreaLineChart(
                                buckets = progress.weeklyBuckets,
                                metric = chartMetric,
                                units = prefs.unitSystem,
                                accentColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Streak card with flame + 28-day consistency dots
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Streak",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Best ${progress.longestStreakDays}d",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.LocalFireDepartment,
                                        contentDescription = "Active streak",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Text(
                                        text = "${progress.currentStreakDays}",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = pluralStringResource(R.plurals.day_label, progress.currentStreakDays),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    ActivityHeatmap(days = progress.recentMonthDays)
                                }
                            }
                        }
                    }
                }

                // Training Log 7-day proportional bubble row
                if (progress.recentMonthDays.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val last7 = remember(progress.recentMonthDays) {
                                    progress.recentMonthDays.takeLast(7)
                                }
                                val last7Total = remember(last7) { last7.sumOf { it.distanceMeters } }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Training Log",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = Formatters.formatDistance(last7Total, prefs.unitSystem, 1),
                                        style = TelemetryStyleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                TrainingLogBubbleRow(days = last7, units = prefs.unitSystem)
                            }
                        }
                    }
                }

                // Best Efforts preview (links straight to PRs tab)
                if (prs.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Best Efforts",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(onClick = { selectedTab = 1 }) {
                                        Text("See all")
                                    }
                                }
                                prs.take(2).forEachIndexed { idx, pr ->
                                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    val cat = PrCategory.fromCode(pr.categoryCode)
                                    val displayValue = formatPrValue(cat, pr.valueMetric, prefs.unitSystem)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenActivity(pr.activityId) }
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldMedal, modifier = Modifier.size(22.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Column {
                                                Text(cat?.label ?: pr.categoryCode, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                Text(Formatters.formatShortDate(pr.achievedAtMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text(displayValue, style = TelemetryStyleSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Weekly Goal ring card
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showGoalDialog = true }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GoalProgressRing(
                                progress = goalProgress,
                                size = 76.dp,
                                strokeWidth = 8.dp
                            ) {
                                Text("${(goalProgress * 100).toInt()}%", style = TelemetryStyleSmall)
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Weekly Goal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${Formatters.formatDistance(progress.weeklyDistanceMeters, prefs.unitSystem, 1)} of ${Formatters.formatDistance(goalMeters, prefs.unitSystem, 0)}",
                                    style = TelemetryStyleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Tap to adjust weekly target",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                                Text("Distance by Sport", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Lifetime Totals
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
                if (isPrsLoading) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("progress_prs_loading")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.loading_prs),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (prs.isEmpty()) {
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
                        val displayValue = formatPrValue(cat, pr.valueMetric, prefs.unitSystem)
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
                                        Text(cat?.label ?: pr.categoryCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                if (isSegmentsLoading) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("progress_segments_loading")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.loading_segments),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (segments.isEmpty()) {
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
                        val efforts = effortsBySegment[seg.id].orEmpty()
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
                                        Text(seg.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
        val initialDist = remember(prefs.weeklyDistanceGoalKm) {
            if (prefs.weeklyDistanceGoalKm % 1.0 == 0.0) prefs.weeklyDistanceGoalKm.toInt().toString()
            else "%.1f".format(java.util.Locale.US, prefs.weeklyDistanceGoalKm)
        }
        var distInput by remember { mutableStateOf(initialDist) }
        var timeInput by remember { mutableStateOf(prefs.weeklyTimeGoalMinutes.toInt().toString()) }
        val parsedDist = distInput.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 1.0 }
        val parsedTime = timeInput.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 15.0 }
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Weekly Training Goals") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = distInput,
                        onValueChange = { raw ->
                            val filtered = raw.filter { c -> c.isDigit() || c == '.' }
                            if (filtered.count { it == '.' } <= 1 && filtered.length <= 7) {
                                distInput = filtered
                            }
                        },
                        label = { Text("Distance goal (km)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timeInput,
                        onValueChange = { timeInput = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("Time goal (minutes)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = parsedDist != null && parsedTime != null,
                    onClick = {
                        viewModel.setWeeklyGoals(parsedDist ?: return@Button, parsedTime ?: return@Button)
                        showGoalDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun formatPrValue(cat: PrCategory?, valueMetric: Double, units: UnitSystem): String = when (cat) {
    PrCategory.LONGEST_RUN, PrCategory.LONGEST_RIDE ->
        Formatters.formatDistance(valueMetric, units, 2)
    PrCategory.MAX_ELEVATION ->
        Formatters.formatElevation(valueMetric, units)
    else -> Formatters.formatDuration(valueMetric.toLong())
}

@Composable
private fun WeeklyAreaLineChart(
    buckets: List<WeeklyBucket>,
    metric: String,
    units: UnitSystem,
    accentColor: Color
) {
    val values = remember(buckets, metric, units) {
        buckets.map { b ->
            when (metric) {
                "TIME" -> b.movingMillis / 60_000.0
                "ELEVATION" -> if (units == UnitSystem.METRIC) b.elevationGainMeters else b.elevationGainMeters * 3.28084
                else -> if (units == UnitSystem.METRIC) b.distanceMeters / 1000.0 else b.distanceMeters / 1609.344
            }.toFloat()
        }
    }
    val rawMax = (values.maxOrNull() ?: 0f)
    val niceMax = remember(rawMax) { niceChartMax(rawMax) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val unitSuffix = when (metric) {
        "TIME" -> "min"
        "ELEVATION" -> units.elevationUnit
        else -> units.distanceUnit
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(132.dp)
            ) {
                if (values.isEmpty()) return@Canvas
                val w = size.width
                val h = size.height
                val topPad = 10f
                val bottomPad = 10f
                val chartH = (h - topPad - bottomPad).coerceAtLeast(10f)

                // Horizontal grid lines
                drawLine(gridColor, Offset(0f, topPad), Offset(w, topPad), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, topPad + chartH / 2f), Offset(w, topPad + chartH / 2f), strokeWidth = 1.5f)
                drawLine(gridColor, Offset(0f, h - bottomPad), Offset(w, h - bottomPad), strokeWidth = 1.5f)

                val stepX = if (values.size > 1) w / (values.size - 1) else 0f
                val pts = values.mapIndexed { idx, v ->
                    val x = if (values.size > 1) idx * stepX else w / 2f
                    val y = topPad + chartH * (1f - (v / niceMax).coerceIn(0f, 1f))
                    Offset(x, y)
                }

                if (pts.size >= 2) {
                    val areaPath = Path().apply {
                        moveTo(pts.first().x, h - bottomPad)
                        pts.forEach { lineTo(it.x, it.y) }
                        lineTo(pts.last().x, h - bottomPad)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.28f), accentColor.copy(alpha = 0.02f)),
                            startY = topPad,
                            endY = h - bottomPad
                        )
                    )
                    val linePath = Path().apply {
                        pts.forEachIndexed { idx, pt ->
                            if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                        }
                    }
                    drawPath(
                        path = linePath,
                        color = accentColor,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                pts.forEachIndexed { idx, pt ->
                    val isLast = idx == pts.lastIndex
                    drawCircle(
                        color = if (isLast) accentColor else accentColor.copy(alpha = 0.85f),
                        radius = if (isLast) 7f else 4.5f,
                        center = pt
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.height(132.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text("${formatAxisValue(niceMax)} $unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${formatAxisValue(niceMax / 2f)} $unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("0 $unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (buckets.size >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 44.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(buckets.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(buckets[buckets.size / 2].label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(buckets.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun niceChartMax(rawMax: Float): Float {
    if (!rawMax.isFinite() || rawMax <= 0f) return 2f
    if (rawMax <= 1f) return 1f
    val exponent = floor(log10(rawMax.toDouble()))
    val magnitude = 10.0.pow(exponent)
    val normalized = rawMax / magnitude
    val niceFactor = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 3.0 -> 3.0
        normalized <= 4.0 -> 4.0
        normalized <= 5.0 -> 5.0
        normalized <= 6.0 -> 6.0
        normalized <= 8.0 -> 8.0
        else -> 10.0
    }
    return (niceFactor * magnitude).toFloat()
}

private fun formatAxisValue(value: Float): String {
    val rounded = value.roundToInt()
    return if (abs(value - rounded) < 0.01f) {
        rounded.toString()
    } else {
        String.format(Locale.US, "%.1f", value).trimEnd('0').trimEnd('.')
    }
}

@Composable
private fun TrainingLogBubbleRow(
    days: List<DayActivitySummary>,
    units: UnitSystem
) {
    val maxDist = (days.maxOfOrNull { it.distanceMeters } ?: 0.0).coerceAtLeast(1000.0)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        days.forEach { day ->
            val letter = remember(day.epochDay) {
                val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    timeInMillis = day.epochDay * 86_400_000L
                }
                val dayName = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault())
                dayName?.firstOrNull()?.uppercaseChar()?.toString() ?: "·"
            }
            val active = day.activityCount > 0 && day.distanceMeters > 0.0
            val bubbleDp = if (active) {
                (22f + 22f * (day.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f)).dp
            } else {
                8.dp
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = letter,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier.height(46.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (active) Color(0xFF4F8A10) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(bubbleDp)
                    ) {
                        if (active && bubbleDp >= 30.dp) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = Formatters.formatDistance(day.distanceMeters, units, 1).substringBefore(" "),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
