package com.omersusin.ruta.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omersusin.ruta.R
import com.omersusin.ruta.data.RutaSettings
import com.omersusin.ruta.data.Shoe
import com.omersusin.ruta.data.ShoeSummary
import com.omersusin.ruta.data.ShoeUsage
import com.omersusin.ruta.data.db.WorkoutEntity
import com.omersusin.ruta.ui.components.RutaButton
import com.omersusin.ruta.ui.components.RutaButtonVariant
import com.omersusin.ruta.ui.components.RutaCard
import com.omersusin.ruta.ui.components.RutaHaptic
import com.omersusin.ruta.ui.components.RutaIcon
import com.omersusin.ruta.ui.components.RutaIconKey
import com.omersusin.ruta.ui.components.RutaIconTile
import com.omersusin.ruta.ui.components.RutaLabel
import com.omersusin.ruta.ui.components.RutaSettingsRow
import com.omersusin.ruta.ui.components.RutaTextAction
import com.omersusin.ruta.ui.components.RutaV5Switch
import com.omersusin.ruta.ui.components.rememberRutaHaptics
import com.omersusin.ruta.ui.components.rutaPressable
import com.omersusin.ruta.ui.theme.RutaRadii
import com.omersusin.ruta.ui.theme.RutaTheme
import com.omersusin.ruta.ui.theme.RutaThemeTokens
import com.omersusin.ruta.ui.theme.RutaType
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Settings (v5 pattern C): grouped rows, 58dp tall, one promise card on
 * top. No hero number. Every change writes straight to DataStore through
 * the callbacks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    settings: RutaSettings,
    onBackClick: () -> Unit,
    onGoalChange: (Int) -> Unit,
    onWeeklyGoalChange: (Float) -> Unit = {},
    finishedWorkouts: List<WorkoutEntity> = emptyList(),
    onAddShoe: (String, Double, Double) -> Unit = { _, _, _ -> },
    onUpdateShoe: (Shoe) -> Unit = {},
    onRemoveShoe: (String) -> Unit = {},
    onUseKmChange: (Boolean) -> Unit,
    onStrideChange: (Float) -> Unit,
    onTrackingChange: (Boolean) -> Unit,
    onHeightChange: (Int) -> Unit,
    onWeightChange: (Float) -> Unit,
    onAutoPauseChange: (Boolean) -> Unit,
    onVoiceCuesChange: (Boolean) -> Unit,
    onSmartDetectChange: (Boolean) -> Unit,
    onAutoRecordChange: (Boolean) -> Unit = {},
    onAutoRecordDelayChange: (Int) -> Unit = {},
    onShowMarkerControlsChange: (Boolean) -> Unit,
    onCalibrateClick: () -> Unit = {},
    onShowNowPlayingChange: (Boolean) -> Unit,
    onHourlyReminderChange: (Boolean) -> Unit = {},
    onRestModeChange: (Boolean) -> Unit = {},
    nowPlayingAccessGranted: Boolean,
    onNowPlayingAccessClick: () -> Unit,
    stepSensorAvailable: Boolean,
    batteryExempt: Boolean = false,
    onRequestBatteryExemptionClick: () -> Unit = {},
    activityGranted: Boolean,
    lastRawSensorValue: Long?,
    locationGranted: Boolean,
    onRequestLocationClick: () -> Unit,
    onOpenSystemSettingsClick: () -> Unit,
    onExportBackupClick: () -> Unit = {},
    onExportCsvClick: () -> Unit = {},
    onImportClick: () -> Unit = {},
    dataStatusText: String? = null,
    hcAvailable: Boolean = false,
    hcGranted: Boolean = false,
    onHcConnectClick: () -> Unit = {},
    onHcSyncClick: () -> Unit = {},
    hcStatusText: String? = null,
    aiProvider: String = "groq",
    aiModel: String = "",
    hasAiKey: Boolean = false,
    aiStatusText: String? = null,
    onAiSave: (String, String, String) -> Unit = { _, _, _ -> },
    onAiClear: () -> Unit = {},
    onAiTest: (String, String, String) -> Unit = { _, _, _ -> },
    aiModels: List<String> = emptyList(),
    onAiFetchModels: (String, String) -> Unit = { _, _ -> },
    onThemeModeChange: (String) -> Unit = {},
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimalFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 2
        }
    }
    val strideFormat = remember(locale) {
        NumberFormat.getInstance(locale).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
    }
    val fontScale = LocalDensity.current.fontScale
    val dataSize = min(15f * fontScale, 22f) / fontScale

    var goalDialogOpen by remember { mutableStateOf(false) }
    var weeklyGoalDialogOpen by remember { mutableStateOf(false) }
    var strideDialogOpen by remember { mutableStateOf(false) }
    var profileDialogOpen by remember { mutableStateOf(false) }
    var themeDialogOpen by remember { mutableStateOf(false) }
    var shoeDialogOpen by remember { mutableStateOf(false) }
    var editingShoe by remember { mutableStateOf<Shoe?>(null) }
    var shoeToDelete by remember { mutableStateOf<Shoe?>(null) }
    val distanceUnit = if (settings.useKm) "km" else "mi"
    val toDisplayDistance: (Double) -> Double = { km ->
        if (settings.useKm) km else km * MILES_PER_KM
    }
    val shoeSummaries = remember(settings.shoes, finishedWorkouts) {
        ShoeUsage.summarize(finishedWorkouts, settings.shoes)
    }
    val weeklyGoalText = if (settings.weeklyGoalKm <= 0f) {
        stringResource(R.string.settings_weekly_goal_off)
    } else {
        stringResource(
            R.string.settings_weekly_goal_value,
            decimalFormat.format(toDisplayDistance(settings.weeklyGoalKm.toDouble())),
            distanceUnit,
        )
    }

    var draftAiProvider by remember(aiProvider) { mutableStateOf(aiProvider) }
    var draftAiModel by remember(aiModel) {
        mutableStateOf(
            aiModel.ifBlank {
                com.omersusin.ruta.data.AiInsightsClient.providerById(aiProvider).defaultModel
            },
        )
    }
    var draftAiKey by remember { mutableStateOf("") }
    var modelsMenuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(aiModels) {
        if (aiModels.isNotEmpty() && draftAiModel.isBlank()) {
            draftAiModel = aiModels.first()
        }
    }

    val restModeActive = settings.restEndEpochDay > 0L &&
        settings.restEndEpochDay >= java.time.LocalDate.now().toEpochDay()
    val themeValue = when (settings.themeMode) {
        "light" -> stringResource(R.string.settings_theme_light)
        "dark" -> stringResource(R.string.settings_theme_dark)
        else -> stringResource(R.string.settings_theme_system)
    }
    val profileValue = buildString {
        append(
            if (settings.heightCm > 0) "${settings.heightCm} cm"
            else "- cm",
        )
        append(" · ")
        append(
            if (settings.weightKg > 0f) "${decimalFormat.format(settings.weightKg.toDouble())} kg"
            else "- kg",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.paper),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp),
        ) {
            // Header: back 44dp + title.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 24.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val backLabel = stringResource(R.string.settings_back)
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
                Spacer(Modifier.width(2.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = RutaType.title,
                    color = tokens.ink,
                )
            }

            // Promise card.
            RutaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RutaIconTile(
                        icon = RutaIconKey.Lock,
                        tint = tokens.green,
                        background = tokens.greenSoft,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_promise_title),
                            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                        )
                        Text(
                            text = stringResource(R.string.settings_promise_body),
                            style = RutaType.small,
                            color = tokens.muted,
                        )
                    }
                }
            }

            // ---- Walking ----
            SettingsSectionLabel(stringResource(R.string.settings_section_walk))
            SettingsGroup {
                RutaSettingsRow(
                    icon = RutaIconKey.Target,
                    label = stringResource(R.string.settings_goal),
                    value = stringResource(
                        R.string.settings_goal_unit,
                        numberFormat.format(settings.goalSteps.toLong()),
                    ),
                    onClick = {
                        haptics(RutaHaptic.Light)
                        goalDialogOpen = true
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Flag,
                    label = stringResource(R.string.settings_weekly_goal),
                    value = weeklyGoalText,
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        weeklyGoalDialogOpen = true
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Ruler,
                    label = stringResource(R.string.settings_unit),
                    dividerAbove = true,
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            UnitChip(
                                label = "km",
                                selected = settings.useKm,
                                onClick = {
                                    haptics(RutaHaptic.Light)
                                    onUseKmChange(true)
                                },
                            )
                            UnitChip(
                                label = "mi",
                                selected = !settings.useKm,
                                onClick = {
                                    haptics(RutaHaptic.Light)
                                    onUseKmChange(false)
                                },
                            )
                        }
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Footsteps,
                    label = stringResource(R.string.settings_stride),
                    value = "${strideFormat.format(settings.strideMeters)} m",
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        strideDialogOpen = true
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Heartpulse,
                    label = stringResource(R.string.settings_profile),
                    value = profileValue,
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        profileDialogOpen = true
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Timer,
                    label = stringResource(R.string.settings_auto_pause),
                    subtitle = stringResource(R.string.settings_auto_pause_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.autoPauseEnabled,
                            onCheckedChange = onAutoPauseChange,
                            contentDescription = stringResource(R.string.settings_auto_pause),
                        )
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Mic,
                    label = stringResource(R.string.settings_voice_cues),
                    subtitle = stringResource(R.string.settings_voice_cues_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.voiceCuesEnabled,
                            onCheckedChange = onVoiceCuesChange,
                            contentDescription = stringResource(R.string.settings_voice_cues),
                        )
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Sparkle,
                    label = stringResource(R.string.settings_smart_detect),
                    subtitle = stringResource(R.string.settings_smart_detect_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.smartWalkDetectEnabled,
                            onCheckedChange = onSmartDetectChange,
                            contentDescription = stringResource(R.string.settings_smart_detect),
                        )
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Zap,
                    label = stringResource(R.string.settings_auto_record),
                    subtitle = stringResource(R.string.settings_auto_record_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.autoRecordEnabled,
                            onCheckedChange = onAutoRecordChange,
                            contentDescription = stringResource(R.string.settings_auto_record),
                        )
                    },
                )
                if (settings.autoRecordEnabled) {
                    val showIcon = fontScale < 1.8f
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = if (showIcon) 56.dp else 0.dp)
                            .height(1.dp)
                            .background(tokens.line),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (showIcon) 56.dp else 12.dp,
                                end = 14.dp,
                                top = 12.dp,
                                bottom = 12.dp,
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_auto_record_delay),
                            style = RutaType.small,
                            color = tokens.muted,
                            maxLines = if (fontScale >= 1.5f) 4 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(1, 5, 10).forEach { minutes ->
                                val selected = settings.autoRecordDelayMinutes == minutes
                                val shape = RoundedCornerShape(RutaRadii.sm)
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(shape)
                                        .background(if (selected) tokens.ink else tokens.surface)
                                        .border(1.dp, tokens.lineStrong, shape)
                                        .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                            haptics(RutaHaptic.Light)
                                            onAutoRecordDelayChange(minutes)
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "$minutes ${stringResource(R.string.home_minutes_unit)}",
                                        fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        lineHeight = 15.sp,
                                        color = if (selected) tokens.paper else tokens.ink,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                RutaSettingsRow(
                    icon = RutaIconKey.Pin,
                    label = stringResource(R.string.settings_markers),
                    subtitle = stringResource(R.string.settings_markers_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.showMarkerControls,
                            onCheckedChange = onShowMarkerControlsChange,
                            contentDescription = stringResource(R.string.settings_markers),
                        )
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Music,
                    label = stringResource(R.string.settings_now_playing),
                    subtitle = stringResource(R.string.settings_now_playing_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.showNowPlaying,
                            onCheckedChange = onShowNowPlayingChange,
                            contentDescription = stringResource(R.string.settings_now_playing),
                        )
                    },
                )
                if (settings.showNowPlaying && !nowPlayingAccessGranted) {
                    RutaSettingsRow(
                        icon = RutaIconKey.Headphones,
                        label = stringResource(R.string.settings_now_playing_access),
                        dividerAbove = true,
                        onClick = {
                            haptics(RutaHaptic.Light)
                            onNowPlayingAccessClick()
                        },
                    )
                }
                RutaSettingsRow(
                    icon = RutaIconKey.Moon,
                    label = stringResource(R.string.settings_rest_mode),
                    subtitle = stringResource(R.string.settings_rest_mode_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = restModeActive,
                            onCheckedChange = onRestModeChange,
                            contentDescription = stringResource(R.string.settings_rest_mode),
                        )
                    },
                )
            }

            // ---- Shoes ----
            SettingsSectionLabel(stringResource(R.string.settings_section_shoes))
            SettingsGroup {
                if (shoeSummaries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_shoes_empty),
                        style = RutaType.small,
                        color = tokens.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                } else {
                    shoeSummaries.forEachIndexed { index, summary ->
                        ShoeRow(
                            summary = summary,
                            unit = distanceUnit,
                            formatDistance = { km ->
                                decimalFormat.format(toDisplayDistance(km))
                            },
                            dividerAbove = index > 0,
                            onClick = {
                                haptics(RutaHaptic.Light)
                                editingShoe = summary.shoe
                                shoeDialogOpen = true
                            },
                        )
                    }
                }
                RutaSettingsRow(
                    icon = RutaIconKey.Plus,
                    label = stringResource(R.string.settings_shoe_add),
                    dividerAbove = shoeSummaries.isNotEmpty(),
                    onClick = {
                        haptics(RutaHaptic.Light)
                        editingShoe = null
                        shoeDialogOpen = true
                    },
                )
            }

            // ---- Notifications ----
            SettingsSectionLabel(stringResource(R.string.settings_section_notifications))
            SettingsGroup {
                RutaSettingsRow(
                    icon = RutaIconKey.Bell,
                    label = stringResource(R.string.settings_hourly_reminder),
                    subtitle = stringResource(R.string.settings_hourly_reminder_desc),
                    trailing = {
                        RutaV5Switch(
                            checked = settings.hourlyReminderEnabled,
                            onCheckedChange = onHourlyReminderChange,
                            contentDescription = stringResource(R.string.settings_hourly_reminder),
                        )
                    },
                )
            }

            // ---- Data ----
            SettingsSectionLabel(stringResource(R.string.settings_section_data))
            SettingsGroup {
                RutaSettingsRow(
                    icon = RutaIconKey.Heartpulse,
                    label = stringResource(R.string.settings_health_connect),
                    value = when {
                        !hcAvailable -> stringResource(R.string.settings_hc_value_unavailable)
                        hcGranted -> stringResource(R.string.settings_hc_value_connected)
                        else -> stringResource(R.string.settings_hc_value_off)
                    },
                    onClick = if (!hcAvailable) null else if (hcGranted) onHcSyncClick else onHcConnectClick,
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Archive,
                    label = stringResource(R.string.settings_backup_json),
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        onExportBackupClick()
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.FileDown,
                    label = stringResource(R.string.settings_backup_csv),
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        onExportCsvClick()
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Download,
                    label = stringResource(R.string.settings_backup_import),
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        onImportClick()
                    },
                )
            }
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_desc),
                    style = RutaType.small,
                    color = tokens.muted,
                )
                if (!hcAvailable) {
                    Text(
                        text = stringResource(R.string.settings_hc_unavailable),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                }
                if (hcGranted) {
                    Text(
                        text = stringResource(R.string.settings_hc_connected),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    RutaButton(
                        text = stringResource(R.string.settings_hc_sync),
                        onClick = onHcSyncClick,
                        variant = RutaButtonVariant.Ink,
                        fillWidth = false,
                    )
                } else if (hcAvailable) {
                    Text(
                        text = stringResource(R.string.settings_hc_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    RutaButton(
                        text = stringResource(R.string.settings_hc_connect),
                        onClick = onHcConnectClick,
                        variant = RutaButtonVariant.Ink,
                        fillWidth = false,
                    )
                }
                if (hcAvailable && hcGranted) {
                    Text(
                        text = stringResource(R.string.settings_hc_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                }
                if (dataStatusText != null) {
                    Text(
                        text = dataStatusText,
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                    )
                }
                if (hcStatusText != null) {
                    Text(
                        text = hcStatusText,
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                    )
                }
            }

            // AI insights card.
            Spacer(Modifier.height(12.dp))
            RutaCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RutaIconTile(icon = RutaIconKey.Sparkle)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.settings_ai_title),
                            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_ai_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        com.omersusin.ruta.data.AiInsightsClient.PROVIDERS.forEach { provider ->
                            val selected = provider.id == draftAiProvider
                            val shape = RoundedCornerShape(percent = 50)
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clip(shape)
                                    .background(if (selected) tokens.ink else tokens.surface)
                                    .border(
                                        1.dp,
                                        if (selected) tokens.ink else tokens.lineStrong,
                                        shape,
                                    )
                                    .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f) {
                                        haptics(RutaHaptic.Light)
                                        draftAiProvider = provider.id
                                        draftAiModel = provider.defaultModel
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = provider.displayName,
                                    style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) tokens.paper else tokens.ink,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = draftAiKey,
                        onValueChange = { draftAiKey = it },
                        label = {
                            Text(
                                text = stringResource(R.string.settings_ai_key),
                                style = RutaType.small,
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(
                                    if (hasAiKey) R.string.settings_ai_key_saved
                                    else R.string.settings_ai_key_placeholder,
                                ),
                                style = RutaType.small,
                            )
                        },
                        textStyle = RutaType.body.copy(color = tokens.ink),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(RutaRadii.sm),
                        colors = aiFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draftAiModel,
                        onValueChange = { draftAiModel = it },
                        label = {
                            Text(
                                text = stringResource(R.string.settings_ai_model),
                                style = RutaType.small,
                            )
                        },
                        textStyle = RutaType.body.copy(color = tokens.ink),
                        singleLine = true,
                        shape = RoundedCornerShape(RutaRadii.sm),
                        colors = aiFieldColors(tokens),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        verticalArrangement = Arrangement.Center,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        InlineTextAction(
                            text = stringResource(R.string.settings_ai_fetch_models),
                            onClick = { onAiFetchModels(draftAiProvider, draftAiKey.trim()) },
                        )
                        if (aiModels.isNotEmpty()) {
                            Box {
                                InlineTextAction(
                                    text = stringResource(R.string.settings_ai_pick_model),
                                    onClick = { modelsMenuExpanded = true },
                                )
                                DropdownMenu(
                                    expanded = modelsMenuExpanded,
                                    onDismissRequest = { modelsMenuExpanded = false },
                                    modifier = Modifier.heightIn(max = 320.dp),
                                    containerColor = tokens.surface,
                                ) {
                                    aiModels.take(150).forEach { model ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = model,
                                                    style = RutaType.small,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            onClick = {
                                                draftAiModel = model
                                                modelsMenuExpanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    RutaButton(
                        text = stringResource(R.string.settings_ai_save),
                        onClick = {
                            onAiSave(draftAiProvider, draftAiModel.trim(), draftAiKey.trim())
                            draftAiKey = ""
                        },
                        variant = RutaButtonVariant.Ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            RutaButton(
                                text = stringResource(R.string.settings_ai_test),
                                onClick = {
                                    onAiTest(
                                        draftAiProvider,
                                        draftAiModel.trim(),
                                        draftAiKey.trim(),
                                    )
                                },
                                variant = RutaButtonVariant.Outline,
                            )
                        }
                        if (hasAiKey) {
                            Box(modifier = Modifier.weight(1f)) {
                                RutaButton(
                                    text = stringResource(R.string.settings_ai_clear),
                                    onClick = onAiClear,
                                    variant = RutaButtonVariant.Outline,
                                )
                            }
                        }
                    }
                    if (aiStatusText != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = aiStatusText,
                            style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.ink,
                        )
                    }
                }
            }

            // ---- App ----
            SettingsSectionLabel(stringResource(R.string.settings_section_app))
            SettingsGroup {
                RutaSettingsRow(
                    icon = RutaIconKey.Palette,
                    label = stringResource(R.string.settings_theme),
                    value = themeValue,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        themeDialogOpen = true
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Locate,
                    label = stringResource(R.string.settings_location),
                    subtitle = stringResource(
                        if (locationGranted) R.string.settings_location_granted
                        else R.string.settings_location_missing,
                    ),
                    value = stringResource(
                        if (locationGranted) R.string.settings_open_system
                        else R.string.settings_allow,
                    ),
                    dividerAbove = true,
                    onClick = {
                        haptics(RutaHaptic.Light)
                        if (locationGranted) onOpenSystemSettingsClick() else onRequestLocationClick()
                    },
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Satellite,
                    label = stringResource(R.string.settings_diag_sensor),
                    value = stringResource(
                        if (stepSensorAvailable) R.string.settings_present else R.string.settings_absent,
                    ),
                    dividerAbove = true,
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Shield,
                    label = stringResource(R.string.settings_diag_activity),
                    value = stringResource(
                        if (activityGranted) R.string.settings_on else R.string.settings_off,
                    ),
                    dividerAbove = true,
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Gauge,
                    label = stringResource(R.string.settings_diag_last_raw),
                    value = lastRawSensorValue?.let { numberFormat.format(it) } ?: "-",
                    dividerAbove = true,
                )
                RutaSettingsRow(
                    icon = RutaIconKey.Zap,
                    label = stringResource(R.string.settings_diag_battery),
                    value = stringResource(
                        if (batteryExempt) R.string.settings_on else R.string.settings_off,
                    ),
                    valueColor = if (batteryExempt) tokens.greenText else tokens.muted,
                    dividerAbove = true,
                )
                if (!batteryExempt) {
                    RutaSettingsRow(
                        icon = RutaIconKey.Zap,
                        label = stringResource(R.string.settings_battery_request),
                        dividerAbove = true,
                        onClick = {
                            haptics(RutaHaptic.Light)
                            onRequestBatteryExemptionClick()
                        },
                    )
                    Text(
                        text = stringResource(R.string.settings_battery_note),
                        style = RutaType.small,
                        color = tokens.muted,
                        modifier = Modifier.padding(start = 56.dp, end = 14.dp, bottom = 12.dp),
                    )
                }
                RutaSettingsRow(
                    icon = RutaIconKey.Play,
                    label = stringResource(R.string.settings_tracking),
                    subtitle = stringResource(R.string.settings_tracking_desc),
                    dividerAbove = true,
                    trailing = {
                        RutaV5Switch(
                            checked = settings.trackingEnabled,
                            onCheckedChange = onTrackingChange,
                            contentDescription = stringResource(R.string.settings_tracking),
                        )
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_diagnostics_desc),
                style = RutaType.small,
                color = tokens.muted,
                modifier = Modifier.padding(horizontal = 28.dp),
            )
        }
    }

    if (goalDialogOpen) {
        var draftGoal by remember(settings.goalSteps) { mutableStateOf(settings.goalSteps) }
        AlertDialog(
            onDismissRequest = { goalDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_goal_dialog_title),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_goal_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StepButton(
                            icon = RutaIconKey.Minus,
                            description = stringResource(R.string.settings_decrease_goal),
                            onClick = {
                                draftGoal = (draftGoal - 1000).coerceAtLeast(1000)
                            },
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_goal_unit,
                                numberFormat.format(draftGoal.toLong()),
                            ),
                            fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = dataSize.sp,
                            lineHeight = (dataSize + 4f).sp,
                            color = tokens.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        StepButton(
                            icon = RutaIconKey.Plus,
                            description = stringResource(R.string.settings_increase_goal),
                            onClick = {
                                draftGoal = (draftGoal + 1000).coerceAtMost(30000)
                            },
                        )
                    }
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.settings_done),
                    onClick = {
                        onGoalChange(draftGoal)
                        goalDialogOpen = false
                    },
                    color = tokens.ink,
                )
            },
            dismissButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_cancel),
                    onClick = { goalDialogOpen = false },
                    color = tokens.muted,
                )
            },
        )
    }

    if (strideDialogOpen) {
        var strideDraft by remember(settings.strideMeters) {
            mutableStateOf(settings.strideMeters)
        }
        val sliderState = rememberSliderState(
            value = strideDraft,
            trackRange = 0.50f..1.10f,
        )
        AlertDialog(
            onDismissRequest = { strideDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_stride),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_stride_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    if (settings.heightCm > 0) {
                        Spacer(Modifier.height(10.dp))
                        val suggestedStride = settings.heightCm * 0.00415f
                        RutaButton(
                            text = stringResource(
                                R.string.settings_stride_from_height,
                                strideFormat.format(suggestedStride),
                            ),
                            onClick = {
                                strideDraft = suggestedStride
                                sliderState.value = suggestedStride
                                onStrideChange(suggestedStride)
                            },
                            variant = RutaButtonVariant.Outline,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LaunchedEffect(settings.strideMeters) {
                        if (abs(sliderState.value - settings.strideMeters) > 0.001f) {
                            sliderState.value = settings.strideMeters
                        }
                        strideDraft = settings.strideMeters
                    }
                    Text(
                        text = "${strideFormat.format(strideDraft)} m",
                        fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = tokens.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        state = sliderState,
                        onValueChange = { strideDraft = it },
                        onValueChangeFinished = {
                            if (abs(strideDraft - settings.strideMeters) > 0.001f) {
                                onStrideChange(strideDraft)
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.ink,
                            activeTrackColor = tokens.ink,
                            inactiveTrackColor = tokens.lineStrong,
                            disabledThumbColor = tokens.muted,
                            disabledActiveTrackColor = tokens.lineStrong,
                            disabledInactiveTrackColor = tokens.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    RutaButton(
                        text = stringResource(R.string.settings_stride_calibrate),
                        onClick = {
                            strideDialogOpen = false
                            onCalibrateClick()
                        },
                        variant = RutaButtonVariant.Ink,
                    )
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.settings_done),
                    onClick = {
                        if (abs(strideDraft - settings.strideMeters) > 0.001f) {
                            onStrideChange(strideDraft)
                        }
                        strideDialogOpen = false
                    },
                    color = tokens.ink,
                )
            },
        )
    }

    if (profileDialogOpen) {
        AlertDialog(
            onDismissRequest = { profileDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_profile),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_profile_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    ProfileStepper(
                        label = stringResource(R.string.settings_height),
                        decreaseDescription = stringResource(R.string.settings_decrease_height),
                        increaseDescription = stringResource(R.string.settings_increase_height),
                        value = if (settings.heightCm > 0) "${settings.heightCm} cm" else "- cm",
                        onMinus = {
                            onHeightChange(if (settings.heightCm <= 100) 0 else settings.heightCm - 1)
                        },
                        onPlus = {
                            onHeightChange(
                                if (settings.heightCm == 0) 170
                                else (settings.heightCm + 1).coerceAtMost(220),
                            )
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    ProfileStepper(
                        label = stringResource(R.string.settings_weight),
                        decreaseDescription = stringResource(R.string.settings_decrease_weight),
                        increaseDescription = stringResource(R.string.settings_increase_weight),
                        value = if (settings.weightKg > 0f) {
                            "${numberFormat.format(settings.weightKg.toDouble())} kg"
                        } else {
                            "- kg"
                        },
                        onMinus = {
                            onWeightChange(if (settings.weightKg <= 31f) 0f else settings.weightKg - 1f)
                        },
                        onPlus = {
                            onWeightChange(
                                if (settings.weightKg == 0f) 70f
                                else (settings.weightKg + 1f).coerceAtMost(200f),
                            )
                        },
                    )
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.settings_done),
                    onClick = { profileDialogOpen = false },
                    color = tokens.ink,
                )
            },
        )
    }

    if (themeDialogOpen) {
        AlertDialog(
            onDismissRequest = { themeDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_theme_dialog),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    listOf(
                        "system" to R.string.settings_theme_system,
                        "light" to R.string.settings_theme_light,
                        "dark" to R.string.settings_theme_dark,
                    ).forEach { (mode, labelRes) ->
                        val selected = settings.themeMode == mode
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val overlay = tokens.ink.copy(alpha = if (tokens.isDark) 0.06f else 0.045f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .background(if (pressed) overlay else Color.Transparent)
                                .selectable(
                                    selected = selected,
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptics(RutaHaptic.Light)
                                        onThemeModeChange(mode)
                                        themeDialogOpen = false
                                    },
                                )
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(labelRes),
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
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_close),
                    onClick = { themeDialogOpen = false },
                    color = tokens.ink,
                )
            },
        )
    }

    if (weeklyGoalDialogOpen) {
        var draftGoalKm by remember(settings.weeklyGoalKm) {
            mutableStateOf(settings.weeklyGoalKm)
        }
        val stepKm = 5f
        val goalValueText = if (draftGoalKm <= 0f) {
            stringResource(R.string.settings_weekly_goal_off)
        } else {
            stringResource(
                R.string.settings_weekly_goal_value,
                decimalFormat.format(toDisplayDistance(draftGoalKm.toDouble())),
                distanceUnit,
            )
        }
        AlertDialog(
            onDismissRequest = { weeklyGoalDialogOpen = false },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_weekly_goal_dialog_title),
                    style = RutaType.heading,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(R.string.settings_weekly_goal_desc),
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StepButton(
                            icon = RutaIconKey.Minus,
                            description = stringResource(R.string.settings_weekly_goal_decrease),
                            onClick = {
                                draftGoalKm = (draftGoalKm - stepKm).coerceAtLeast(0f)
                            },
                        )
                        Text(
                            text = goalValueText,
                            fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = dataSize.sp,
                            lineHeight = (dataSize + 4f).sp,
                            color = tokens.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        StepButton(
                            icon = RutaIconKey.Plus,
                            description = stringResource(R.string.settings_weekly_goal_increase),
                            onClick = {
                                draftGoalKm = if (draftGoalKm <= 0f) {
                                    stepKm
                                } else {
                                    (draftGoalKm + stepKm).coerceAtMost(300f)
                                }
                            },
                        )
                    }
                }
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.settings_done),
                    onClick = {
                        onWeeklyGoalChange(draftGoalKm)
                        weeklyGoalDialogOpen = false
                    },
                    color = tokens.ink,
                )
            },
            dismissButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_cancel),
                    onClick = { weeklyGoalDialogOpen = false },
                    color = tokens.muted,
                )
            },
        )
    }

    if (shoeDialogOpen) {
        ShoeEditDialog(
            original = editingShoe,
            useKm = settings.useKm,
            onDismiss = { shoeDialogOpen = false },
            onSave = { name, startingKm, limitKm, retired ->
                val base = editingShoe
                if (base == null) {
                    onAddShoe(name, startingKm, limitKm)
                } else {
                    onUpdateShoe(
                        base.copy(
                            name = name,
                            startingKm = startingKm,
                            limitKm = limitKm,
                            retired = retired,
                        ),
                    )
                }
                shoeDialogOpen = false
            },
            onDelete = editingShoe?.let { shoe ->
                {
                    shoeDialogOpen = false
                    shoeToDelete = shoe
                }
            },
        )
    }

    shoeToDelete?.let { shoe ->
        AlertDialog(
            onDismissRequest = { shoeToDelete = null },
            shape = RoundedCornerShape(RutaRadii.xl),
            containerColor = tokens.surface,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = {
                Text(
                    text = stringResource(R.string.settings_shoe_delete_title, shoe.name),
                    style = RutaType.heading,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_shoe_delete_body),
                    style = RutaType.small,
                    color = tokens.muted,
                )
            },
            confirmButton = {
                RutaTextAction(
                    text = stringResource(R.string.settings_shoe_delete_confirm),
                    onClick = {
                        onRemoveShoe(shoe.id)
                        shoeToDelete = null
                    },
                    color = tokens.coralText,
                )
            },
            dismissButton = {
                RutaTextAction(
                    text = stringResource(R.string.common_cancel),
                    onClick = { shoeToDelete = null },
                    color = tokens.muted,
                )
            },
        )
    }
}

