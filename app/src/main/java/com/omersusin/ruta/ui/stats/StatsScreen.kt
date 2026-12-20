package com.omersusin.ruta.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.StepProgress
import com.omersusin.ruta.data.Achievements
import com.omersusin.ruta.data.Journeys
import com.omersusin.ruta.data.MonthlyChallenge
import com.omersusin.ruta.data.StatsSnapshot
import com.omersusin.ruta.data.WeeklyDistanceGoal
import com.omersusin.ruta.data.WeeklyGoalProgress
import com.omersusin.ruta.data.db.WorkoutEntity
import com.omersusin.ruta.ui.components.RutaCard
import com.omersusin.ruta.ui.components.RutaDeltaPill
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.RutaIconTile
import com.omersusin.ruta.ui.components.RutaLabel
import com.omersusin.ruta.ui.components.RutaTextAction
import com.omersusin.ruta.ui.components.RutaTrio
import com.omersusin.ruta.ui.components.RutaTrioItem
import com.omersusin.ruta.ui.components.rememberRutaHaptics
import com.omersusin.ruta.ui.components.rutaDataStyle
import com.omersusin.ruta.ui.components.rutaLabelStyle
import com.omersusin.ruta.ui.components.rutaPressable
import com.omersusin.ruta.ui.theme.JetBrainsMono
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaTheme
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.min

private enum class StatsPeriod { WEEK, MONTH, YEAR }

/**
 * Stats: a scrolling page (v5 pattern B). One hero number is the period's
 * daily average; the period segments switch the daily chart and trio. The
 * monthly density calendar, hourly distribution, records, journeys, badges
 * and opt-in AI insights stay below.
 */
