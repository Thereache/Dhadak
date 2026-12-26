package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.map.MapStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dhadak_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class UnitSystem(val label: String, val distanceUnit: String, val speedUnit: String, val elevationUnit: String) {
    METRIC("Metric (km)", "km", "km/h", "m"),
    IMPERIAL("Imperial (mi)", "mi", "mph", "ft")
}

enum class BackupSchedule(val label: String) {
    OFF("Off"),
    DAILY("Daily"),
    WEEKLY("Weekly");

    companion object {
        fun fromName(name: String?): BackupSchedule =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

data class UserPreferences(
    val athleteName: String = "Athlete",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val autoPauseEnabled: Boolean = true,
    val autoPauseSpeedMps: Double = 0.6,
    val voiceCuesEnabled: Boolean = true,
    val voiceCueIntervalKm: Double = 1.0,
    val bandAlertsEnabled: Boolean = true,
    val offRouteAlertsEnabled: Boolean = true,
    val showOnLockScreenEnabled: Boolean = false,
    val minGpsAccuracyMeters: Float = 25f,
    val weeklyDistanceGoalKm: Double = 25.0,
    val weeklyTimeGoalMinutes: Double = 180.0,
    val defaultSport: String = "RUN",
    val bodyWeightKg: Double = 70.0,
    val mapStyle: MapStyle = MapStyle.AUTO,
    val backupSchedule: BackupSchedule = BackupSchedule.OFF,
    val backupFolderUri: String? = null,
    val backupFolderLabel: String? = null,
    val lastBackupAtMs: Long = 0L,
    val lastBackupSucceeded: Boolean? = null,
    val lastBackupMessage: String = "",
    val lastSuccessfulBackupAtMs: Long = 0L
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val ATHLETE_NAME = stringPreferencesKey("athlete_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val AUTO_PAUSE_ENABLED = booleanPreferencesKey("auto_pause_enabled")
        val AUTO_PAUSE_SPEED_MPS = doublePreferencesKey("auto_pause_speed_mps")
        val VOICE_CUES_ENABLED = booleanPreferencesKey("voice_cues_enabled")
        val VOICE_CUE_INTERVAL_KM = doublePreferencesKey("voice_cue_interval_km")
        val BAND_ALERTS_ENABLED = booleanPreferencesKey("band_alerts_enabled")
        val OFF_ROUTE_ALERTS_ENABLED = booleanPreferencesKey("off_route_alerts_enabled")
        val SHOW_ON_LOCK_SCREEN_ENABLED = booleanPreferencesKey("show_on_lock_screen_enabled")
        val MIN_GPS_ACCURACY = floatPreferencesKey("min_gps_accuracy")
        val WEEKLY_DISTANCE_GOAL_KM = doublePreferencesKey("weekly_distance_goal_km")
        val WEEKLY_TIME_GOAL_MIN = doublePreferencesKey("weekly_time_goal_min")
        val DEFAULT_SPORT = stringPreferencesKey("default_sport")
        val BODY_WEIGHT_KG = doublePreferencesKey("body_weight_kg")
        val MAP_STYLE = stringPreferencesKey("map_style")
        val BACKUP_SCHEDULE = stringPreferencesKey("backup_schedule")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val BACKUP_FOLDER_LABEL = stringPreferencesKey("backup_folder_label")
        val LAST_BACKUP_AT_MS = longPreferencesKey("last_backup_at_ms")
        val LAST_BACKUP_SUCCEEDED = booleanPreferencesKey("last_backup_succeeded")
        val LAST_BACKUP_MESSAGE = stringPreferencesKey("last_backup_message")
        val LAST_SUCCESSFUL_BACKUP_AT_MS = longPreferencesKey("last_successful_backup_at_ms")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            athleteName = prefs[Keys.ATHLETE_NAME] ?: "Athlete",
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name) }
                .getOrDefault(ThemeMode.SYSTEM),
            unitSystem = runCatching { UnitSystem.valueOf(prefs[Keys.UNIT_SYSTEM] ?: UnitSystem.METRIC.name) }
                .getOrDefault(UnitSystem.METRIC),
            autoPauseEnabled = prefs[Keys.AUTO_PAUSE_ENABLED] ?: true,
            autoPauseSpeedMps = prefs[Keys.AUTO_PAUSE_SPEED_MPS] ?: 0.6,
            voiceCuesEnabled = prefs[Keys.VOICE_CUES_ENABLED] ?: true,
            voiceCueIntervalKm = prefs[Keys.VOICE_CUE_INTERVAL_KM] ?: 1.0,
            bandAlertsEnabled = prefs[Keys.BAND_ALERTS_ENABLED] ?: true,
            offRouteAlertsEnabled = prefs[Keys.OFF_ROUTE_ALERTS_ENABLED] ?: true,
            showOnLockScreenEnabled = prefs[Keys.SHOW_ON_LOCK_SCREEN_ENABLED] ?: false,
            minGpsAccuracyMeters = prefs[Keys.MIN_GPS_ACCURACY] ?: 25f,
            weeklyDistanceGoalKm = prefs[Keys.WEEKLY_DISTANCE_GOAL_KM] ?: 25.0,
            weeklyTimeGoalMinutes = prefs[Keys.WEEKLY_TIME_GOAL_MIN] ?: 180.0,
            defaultSport = prefs[Keys.DEFAULT_SPORT] ?: "RUN",
            bodyWeightKg = prefs[Keys.BODY_WEIGHT_KG] ?: 70.0,
            mapStyle = MapStyle.fromName(prefs[Keys.MAP_STYLE]),
            backupSchedule = BackupSchedule.fromName(prefs[Keys.BACKUP_SCHEDULE]),
            backupFolderUri = prefs[Keys.BACKUP_FOLDER_URI]?.takeIf { it.isNotBlank() },
            backupFolderLabel = prefs[Keys.BACKUP_FOLDER_LABEL]?.takeIf { it.isNotBlank() },
            lastBackupAtMs = prefs[Keys.LAST_BACKUP_AT_MS] ?: 0L,
            lastBackupSucceeded = prefs[Keys.LAST_BACKUP_SUCCEEDED],
            lastBackupMessage = prefs[Keys.LAST_BACKUP_MESSAGE].orEmpty(),
            lastSuccessfulBackupAtMs = prefs[Keys.LAST_SUCCESSFUL_BACKUP_AT_MS]
                ?: if (prefs[Keys.LAST_BACKUP_SUCCEEDED] == true) (prefs[Keys.LAST_BACKUP_AT_MS] ?: 0L) else 0L
        )
    }

    suspend fun updateAthleteName(name: String) {
        context.dataStore.edit { it[Keys.ATHLETE_NAME] = name.trim().ifEmpty { "Athlete" } }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateUnitSystem(system: UnitSystem) {
        context.dataStore.edit { it[Keys.UNIT_SYSTEM] = system.name }
    }

    suspend fun updateAutoPause(enabled: Boolean, speedMps: Double? = null) {
        context.dataStore.edit {
            it[Keys.AUTO_PAUSE_ENABLED] = enabled
            if (speedMps != null) it[Keys.AUTO_PAUSE_SPEED_MPS] = speedMps.coerceIn(0.2, 2.5)
        }
    }

    suspend fun updateVoiceCues(enabled: Boolean, intervalKm: Double? = null) {
        context.dataStore.edit {
            it[Keys.VOICE_CUES_ENABLED] = enabled
            if (intervalKm != null) it[Keys.VOICE_CUE_INTERVAL_KM] = intervalKm.coerceIn(0.25, 10.0)
        }
    }

    suspend fun updateBandAlerts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BAND_ALERTS_ENABLED] = enabled }
    }

    suspend fun updateOffRouteAlerts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OFF_ROUTE_ALERTS_ENABLED] = enabled }
    }

    suspend fun updateShowOnLockScreen(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_ON_LOCK_SCREEN_ENABLED] = enabled }
    }

    suspend fun updateMinGpsAccuracy(meters: Float) {
        context.dataStore.edit { it[Keys.MIN_GPS_ACCURACY] = meters.coerceIn(5f, 100f) }
    }

    suspend fun updateWeeklyGoals(distanceKm: Double, timeMinutes: Double) {
        context.dataStore.edit {
            it[Keys.WEEKLY_DISTANCE_GOAL_KM] = distanceKm.coerceAtLeast(1.0)
            it[Keys.WEEKLY_TIME_GOAL_MIN] = timeMinutes.coerceAtLeast(15.0)
        }
    }

    suspend fun updateDefaultSport(sport: String) {
        context.dataStore.edit { it[Keys.DEFAULT_SPORT] = sport }
    }

    suspend fun updateBodyWeight(weightKg: Double) {
        context.dataStore.edit { it[Keys.BODY_WEIGHT_KG] = weightKg.coerceIn(25.0, 250.0) }
    }

    suspend fun updateMapStyle(style: MapStyle) {
        context.dataStore.edit { it[Keys.MAP_STYLE] = style.name }
    }

    suspend fun updateBackupSchedule(schedule: BackupSchedule) {
        context.dataStore.edit { it[Keys.BACKUP_SCHEDULE] = schedule.name }
    }

    suspend fun updateBackupFolder(uri: String?, label: String?) {
        context.dataStore.edit {
            if (uri.isNullOrBlank()) {
                it.remove(Keys.BACKUP_FOLDER_URI)
                it.remove(Keys.BACKUP_FOLDER_LABEL)
            } else {
                it[Keys.BACKUP_FOLDER_URI] = uri
                if (!label.isNullOrBlank()) it[Keys.BACKUP_FOLDER_LABEL] = label else it.remove(Keys.BACKUP_FOLDER_LABEL)
            }
        }
    }

    suspend fun recordBackupResult(timestampMs: Long, succeeded: Boolean, message: String) {
        context.dataStore.edit {
            it[Keys.LAST_BACKUP_AT_MS] = timestampMs
            it[Keys.LAST_BACKUP_SUCCEEDED] = succeeded
            it[Keys.LAST_BACKUP_MESSAGE] = message.take(240)
            if (succeeded) {
                it[Keys.LAST_SUCCESSFUL_BACKUP_AT_MS] = timestampMs
            }
        }
    }

    suspend fun recordSuccessfulBackup(timestampMs: Long) {
        context.dataStore.edit {
            it[Keys.LAST_SUCCESSFUL_BACKUP_AT_MS] = timestampMs
        }
    }

    suspend fun restoreAll(prefs: UserPreferences) {
        context.dataStore.edit {
            it[Keys.ATHLETE_NAME] = prefs.athleteName
            it[Keys.THEME_MODE] = prefs.themeMode.name
            it[Keys.UNIT_SYSTEM] = prefs.unitSystem.name
            it[Keys.AUTO_PAUSE_ENABLED] = prefs.autoPauseEnabled
            it[Keys.AUTO_PAUSE_SPEED_MPS] = prefs.autoPauseSpeedMps
            it[Keys.VOICE_CUES_ENABLED] = prefs.voiceCuesEnabled
            it[Keys.VOICE_CUE_INTERVAL_KM] = prefs.voiceCueIntervalKm
            it[Keys.BAND_ALERTS_ENABLED] = prefs.bandAlertsEnabled
            it[Keys.OFF_ROUTE_ALERTS_ENABLED] = prefs.offRouteAlertsEnabled
            it[Keys.SHOW_ON_LOCK_SCREEN_ENABLED] = prefs.showOnLockScreenEnabled
            it[Keys.MIN_GPS_ACCURACY] = prefs.minGpsAccuracyMeters
            it[Keys.WEEKLY_DISTANCE_GOAL_KM] = prefs.weeklyDistanceGoalKm
            it[Keys.WEEKLY_TIME_GOAL_MIN] = prefs.weeklyTimeGoalMinutes
            it[Keys.DEFAULT_SPORT] = prefs.defaultSport
            it[Keys.BODY_WEIGHT_KG] = prefs.bodyWeightKg
            it[Keys.MAP_STYLE] = prefs.mapStyle.name
        }
    }
}
