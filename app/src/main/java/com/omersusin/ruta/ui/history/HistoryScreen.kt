package com.omersusin.ruta.ui.history

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.provider.Settings
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.CalorieEstimator
import com.omersusin.ruta.data.GeoMath
import com.omersusin.ruta.data.RunRecords
import com.omersusin.ruta.data.Shoe
import com.omersusin.ruta.data.db.BreakMarkerEntity
import com.omersusin.ruta.data.db.RoutePointEntity
import com.omersusin.ruta.data.db.WorkoutEntity
import com.omersusin.ruta.ui.home.RutaMap
import com.omersusin.ruta.ui.components.GearPickerDialog
import com.omersusin.ruta.ui.components.RutaButton
import com.omersusin.ruta.ui.components.RutaCard
import com.omersusin.ruta.ui.components.RutaButtonVariant
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.rememberRutaHaptics
import com.omersusin.ruta.ui.components.rutaDataStyle
import com.omersusin.ruta.ui.components.rutaPressable
import com.omersusin.ruta.ui.theme.JetBrainsMono
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaTheme
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToLong
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLng

/**
 * Walks shorter than this are false starts from auto-record or a pocket
 * tap, not trips. One policy constant, applied by the archive only; the
 * stored workout is never deleted.
 */
private const val MIN_ARCHIVE_METERS = 100.0

private fun fmtDateTime(millis: Long, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern("d MMMM EEEE · HH:mm", locale)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
        .replaceFirstChar { it.uppercase(locale) }

private fun fmtTime(millis: Long, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern("HH:mm", locale)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

private fun fmtDistance(
    meters: Double,
    useKm: Boolean,
    locale: Locale = Locale.getDefault(),
): String = if (useKm) {
    String.format(locale, "%.1f km", meters / 1000.0)
} else {
    String.format(locale, "%.1f mi", meters / 1609.344)
}

private fun fmtDurationClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private data class HistoryStyles(
    val label: TextStyle,
    val small: TextStyle,
    val body: TextStyle,
    val name: TextStyle,
    val meta: TextStyle,
    val steps: TextStyle,
    val total: TextStyle,
    val cell: TextStyle,
)

@Composable
private fun rememberHistoryStyles(): HistoryStyles {
    val fontScale = LocalDensity.current.fontScale
    fun capped(base: Float, max: Float) = (min(base * fontScale, max) / fontScale).sp
    return remember(fontScale) {
        HistoryStyles(
            label = RutaType.label.copy(
                fontSize = capped(11f, 14f),
                lineHeight = capped(14f, 18f),
            ),
            small = RutaType.small.copy(
                fontSize = capped(13f, 17f),
                lineHeight = capped(18f, 23f),
            ),
            body = RutaType.body.copy(
                fontSize = capped(15f, 19.5f),
                lineHeight = capped(22f, 28f),
            ),
            name = RutaType.body.copy(
                fontSize = capped(14.5f, 19f),
                lineHeight = capped(19f, 25f),
                fontWeight = FontWeight.SemiBold,
            ),
            meta = RutaType.small.copy(
                fontSize = capped(11f, 14.5f),
                lineHeight = capped(15f, 20f),
            ),
            steps = RutaType.data.copy(
                fontSize = capped(13f, 17f),
                lineHeight = capped(16f, 21f),
            ),
            total = RutaType.heroSm.copy(
                fontSize = capped(40f, 54f),
                lineHeight = capped(40f, 54f),
                letterSpacing = capped(-1.6f, -2f),
            ),
            cell = RutaType.label.copy(
                fontSize = capped(10f, 13f),
                lineHeight = capped(12f, 16f),
                letterSpacing = 0.sp,
            ),
        )
    }
}

/**
 * History, the archive. Month summary, step density calendar, then walks
 * grouped by day. The nav is shared chrome outside this page.
 */
@Composable
fun HistoryContent(
    month: YearMonth,
    stepsByDay: Map<Long, Long>,
    workouts: List<WorkoutEntity>,
    routePoints: List<RoutePointEntity> = emptyList(),
    goalSteps: Int,
    todayEpochDay: Long,
    useKm: Boolean,
    onPrevMonthClick: () -> Unit,
    onNextMonthClick: () -> Unit,
    onOpenMapClick: () -> Unit,
    onWorkoutClick: (Long) -> Unit,
    onStartWalkClick: () -> Unit,
    modifier: Modifier = Modifier,
    navBar: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    }
    val styles = rememberHistoryStyles()
    val today = remember(todayEpochDay) { LocalDate.ofEpochDay(todayEpochDay) }
    val currentMonth = remember(today) { YearMonth.from(today) }
    val stacked = LocalDensity.current.fontScale >= 1.45f

    val monthWorkouts = remember(workouts, month) {
        workouts
            .filter { workout ->
                val date = Instant.ofEpochMilli(workout.startedAtMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                YearMonth.from(date) == month && workout.distanceMeters >= MIN_ARCHIVE_METERS
            }
            .sortedByDescending { it.startedAtMillis }
    }
    val summary = remember(month, stepsByDay, monthWorkouts, goalSteps, todayEpochDay) {
        summarizeHistoryMonth(
            month = month,
            stepsByDay = stepsByDay,
            workoutMeters = monthWorkouts.map { it.distanceMeters },
            goalSteps = goalSteps,
            todayEpochDay = todayEpochDay,
        )
    }
    val groups = remember(monthWorkouts) {
        monthWorkouts
            .groupBy {
                Instant.ofEpochMilli(it.startedAtMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            }
            .toSortedMap(compareByDescending { it })
    }
    val routePointsByWorkout = remember(monthWorkouts, routePoints) {
        val monthIds = monthWorkouts.mapTo(HashSet()) { it.id }
        routePoints
            .asSequence()
            .filter { it.workoutId in monthIds }
            .groupBy { it.workoutId }
            .mapValues { (_, points) ->
                GeoMath.simplified(points, 20.0)
                    .map { LatLng(it.latitude, it.longitude) }
            }
    }
    val monthLabel = remember(month, locale) {
        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).uppercase(locale)
    }
    val unit = if (useKm) "km" else "mi"
    val totalText = decimalFormat.format(
        if (useKm) summary.totalMeters / 1000.0 else summary.totalMeters / 1609.344,
    )

    Column(
        modifier = modifier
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
            if (stacked) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
                    Text(
                        text = stringResource(R.string.nav_history),
                        style = RutaType.title,
                        color = tokens.ink,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        MonthNav(
                            monthLabel = monthLabel,
                            canGoNext = month < currentMonth,
                            onPrevClick = onPrevMonthClick,
                            onNextClick = onNextMonthClick,
                            styles = styles,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.nav_history),
                        style = RutaType.title,
                        color = tokens.ink,
                        modifier = Modifier.weight(1f),
                    )
                    MonthNav(
                        monthLabel = monthLabel,
                        canGoNext = month < currentMonth,
                        onPrevClick = onPrevMonthClick,
                        onNextClick = onNextMonthClick,
                        styles = styles,
                    )
                }
            }

            MonthSummaryRow(
                summary = summary,
                totalText = totalText,
                unit = unit,
                numberFormat = numberFormat,
                onOpenMapClick = onOpenMapClick,
                styles = styles,
            )

            DensityCalendar(
                month = month,
                stepsByDay = stepsByDay,
                goalSteps = goalSteps,
                todayEpochDay = todayEpochDay,
                numberFormat = numberFormat,
                locale = locale,
                styles = styles,
            )

            if (groups.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                EmptyMonth(onStartWalkClick = onStartWalkClick, styles = styles)
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    groups.forEach { (date, dayWorkouts) ->
                        DayGroup(
                            date = date,
                            workouts = dayWorkouts,
                            routePointsByWorkout = routePointsByWorkout,
                            today = today,
                            useKm = useKm,
                            locale = locale,
                            numberFormat = numberFormat,
                            onWorkoutClick = onWorkoutClick,
                            styles = styles,
                        )
                    }
                }
            }
        }
        navBar?.invoke()
    }
}