@Composable
fun StatsContent(
    snapshot: StatsSnapshot?,
    monthSteps: Map<Long, Long>,
    weekSteps: Map<Long, Long>,
    mondayEpochDay: Long,
    goalSteps: Int,
    strideMeters: Float,
    useKm: Boolean = true,
    shareEnabled: Boolean,
    onShareClick: () -> Unit,
    onBackClick: () -> Unit,
    monthOffset: Int = 0,
    onMonthOffsetChange: (Int) -> Unit = {},
    prevMonthSteps: Map<Long, Long> = emptyMap(),
    yearSteps: Map<Long, Long> = emptyMap(),
    manualDays: Set<Long> = emptySet(),
    monthlyWalkInputs: List<MonthlyChallenge.WalkInput> = emptyList(),
    todayHourlySteps: Map<Int, Long> = emptyMap(),
    onCorrectSteps: (Long, Long) -> Unit = { _, _ -> },
    insights: List<com.omersusin.ruta.data.Insight> = emptyList(),
    onShareMonthClick: () -> Unit = {},
    aiText: String? = null,
    aiGenerating: Boolean = false,
    hasAiKey: Boolean = false,
    aiConsentGiven: Boolean = false,
    aiProviderName: String = "Groq",
    aiRetentionNote: String = "",
    onGenerateAiClick: () -> Unit = {},
    onAiConsent: () -> Unit = {},
    onOpenAiSettingsClick: () -> Unit = {},
    modeCounts: Map<String, Int> = emptyMap(),
    weeklyGoalKm: Float = 0f,
    finishedWorkouts: List<WorkoutEntity> = emptyList(),
    navBar: (@Composable () -> Unit)? = null,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val fontScale = LocalDensity.current.fontScale
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    fun fmtDistanceKm(km: Double): String {
        val value = if (useKm) km else km / 1.609344
        return "${decimalFormat.format(value)} ${if (useKm) "km" else "mi"}"
    }
    val resources = LocalResources.current
    val today = LocalDate.now()
    val todayEpochDay = today.toEpochDay()
    val weeklyGoalProgress = remember(finishedWorkouts, todayEpochDay, weeklyGoalKm) {
        WeeklyDistanceGoal.progress(finishedWorkouts, todayEpochDay, weeklyGoalKm)
    }
    var period by remember { mutableStateOf(StatsPeriod.MONTH) }
    var selectedEpochDay by remember { mutableLongStateOf(todayEpochDay) }
    var showAiConsent by remember { mutableStateOf(false) }
    var showAllBadges by remember { mutableStateOf(false) }
    val month = YearMonth.from(today).plusMonths(monthOffset.toLong())
    val monthName = remember(month, locale) {
        month.month.getDisplayName(JavaTextStyle.FULL, locale)
            .replaceFirstChar { it.uppercase(locale) }
    }
    val monthTitle = "$monthName ${month.year}"

    LaunchedEffect(month) {
        selectedEpochDay = if (monthOffset == 0) {
            todayEpochDay
        } else {
            month.atDay(1).toEpochDay()
        }
    }

    // Period data. Every number on screen comes from these maps.
    val displayedMonth = month
    val monthStart = displayedMonth.atDay(1).toEpochDay()
    val monthEnd = displayedMonth.atEndOfMonth().toEpochDay()
    val monthEntries = monthSteps.filterKeys { it in monthStart..monthEnd }
    val monthTotal = monthEntries.values.sum()
    val monthElapsedDays = if (displayedMonth == YearMonth.from(today)) {
        today.dayOfMonth
    } else {
        displayedMonth.lengthOfMonth()
    }
    val prevTotal = prevMonthSteps.values.sum()
    val prevElapsedDays = displayedMonth.minusMonths(1).lengthOfMonth()

    val weekDays = (0 until 7).map { mondayEpochDay + it }
    val weekEntries = weekDays.associateWith { weekSteps[it] ?: monthSteps[it] ?: 0L }
    val weekTotal = weekEntries.values.sum()
    val weekElapsedDays = (todayEpochDay - mondayEpochDay + 1).coerceIn(1L, 7L).toInt()
    val displayedYear = displayedMonth.year
    val yearEntries = yearSteps.filterKeys {
        LocalDate.ofEpochDay(it).year == displayedYear
    }
    val yearTotal = yearEntries.values.sum()
    val yearElapsedDays = if (displayedYear == today.year) {
        today.dayOfYear
    } else if (java.time.Year.isLeap(displayedYear.toLong())) {
        366
    } else {
        365
    }

    val avgSteps: Double = when (period) {
        StatsPeriod.WEEK -> weekTotal.toDouble() / weekElapsedDays.coerceAtLeast(1)
        StatsPeriod.MONTH -> monthTotal.toDouble() / monthElapsedDays.coerceAtLeast(1)
        StatsPeriod.YEAR -> yearTotal.toDouble() / yearElapsedDays.coerceAtLeast(1)
    }
    val deltaPercent: Int? = when (period) {
        StatsPeriod.MONTH -> {
            if (prevTotal > 0L && monthTotal > 0L) {
                val prevAvg = prevTotal.toDouble() / prevElapsedDays.coerceAtLeast(1)
                val currAvg = monthTotal.toDouble() / monthElapsedDays.coerceAtLeast(1)
                ((currAvg - prevAvg) / prevAvg * 100.0).toInt()
            } else {
                null
            }
        }
        else -> null
    }

    val periodTotal: Long = when (period) {
        StatsPeriod.WEEK -> weekTotal
        StatsPeriod.MONTH -> monthTotal
        StatsPeriod.YEAR -> yearTotal
    }
    val periodElapsed: Int = when (period) {
        StatsPeriod.WEEK -> weekElapsedDays
        StatsPeriod.MONTH -> monthElapsedDays
        StatsPeriod.YEAR -> yearElapsedDays
    }
    val periodBest: Long = when (period) {
        StatsPeriod.WEEK -> weekEntries.values.maxOrNull() ?: 0L
        StatsPeriod.MONTH -> monthEntries.values.maxOrNull() ?: 0L
        StatsPeriod.YEAR -> yearEntries.values.maxOrNull() ?: 0L
    }
    val periodGoalDays: Int = when (period) {
        StatsPeriod.WEEK -> weekDays.count { (weekEntries[it] ?: 0L) >= goalSteps }
        StatsPeriod.MONTH -> monthEntries.count { it.value >= goalSteps }
        StatsPeriod.YEAR -> yearEntries.count { it.value >= goalSteps }
    }

    val heroScale = min(fontScale, 1.25f)
    val heroStyle = RutaType.hero.copy(
        fontSize = (64f * heroScale / fontScale).sp,
        lineHeight = (58f * heroScale / fontScale).sp,
        letterSpacing = (-2.6 * heroScale / fontScale).sp,
    )
    val suffixStyle = RutaType.suffix.copy(
        fontSize = (min(fontScale, 1.35f) * 17f / fontScale).sp,
        lineHeight = (min(fontScale, 1.35f) * 20f / fontScale).sp,
    )
    val stepsUnit = stringResource(R.string.home_steps_unit)
    val periodDescription = stringResource(R.string.period_a11y)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.paper),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            // Page head: month title + year, share action on the right.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = monthName,
                    style = RutaType.title,
                    color = tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                val yearSize = min(11f * fontScale, 14f) / fontScale
                Text(
                    text = displayedYear.toString(),
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = yearSize.sp,
                    lineHeight = (yearSize + 3f).sp,
                    letterSpacing = 0.6.sp,
                    color = tokens.muted,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                val shareDescription = stringResource(R.string.stats_share_card)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(RutaRadii.md))
                        .rutaPressable(
                            enabled = shareEnabled,
                            tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                        ) {
                            haptics(RutaHaptic.Light)
                            onShareClick()
                        }
                        .semantics { contentDescription = shareDescription },
                    contentAlignment = Alignment.Center,
                ) {
                    RutaIcon(
                        key = RutaIconKey.Share,
                        contentDescription = null,
                        size = 20.dp,
                        tint = if (shareEnabled) tokens.ink else tokens.muted.copy(alpha = 0.4f),
                    )
                }
            }

            // Period segments.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(RutaRadii.lg))
                    .background(tokens.surface)
                    .border(1.dp, tokens.line, RoundedCornerShape(RutaRadii.lg))
                    .padding(3.dp)
                    .semantics { contentDescription = periodDescription },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(
                    StatsPeriod.WEEK to R.string.period_week,
                    StatsPeriod.MONTH to R.string.period_month,
                    StatsPeriod.YEAR to R.string.period_year,
                ).forEach { (value, labelRes) ->
                    val selected = period == value
                    val shape = RoundedCornerShape(RutaRadii.sm)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(shape)
                            .background(if (selected) tokens.ink else Color.Transparent)
                            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                haptics(RutaHaptic.Light)
                                period = value
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = RutaType.body.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = (min(13f * fontScale, 17f) / fontScale).sp,
                                lineHeight = (min(17f * fontScale, 22f) / fontScale).sp,
                            ),
                            color = if (selected) tokens.paper else tokens.muted,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Hero average + delta pill.
            val avgRowModifier = if (fontScale >= 1.8f) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.fillMaxWidth()
            }
            if (fontScale >= 1.8f) {
                Column(
                    modifier = avgRowModifier.padding(horizontal = 24.dp).padding(top = 18.dp),
                ) {
                    RutaLabel(text = stringResource(R.string.stats_daily_average))
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = numberFormat.format(avgSteps.toLong()),
                            style = heroStyle,
                            color = tokens.ink,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stepsUnit,
                            style = suffixStyle,
                            color = tokens.muted,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    if (deltaPercent != null) {
                        Spacer(Modifier.height(8.dp))
                        DeltaBlock(deltaPercent = deltaPercent)
                    }
                }
            } else {
                Row(
                    modifier = avgRowModifier
                        .padding(horizontal = 24.dp)
                        .padding(top = 18.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        RutaLabel(text = stringResource(R.string.stats_daily_average))
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = numberFormat.format(avgSteps.toLong()),
                                style = heroStyle,
                                color = tokens.ink,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stepsUnit,
                                style = suffixStyle,
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                    if (deltaPercent != null) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) {
                            DeltaBlock(deltaPercent = deltaPercent)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Daily chart card.
                PeriodChartCard(
                    period = period,
                    month = displayedMonth,
                    monthEntries = monthEntries,
                    weekDays = weekDays,
                    weekEntries = weekEntries,
                    yearEntries = yearEntries,
                    displayedYear = displayedYear,
                    today = today,
                    goalSteps = goalSteps,
                    numberFormat = numberFormat,
                    locale = locale,
                )

                // Trio: best, total, goal days.
                RutaTrio(
                    items = listOf(
                        RutaTrioItem(
                            icon = RutaIconKey.Trophy,
                            label = stringResource(R.string.stats_best),
                            value = numberFormat.format(periodBest),
                        ),
                        RutaTrioItem(
                            icon = RutaIconKey.Footsteps,
                            label = stringResource(R.string.stats_total),
                            value = numberFormat.format(periodTotal),
                        ),
                        RutaTrioItem(
                            icon = RutaIconKey.Flag,
                            label = stringResource(R.string.home_goal),
                            value = "$periodGoalDays/$periodElapsed",
                        ),
                    ),
                )

                // Hourly distribution card.
                HourlyCard(
                    todayHourlySteps = todayHourlySteps,
                    numberFormat = numberFormat,
                )

                // Insights (on-device, no network).
                if (insights.isNotEmpty()) {
                    SectionHeader(
                        title = stringResource(R.string.stats_insights),
                        trailing = null,
                    )
                    RutaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            insights.forEachIndexed { index, insight ->
                                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                                    Text(
                                        text = insight.title,
                                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                                        color = tokens.ink,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = insight.body,
                                        style = RutaType.small,
                                        color = tokens.muted,
                                    )
                                }
                                if (index < insights.lastIndex) {
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.line))
                                }
                            }
                        }
                    }
                }

                // BYOK AI commentary card.
                AiCommentaryCard(
                    aiText = aiText,
                    aiGenerating = aiGenerating,
                    hasAiKey = hasAiKey,
                    aiProviderName = aiProviderName,
                    onOpenAiSettingsClick = onOpenAiSettingsClick,
                    onGenerateClick = {
                        if (aiConsentGiven) onGenerateAiClick() else showAiConsent = true
                    },
                )

                // Monthly density heatmap with month paging and day correction.
                DensitySection(
                    month = displayedMonth,
                    monthName = monthName,
                    monthOffset = monthOffset,
                    today = today,
                    todayEpochDay = todayEpochDay,
                    monthSteps = monthSteps,
                    weekSteps = weekSteps,
                    monthTotal = monthTotal,
                    prevTotal = prevTotal,
                    manualDays = manualDays,
                    goalSteps = goalSteps,
                    strideMeters = strideMeters,
                    numberFormat = numberFormat,
                    fmtDistanceKm = ::fmtDistanceKm,
                    selectedEpochDay = selectedEpochDay,
                    onSelectDay = { selectedEpochDay = it },
                    onMonthOffsetChange = onMonthOffsetChange,
                    onShareMonthClick = onShareMonthClick,
                    onCorrectSteps = onCorrectSteps,
                )

                // Personal records.
                SectionHeader(
                    title = stringResource(R.string.stats_personal_records),
                    trailing = stringResource(R.string.stats_all_time),
                )
                RutaCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        RecordRow(
                            icon = RutaIconKey.Footsteps,
                            label = stringResource(R.string.stats_record_total_steps),
                            value = numberFormat.format(snapshot?.totalSteps ?: 0L),
                        )
                        RecordRow(
                            icon = RutaIconKey.Route,
                            label = stringResource(R.string.stats_record_walk_total),
                            value = fmtDistanceKm(snapshot?.totalWorkoutsDistanceKm ?: 0.0),
                        )
                        RecordRow(
                            icon = RutaIconKey.Trophy,
                            label = stringResource(R.string.stats_record_best_day),
                            value = numberFormat.format(snapshot?.bestDaySteps ?: 0L),
                        )
                        RecordRow(
                            icon = RutaIconKey.Gauge,
                            label = stringResource(R.string.stats_record_longest_walk),
                            value = fmtDistanceKm((snapshot?.longestWorkoutMeters ?: 0.0) / 1000.0),
                        )
                        RecordRow(
                            icon = RutaIconKey.Timer,
                            label = stringResource(R.string.stats_record_workouts),
                            value = numberFormat.format((snapshot?.workoutCount ?: 0).toLong()),
                        )
                        RecordRow(
                            icon = RutaIconKey.Target,
                            label = stringResource(R.string.stats_record_total_distance),
                            value = fmtDistanceKm((snapshot?.totalSteps ?: 0L) * strideMeters / 1000.0),
                        )
                        RecordRow(
                            icon = RutaIconKey.Flame,
                            label = stringResource(R.string.stats_record_streak),
                            value = stringResource(
                                R.string.stats_record_streak_value,
                                snapshot?.streakDays ?: 0,
                                snapshot?.bestStreakDays ?: 0,
                                snapshot?.earnedFreezes ?: 0,
                            ),
                            last = true,
                            stacked = true,
                        )
                    }
                }
                val lifetimeKm = (snapshot?.totalSteps ?: 0L) * strideMeters / 1000.0
                Text(
                    text = equivalenceSentence(
                        totalKm = lifetimeKm,
                        locale = locale,
                        first = stringResource(R.string.stats_equiv_first),
                        bridgePct = { resources.getString(R.string.stats_equiv_bridge_pct, it) },
                        timesSentence = { times, landmark ->
                            resources.getString(R.string.stats_equiv_times, times, landmark)
                        },
                        bridge = stringResource(R.string.stats_landmark_bridge),
                        marathon = stringResource(R.string.stats_landmark_marathon),
                        istanbulAnkara = stringResource(R.string.stats_landmark_istanbul_ankara),
                        istanbulLondon = stringResource(R.string.stats_landmark_istanbul_london),
                    ),
                    style = RutaType.small,
                    color = tokens.muted,
                )

                // Weekly run distance goal (hidden when turned off).
                if (weeklyGoalProgress.isEnabled) {
                    WeeklyGoalSection(
                        progress = weeklyGoalProgress,
                        fmtDistanceKm = ::fmtDistanceKm,
                    )
                }

                // Run best efforts (only once a run exists).
                snapshot?.runRecords?.let { runRecords ->
                    RunRecordsSection(
                        summary = runRecords,
                        fmtDistanceKm = ::fmtDistanceKm,
                    )
                }

                // Mode distribution (from finished workouts).
                val totalWalks = modeCounts.values.sum()
                if (totalWalks > 0) {
                    SectionHeader(
                        title = stringResource(R.string.stats_mode_distribution),
                        trailing = stringResource(R.string.stats_walks_count, totalWalks),
                    )
                    RutaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            val maxMode = modeCounts.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                            listOf(
                                Triple("walk", R.string.mode_walk, RutaIconKey.Footsteps),
                                Triple("run", R.string.mode_run, RutaIconKey.Gauge),
                                Triple("dog", R.string.mode_dog, RutaIconKey.Dog),
                                Triple("indoor", R.string.mode_indoor, RutaIconKey.House),
                                Triple("wheelchair", R.string.mode_wheelchair, RutaIconKey.Route),
                            ).forEach { (key, labelRes, icon) ->
                                val count = modeCounts[key] ?: 0
                                if (count > 0) {
                                    ModeRow(
                                        icon = icon,
                                        label = stringResource(labelRes),
                                        count = count,
                                        fraction = count.toFloat() / maxMode,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                }

                // Journeys + monthly challenge.
                val journeyProgresses = remember(snapshot?.totalWorkoutsDistanceKm) {
                    Journeys.progressAllFromKm(snapshot?.totalWorkoutsDistanceKm ?: 0.0)
                }
                val activeJourney = journeyProgresses.firstOrNull { !it.completed }
                    ?: journeyProgresses.lastOrNull()
                val monthlyProgress = remember(monthlyWalkInputs, month) {
                    MonthlyChallenge.progressForMonth(month, monthlyWalkInputs)
                }
                if (activeJourney != null) {
                    SectionHeader(
                        title = stringResource(R.string.stats_journeys),
                        trailing = null,
                    )
                    RutaCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            ProgressRow(
                                title = activeJourney.journey.title,
                                value = "%${(activeJourney.fraction * 100).toInt()}",
                                fraction = activeJourney.fraction.toFloat(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = when {
                                    activeJourney.completed ->
                                        stringResource(R.string.stats_journey_done)
                                    activeJourney.coveredKm <= 0.0 ->
                                        stringResource(R.string.stats_journey_start)
                                    activeJourney.nextMilestone != null ->
                                        stringResource(
                                            R.string.stats_journey_next,
                                            activeJourney.nextMilestone!!.name,
                                            fmtDistanceKm(activeJourney.nextMilestoneKmRemaining ?: 0.0),
                                        )
                                    else -> ""
                                },
                                style = RutaType.small,
                                color = tokens.muted,
                            )
                            activeJourney.nextMilestone?.fact?.takeIf { it.isNotBlank() }?.let { fact ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = fact,
                                    style = RutaType.small,
                                    color = tokens.muted,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.line))
                            Spacer(Modifier.height(12.dp))
                            ProgressRow(
                                title = stringResource(R.string.stats_challenge_month, monthName),
                                value = "${fmtDistanceKm(monthlyProgress.coveredKm)} / " +
                                    fmtDistanceKm(monthlyProgress.targetKm),
                                fraction = monthlyProgress.fraction.toFloat(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (monthlyProgress.completed) {
                                    stringResource(R.string.stats_challenge_done)
                                } else {
                                    stringResource(
                                        R.string.stats_challenge_left,
                                        fmtDistanceKm(monthlyProgress.remainingKm),
                                    )
                                },
                                style = RutaType.small,
                                color = tokens.muted,
                            )
                        }
                    }
                    val doneTitles = journeyProgresses
                        .filter { it.completed }
                        .map { it.journey.title }
                    if (doneTitles.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.stats_completed_journeys,
                                doneTitles.joinToString(", "),
                            ),
                            style = RutaType.small,
                            color = tokens.muted,
                        )
                    }
                }

                // Badges summary card, tap to expand the shelf.
                BadgesCard(
                    snapshot = snapshot,
                    expanded = showAllBadges,
                    onToggle = {
                        haptics(RutaHaptic.Light)
                        showAllBadges = !showAllBadges
                    },
                )
            }
        }
        navBar?.invoke()
    }

    if (showAiConsent) {
        AlertDialog(
            onDismissRequest = { showAiConsent = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.stats_ai_consent_title),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        // SEC-03: this text must list the real payload built in
                        // AiInsightsClient.buildPayloadJson. If the payload
                        // changes, bump PAYLOAD_VERSION and update this text.
                        text = stringResource(
                            R.string.stats_ai_consent_body,
                            aiProviderName,
                            aiRetentionNote,
                        ),
                        style = RutaType.body,
                    )
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.stats_ai_consent_confirm),
                    onClick = {
                        showAiConsent = false
                        onAiConsent()
                        onGenerateAiClick()
                    },
                    color = tokens.ink,
                )
            },
            dismissButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_cancel),
                    onClick = { showAiConsent = false },
                    color = tokens.muted,
                )
            },
        )
    }
}