private const val MILES_PER_KM = 0.621371

private fun parseDistanceKm(text: String, factor: Double): Double? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return 0.0
    val value = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
    if (!value.isFinite() || value < 0.0) return null
    return (value / factor).coerceIn(0.0, 100_000.0)
}

private fun formatDistanceInput(displayValue: Double): String {
    val format = NumberFormat.getInstance(Locale.ROOT).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
        isGroupingUsed = false
    }
    return format.format(displayValue.coerceAtLeast(0.0))
}

@Composable
private fun ShoeEditDialog(
    original: Shoe?,
    useKm: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double, Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val tokens = RutaThemeTokens.extended
    val haptics = rememberRutaHaptics()
    val unit = if (useKm) "km" else "mi"
    val factor = if (useKm) 1.0 else MILES_PER_KM
    var name by remember(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var startingText by remember(original?.id) {
        mutableStateOf(formatDistanceInput((original?.startingKm ?: 0.0) * factor))
    }
    var limitText by remember(original?.id) {
        mutableStateOf(formatDistanceInput((original?.limitKm ?: 800.0) * factor))
    }
    var retired by remember(original?.id) { mutableStateOf(original?.retired ?: false) }
    var showError by remember(original?.id) { mutableStateOf(false) }
    val startingKm = parseDistanceKm(startingText, factor)
    val limitKm = parseDistanceKm(limitText, factor)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(RutaRadii.xl),
        containerColor = tokens.surface,
        titleContentColor = tokens.ink,
        textContentColor = tokens.ink,
        title = {
            Text(
                text = stringResource(
                    if (original == null) R.string.settings_shoe_add
                    else R.string.settings_shoe_edit,
                ),
                style = RutaType.heading,
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(80)
                        showError = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.settings_shoe_name),
                            style = RutaType.small,
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.settings_shoe_name_placeholder),
                            style = RutaType.small,
                        )
                    },
                    textStyle = RutaType.body.copy(color = tokens.ink),
                    singleLine = true,
                    shape = RoundedCornerShape(RutaRadii.sm),
                    colors = aiFieldColors(tokens),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = startingText,
                    onValueChange = {
                        startingText = it.take(12)
                        showError = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.settings_shoe_starting, unit),
                            style = RutaType.small,
                        )
                    },
                    textStyle = RutaType.body.copy(color = tokens.ink),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(RutaRadii.sm),
                    colors = aiFieldColors(tokens),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = limitText,
                    onValueChange = {
                        limitText = it.take(12)
                        showError = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.settings_shoe_limit, unit),
                            style = RutaType.small,
                        )
                    },
                    supportingText = {
                        Text(
                            text = stringResource(R.string.settings_shoe_limit_hint),
                            style = RutaType.small,
                        )
                    },
                    textStyle = RutaType.body.copy(color = tokens.ink),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(RutaRadii.sm),
                    colors = aiFieldColors(tokens),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (original != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_shoe_retired_toggle),
                            style = RutaType.body.copy(fontWeight = FontWeight.Medium),
                            color = tokens.ink,
                            modifier = Modifier.weight(1f),
                        )
                        RutaV5Switch(
                            checked = retired,
                            onCheckedChange = { retired = it },
                            contentDescription = stringResource(R.string.settings_shoe_retired_toggle),
                        )
                    }
                }
                if (showError) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_shoe_invalid),
                        style = RutaType.small.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.coralText,
                    )
                }
                if (onDelete != null) {
                    Spacer(Modifier.height(8.dp))
                    RutaTextAction(
                        text = stringResource(R.string.settings_shoe_delete),
                        onClick = {
                            haptics(RutaHaptic.Light)
                            onDelete()
                        },
                        color = tokens.coralText,
                    )
                }
            }
        },
        confirmButton = {
            RutaTextAction(
                text = stringResource(R.string.settings_shoe_save),
                onClick = {
                    if (name.isNotBlank() && startingKm != null && limitKm != null) {
                        haptics(RutaHaptic.Light)
                        onSave(name.trim(), startingKm, limitKm, retired)
                    } else {
                        showError = true
                    }
                },
                color = tokens.ink,
            )
        },
        dismissButton = {
            RutaTextAction(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
                color = tokens.muted,
            )
        },
    )
}