@Composable
private fun MonthNav(
    monthLabel: String,
    canGoNext: Boolean,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    Row(verticalAlignment = Alignment.CenterVertically) {
        MonthChevron(
            key = RutaIconKey.Back,
            description = stringResource(R.string.history_prev_month),
            enabled = true,
            onClick = onPrevClick,
        )
        Text(
            text = monthLabel,
            style = styles.label.copy(letterSpacing = 0.7.sp),
            color = tokens.ink,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        MonthChevron(
            key = RutaIconKey.Next,
            description = stringResource(R.string.history_next_month),
            enabled = canGoNext,
            onClick = onNextClick,
        )
    }
}

@Composable
private fun MonthChevron(
    key: RutaIconKey,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(RutaRadii.md))
            .rutaPressable(
                enabled = enabled,
                tintAlpha = if (tokens.isDark) 0.06f else 0.045f,
            ) {
                haptics(RutaHaptic.Light)
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(
            key = key,
            contentDescription = null,
            size = 16.dp,
            tint = if (enabled) tokens.ink else tokens.muted.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun MonthSummaryRow(
    summary: HistoryMonthSummary,
    totalText: String,
    unit: String,
    numberFormat: NumberFormat,
    onOpenMapClick: () -> Unit,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val walksLabel = stringResource(R.string.history_summary_walks).uppercase(locale)
    val goalLabel = stringResource(R.string.home_goal).uppercase(locale)
    val goalValue = stringResource(
        R.string.history_goal_days,
        summary.goalDays,
        summary.elapsedDays,
    )
    val stacked = LocalDensity.current.fontScale >= 1.45f

    com.omersusin.ruta.ui.components.RutaCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 4.dp),
    ) {
        if (stacked) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DistanceTotal(totalText = totalText, unit = unit, styles = styles)
                    Spacer(Modifier.weight(1f))
                    MapButton(onClick = onOpenMapClick)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SummaryStat(
                        label = walksLabel,
                        value = numberFormat.format(summary.walkCount.toLong()),
                        startRule = false,
                        styles = styles,
                    )
                    SummaryStat(
                        label = goalLabel,
                        value = goalValue,
                        startRule = true,
                        styles = styles,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DistanceTotal(totalText = totalText, unit = unit, styles = styles)
                Spacer(Modifier.width(16.dp))
                SummaryStat(
                    label = walksLabel,
                    value = numberFormat.format(summary.walkCount.toLong()),
                    startRule = true,
                    styles = styles,
                )
                Spacer(Modifier.width(14.dp))
                SummaryStat(
                    label = goalLabel,
                    value = goalValue,
                    startRule = true,
                    styles = styles,
                )
                Spacer(Modifier.weight(1f))
                MapButton(onClick = onOpenMapClick)
            }
        }
    }
}