@Composable
private fun DeltaBlock(deltaPercent: Int) {
    val tokens = RutaThemeTokens.extended
    RutaDeltaPill(
        text = if (deltaPercent >= 0) "+$deltaPercent%" else "$deltaPercent%",
        positive = deltaPercent >= 0,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.stats_vs_last_month),
        style = RutaType.small,
        color = tokens.muted,
        maxLines = 2,
    )
}

@Composable
internal fun SectionHeader(title: String, trailing: String?) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    if (fontScale >= 1.6f && trailing != null) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            RutaLabel(text = title, color = tokens.muted)
            Spacer(Modifier.height(2.dp))
            RutaLabel(text = trailing, color = tokens.muted)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RutaLabel(text = title, color = tokens.muted)
            Spacer(Modifier.weight(1f))
            if (trailing != null) {
                RutaLabel(text = trailing, color = tokens.muted)
            }
        }
    }
}

@Composable
private fun PeriodChartCard(
    period: StatsPeriod,
    month: YearMonth,
    monthEntries: Map<Long, Long>,
    weekDays: List<Long>,
    weekEntries: Map<Long, Long>,
    yearEntries: Map<Long, Long>,
    displayedYear: Int,
    today: LocalDate,
    goalSteps: Int,
    numberFormat: NumberFormat,
    locale: Locale,
) {
    val tokens = RutaThemeTokens.extended
    val todayEpochDay = today.toEpochDay()
    val fontScale = LocalDensity.current.fontScale

    data class Bar(val value: Long, val label: String, val highlight: Boolean)

    val bars: List<Bar>
    val title: String
    when (period) {
        StatsPeriod.WEEK -> {
            val dayFormat = remember(locale) { DateTimeFormatter.ofPattern("EEEEE", locale) }
            bars = weekDays.map { epochDay ->
                Bar(
                    value = weekEntries[epochDay] ?: 0L,
                    label = LocalDate.ofEpochDay(epochDay).format(dayFormat),
                    highlight = epochDay == todayEpochDay,
                )
            }
            title = stringResource(R.string.stats_weekly_steps)
        }
        StatsPeriod.MONTH -> {
            val days = month.lengthOfMonth()
            val entries = (1..days).map { day ->
                val date = month.atDay(day)
                if (date.isAfter(today)) null else date.toEpochDay() to day
            }.filterNotNull()
            bars = entries.map { (epochDay, day) ->
                Bar(
                    value = monthEntries[epochDay] ?: 0L,
                    label = day.toString(),
                    highlight = epochDay == todayEpochDay,
                )
            }
            title = stringResource(R.string.stats_daily_steps_days, bars.size)
        }
        StatsPeriod.YEAR -> {
            val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
            bars = (1..12).map { m ->
                val ym = YearMonth.of(displayedYear, m)
                val total = yearEntries.entries
                    .filter { (epochDay, _) ->
                        epochDay in ym.atDay(1).toEpochDay()..ym.atEndOfMonth().toEpochDay()
                    }
                    .sumOf { it.value }
                Bar(
                    value = total,
                    label = ym.format(monthFormat).take(1).uppercase(locale),
                    highlight = displayedYear == today.year && m == today.monthValue,
                )
            }
            title = stringResource(R.string.stats_monthly_steps)
        }
    }

    val maxValue = bars.maxOfOrNull { it.value } ?: 0L
    val maxWithGoal = maxOf(maxValue, goalSteps.toLong()).coerceAtLeast(1L)
    val goalFraction = (goalSteps.toFloat() / maxWithGoal).coerceIn(0f, 1f)
    val labelIndices = if (bars.size <= 7) {
        bars.indices.toSet()
    } else {
        listOf(0, bars.size / 3, bars.lastIndex * 2 / 3, bars.lastIndex).toSet()
    }
    val barSpacing = if (bars.size > 20) 2.dp else 4.dp
    val axisSize = min(10f * fontScale, 13f) / fontScale
    val axisLine = min(13f * fontScale, 16f) / fontScale

    RutaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RutaLabel(
                    text = title,
                    color = tokens.muted,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                RutaLabel(
                    text = stringResource(
                        R.string.stats_goal_value,
                        numberFormat.format(goalSteps),
                    ),
                    color = tokens.ink,
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .drawBehind {
                        val goalY = size.height * (1f - goalFraction)
                        var x = 0f
                        val dash = 4.dp.toPx()
                        while (x < size.width) {
                            drawLine(
                                color = tokens.muted.copy(alpha = 0.6f),
                                start = androidx.compose.ui.geometry.Offset(x, goalY),
                                end = androidx.compose.ui.geometry.Offset(
                                    (x + dash).coerceAtMost(size.width),
                                    goalY,
                                ),
                                strokeWidth = 1.dp.toPx(),
                            )
                            x += dash * 2f
                        }
                        drawLine(
                            color = tokens.lineStrong,
                            start = androidx.compose.ui.geometry.Offset(0f, size.height),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(barSpacing),
                ) {
                    bars.forEach { bar ->
                        val ratio = (bar.value.toFloat() / maxWithGoal).coerceIn(0f, 1f)
                        val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height((104.dp * ratio).coerceAtLeast(if (bar.value > 0L) 2.dp else 0.dp))
                                .clip(shape)
                                .background(
                                    when {
                                        bar.highlight -> tokens.coral
                                        bar.value >= goalSteps -> tokens.ink
                                        else -> tokens.ink.copy(alpha = 0.26f)
                                    },
                                ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(barSpacing),
            ) {
                bars.forEachIndexed { index, bar ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (index in labelIndices) {
                            val highlightLabel = bars.size <= 7 && bar.highlight
                            Text(
                                text = bar.label,
                                fontFamily = JetBrainsMono,
                                fontWeight = if (highlightLabel) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = axisSize.sp,
                                lineHeight = axisLine.sp,
                                color = if (highlightLabel) tokens.coralText else tokens.muted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.wrapContentWidth(unbounded = true),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourlyCard(
    todayHourlySteps: Map<Int, Long>,
    numberFormat: NumberFormat,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val fontScale = LocalDensity.current.fontScale
    val maxHourSteps = todayHourlySteps.values.maxOrNull() ?: 0L
    val peakHour = todayHourlySteps.maxByOrNull { it.value }?.key
    val axisSize = min(10f * fontScale, 13f) / fontScale
    val axisLine = min(13f * fontScale, 16f) / fontScale
    val peakLabel = if (peakHour != null && maxHourSteps > 0L) {
        stringResource(R.string.stats_peak_hour, "%02d:00".format(peakHour))
    } else {
        null
    }
    val hourLabels = remember { setOf(0, 6, 12, 18, 23) }
    val hourSpacing = 3.dp
    RutaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (fontScale >= 1.6f) {
                Column {
                    RutaLabel(
                        text = stringResource(R.string.stats_daily_distribution),
                        color = tokens.muted,
                    )
                    if (peakLabel != null) {
                        Spacer(Modifier.height(2.dp))
                        RutaLabel(
                            text = peakLabel,
                            color = tokens.ink,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    RutaLabel(
                        text = stringResource(R.string.stats_daily_distribution),
                        color = tokens.muted,
                    )
                    if (peakLabel != null) {
                        RutaLabel(
                            text = peakLabel,
                            color = tokens.ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .drawBehind {
                        drawLine(
                            color = tokens.lineStrong,
                            start = androidx.compose.ui.geometry.Offset(0f, size.height),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                    },
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(hourSpacing),
            ) {
                for (hour in 0..23) {
                    val steps = todayHourlySteps[hour] ?: 0L
                    val fraction = if (maxHourSteps > 0L) {
                        steps.toFloat() / maxHourSteps
                    } else {
                        0f
                    }
                    val isPeak = stepIsPeak(hour, peakHour, maxHourSteps)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((48.dp * fraction).coerceAtLeast(if (steps > 0L) 2.dp else 0.dp))
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(
                                if (isPeak) tokens.ink else tokens.ink.copy(alpha = 0.30f),
                            ),
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(hourSpacing),
            ) {
                for (hour in 0..23) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (hour in hourLabels) {
                            Text(
                                text = "%02d".format(hour),
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Medium,
                                fontSize = axisSize.sp,
                                lineHeight = axisLine.sp,
                                color = tokens.muted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.wrapContentWidth(unbounded = true),
                            )
                        }
                    }
                }
            }
            if (maxHourSteps <= 0L) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stats_hourly_empty),
                    style = RutaType.small,
                    color = tokens.muted,
                )
            }
        }
    }
}

private fun stepIsPeak(hour: Int, peakHour: Int?, maxHourSteps: Long): Boolean =
    peakHour != null && maxHourSteps > 0L && hour == peakHour

@Composable
private fun AiCommentaryCard(
    aiText: String?,
    aiGenerating: Boolean,
    hasAiKey: Boolean,
    aiProviderName: String,
    onOpenAiSettingsClick: () -> Unit,
    onGenerateClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    RutaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RutaIconTile(
                    icon = RutaIconKey.Sparkle,
                    tint = tokens.ink,
                    background = tokens.surface2,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.stats_ai_title),
                    style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.ink,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (aiText != null) {
                Text(
                    text = aiText,
                    style = RutaType.small,
                    color = tokens.ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stats_ai_footer, aiProviderName),
                    style = RutaType.small,
                    color = tokens.muted,
                )
            } else if (!hasAiKey) {
                Text(
                    text = stringResource(R.string.stats_ai_no_key_body),
                    style = RutaType.small,
                    color = tokens.muted,
                )
                Spacer(Modifier.height(8.dp))
                InlineAction(
                    text = stringResource(R.string.stats_ai_need_key),
                    onClick = {
                        haptics(RutaHaptic.Light)
                        onOpenAiSettingsClick()
                    },
                )
            } else {
                Text(
                    text = stringResource(R.string.stats_ai_key_body, aiProviderName),
                    style = RutaType.small,
                    color = tokens.muted,
                )
                Spacer(Modifier.height(8.dp))
                InlineAction(
                    text = stringResource(
                        if (aiGenerating) R.string.stats_ai_generating
                        else R.string.stats_ai_generate,
                    ),
                    enabled = !aiGenerating,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        onGenerateClick()
                    },
                )
            }
        }
    }
}

@Composable
private fun InlineAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val tokens = RutaThemeTokens.extended
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(RutaRadii.sm))
            .rutaPressable(
                enabled = enabled,
                tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) tokens.ink else tokens.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DensitySection(
    month: YearMonth,
    monthName: String,
    monthOffset: Int,
    today: LocalDate,
    todayEpochDay: Long,
    monthSteps: Map<Long, Long>,
    weekSteps: Map<Long, Long>,
    monthTotal: Long,
    prevTotal: Long,
    manualDays: Set<Long>,
    goalSteps: Int,
    strideMeters: Float,
    numberFormat: NumberFormat,
    fmtDistanceKm: (Double) -> String,
    selectedEpochDay: Long,
    onSelectDay: (Long) -> Unit,
    onMonthOffsetChange: (Int) -> Unit,
    onShareMonthClick: () -> Unit,
    onCorrectSteps: (Long, Long) -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val fontScale = LocalDensity.current.fontScale
    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val baseCells: List<Int?> = List(leadingBlanks) { null } +
        (1..month.lengthOfMonth()).toList()
    val cells: List<Int?> = baseCells + List((7 - baseCells.size % 7) % 7) { null }
    val weekdayLetters = remember(locale) {
        DayOfWeek.values().map { it.getDisplayName(JavaTextStyle.NARROW, locale) }
    }
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val selectedSteps = monthSteps[selectedEpochDay] ?: weekSteps[selectedEpochDay] ?: 0L
    var correcting by remember { mutableStateOf(false) }
    var correctionDraft by remember { mutableStateOf("") }
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMMM EEEE", locale) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RutaLabel(
                text = stringResource(R.string.stats_density),
                color = tokens.muted,
                modifier = Modifier.weight(1f),
            )
            MonthPagerButton(
                icon = RutaIconKey.Back,
                description = stringResource(R.string.history_prev_month),
                enabled = monthOffset > -24,
            ) {
                haptics(RutaHaptic.Light)
                onMonthOffsetChange(monthOffset - 1)
            }
            Text(
                text = monthName,
                style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.ink,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            MonthPagerButton(
                icon = RutaIconKey.Next,
                description = stringResource(R.string.history_next_month),
                enabled = monthOffset < 0,
            ) {
                haptics(RutaHaptic.Light)
                onMonthOffsetChange(monthOffset + 1)
            }
        }

        RutaCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(8.dp)) {
                val monthSummaryText = if (monthTotal > 0L) {
                    val base = stringResource(
                        R.string.stats_month_summary,
                        numberFormat.format(monthTotal),
                        fmtDistanceKm(monthTotal * strideMeters / 1000.0),
                    )
                    if (prevTotal > 0L) {
                        val delta = ((monthTotal - prevTotal) * 100 / prevTotal).toInt()
                        val deltaText = if (delta >= 0) {
                            stringResource(R.string.stats_month_delta_up, delta)
                        } else {
                            stringResource(R.string.stats_month_delta_down, delta)
                        }
                        "$base · $deltaText"
                    } else {
                        base
                    }
                } else {
                    stringResource(R.string.stats_day_empty)
                }
                Text(
                    text = monthSummaryText,
                    style = RutaType.small,
                    color = tokens.muted,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (monthTotal > 0L) {
                    Spacer(Modifier.height(8.dp))
                    val shareShape = RoundedCornerShape(RutaRadii.md)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .heightIn(min = 44.dp)
                            .clip(shareShape)
                            .border(1.dp, tokens.lineStrong, shareShape)
                            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                haptics(RutaHaptic.Light)
                                onShareMonthClick()
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.stats_share_month),
                            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.stats_day_hint),
                    style = RutaType.small,
                    color = tokens.muted,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    weekdayLetters.forEach { letter ->
                        Text(
                            text = letter.uppercase(locale),
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Medium,
                            fontSize = (min(10f * fontScale, 13f) / fontScale).sp,
                            lineHeight = (min(13f * fontScale, 16f) / fontScale).sp,
                            letterSpacing = 0.4.sp,
                            color = tokens.muted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                cells.chunked(7).forEach { weekRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        weekRow.forEach { dayNumber ->
                            if (dayNumber == null) {
                                Spacer(
                                    Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .heightIn(min = 44.dp),
                                )
                            } else {
                                val date = month.atDay(dayNumber)
                                val epochDay = date.toEpochDay()
                                val steps = monthSteps[epochDay] ?: 0L
                                val isToday = epochDay == todayEpochDay
                                val isFuture = date.isAfter(today)
                                val isSelected = epochDay == selectedEpochDay
                                val level = stepHeat(steps, goalSteps)
                                val fill = when {
                                    isFuture -> Color.Transparent
                                    level == StepHeat.Goal -> tokens.ink
                                    level == StepHeat.Mid -> tokens.heat2
                                    level == StepHeat.Low -> tokens.heat1
                                    else -> tokens.surface
                                }
                                val textColor = when {
                                    isFuture -> tokens.muted.copy(alpha = 0.42f)
                                    level == StepHeat.Goal -> tokens.paper
                                    else -> tokens.ink
                                }
                                val shape = RoundedCornerShape(RutaRadii.calendar)
                                val dayLabel = dateFormat.format(date)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(shape)
                                        .background(fill)
                                        .then(
                                            when {
                                                isToday -> Modifier.border(2.dp, tokens.coral, shape)
                                                isSelected -> Modifier.border(2.dp, tokens.ink, shape)
                                                !isFuture && level == StepHeat.None ->
                                                    Modifier.border(1.dp, tokens.line, shape)
                                                else -> Modifier
                                            },
                                        )
                                        .rutaPressable(
                                            enabled = !isFuture,
                                            tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                                        ) {
                                            haptics(RutaHaptic.Light)
                                            onSelectDay(epochDay)
                                        }
                                        .semantics {
                                            contentDescription = "$dayLabel, $steps"
                                        },
                                    contentAlignment = Alignment.TopStart,
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        fontFamily = JetBrainsMono,
                                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = (min(10.5f * fontScale, 14f) / fontScale).sp,
                                        lineHeight = (min(13f * fontScale, 16f) / fontScale).sp,
                                        color = textColor,
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 7.dp, top = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val selectedLabel = dateFormat
                        .format(selectedDate)
                        .replaceFirstChar { it.uppercase(locale) }
                    Text(
                        text = selectedLabel,
                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(RutaRadii.sm))
                            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                haptics(RutaHaptic.Light)
                                correctionDraft = selectedSteps.toString()
                                correcting = true
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.stats_correct),
                            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (selectedSteps > 0L) {
                    val distanceText = fmtDistanceKm(selectedSteps * strideMeters / 1000.0)
                    Text(
                        text = stringResource(
                            if (selectedEpochDay in manualDays) R.string.stats_day_corrected
                            else R.string.stats_day_steps_est,
                            numberFormat.format(selectedSteps),
                            distanceText,
                        ),
                        style = RutaType.small,
                        color = tokens.muted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.stats_day_empty),
                        style = RutaType.small,
                        color = tokens.muted,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }

    if (correcting) {
        AlertDialog(
            onDismissRequest = { correcting = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.stats_correct_title),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.stats_correct_body),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = correctionDraft,
                        onValueChange = { value ->
                            correctionDraft = value.filter(Char::isDigit).take(7)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.home_steps_unit),
                                style = RutaType.small,
                            )
                        },
                        textStyle = RutaType.body.copy(color = tokens.ink),
                        singleLine = true,
                        shape = RoundedCornerShape(RutaRadii.sm),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = tokens.ink,
                            unfocusedTextColor = tokens.ink,
                            disabledTextColor = tokens.muted,
                            focusedBorderColor = tokens.ink,
                            unfocusedBorderColor = tokens.lineStrong,
                            disabledBorderColor = tokens.lineStrong,
                            errorBorderColor = tokens.coralText,
                            cursorColor = tokens.ink,
                            errorCursorColor = tokens.coralText,
                            focusedLabelColor = tokens.ink,
                            unfocusedLabelColor = tokens.muted,
                            disabledLabelColor = tokens.muted,
                            errorLabelColor = tokens.coralText,
                            focusedContainerColor = tokens.surface,
                            unfocusedContainerColor = tokens.surface,
                            disabledContainerColor = tokens.surface,
                            errorContainerColor = tokens.surface,
                        ),
                    )
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.stats_save),
                    onClick = {
                        correctionDraft.toLongOrNull()?.let { steps ->
                            onCorrectSteps(selectedEpochDay, steps)
                        }
                        correcting = false
                    },
                    color = tokens.ink,
                )
            },
            dismissButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_cancel),
                    onClick = { correcting = false },
                    color = tokens.muted,
                )
            },
        )
    }
}