@Composable
private fun ShoeRow(
    summary: ShoeSummary,
    unit: String,
    formatDistance: (Double) -> String,
    dividerAbove: Boolean,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val showIcon = fontScale < 1.8f
    val pressedTint = if (tokens.isDark) 0.06f else 0.045f
    val shoe = summary.shoe
    val usageText = if (summary.limitKm > 0.0) {
        stringResource(
            R.string.settings_shoe_usage,
            "${formatDistance(summary.totalKm)} $unit",
            "${formatDistance(summary.limitKm)} $unit",
            summary.runCount,
        )
    } else {
        stringResource(
            R.string.settings_shoe_usage_no_limit,
            "${formatDistance(summary.totalKm)} $unit",
            summary.runCount,
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (dividerAbove) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (showIcon) 56.dp else 0.dp)
                    .height(1.dp)
                    .background(tokens.line),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .rutaPressable(tintAlpha = pressedTint, onClick = onClick)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shoe.name,
                        style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = usageText,
                        style = RutaType.small,
                        color = tokens.muted,
                    )
                }
                if (shoe.retired || summary.isOverLimit) {
                    Spacer(Modifier.width(8.dp))
                    val badgeShape = RoundedCornerShape(RutaRadii.sm)
                    val badgeText = if (shoe.retired) {
                        stringResource(R.string.settings_shoe_retired)
                    } else {
                        stringResource(R.string.gear_over_limit)
                    }
                    Text(
                        text = badgeText.uppercase(LocalConfiguration.current.locales[0]),
                        style = RutaType.label,
                        color = if (shoe.retired) tokens.muted else tokens.coralText,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(badgeShape)
                            .background(if (shoe.retired) tokens.surface2 else tokens.coralSoft)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (summary.limitKm > 0.0) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(tokens.line),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(summary.fraction.coerceIn(0f, 1f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    summary.isOverLimit -> tokens.coral
                                    shoe.retired -> tokens.muted
                                    else -> tokens.ink
                                },
                            ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (summary.isOverLimit) {
                        stringResource(R.string.gear_over_limit)
                    } else {
                        stringResource(
                            R.string.settings_shoe_remaining,
                            "${formatDistance(summary.remainingKm)} $unit",
                        )
                    },
                    style = RutaType.small,
                    color = if (summary.isOverLimit) tokens.coralText else tokens.muted,
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    val tokens = RutaThemeTokens.extended
    RutaLabel(
        text = text,
        color = tokens.muted,
        modifier = Modifier.padding(start = 28.dp, end = 24.dp, top = 22.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    RutaCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Column { content() }
    }
}

@Composable
private fun UnitChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.sm)
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .width(48.dp)
            .clip(shape)
            .background(if (selected) tokens.ink else tokens.surface)
            .border(1.dp, if (selected) tokens.ink else tokens.lineStrong, shape)
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = if (selected) tokens.paper else tokens.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun StepButton(
    icon: RutaIconKey,
    description: String,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val shape = RoundedCornerShape(RutaRadii.md)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(shape)
            .background(tokens.surface)
            .border(1.dp, tokens.lineStrong, shape)
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        RutaIcon(
            key = icon,
            contentDescription = null,
            size = 20.dp,
            tint = tokens.ink,
        )
    }
}

@Composable
private fun ProfileStepper(
    label: String,
    decreaseDescription: String,
    increaseDescription: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    val fontScale = LocalDensity.current.fontScale
    val valueSize = minOf(14f * fontScale, 17f) / fontScale
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = RutaType.body.copy(fontWeight = FontWeight.Medium),
            color = tokens.ink,
            modifier = Modifier.weight(1f),
        )
        StepButton(icon = RutaIconKey.Minus, description = decreaseDescription, onClick = onMinus)
        Text(
            text = value,
            fontFamily = com.omersusin.ruta.ui.theme.JetBrainsMono,
            fontWeight = FontWeight.SemiBold,
            fontSize = valueSize.sp,
            lineHeight = (valueSize + 4f).sp,
            color = tokens.ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 78.dp).padding(horizontal = 4.dp),
        )
        StepButton(icon = RutaIconKey.Plus, description = increaseDescription, onClick = onPlus)
    }
}

