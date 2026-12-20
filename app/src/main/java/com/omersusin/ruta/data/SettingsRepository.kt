package com.omersusin.ruta.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

// Single DataStore instance per process (delegate must live at top level).
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ruta_settings",
)

/**
 * User settings with product defaults (goal 10.000, metric, 0,74 m stride).
 * Height/weight start unset (0) until the user enters them in Settings;
 * weight drives the kcal estimate, height drives the suggested stride.
 */
data class RutaSettings(
    val goalSteps: Int = 10_000,
    val useKm: Boolean = true,
    val strideMeters: Float = 0.74f,
    val trackingEnabled: Boolean = true,
    val heightCm: Int = 0,
    val weightKg: Float = 0f,
    /** Break time excluded from the workout clock (moving time shown). */
    val autoPauseEnabled: Boolean = true,
    /** Spoken pace/distance/break cues during workouts. */
    val voiceCuesEnabled: Boolean = false,
    /** Suggest recording when ambient steps look like a walk. */
    val smartWalkDetectEnabled: Boolean = false,
    /** Auto-start recording when smart detection fires (opt-in, off by
     *  default: GPS auto-start costs battery and must be chosen). */
    val autoRecordEnabled: Boolean = false,
    /** Minutes of sustained cadence before auto-record may fire (1/5/10). */
    val autoRecordDelayMinutes: Int = 1,
    /** Show manual marker + camera buttons on the live screen. */
    val showMarkerControls: Boolean = true,
    /** True once stride was entered, hand-set, or GPS-calibrated. */
    val strideCalibrated: Boolean = false,
    /** Home calibration banner was dismissed for good. */
    val calibrationBannerDismissed: Boolean = false,
    /** Show the now-playing pill on the live screen (needs notification access). */
    val showNowPlaying: Boolean = false,
    /** Opt-in hourly "you're behind" ping (Reddit: loved when optional, hated when forced). */
    val hourlyReminderEnabled: Boolean = false,
    /** Declared rest window (sick/break mode): epoch days, 0 = inactive. */
    val restStartEpochDay: Long = 0L,
    val restEndEpochDay: Long = 0L,
    /** BYOK AI insights (P5a): provider id + editable model name. */
    val aiProvider: String = "groq",
    val aiModel: String = "",
    /** API key ciphertext (Keystore AES-GCM via AiKeyStore); "" = no key. */
    val aiKeyCipher: String = "",
    val aiConsentAtMillis: Long = 0L,
    /** Provider the consent was given for (SEC-06). Empty = no valid consent. */
    val aiConsentProvider: String = "",
    /** Payload version the consent was given for (SEC-06). */
    val aiConsentPayloadVersion: Int = 0,
    val aiCacheText: String = "",
    val aiCacheHash: String = "",
    /** "system", "light" or "dark"; system follows the device setting. */
    val themeMode: String = "system",
    /** Weekly run distance goal in kilometres; 0 turns the goal off. */
    val weeklyGoalKm: Float = 20f,
    /** On-device shoe list used for mileage tracking (stored as JSON). */
    val shoes: List<Shoe> = emptyList(),
)