private enum class StepHeat { None, Low, Mid, Goal }

private fun stepHeat(steps: Long, goalSteps: Int): StepHeat {
    if (steps <= 0L) return StepHeat.None
    val fraction = StepProgress.fraction(steps.toInt(), goalSteps)
    return when {
        fraction >= 1f -> StepHeat.Goal
        fraction >= 0.5f -> StepHeat.Mid
        else -> StepHeat.Low
    }
}

@Composable
private fun MonthPagerButton(
    icon: RutaIconKey,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(RutaRadii.md))
            .rutaPressable(
                enabled = enabled,
                tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(
            key = icon,
            contentDescription = null,
            size = 18.dp,
            tint = if (enabled) tokens.ink else tokens.muted.copy(alpha = 0.4f),
        )
    }
}

/** Human-scale equivalence for lifetime estimated distance (delight, Records). */
private fun equivalenceSentence(
    totalKm: Double,
    locale: Locale,
    first: String,
    bridgePct: (Int) -> String,
    timesSentence: (String, String) -> String,
    bridge: String,
    marathon: String,
    istanbulAnkara: String,
    istanbulLondon: String,
): String {
    if (totalKm <= 0.0) return first
    val landmarks = listOf(
        1.56 to bridge,
        42.2 to marathon,
        450.0 to istanbulAnkara,
        2_490.0 to istanbulLondon,
    )
    val match = landmarks.lastOrNull { totalKm >= it.first }
    return if (match != null) {
        val times = totalKm / match.first
        val timesText = String.format(locale, "%.1f", times)
        timesSentence(timesText, match.second)
    } else {
        val pct = (totalKm / 1.56 * 100).toInt()
        bridgePct(pct)
    }
}