@Composable
private fun InlineTextAction(
    text: String,
    onClick: () -> Unit,
) {
    val tokens = RutaThemeTokens.extended
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(RutaRadii.sm))
            .rutaPressable(tintAlpha = if (tokens.isDark) 0.06f else 0.045f, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = RutaType.body.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun aiFieldColors(
    tokens: com.omersusin.ruta.ui.theme.RutaExtendedColors,
) = OutlinedTextFieldDefaults.colors(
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
    focusedPlaceholderColor = tokens.muted,
    unfocusedPlaceholderColor = tokens.muted,
    disabledPlaceholderColor = tokens.muted,
    errorPlaceholderColor = tokens.coralText,
    focusedContainerColor = tokens.surface,
    unfocusedContainerColor = tokens.surface,
    disabledContainerColor = tokens.surface,
    errorContainerColor = tokens.surface,
)

@Preview(showBackground = true)
@Composable
private fun SettingsContentPreview() {
    RutaTheme {
        SettingsContent(
            settings = RutaSettings(heightCm = 178, weightKg = 76f),
            onBackClick = {},
            onGoalChange = {},
            onUseKmChange = {},
            onStrideChange = {},
            onTrackingChange = {},
            onHeightChange = {},
            onWeightChange = {},
            onAutoPauseChange = {},
            onVoiceCuesChange = {},
            onSmartDetectChange = {},
            onShowMarkerControlsChange = {},
            onShowNowPlayingChange = {},
            nowPlayingAccessGranted = true,
            onNowPlayingAccessClick = {},
            stepSensorAvailable = true,
            activityGranted = true,
            lastRawSensorValue = 12345L,
            locationGranted = true,
            onRequestLocationClick = {},
            onOpenSystemSettingsClick = {},
        )
    }
}