@Composable
private fun DistanceTotal(totalText: String, unit: String, styles: HistoryStyles) {
    val tokens = RutaThemeTokens.extended
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text = totalText, style = styles.total, color = tokens.ink, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(
            text = unit,
            style = styles.small,
            color = tokens.muted,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    startRule: Boolean,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    Row {
        if (startRule) {
            Box(
                Modifier
                    .width(1.dp)
                    .height(32.dp)
                    .background(tokens.line),
            )
            Spacer(Modifier.width(14.dp))
        }
        Column {
            Text(text = label, style = styles.label, color = tokens.muted, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Text(text = value, style = styles.steps, color = tokens.ink, maxLines = 1)
        }
    }
}

@Composable
private fun MapButton(onClick: () -> Unit) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.md)
    val description = stringResource(R.string.history_open_map)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(tokens.ink)
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(
            key = RutaIconKey.Map,
            contentDescription = null,
            size = 20.dp,
            tint = tokens.paper,
        )
    }
}

@Composable
private fun DensityCalendar(
    month: YearMonth,
    stepsByDay: Map<Long, Long>,
    goalSteps: Int,
    todayEpochDay: Long,
    numberFormat: NumberFormat,
    locale: Locale,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    val first = month.atDay(1)
    val leading = first.dayOfWeek.value - 1
    val length = month.lengthOfMonth()
    val weeks = (leading + length + 6) / 7
    val dayFormat = remember(locale) { DateTimeFormatter.ofPattern("d MMMM", locale) }
    val weekdays = remember(locale) {
        DayOfWeek.values().map { it.getDisplayName(JavaTextStyle.NARROW, locale) }
    }
    val densityLabel = stringResource(R.string.history_density).uppercase(locale)

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            weekdays.forEach { day ->
                Text(
                    text = day.uppercase(locale),
                    style = styles.cell.copy(letterSpacing = 0.4.sp),
                    color = tokens.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        repeat(weeks) { week ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(7) { slot ->
                    val day = week * 7 + slot - leading + 1
                    if (day in 1..length) {
                        val date = month.atDay(day)
                        CalendarCell(
                            date = date,
                            steps = stepsByDay[date.toEpochDay()] ?: 0L,
                            goalSteps = goalSteps,
                            todayEpochDay = todayEpochDay,
                            numberFormat = numberFormat,
                            dayFormat = dayFormat,
                            styles = styles,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = densityLabel, style = styles.label, color = tokens.muted)
            Spacer(Modifier.weight(1f))
            LegendSwatches(styles = styles)
        }
    }
}

@Composable
private fun CalendarCell(
    date: LocalDate,
    steps: Long,
    goalSteps: Int,
    todayEpochDay: Long,
    numberFormat: NumberFormat,
    dayFormat: DateTimeFormatter,
    styles: HistoryStyles,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val epochDay = date.toEpochDay()
    val level = stepHeat(steps, goalSteps)
    val future = epochDay > todayEpochDay
    val isToday = epochDay == todayEpochDay
    val fill = when {
        future -> Color.Transparent
        level == StepHeat.Goal -> tokens.ink
        level == StepHeat.Mid -> tokens.heat2
        level == StepHeat.Low -> tokens.heat1
        else -> tokens.surface
    }
    val textColor = when {
        future -> tokens.muted.copy(alpha = 0.42f)
        level == StepHeat.Goal -> tokens.paper
        else -> tokens.ink
    }
    val shape = RoundedCornerShape(RutaRadii.calendar)
    val description = stringResource(
        R.string.history_calendar_day,
        dayFormat.format(date),
        numberFormat.format(steps),
    )
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(fill)
            .drawBehind {
                val hairline = 1.dp.toPx()
                val calendarRadius = RutaRadii.calendar.toPx()
                val radius = CornerRadius(calendarRadius, calendarRadius)
                if (!future && level == StepHeat.None && !isToday) {
                    drawRoundRect(
                        color = tokens.line,
                        topLeft = Offset(hairline / 2f, hairline / 2f),
                        size = Size(size.width - hairline, size.height - hairline),
                        cornerRadius = radius,
                        style = Stroke(width = hairline),
                    )
                }
                if (isToday) {
                    val inset = 1.dp.toPx()
                    drawRoundRect(
                        color = tokens.coral,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                        cornerRadius = radius,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            .semantics { contentDescription = description }
            .padding(start = 7.dp, top = 6.dp),
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            style = styles.cell,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun LegendSwatches(styles: HistoryStyles) {
    val tokens = RutaThemeTokens.extended
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(11.dp)
                .clip(RoundedCornerShape(RutaRadii.xs))
                .background(tokens.surface)
                .border(1.dp, tokens.line, RoundedCornerShape(RutaRadii.xs)),
        )
        Box(Modifier.size(11.dp).clip(RoundedCornerShape(RutaRadii.xs)).background(tokens.heat1))
        Box(Modifier.size(11.dp).clip(RoundedCornerShape(RutaRadii.xs)).background(tokens.heat2))
        Box(Modifier.size(11.dp).clip(RoundedCornerShape(RutaRadii.xs)).background(tokens.ink))
    }
}

@Composable
private fun DayGroup(
    date: LocalDate,
    workouts: List<WorkoutEntity>,
    routePointsByWorkout: Map<Long, List<LatLng>>,
    today: LocalDate,
    useKm: Boolean,
    locale: Locale,
    numberFormat: NumberFormat,
    onWorkoutClick: (Long) -> Unit,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    val isToday = date == today
    val label = when {
        isToday -> stringResource(R.string.home_today)
        date == today.minusDays(1) -> stringResource(R.string.history_yesterday)
        else -> date.dayOfWeek.getDisplayName(JavaTextStyle.FULL, locale)
    }.uppercase(locale)
    val dateText = remember(date, locale) {
        date.format(DateTimeFormatter.ofPattern("d MMMM", locale)).uppercase(locale)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(text = label, style = styles.label, color = tokens.ink)
            Spacer(Modifier.weight(1f))
            Text(text = dateText, style = styles.label, color = tokens.muted)
        }
        workouts.forEachIndexed { index, workout ->
            WalkRow(
                workout = workout,
                routePoints = routePointsByWorkout[workout.id].orEmpty(),
                useKm = useKm,
                locale = locale,
                numberFormat = numberFormat,
                onClick = { onWorkoutClick(workout.id) },
                styles = styles,
                dividerAbove = index > 0,
            )
        }
    }
}

@Composable
private fun WalkRow(
    workout: WorkoutEntity,
    routePoints: List<LatLng>,
    useKm: Boolean,
    locale: Locale,
    numberFormat: NumberFormat,
    onClick: () -> Unit,
    styles: HistoryStyles,
    dividerAbove: Boolean,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val fontScale = LocalDensity.current.fontScale
    val timeText = remember(workout.startedAtMillis, locale) {
        DateTimeFormatter.ofPattern("HH:mm", locale)
            .format(Instant.ofEpochMilli(workout.startedAtMillis).atZone(ZoneId.systemDefault()))
    }
    val durationMin = (workout.durationSeconds / 60).coerceAtLeast(1)
    val durationText = stringResource(R.string.history_duration_min, durationMin)
    val metaText = "${fmtDistance(workout.distanceMeters, useKm, locale)} · $durationText"
    val title = workout.title?.takeIf { it.isNotBlank() }
        ?: stringResource(autoTitleRes(workout))
    val stepLabel = stringResource(R.string.home_steps_unit).uppercase(locale)
    val rowMeta = "$timeText · $metaText"

    Column(Modifier.fillMaxWidth()) {
        if (dividerAbove) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 64.dp)
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                    haptics(RutaHaptic.Light)
                    onClick()
                }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RouteThumbnail(points = routePoints, dimension = 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = styles.name,
                    color = tokens.ink,
                    maxLines = if (fontScale >= 1.6f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rowMeta,
                    style = styles.meta,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = numberFormat.format(workout.steps),
                    style = styles.steps,
                    color = tokens.ink,
                    maxLines = 1,
                )
                Spacer(Modifier.height(3.dp))
                if (fontScale < 1.8f) {
                    Text(
                        text = stepLabel,
                        style = styles.label.copy(
                            fontSize = (min(10f * fontScale, 13f) / fontScale).sp,
                            letterSpacing = 0.5.sp,
                        ),
                        color = tokens.muted,
                        maxLines = 1,
                    )
                }
            }
            RutaIcon(
                key = RutaIconKey.Chev,
                contentDescription = null,
                size = 16.dp,
                tint = tokens.muted,
            )
        }
    }
}

/**
 * A real route, drawn small. The archive shows what the walk actually
 * looked like, so a row can be recognised without opening it. Walks
 * without a GPS fix fall back to the mode icon, never to a fake map.
 */
@Composable
private fun RouteThumbnail(points: List<LatLng>, dimension: Dp) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.md)
    Box(
        modifier = Modifier
            .size(dimension)
            .clip(shape)
            .background(tokens.mapBg)
            .border(1.dp, tokens.lineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (points.size >= 2) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val minLat = points.minOf { it.latitude }
                val maxLat = points.maxOf { it.latitude }
                val minLon = points.minOf { it.longitude }
                val maxLon = points.maxOf { it.longitude }
                val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
                val lonSpan = (maxLon - minLon).coerceAtLeast(1e-5)
                val span = maxOf(latSpan, lonSpan)
                val contentWidth = (lonSpan / span * size.width).toFloat()
                val contentHeight = (latSpan / span * size.height).toFloat()
                val offsetX = (size.width - contentWidth) / 2f
                val offsetY = (size.height - contentHeight) / 2f
                fun x(lon: Double) =
                    offsetX + ((lon - minLon) / lonSpan * contentWidth).toFloat()
                fun y(lat: Double) =
                    offsetY + ((maxLat - lat) / latSpan * contentHeight).toFloat()
                val first = points.first()
                val last = points.last()
                val path = Path().apply {
                    moveTo(x(first.longitude), y(first.latitude))
                    for (index in 1 until points.size) {
                        lineTo(x(points[index].longitude), y(points[index].latitude))
                    }
                }
                drawPath(
                    path = path,
                    color = tokens.coral,
                    style = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                drawCircle(
                    color = tokens.coral,
                    radius = 2.4.dp.toPx(),
                    center = Offset(x(first.longitude), y(first.latitude)),
                )
                drawCircle(
                    color = tokens.ink,
                    radius = 2.2.dp.toPx(),
                    center = Offset(x(last.longitude), y(last.latitude)),
                )
            }
        } else {
            RutaIcon(
                key = RutaIconKey.Footsteps,
                contentDescription = null,
                size = 18.dp,
                tint = tokens.muted,
            )
        }
    }
}