@Composable
internal fun RecordRow(
    icon: RutaIconKey,
    label: String,
    value: String,
    last: Boolean = false,
    stacked: Boolean = false,
) {
    val tokens = RutaThemeTokens.extended
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 16.dp, vertical = if (stacked) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RutaIconTile(icon = icon, iconSize = 17.dp)
            Spacer(Modifier.width(12.dp))
            if (stacked) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = value,
                        style = rutaDataStyle(14f),
                        color = tokens.ink,
                        maxLines = 3,
                    )
                }
            } else {
                Text(
                    text = label,
                    style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = value,
                    style = rutaDataStyle(16f),
                    color = tokens.ink,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                )
            }
        }
        if (!last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp)
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
    }
}

@Composable
private fun ModeRow(
    icon: RutaIconKey,
    label: String,
    count: Int,
    fraction: Float,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RutaIcon(
            key = icon,
            contentDescription = null,
            size = 18.dp,
            tint = tokens.muted,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = RutaType.body.copy(
                fontWeight = FontWeight.Medium,
                fontSize = (min(13f * fontScale, 17f) / fontScale).sp,
            ),
            color = tokens.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(tokens.surface2),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(tokens.ink),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = count.toString(),
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = (min(12f * fontScale, 15f) / fontScale).sp,
            lineHeight = (min(15f * fontScale, 18f) / fontScale).sp,
            color = tokens.muted,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 22.dp),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun WeeklyGoalSection(
    progress: WeeklyGoalProgress,
    fmtDistanceKm: (Double) -> String,
) {
    val tokens = RutaThemeTokens.extended
    val percent = (progress.fraction * 100).toInt().coerceIn(0, 100)
    SectionHeader(
        title = stringResource(R.string.stats_weekly_goal),
        trailing = stringResource(R.string.stats_weekly_goal_range),
    )
    RutaCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fmtDistanceKm(progress.distanceMeters / 1000.0),
                        style = rutaDataStyle(24f),
                        color = tokens.ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.stats_weekly_goal_of,
                            fmtDistanceKm(progress.goalMeters / 1000.0),
                        ),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.home_percent, percent),
                    style = rutaDataStyle(16f),
                    color = tokens.ink,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(tokens.line),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.fraction)
                        .height(8.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (progress.isReached) tokens.green else tokens.ink),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (progress.isReached) {
                    stringResource(R.string.stats_weekly_goal_reached)
                } else {
                    stringResource(
                        R.string.stats_weekly_goal_remaining,
                        fmtDistanceKm(progress.remainingMeters / 1000.0),
                    )
                },
                style = RutaType.small,
                color = if (progress.isReached) tokens.greenText else tokens.muted,
            )
        }
    }
}