class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<RutaSettings> = dataStore.data
        .catch { exception ->
            // Corrupted/unavailable store must never break the app shell.
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            RutaSettings(
                goalSteps = prefs[Keys.GOAL_STEPS] ?: RutaSettings().goalSteps,
                useKm = prefs[Keys.USE_KM] ?: true,
                strideMeters = prefs[Keys.STRIDE_METERS] ?: RutaSettings().strideMeters,
                trackingEnabled = prefs[Keys.TRACKING_ENABLED] ?: true,
                heightCm = prefs[Keys.HEIGHT_CM] ?: 0,
                weightKg = prefs[Keys.WEIGHT_KG] ?: 0f,
                autoPauseEnabled = prefs[Keys.AUTO_PAUSE] ?: true,
                voiceCuesEnabled = prefs[Keys.VOICE_CUES] ?: false,
                smartWalkDetectEnabled = prefs[Keys.SMART_DETECT] ?: false,
                autoRecordEnabled = prefs[Keys.AUTO_RECORD] ?: false,
                autoRecordDelayMinutes = prefs[Keys.AUTO_RECORD_DELAY] ?: 1,
                showMarkerControls = prefs[Keys.SHOW_MARKERS] ?: true,
                strideCalibrated = prefs[Keys.STRIDE_CALIBRATED] ?: false,
                calibrationBannerDismissed = prefs[Keys.CALIBRATION_DISMISSED] ?: false,
                showNowPlaying = prefs[Keys.SHOW_NOW_PLAYING] ?: false,
                hourlyReminderEnabled = prefs[Keys.HOURLY_REMINDER] ?: false,
                restStartEpochDay = prefs[Keys.REST_START] ?: 0L,
                restEndEpochDay = prefs[Keys.REST_END] ?: 0L,
                aiProvider = prefs[Keys.AI_PROVIDER] ?: "groq",
                aiModel = prefs[Keys.AI_MODEL] ?: "",
                aiKeyCipher = prefs[Keys.AI_KEY_CIPHER] ?: "",
                aiConsentAtMillis = prefs[Keys.AI_CONSENT] ?: 0L,
                aiConsentProvider = prefs[Keys.AI_CONSENT_PROVIDER] ?: "",
                aiConsentPayloadVersion = prefs[Keys.AI_CONSENT_VERSION] ?: 0,
                aiCacheText = prefs[Keys.AI_CACHE_TEXT] ?: "",
                aiCacheHash = prefs[Keys.AI_CACHE_HASH] ?: "",
                themeMode = prefs[Keys.THEME_MODE] ?: "system",
                weeklyGoalKm = prefs[Keys.WEEKLY_GOAL_KM] ?: RutaSettings().weeklyGoalKm,
                shoes = ShoeCodec.decode(prefs[Keys.SHOES_JSON]),
            )
        }

    suspend fun setGoalSteps(goalSteps: Int) {
        dataStore.edit { it[Keys.GOAL_STEPS] = goalSteps.coerceIn(1_000, 30_000) }
    }

    suspend fun setUseKm(useKm: Boolean) {
        dataStore.edit { it[Keys.USE_KM] = useKm }
    }

    /** Any explicit stride (slider, height suggestion, GPS calibration) counts as entered. */
    suspend fun setStrideMeters(strideMeters: Float) {
        dataStore.edit {
            it[Keys.STRIDE_METERS] = strideMeters.coerceIn(0.50f, 1.10f)
            it[Keys.STRIDE_CALIBRATED] = true
        }
    }

    suspend fun setAutoPauseEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PAUSE] = enabled }
    }

    suspend fun setVoiceCuesEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.VOICE_CUES] = enabled }
    }

    suspend fun setSmartWalkDetectEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SMART_DETECT] = enabled }
    }

    suspend fun setAutoRecordEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_RECORD] = enabled }
    }

    suspend fun setAutoRecordDelayMinutes(minutes: Int) {
        val allowed = if (minutes in listOf(1, 5, 10)) minutes else 1
        dataStore.edit { it[Keys.AUTO_RECORD_DELAY] = allowed }
    }

    suspend fun setShowMarkerControls(shown: Boolean) {
        dataStore.edit { it[Keys.SHOW_MARKERS] = shown }
    }

    suspend fun setCalibrationBannerDismissed() {
        dataStore.edit { it[Keys.CALIBRATION_DISMISSED] = true }
    }

    suspend fun setShowNowPlaying(shown: Boolean) {
        dataStore.edit { it[Keys.SHOW_NOW_PLAYING] = shown }
    }

    suspend fun setHourlyReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HOURLY_REMINDER] = enabled }
    }

    /** Sick/break mode for a 7-day window starting today (free, unlike rivals). */
    suspend fun setRestMode(enabled: Boolean, todayEpochDay: Long) {
        dataStore.edit {
            if (enabled) {
                it[Keys.REST_START] = todayEpochDay
                it[Keys.REST_END] = todayEpochDay + 6
            } else {
                it[Keys.REST_START] = 0L
                it[Keys.REST_END] = 0L
            }
        }
    }

    suspend fun setAiConfig(provider: String, model: String, keyCipher: String) {
        dataStore.edit {
            // SEC-06: consent belongs to one provider. Saving a different
            // provider (different retention terms) invalidates it, so the
            // consent dialog must be shown again for the new provider.
            if (it[Keys.AI_PROVIDER] != provider) {
                it[Keys.AI_CONSENT] = 0L
                it[Keys.AI_CONSENT_PROVIDER] = ""
                it[Keys.AI_CONSENT_VERSION] = 0
            }
            it[Keys.AI_PROVIDER] = provider
            it[Keys.AI_MODEL] = model
            it[Keys.AI_KEY_CIPHER] = keyCipher
        }
    }

    suspend fun clearAiKey() {
        dataStore.edit {
            it[Keys.AI_KEY_CIPHER] = ""
            it[Keys.AI_CACHE_TEXT] = ""
            it[Keys.AI_CACHE_HASH] = ""
            // SEC-06: a fresh key (possibly for another provider or account)
            // must not inherit consent given for the old key.
            it[Keys.AI_CONSENT] = 0L
            it[Keys.AI_CONSENT_PROVIDER] = ""
            it[Keys.AI_CONSENT_VERSION] = 0
        }
    }

    suspend fun setAiConsent(provider: String, payloadVersion: Int, atMillis: Long) {
        dataStore.edit {
            it[Keys.AI_CONSENT] = atMillis
            it[Keys.AI_CONSENT_PROVIDER] = provider
            it[Keys.AI_CONSENT_VERSION] = payloadVersion
        }
    }

    suspend fun setAiCache(text: String, hash: String) {
        dataStore.edit {
            it[Keys.AI_CACHE_TEXT] = text
            it[Keys.AI_CACHE_HASH] = hash
        }
    }

    suspend fun setTrackingEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TRACKING_ENABLED] = enabled }
    }

    suspend fun setHeightCm(heightCm: Int) {
        dataStore.edit { it[Keys.HEIGHT_CM] = heightCm.coerceIn(0, 230) }
    }

    suspend fun setWeightKg(weightKg: Float) {
        dataStore.edit { it[Keys.WEIGHT_KG] = weightKg.coerceIn(0f, 300f) }
    }

    suspend fun setThemeMode(mode: String) {
        val allowed = if (mode in listOf("system", "light", "dark")) mode else "system"
        dataStore.edit { it[Keys.THEME_MODE] = allowed }
    }

    suspend fun setWeeklyGoalKm(goalKm: Float) {
        val clean = if (goalKm.isFinite()) goalKm.coerceIn(0f, 300f) else 0f
        dataStore.edit { it[Keys.WEEKLY_GOAL_KM] = clean }
    }

    /** Adds a shoe and returns it, or null when the name is blank. */
    suspend fun addShoe(
        name: String,
        startingKm: Double = 0.0,
        limitKm: Double = 800.0,
    ): Shoe? {
        val cleanName = name.trim().take(80)
        if (cleanName.isEmpty()) return null
        val shoe = Shoe(
            id = java.util.UUID.randomUUID().toString(),
            name = cleanName,
            startingKm = cleanKm(startingKm, 0.0),
            limitKm = cleanKm(limitKm, 800.0),
        )
        dataStore.edit { prefs ->
            val current = ShoeCodec.decode(prefs[Keys.SHOES_JSON])
            prefs[Keys.SHOES_JSON] = ShoeCodec.encode(current + shoe)
        }
        return shoe
    }

    /** Replaces an existing shoe with the same id, keeping list order. */
    suspend fun updateShoe(shoe: Shoe) {
        val cleanName = shoe.name.trim().take(80)
        if (cleanName.isEmpty()) return
        val clean = shoe.copy(
            name = cleanName,
            startingKm = cleanKm(shoe.startingKm, 0.0),
            limitKm = cleanKm(shoe.limitKm, 800.0),
        )
        dataStore.edit { prefs ->
            val current = ShoeCodec.decode(prefs[Keys.SHOES_JSON])
            prefs[Keys.SHOES_JSON] = ShoeCodec.encode(
                current.map { if (it.id == clean.id) clean else it },
            )
        }
    }

    suspend fun removeShoe(shoeId: String) {
        dataStore.edit { prefs ->
            val current = ShoeCodec.decode(prefs[Keys.SHOES_JSON])
            prefs[Keys.SHOES_JSON] = ShoeCodec.encode(current.filterNot { it.id == shoeId })
        }
    }

    private fun cleanKm(value: Double, fallback: Double): Double =
        if (value.isFinite()) value.coerceIn(0.0, 100_000.0) else fallback

    private object Keys {
        val GOAL_STEPS = intPreferencesKey("goal_steps")
        val USE_KM = booleanPreferencesKey("use_km")
        val STRIDE_METERS = floatPreferencesKey("stride_meters")
        val TRACKING_ENABLED = booleanPreferencesKey("tracking_enabled")
        val HEIGHT_CM = intPreferencesKey("height_cm")
        val WEIGHT_KG = floatPreferencesKey("weight_kg")
        val AUTO_PAUSE = booleanPreferencesKey("auto_pause_enabled")
        val VOICE_CUES = booleanPreferencesKey("voice_cues_enabled")
        val SMART_DETECT = booleanPreferencesKey("smart_walk_detect_enabled")
        val AUTO_RECORD = booleanPreferencesKey("auto_record_enabled")
        val AUTO_RECORD_DELAY = intPreferencesKey("auto_record_delay_minutes")
        val SHOW_MARKERS = booleanPreferencesKey("show_marker_controls")
        val STRIDE_CALIBRATED = booleanPreferencesKey("stride_calibrated")
        val CALIBRATION_DISMISSED = booleanPreferencesKey("calibration_banner_dismissed")
        val SHOW_NOW_PLAYING = booleanPreferencesKey("show_now_playing")
        val HOURLY_REMINDER = booleanPreferencesKey("hourly_reminder_enabled")
        val REST_START = longPreferencesKey("rest_start_epoch_day")
        val REST_END = longPreferencesKey("rest_end_epoch_day")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_KEY_CIPHER = stringPreferencesKey("ai_key_cipher")
        val AI_CONSENT = longPreferencesKey("ai_consent_at_millis")
        val AI_CONSENT_PROVIDER = stringPreferencesKey("ai_consent_provider")
        val AI_CONSENT_VERSION = intPreferencesKey("ai_consent_payload_version")
        val AI_CACHE_TEXT = stringPreferencesKey("ai_cache_text")
        val AI_CACHE_HASH = stringPreferencesKey("ai_cache_hash")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WEEKLY_GOAL_KM = floatPreferencesKey("weekly_goal_km")
        val SHOES_JSON = stringPreferencesKey("shoes_json")
    }
}