@Composable
private fun EmptyMonth(
    onStartWalkClick: () -> Unit,
    styles: HistoryStyles,
) {
    val tokens = RutaThemeTokens.extended
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Text(
            text = stringResource(R.string.history_empty_title),
            style = RutaType.heading,
            color = tokens.ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.history_empty_body),
            style = styles.body,
            color = tokens.muted,
        )
        Spacer(Modifier.height(18.dp))
        RutaButton(
            text = stringResource(R.string.home_start_walk),
            onClick = onStartWalkClick,
            fillWidth = false,
            leading = {
                RutaIcon(
                    key = RutaIconKey.Play,
                    contentDescription = null,
                    size = 18.dp,
                )
            },
        )
    }
}

/** Saved title first, then a localized auto title by mode or start hour. */
private fun autoTitleRes(workout: WorkoutEntity): Int = when (workout.mode) {
    "run" -> R.string.finish_title_run
    "dog" -> R.string.finish_title_dog
    "indoor" -> R.string.finish_title_indoor
    "wheelchair" -> R.string.finish_title_wheelchair
    else -> {
        val hour = Instant.ofEpochMilli(workout.startedAtMillis)
            .atZone(ZoneId.systemDefault())
            .hour
        when (hour) {
            in 5..10 -> R.string.finish_title_morning
            in 11..16 -> R.string.finish_title_noon
            in 17..21 -> R.string.finish_title_evening
            else -> R.string.finish_title_night
        }
    }
}