@Composable
private fun ProgressRow(
    title: String,
    value: String,
    fraction: Float,
) {
    val tokens = RutaThemeTokens.extended
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                style = rutaDataStyle(13f),
                color = tokens.muted,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(tokens.line),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(tokens.ink),
            )
        }
    }
}

@Composable
private fun BadgesCard(
    snapshot: StatsSnapshot?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val earned = snapshot?.earnedBadgeIds ?: emptySet()
    val all = Achievements.allBadges
    val badgeProgressById = snapshot?.badgeProgress?.associateBy { it.id } ?: emptyMap()
    val fontScale = LocalDensity.current.fontScale
    val subSize = min(10.5f * fontScale, 13f) / fontScale
    val summaryIcons = listOf(
        RutaIconKey.Flame,
        RutaIconKey.Target,
        RutaIconKey.Route,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RutaCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onToggle,
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                val highScale = fontScale >= 1.8f
                val summaryText = stringResource(
                    R.string.stats_badges_summary,
                    earned.size,
                    all.size,
                )
                val localText = stringResource(R.string.stats_badges_local)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    summaryIcons.forEachIndexed { index, icon ->
                        if (index > 0) Spacer(Modifier.width(8.dp))
                        val markShape = RoundedCornerShape(RutaRadii.md)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(markShape)
                                .border(
                                    width = 1.dp,
                                    color = tokens.ink,
                                    shape = markShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            RutaIcon(
                                key = icon,
                                contentDescription = null,
                                size = 19.dp,
                                tint = tokens.ink,
                            )
                        }
                    }
                    if (!highScale) {
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = summaryText,
                                style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.ink,
                            )
                            Text(
                                text = localText,
                                style = RutaType.small,
                                color = tokens.muted,
                            )
                        }
                        RutaIcon(
                            key = RutaIconKey.Chev,
                            contentDescription = null,
                            size = 16.dp,
                            tint = tokens.muted,
                            modifier = if (expanded) Modifier.rotate(90f) else Modifier,
                        )
                    }
                }
                if (highScale) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = summaryText,
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                    )
                    Text(
                        text = localText,
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                }

                if (expanded) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.line))
                    Spacer(Modifier.height(12.dp))
                    all.chunked(3).forEach { rowBadges ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            rowBadges.forEach { badge ->
                                val isEarned = badge.id in earned
                                val titleRes = badgeTitleResources[badge.id]
                                val subtitleRes = badgeSubtitleResources[badge.id]
                                val badgeTitle = if (titleRes != null) {
                                    stringResource(titleRes)
                                } else {
                                    badge.title
                                }
                                val badgeSubtitle = if (subtitleRes != null) {
                                    stringResource(subtitleRes)
                                } else {
                                    badge.subtitle
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    val stampShape = RoundedCornerShape(RutaRadii.md)
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(stampShape)
                                            .then(
                                                if (isEarned) {
                                                    Modifier.border(1.dp, tokens.ink, stampShape)
                                                } else {
                                                    Modifier.drawBehind {
                                                        val stroke = 1.dp.toPx()
                                                        val inset = stroke / 2f
                                                        drawRoundRect(
                                                            color = tokens.ink.copy(alpha = 0.38f),
                                                            topLeft = Offset(inset, inset),
                                                            size = Size(
                                                                size.width - stroke,
                                                                size.height - stroke,
                                                            ),
                                                            cornerRadius = CornerRadius(
                                                                RutaRadii.md.toPx(),
                                                                RutaRadii.md.toPx(),
                                                            ),
                                                            style = Stroke(
                                                                width = stroke,
                                                                pathEffect = PathEffect.dashPathEffect(
                                                                    floatArrayOf(
                                                                        4.dp.toPx(),
                                                                        3.dp.toPx(),
                                                                    ),
                                                                    0f,
                                                                ),
                                                            ),
                                                        )
                                                    }
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        RutaIcon(
                                            key = badgeIcon(badge.id),
                                            contentDescription = null,
                                            size = 22.dp,
                                            tint = tokens.ink.copy(
                                                alpha = if (isEarned) 1f else 0.38f,
                                            ),
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = badgeTitle,
                                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                                        color = tokens.ink,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = badgeSubtitle,
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = subSize.sp,
                                        lineHeight = (subSize + 2.5f).sp,
                                        color = tokens.muted,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                    val progress = badgeProgressById[badge.id]
                                    if (!isEarned && progress != null && progress.target > 0.0) {
                                        Spacer(Modifier.height(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(width = 48.dp, height = 4.dp)
                                                .clip(RoundedCornerShape(percent = 50))
                                                .background(tokens.line),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(progress.fraction.coerceIn(0f, 1f))
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(percent = 50))
                                                    .background(tokens.ink),
                                            )
                                        }
                                        Text(
                                            text = stringResource(
                                                R.string.home_percent,
                                                (progress.fraction * 100).toInt(),
                                            ),
                                            fontFamily = JetBrainsMono,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = subSize.sp,
                                            lineHeight = (subSize + 2.5f).sp,
                                            color = tokens.muted,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            repeat(3 - rowBadges.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

private val badgeTitleResources = mapOf(
    "first_steps" to R.string.badge_first_steps_title,
    "day_10k" to R.string.badge_day_10k_title,
    "day_15k" to R.string.badge_day_15k_title,
    "day_20k" to R.string.badge_day_20k_title,
    "day_30k" to R.string.badge_day_30k_title,
    "day_50k" to R.string.badge_day_50k_title,
    "streak_3" to R.string.badge_streak_3_title,
    "streak_7" to R.string.badge_streak_7_title,
    "streak_14" to R.string.badge_streak_14_title,
    "streak_30" to R.string.badge_streak_30_title,
    "streak_100" to R.string.badge_streak_100_title,
    "week_70k" to R.string.badge_week_70k_title,
    "goal_5_in_7" to R.string.badge_goal_5_in_7_title,
    "steps_1m" to R.string.badge_steps_1m_title,
    "km_10" to R.string.badge_km_10_title,
    "km_42_2" to R.string.badge_km_42_2_title,
    "km_100" to R.string.badge_km_100_title,
    "km_500" to R.string.badge_km_500_title,
    "first_walk" to R.string.badge_first_walk_title,
    "walks_10" to R.string.badge_walks_10_title,
    "walks_50" to R.string.badge_walks_50_title,
    "walks_100" to R.string.badge_walks_100_title,
    "walk_5km" to R.string.badge_walk_5km_title,
    "long_walk" to R.string.badge_long_walk_title,
    "walk_21_1km" to R.string.badge_walk_21_1km_title,
    "walk_42_2km" to R.string.badge_walk_42_2km_title,
    "walk_1h" to R.string.badge_walk_1h_title,
    "walk_2h" to R.string.badge_walk_2h_title,
    "breaks_10" to R.string.badge_breaks_10_title,
    "photo_first" to R.string.badge_photo_first_title,
    "night_owl" to R.string.badge_night_owl_title,
)

private val badgeSubtitleResources = mapOf(
    "first_steps" to R.string.badge_first_steps_subtitle,
    "day_10k" to R.string.badge_day_10k_subtitle,
    "day_15k" to R.string.badge_day_15k_subtitle,
    "day_20k" to R.string.badge_day_20k_subtitle,
    "day_30k" to R.string.badge_day_30k_subtitle,
    "day_50k" to R.string.badge_day_50k_subtitle,
    "streak_3" to R.string.badge_streak_3_subtitle,
    "streak_7" to R.string.badge_streak_7_subtitle,
    "streak_14" to R.string.badge_streak_14_subtitle,
    "streak_30" to R.string.badge_streak_30_subtitle,
    "streak_100" to R.string.badge_streak_100_subtitle,
    "week_70k" to R.string.badge_week_70k_subtitle,
    "goal_5_in_7" to R.string.badge_goal_5_in_7_subtitle,
    "steps_1m" to R.string.badge_steps_1m_subtitle,
    "km_10" to R.string.badge_km_10_subtitle,
    "km_42_2" to R.string.badge_km_42_2_subtitle,
    "km_100" to R.string.badge_km_100_subtitle,
    "km_500" to R.string.badge_km_500_subtitle,
    "first_walk" to R.string.badge_first_walk_subtitle,
    "walks_10" to R.string.badge_walks_10_subtitle,
    "walks_50" to R.string.badge_walks_50_subtitle,
    "walks_100" to R.string.badge_walks_100_subtitle,
    "walk_5km" to R.string.badge_walk_5km_subtitle,
    "long_walk" to R.string.badge_long_walk_subtitle,
    "walk_21_1km" to R.string.badge_walk_21_1km_subtitle,
    "walk_42_2km" to R.string.badge_walk_42_2km_subtitle,
    "walk_1h" to R.string.badge_walk_1h_subtitle,
    "walk_2h" to R.string.badge_walk_2h_subtitle,
    "breaks_10" to R.string.badge_breaks_10_subtitle,
    "photo_first" to R.string.badge_photo_first_subtitle,
    "night_owl" to R.string.badge_night_owl_subtitle,
)

private fun badgeIcon(id: String): RutaIconKey = when {
    id.contains("streak") || id.contains("flame") -> RutaIconKey.Flame
    id.contains("morning") || id.contains("early") -> RutaIconKey.Sun
    id.contains("night") -> RutaIconKey.Moon
    id.contains("week") || id.contains("month") -> RutaIconKey.Calendar
    id.contains("distance") || id.contains("walk") || id.contains("route") -> RutaIconKey.Route
    id.contains("photo") -> RutaIconKey.Camera
    id.contains("break") -> RutaIconKey.Hourglass
    id.contains("step") -> RutaIconKey.Footsteps
    id.contains("goal") || id.contains("day") -> RutaIconKey.Target
    else -> RutaIconKey.Medal
}

@Preview(showBackground = true)
@Composable
private fun StatsContentPreview() {
    RutaTheme {
        val today = LocalDate.now()
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        StatsContent(
            snapshot = StatsSnapshot(
                totalSteps = 182_400L,
                totalWorkoutsDistanceKm = 42.5,
                workoutCount = 9,
                bestDaySteps = 14_200L,
                longestWorkoutMeters = 8_400.0,
                longestWorkoutSeconds = 5_400L,
                streakDays = 6,
                totalBreaks = 4,
                photoMarkers = 1,
                earnedBadgeIds = setOf("first_steps", "first_walk", "day_10k"),
                latestWorkout = null,
            ),
            monthSteps = mapOf(today.toEpochDay() to 8_412L),
            weekSteps = mapOf(today.toEpochDay() to 8_412L),
            mondayEpochDay = monday.toEpochDay(),
            goalSteps = 10_000,
            strideMeters = 0.74f,
            shareEnabled = true,
            onShareClick = {},
            onBackClick = {},
            modeCounts = mapOf("walk" to 6, "dog" to 2, "indoor" to 1),
        )
    }
}