/**
 * Full-screen cumulative map: every walk drawn on one map. Reached from
 * History's map action. Back returns to History via MainActivity.
 */
@Composable
fun CumulativeMapContent(
    allRouteSegments: List<List<LatLng>>,
    exploredCells: Int,
    newCellsThisMonth: Int,
    cumulativeKm: Double,
    useKm: Boolean,
    onBackClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val exploredText = stringResource(
        R.string.history_map_explored,
        numberFormat.format(exploredCells.toLong()),
    )
    val newText = if (newCellsThisMonth > 0) {
        stringResource(
            R.string.history_map_new_this_month,
            numberFormat.format(newCellsThisMonth.toLong()),
        )
    } else {
        null
    }
    val totalText = stringResource(
        R.string.history_map_total,
        fmtDistance(cumulativeKm * 1000.0, useKm, locale),
    )
    val summary = listOfNotNull(exploredText, newText, totalText).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 12.dp, bottom = 20.dp),
    ) {
        HistoryHeader(
            title = stringResource(R.string.history_map_title),
            onBackClick = onBackClick,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = summary,
            style = RutaType.small,
            color = tokens.muted,
        )
        Spacer(Modifier.height(14.dp))
        if (allRouteSegments.isEmpty()) {
            RutaCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.history_map_empty),
                    style = RutaType.body,
                    color = tokens.muted,
                    modifier = Modifier.padding(18.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(RutaRadii.lg))
                    .background(tokens.mapBg),
            ) {
                RutaMap(
                    nowPoint = null,
                    routeSegments = allRouteSegments,
                    fitBoundsPoints = allRouteSegments.flatten(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
fun WorkoutDetailContent(
    workout: WorkoutEntity,
    routePoints: List<LatLng>,
    breakMarkers: List<BreakMarkerEntity>,
    manualMarkers: List<BreakMarkerEntity>,
    weightKg: Float,
    useKm: Boolean,
    onNoteSave: (Long, String?) -> Unit,
    onBackClick: () -> Unit,
    onExportGpxClick: () -> Unit = {},
    onExportKmlClick: () -> Unit = {},
    routeEntities: List<RoutePointEntity> = emptyList(),
    shoes: List<Shoe> = emptyList(),
    onGearSelect: (String?) -> Unit = {},
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    var expandedMarkerId by remember { mutableStateOf<Long?>(null) }
    var gearDialogOpen by remember { mutableStateOf(false) }
    val kmSplits = remember(workout.id, routeEntities) {
        GeoMath.kmSplitsSeconds(routeEntities)
    }
    val effortRows: List<Pair<RunRecords.Effort, Double>> = remember(
        workout.id,
        workout.distanceMeters,
        workout.mode,
        routeEntities,
    ) {
        if (workout.mode == "run") {
            RunRecords.effortsOf(
                RunRecords.RunInput(workout.id, workout.distanceMeters, routeEntities),
            ).millisByEffort.map { it.key to it.value }
        } else {
            emptyList()
        }
    }

    // Route replay: the line draws itself point by point with the now-dot
    // at its head; pausable and cancelable.
    val replayScope = rememberCoroutineScope()
    val replayContext = LocalContext.current
    val reducedMotion = remember(replayContext) {
        Settings.Global.getFloat(
            replayContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
    val replayAnim = remember { Animatable(0f) }
    var replayActive by remember { mutableStateOf(false) }
    var replayPlaying by remember { mutableStateOf(false) }
    val replayDurationMillis = if (reducedMotion) {
        1
    } else {
        (routePoints.size * 40).coerceIn(3_000, 10_000)
    }
    LaunchedEffect(replayPlaying) {
        if (replayPlaying) {
            val remaining = ((1f - replayAnim.value) * replayDurationMillis)
                .toInt().coerceAtLeast(1)
            replayAnim.animateTo(1f, tween(remaining))
            replayPlaying = false
        }
    }
    val shownFraction = if (replayActive) replayAnim.value else 1f
    val shownCount = if (routePoints.isEmpty()) {
        0
    } else {
        (routePoints.size * shownFraction).toInt()
            .coerceIn(minOf(2, routePoints.size), routePoints.size)
    }
    val shownPoints = if (replayActive && routePoints.isNotEmpty()) {
        routePoints.take(shownCount)
    } else {
        routePoints
    }
    val shownSet = shownPoints.toSet()
    val paceSecondsPerKm = if (workout.distanceMeters >= 100.0 && workout.durationSeconds > 0) {
        workout.durationSeconds / (workout.distanceMeters / 1000.0)
    } else {
        null
    }
    val kcal = CalorieEstimator.estimateWalkKcal(
        distanceMeters = workout.distanceMeters,
        weightKg = weightKg,
        paceSecondsPerKm = paceSecondsPerKm,
        temperatureC = workout.temperatureC,
        humidityPercent = workout.humidityPercent,
        running = workout.mode == "run",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 12.dp, bottom = 36.dp),
    ) {
        HistoryHeader(
            title = stringResource(R.string.history_detail_title),
            onBackClick = onBackClick,
        )

        Spacer(Modifier.height(16.dp))
        Text(
            text = fmtDateTime(workout.startedAtMillis, locale),
            style = RutaType.heading,
            color = tokens.ink,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DetailShareButton(
                label = stringResource(R.string.history_detail_share_gpx),
                filled = true,
                onClick = onExportGpxClick,
                modifier = Modifier.weight(1f),
            )
            DetailShareButton(
                label = stringResource(R.string.history_detail_share_kml),
                filled = false,
                onClick = onExportKmlClick,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(RutaRadii.lg))
                .background(tokens.mapBg),
        ) {
            RutaMap(
                nowPoint = if (replayActive) shownPoints.lastOrNull() else null,
                routePoints = shownPoints,
                breakPoints = breakMarkers
                    .map { LatLng(it.latitude, it.longitude) }
                    .filter { !replayActive || it in shownSet },
                markerPoints = manualMarkers
                    .map { LatLng(it.latitude, it.longitude) }
                    .filter { !replayActive || it in shownSet },
                fitBoundsPoints = routePoints,
                followLocation = false,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (routePoints.size >= 2) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val replayLabel = when {
                    !replayActive -> stringResource(R.string.history_replay)
                    replayPlaying -> stringResource(R.string.history_replay_pause)
                    replayAnim.value >= 1f -> stringResource(R.string.history_replay_restart)
                    else -> stringResource(R.string.history_replay_resume)
                }
                val shape = RoundedCornerShape(RutaRadii.md)
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(shape)
                        .background(tokens.ink)
                        .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                            haptics(RutaHaptic.Light)
                            if (!replayActive) {
                                replayActive = true
                                replayPlaying = true
                            } else if (replayAnim.value >= 1f) {
                                replayScope.launch {
                                    replayAnim.snapTo(0f)
                                    replayPlaying = true
                                }
                            } else {
                                replayPlaying = !replayPlaying
                            }
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = replayLabel,
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.paper,
                        maxLines = 1,
                    )
                }
                if (replayActive) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "%${(shownFraction * 100).toInt()}",
                        style = rutaDataStyle(13f),
                        color = tokens.muted,
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(RutaRadii.sm))
                            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                haptics(RutaHaptic.Light)
                                replayPlaying = false
                                replayActive = false
                                replayScope.launch { replayAnim.snapTo(0f) }
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.history_replay_end),
                            style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        RutaCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                DetailRow(
                    label = stringResource(R.string.history_detail_distance),
                    value = fmtDistance(workout.distanceMeters, useKm, locale),
                )
                DetailRow(
                    label = stringResource(R.string.history_detail_moving_time),
                    value = fmtDurationClock(workout.durationSeconds),
                )
                if (workout.totalDurationSeconds > workout.durationSeconds) {
                    DetailRow(
                        label = stringResource(R.string.history_detail_total_time),
                        value = fmtDurationClock(workout.totalDurationSeconds),
                    )
                }
                DetailRow(
                    label = stringResource(R.string.history_detail_steps),
                    value = numberFormat.format(workout.steps),
                )
                DetailRow(
                    label = stringResource(R.string.history_detail_pace),
                    value = paceSecondsPerKm?.let { pace ->
                        val shown = if (useKm) pace else pace * 1.609344
                        val minutes = shown.toInt() / 60
                        val seconds = (shown.toInt() % 60).toString().padStart(2, '0')
                        "$minutes′$seconds″${if (useKm) "" else "/mi"}"
                    } ?: "-",
                )
                DetailRow(
                    label = stringResource(R.string.history_detail_calories),
                    value = stringResource(R.string.history_detail_kcal, kcal),
                    last = true,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        val selectedShoe = shoes.firstOrNull { it.id == workout.gearId }
        RutaCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                haptics(RutaHaptic.Light)
                gearDialogOpen = true
            },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RutaIcon(
                    key = RutaIconKey.Footsteps,
                    contentDescription = null,
                    size = 19.dp,
                    tint = tokens.muted,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gear_label),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Text(
                        text = selectedShoe?.name ?: stringResource(R.string.gear_none),
                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selectedShoe == null) tokens.muted else tokens.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                RutaIcon(
                    key = RutaIconKey.Chev,
                    contentDescription = null,
                    size = 16.dp,
                    tint = tokens.muted,
                )
            }
        }

        if (kmSplits.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.history_detail_splits),
                    style = RutaType.heading,
                    color = tokens.ink,
                )
                Text(
                    text = stringResource(R.string.finish_per_km).uppercase(locale),
                    style = RutaType.label,
                    color = tokens.muted,
                )
            }
            Spacer(Modifier.height(10.dp))
            RutaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    val fast = kmSplits.minOrNull() ?: 0L
                    val slow = kmSplits.maxOrNull() ?: fast
                    kmSplits.forEachIndexed { index, seconds ->
                        val isFast = seconds == fast
                        val fill = if (slow == fast) {
                            1f
                        } else {
                            (fast.toFloat() / seconds.coerceAtLeast(1L)).coerceIn(0.2f, 1f)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 30.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = (index + 1).toString(),
                                style = rutaDataStyle(12f),
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.widthIn(min = 20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(tokens.surface2),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fill)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(
                                            if (isFast) {
                                                tokens.green
                                            } else {
                                                tokens.ink.copy(alpha = 0.30f)
                                            },
                                        ),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = formatSplitPace(seconds),
                                fontFamily = JetBrainsMono,
                                fontWeight = if (isFast) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                color = if (isFast) tokens.greenText else tokens.ink,
                                maxLines = 1,
                                textAlign = TextAlign.End,
                                modifier = Modifier.widthIn(min = 68.dp),
                            )
                        }
                    }
                }
            }
        }

        if (effortRows.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.history_detail_best_efforts),
                style = RutaType.heading,
                color = tokens.ink,
            )
            Spacer(Modifier.height(10.dp))
            RutaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    effortRows.forEachIndexed { index, (effort, millis) ->
                        DetailRow(
                            label = stringResource(effortLabelRes(effort)),
                            value = RunRecords.formatClock((millis / 1000.0).roundToLong()),
                            last = index == effortRows.lastIndex,
                        )
                    }
                }
            }
        }

        if (breakMarkers.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.history_breaks),
                style = RutaType.heading,
                color = tokens.ink,
            )
            Spacer(Modifier.height(10.dp))
            RutaCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    breakMarkers.forEachIndexed { index, marker ->
                        val minutes = marker.endedAtMillis?.let { end ->
                            stringResource(
                                R.string.history_break_minutes,
                                ((end - marker.startedAtMillis) / 60_000L).toString(),
                            )
                        } ?: stringResource(R.string.history_break_ongoing)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(tokens.amber),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(
                                    R.string.history_break,
                                    fmtTime(marker.startedAtMillis, locale),
                                ),
                                style = RutaType.body,
                                color = tokens.ink,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = minutes,
                                style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.ink,
                                maxLines = 1,
                            )
                        }
                        if (index < breakMarkers.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(tokens.line),
                            )
                        }
                    }
                }
            }
        }

        if (manualMarkers.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.history_markers),
                style = RutaType.heading,
                color = tokens.ink,
            )
            Spacer(Modifier.height(10.dp))
            manualMarkers.forEach { marker ->
                key(marker.id) {
                    MarkerRow(
                        marker = marker,
                        fromStartMinutes = ((marker.startedAtMillis - workout.startedAtMillis) / 60_000L)
                            .coerceAtLeast(0L),
                        expanded = expandedMarkerId == marker.id,
                        onToggle = {
                            expandedMarkerId = if (expandedMarkerId == marker.id) null else marker.id
                        },
                        onNoteSave = { note -> onNoteSave(marker.id, note) },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    if (gearDialogOpen) {
        GearPickerDialog(
            shoes = shoes,
            selectedId = workout.gearId,
            onSelect = { gearId ->
                gearDialogOpen = false
                haptics(RutaHaptic.Light)
                onGearSelect(gearId)
            },
            onDismiss = { gearDialogOpen = false },
        )
    }
}

private fun effortLabelRes(effort: RunRecords.Effort): Int = when (effort) {
    RunRecords.Effort.ONE_KM -> R.string.effort_one_km
    RunRecords.Effort.ONE_MILE -> R.string.effort_one_mile
    RunRecords.Effort.FIVE_KM -> R.string.effort_five_km
    RunRecords.Effort.TEN_KM -> R.string.effort_ten_km
    RunRecords.Effort.HALF_MARATHON -> R.string.effort_half_marathon
    RunRecords.Effort.MARATHON -> R.string.effort_marathon
}

private fun formatSplitPace(seconds: Long): String {
    val total = seconds.coerceAtLeast(0L)
    return "${total / 60}′${(total % 60).toString().padStart(2, '0')}″"
}

@Composable
private fun MarkerRow(
    marker: BreakMarkerEntity,
    expanded: Boolean,
    onToggle: () -> Unit,
    onNoteSave: (String?) -> Unit,
    fromStartMinutes: Long = 0L,
) {
    val tokens = RutaThemeTokens.extended
    val locale = LocalConfiguration.current.locales[0]
    var draft by remember(marker.id, marker.note) { mutableStateOf(marker.note ?: "") }
    val photo = remember(marker.photoPath) {
        marker.photoPath?.let { decodeSampledBitmap(it) }
    }
    val timeText = if (fromStartMinutes > 0) {
        stringResource(
            R.string.history_marker_time_offset,
            fmtTime(marker.startedAtMillis, locale),
            fromStartMinutes,
        )
    } else {
        fmtTime(marker.startedAtMillis, locale)
    }

    RutaCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onToggle,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(RutaRadii.md)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (photo != null) {
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = stringResource(R.string.history_marker_photo_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(tokens.surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            RutaIcon(
                                key = RutaIconKey.Pin,
                                contentDescription = null,
                                size = 19.dp,
                                tint = tokens.ink,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timeText,
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = marker.note?.takeIf { it.isNotBlank() }
                            ?: if (marker.photoPath != null) {
                                stringResource(R.string.history_marker_photo)
                            } else {
                                stringResource(R.string.history_marker)
                            },
                        style = RutaType.small,
                        color = tokens.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                RutaIcon(
                    key = RutaIconKey.Chev,
                    contentDescription = null,
                    size = 18.dp,
                    tint = tokens.muted,
                    modifier = Modifier.rotate(if (expanded) 90f else 0f),
                )
            }
            if (expanded) {
                if (photo != null) {
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = photo.asImageBitmap(),
                        contentDescription = stringResource(R.string.history_marker_photo_desc),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(RutaRadii.md)),
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(R.string.history_note_label)) },
                    placeholder = { Text(stringResource(R.string.history_note_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                    shape = RoundedCornerShape(RutaRadii.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tokens.ink,
                        unfocusedTextColor = tokens.ink,
                        focusedBorderColor = tokens.ink,
                        unfocusedBorderColor = tokens.lineStrong,
                        cursorColor = tokens.ink,
                        focusedLabelColor = tokens.ink,
                        unfocusedLabelColor = tokens.muted,
                        focusedPlaceholderColor = tokens.muted,
                        unfocusedPlaceholderColor = tokens.muted,
                        focusedContainerColor = tokens.surface,
                        unfocusedContainerColor = tokens.surface,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                val shape = RoundedCornerShape(RutaRadii.md)
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(shape)
                        .background(tokens.ink)
                        .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                            onNoteSave(draft.ifBlank { null })
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.history_note_save),
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.paper,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, last: Boolean = false) {
    val tokens = RutaThemeTokens.extended
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = RutaType.body,
                color = tokens.muted,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.ink,
                textAlign = TextAlign.End,
                maxLines = 2,
            )
        }
        if (!last) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
    }
}

@Composable
private fun HistoryHeader(title: String, onBackClick: () -> Unit) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val backLabel = stringResource(R.string.common_back)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(RutaRadii.md))
                .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                    haptics(RutaHaptic.Light)
                    onBackClick()
                }
                .semantics { contentDescription = backLabel },
            contentAlignment = Alignment.Center,
        ) {
            RutaIcon(
                key = RutaIconKey.Back,
                contentDescription = null,
                size = 22.dp,
                tint = tokens.ink,
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = RutaType.title,
            color = tokens.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Downsampled decode so a full-res photo can't blow up the detail screen. */
private fun decodeSampledBitmap(path: String, reqSize: Int = 640): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= reqSize && bounds.outHeight / (sample * 2) >= reqSize) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(path, options)
}

@Preview(showBackground = true)
@Composable
private fun HistoryContentPreview() {
    RutaTheme {
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val steps = (1..today.dayOfMonth).associate { day ->
            month.atDay(day).toEpochDay() to (7_200L + day * 90L)
        }
        HistoryContent(
            month = month,
            stepsByDay = steps,
            workouts = listOf(
                WorkoutEntity(
                    id = 1,
                    startedAtMillis = System.currentTimeMillis() - 3_600_000L,
                    endedAtMillis = System.currentTimeMillis(),
                    distanceMeters = 4200.0,
                    durationSeconds = 2880L,
                    totalDurationSeconds = 3100L,
                    steps = 5680L,
                ),
            ),
            goalSteps = 10_000,
            todayEpochDay = today.toEpochDay(),
            useKm = true,
            onPrevMonthClick = {},
            onNextMonthClick = {},
            onOpenMapClick = {},
            onWorkoutClick = {},
            onStartWalkClick = {},
        )
    }
}

@Composable
private fun DetailShareButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val fontScale = LocalDensity.current.fontScale
    val labelSize = minOf(13f * fontScale, 17f) / fontScale
    val shape = RoundedCornerShape(RutaRadii.md)
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (filled) tokens.ink else Color.Transparent)
            .then(
                if (filled) {
                    Modifier
                } else {
                    Modifier.border(1.dp, tokens.lineStrong, shape)
                },
            )
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                haptics(RutaHaptic.Light)
                onClick()
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = RutaType.small.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = labelSize.sp,
                lineHeight = (labelSize + 4f).sp,
            ),
            color = if (filled) tokens.paper else tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
