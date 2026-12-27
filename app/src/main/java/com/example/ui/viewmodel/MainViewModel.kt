package com.example.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.R
import com.example.data.db.ActivityEntity
import com.example.data.db.GearItemEntity
import com.example.data.db.LocalSegmentEntity
import com.example.data.db.OfflineMapRegionEntity
import com.example.data.db.PersonalRecordEntity
import com.example.data.db.SavedRouteEntity
import com.example.data.db.SegmentEffortEntity
import com.example.data.db.SplitEntity
import com.example.data.db.TrackPointEntity
import com.example.data.gpx.BackupManager
import com.example.data.gpx.GpxManager
import com.example.data.map.MapBoundingBox
import com.example.data.map.MapStyle
import com.example.data.map.TileDownloadProgress
import com.example.data.backup.SafBackupWriter
import com.example.data.backup.ScheduledBackupScheduler
import com.example.data.logging.LocalErrorLogger
import com.example.data.prefs.BackupSchedule
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.data.prefs.UserPreferences
import com.example.domain.model.GearCategory
import com.example.domain.model.LiveTrackingState
import com.example.domain.model.ProgressSnapshot
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import com.example.data.repository.RecoverableWorkout
import com.example.domain.util.GeoMath
import com.example.domain.util.WorkoutAnalyzer
import com.example.service.TrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SelectedFollowRoute(
    val id: Long,
    val name: String,
    val pointsJson: String,
    val points: List<SimplePoint>
)

sealed interface DataLoadState<out T> {
    data object Loading : DataLoadState<Nothing>
    data class Loaded<T>(val data: T) : DataLoadState<T>
}

class MainViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val prefsRepo = container.preferencesRepository
    private val mapManager = container.offlineMapManager

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val activitiesState: StateFlow<DataLoadState<List<ActivityEntity>>> = repo.activities
        .map<List<ActivityEntity>, DataLoadState<List<ActivityEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val activities: StateFlow<List<ActivityEntity>> = activitiesState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routesState: StateFlow<DataLoadState<List<SavedRouteEntity>>> = repo.routes
        .map<List<SavedRouteEntity>, DataLoadState<List<SavedRouteEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val routes: StateFlow<List<SavedRouteEntity>> = routesState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val segmentsState: StateFlow<DataLoadState<List<LocalSegmentEntity>>> = repo.segments
        .map<List<LocalSegmentEntity>, DataLoadState<List<LocalSegmentEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val segments: StateFlow<List<LocalSegmentEntity>> = segmentsState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSegmentEfforts: StateFlow<List<SegmentEffortEntity>> = repo.allSegmentEfforts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalRecordsState: StateFlow<DataLoadState<List<PersonalRecordEntity>>> = repo.personalRecords
        .map<List<PersonalRecordEntity>, DataLoadState<List<PersonalRecordEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val personalRecords: StateFlow<List<PersonalRecordEntity>> = personalRecordsState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gearItemsState: StateFlow<DataLoadState<List<GearItemEntity>>> = repo.gearItems
        .map<List<GearItemEntity>, DataLoadState<List<GearItemEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val gearItems: StateFlow<List<GearItemEntity>> = gearItemsState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offlineRegionsState: StateFlow<DataLoadState<List<OfflineMapRegionEntity>>> = repo.offlineRegions
        .map<List<OfflineMapRegionEntity>, DataLoadState<List<OfflineMapRegionEntity>>> { DataLoadState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DataLoadState.Loading)

    val offlineRegions: StateFlow<List<OfflineMapRegionEntity>> = offlineRegionsState
        .map { (it as? DataLoadState.Loaded)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val progressSnapshot: StateFlow<ProgressSnapshot> = repo.activities
        .map { WorkoutAnalyzer.computeProgressSnapshot(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProgressSnapshot())

    val liveTrackingState: StateFlow<LiveTrackingState> = TrackingService.trackingState

    val tileDownloadProgress: StateFlow<TileDownloadProgress> = mapManager.downloadProgress

    private val _selectedFollowRoute = MutableStateFlow<SelectedFollowRoute?>(null)
    val selectedFollowRoute: StateFlow<SelectedFollowRoute?> = _selectedFollowRoute.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _recoverableWorkout = MutableStateFlow<RecoverableWorkout?>(null)
    val recoverableWorkout: StateFlow<RecoverableWorkout?> = _recoverableWorkout.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    init {
        refreshCacheSize()
        checkForRecoverableWorkout()
    }

    private fun checkForRecoverableWorkout() {
        viewModelScope.launch {
            if (TrackingService.trackingState.value.status != com.example.domain.model.TrackingStatus.IDLE) return@launch
            val pending = repo.getRecoverableWorkout()
            if (pending != null && TrackingService.trackingState.value.status == com.example.domain.model.TrackingStatus.IDLE) {
                _recoverableWorkout.value = pending
            }
        }
    }

    fun recoverUnfinishedWorkout(onRecovered: (Long) -> Unit) {
        val target = _recoverableWorkout.value ?: return
        viewModelScope.launch {
            val savedId = TrackingService.clearPersistedSessionSafely {
                repo.recoverWorkout(target)
            }
            _recoverableWorkout.value = null
            emitMessage("Workout recovered.")
            onRecovered(savedId)
        }
    }

    fun discardUnfinishedWorkout() {
        _recoverableWorkout.value = null
        viewModelScope.launch {
            TrackingService.clearPersistedSessionSafely {
                repo.clearActiveSession()
            }
            emitMessage("Unfinished workout discarded.")
        }
    }

    fun emitMessage(message: String) {
        _uiMessages.tryEmit(message)
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = mapManager.getCacheSizeBytes()
        }
    }

    fun selectFollowRoute(route: SavedRouteEntity?) {
        if (route == null) {
            _selectedFollowRoute.value = null
            return
        }
        viewModelScope.launch {
            val pts = withContext(Dispatchers.Default) { GeoMath.jsonToPoints(route.pointsJson) }
            _selectedFollowRoute.value = SelectedFollowRoute(
                id = route.id,
                name = route.name,
                pointsJson = route.pointsJson,
                points = pts
            )
        }
    }

    fun clearFollowRoute() {
        _selectedFollowRoute.value = null
    }

    fun observeActivity(id: Long) = repo.observeActivity(id)
    fun observeActivityState(id: Long) = repo.observeActivity(id)
        .map<ActivityEntity?, DataLoadState<ActivityEntity?>> { DataLoadState.Loaded(it) }
    fun observeTrackPoints(id: Long) = repo.observeTrackPoints(id)
    fun observeSplits(id: Long) = repo.observeSplits(id)
    fun observeEffortsForActivity(id: Long) = repo.observeSegmentEffortsForActivity(id)
    fun observeEffortsForSegment(id: Long) = repo.observeEffortsForSegment(id)

    fun finishAndSaveWorkout(
        context: Context,
        title: String,
        notes: String,
        effortRating: Int,
        gearId: Long?,
        onSaved: (Long) -> Unit
    ) {
        val snapshot = liveTrackingState.value
        TrackingService.stop(context)
        viewModelScope.launch {
            if (snapshot.trackPoints.size < 2 && snapshot.distanceMeters < 10.0) {
                TrackingService.clearPersistedSessionSafely { repo.clearActiveSession() }
                TrackingService.resetState()
                emitMessage("Workout too short to save.")
                return@launch
            }
            val now = System.currentTimeMillis()
            val id = repo.saveRecordedActivity(
                title = title,
                notes = notes,
                sport = snapshot.sport,
                startTimeMs = if (snapshot.startTimeMs > 0L) snapshot.startTimeMs else now - snapshot.elapsedMillis,
                endTimeMs = now,
                elapsedMillis = snapshot.elapsedMillis.coerceAtLeast(1000L),
                movingMillis = snapshot.movingMillis.coerceAtLeast(1000L),
                distanceMeters = snapshot.distanceMeters,
                elevationGainMeters = snapshot.elevationGainMeters,
                elevationLossMeters = snapshot.elevationLossMeters,
                avgSpeedMps = snapshot.averageSpeedMps,
                maxSpeedMps = snapshot.maxSpeedMps,
                effortRating = effortRating,
                gearId = gearId ?: snapshot.gearId,
                points = snapshot.trackPoints.ifEmpty {
                    listOfNotNull(snapshot.lastPoint)
                }
            )
            TrackingService.clearPersistedSessionSafely { repo.clearActiveSession() }
            TrackingService.resetState()
            clearFollowRoute()
            emitMessage("Workout saved offline.")
            onSaved(id)
        }
    }

    fun discardWorkout(context: Context) {
        TrackingService.stop(context)
        TrackingService.resetState()
        viewModelScope.launch {
            TrackingService.clearPersistedSessionSafely { repo.clearActiveSession() }
        }
        emitMessage("Workout discarded.")
    }

    fun updateActivity(activity: ActivityEntity) {
        viewModelScope.launch {
            repo.updateActivity(activity)
            emitMessage("Activity updated.")
        }
    }

    fun deleteActivity(id: Long, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repo.deleteActivity(id)
            emitMessage("Activity deleted.")
            onDeleted()
        }
    }

    fun saveActivityAsRoute(activity: ActivityEntity) {
        viewModelScope.launch {
            repo.saveActivityAsRoute(activity)
            emitMessage("Saved to Routes.")
        }
    }

    fun deleteRoute(route: SavedRouteEntity) {
        viewModelScope.launch {
            if (_selectedFollowRoute.value?.id == route.id) clearFollowRoute()
            repo.deleteRoute(route)
            emitMessage("Route removed.")
        }
    }

    fun createSegmentFromActivity(
        name: String,
        activity: ActivityEntity,
        startFraction: Float,
        endFraction: Float
    ) {
        viewModelScope.launch {
            val id = repo.createSegmentFromActivity(name, activity, startFraction, endFraction)
            if (id != null) {
                emitMessage("Segment \"$name\" created & matched.")
            } else {
                emitMessage("Select a longer slice (at least 100 m).")
            }
        }
    }

    fun deleteSegment(segment: LocalSegmentEntity) {
        viewModelScope.launch {
            repo.deleteSegment(segment)
            emitMessage("Segment deleted.")
        }
    }

    fun saveGear(
        id: Long = 0L,
        name: String,
        brandModel: String,
        category: GearCategory,
        initialDistanceMeters: Double,
        maxDistanceMeters: Double,
        isDefault: Boolean,
        isRetired: Boolean,
        notes: String
    ) {
        viewModelScope.launch {
            repo.saveGear(
                id = id,
                name = name,
                brandModel = brandModel,
                category = category,
                initialDistanceMeters = initialDistanceMeters,
                maxDistanceMeters = maxDistanceMeters,
                isDefault = isDefault,
                isRetired = isRetired,
                notes = notes
            )
            emitMessage(if (id == 0L) "Gear added." else "Gear updated.")
        }
    }

    fun deleteGear(gear: GearItemEntity) {
        viewModelScope.launch {
            repo.deleteGear(gear)
            emitMessage("Gear deleted.")
        }
    }

    fun downloadOfflineRegion(name: String, box: MapBoundingBox, minZoom: Int, maxZoom: Int, isDark: Boolean = false) {
        viewModelScope.launch {
            val result = mapManager.downloadRegion(name, box, minZoom, maxZoom, mapStyle = preferences.value.mapStyle, isDark = isDark)
            result.onSuccess { region ->
                repo.saveOfflineRegion(region)
                refreshCacheSize()
                emitMessage("Downloaded offline area: ${region.name}")
            }.onFailure { err ->
                emitMessage(err.message ?: "Offline download failed.")
            }
        }
    }

    fun cancelOfflineDownload() {
        mapManager.cancelDownload()
        emitMessage("Download cancelled.")
    }

    fun dismissOfflineDownloadError() {
        mapManager.clearDownloadError()
    }

    fun deleteOfflineRegion(region: OfflineMapRegionEntity) {
        viewModelScope.launch {
            mapManager.deleteNativeRegion(region)
            repo.deleteOfflineRegion(region.id)
            refreshCacheSize()
            emitMessage("Offline region and cached tiles removed.")
        }
    }

    fun clearTileCache() {
        viewModelScope.launch {
            mapManager.clearTileCache()
            refreshCacheSize()
            emitMessage("Offline map tile cache cleared.")
        }
    }

    fun importGpxUri(context: Context, uri: Uri, saveAsRouteOnly: Boolean, onDone: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        GpxManager.parse(stream)
                    }
                }.onFailure { err ->
                    LocalErrorLogger.warn("GpxImport", "Failed to read GPX input", err)
                }.getOrNull()
            }
            if (parsed == null) {
                emitMessage("Could not read GPX track.")
                onDone(null)
                return@launch
            }
            val id = if (saveAsRouteOnly) {
                repo.saveImportedGpxAsRoute(parsed).also {
                    emitMessage("Imported route: ${parsed.name}")
                }
            } else {
                repo.saveImportedGpxAsActivity(parsed).also {
                    emitMessage("Imported workout: ${parsed.name}")
                }
            }
            onDone(id)
        }
    }

    fun exportActivityGpx(context: Context, activityId: Long, uri: Uri) {
        viewModelScope.launch {
            val xml = repo.exportActivityGpx(activityId)
            if (xml == null) {
                emitMessage("Activity not found.")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(xml.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            emitMessage(if (ok) "GPX exported successfully." else "Failed to export GPX.")
        }
    }

    fun exportRouteGpx(context: Context, route: SavedRouteEntity, uri: Uri) {
        viewModelScope.launch {
            val xml = repo.exportRouteGpx(route)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(xml.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            emitMessage(if (ok) "Route GPX exported." else "Failed to export route GPX.")
        }
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val json = repo.createFullBackupJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.onFailure { err ->
                    LocalErrorLogger.error("BackupExport", "Manual backup write failed", err)
                }.getOrDefault(false)
            }
            if (ok) {
                prefsRepo.recordSuccessfulBackup(System.currentTimeMillis())
            }
            emitMessage(if (ok) "Offline backup saved." else "Could not write backup file.")
        }
    }

    fun restoreBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val json = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        BackupManager.readBoundedUtf8(input)
                    }
                }.onFailure { err ->
                    LocalErrorLogger.error("BackupRestore", "Failed to read backup file", err)
                }.getOrNull()
            }
            if (json.isNullOrBlank()) {
                emitMessage("Could not read backup file (or file exceeds size limit).")
                return@launch
            }
            repo.restoreFullBackupJson(json)
                .onSuccess { count ->
                    emitMessage(
                        context.resources.getQuantityString(
                            R.plurals.restored_activities_message,
                            count,
                            count
                        )
                    )
                }
                .onFailure { err ->
                    LocalErrorLogger.error("BackupRestore", "Restore failed: ${err.message}", err)
                    emitMessage(err.message ?: "Restore failed.")
                }
        }
    }

    // Preferences setters
    fun setAthleteName(name: String) = viewModelScope.launch { prefsRepo.updateAthleteName(name) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.updateThemeMode(mode) }
    fun setUnitSystem(system: UnitSystem) = viewModelScope.launch { prefsRepo.updateUnitSystem(system) }
    fun setAutoPause(enabled: Boolean, speedMps: Double? = null) = viewModelScope.launch {
        prefsRepo.updateAutoPause(enabled, speedMps)
    }
    fun setVoiceCues(enabled: Boolean, intervalKm: Double? = null) = viewModelScope.launch {
        prefsRepo.updateVoiceCues(enabled, intervalKm)
    }
    fun setBandAlerts(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateBandAlerts(enabled) }
    fun setOffRouteAlerts(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateOffRouteAlerts(enabled) }
    fun setShowOnLockScreen(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateShowOnLockScreen(enabled) }
    fun setMinGpsAccuracy(meters: Float) = viewModelScope.launch { prefsRepo.updateMinGpsAccuracy(meters) }
    fun setWeeklyGoals(distanceKm: Double, timeMinutes: Double) = viewModelScope.launch {
        prefsRepo.updateWeeklyGoals(distanceKm, timeMinutes)
        emitMessage("Weekly goals updated.")
    }
    fun setDefaultSport(sport: SportType) = viewModelScope.launch { prefsRepo.updateDefaultSport(sport.code) }
    fun setBodyWeight(weightKg: Double) = viewModelScope.launch { prefsRepo.updateBodyWeight(weightKg) }
    fun setMapStyle(style: MapStyle) = viewModelScope.launch {
        prefsRepo.updateMapStyle(style)
        emitMessage("Map style: ${style.label}")
    }

    fun setBackupFolder(context: Context, uri: Uri) = viewModelScope.launch {
        val resolver = context.contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val persisted = runCatching {
            resolver.takePersistableUriPermission(uri, flags)
            true
        }.getOrDefault(false)
        if (!persisted) {
            emitMessage("Could not save folder permission. Please pick another folder.")
            return@launch
        }

        val previousUriStr = preferences.value.backupFolderUri
        if (!previousUriStr.isNullOrBlank() && previousUriStr != uri.toString()) {
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(previousUriStr), flags) }
        }

        val label = SafBackupWriter.extractFolderLabel(uri)
        prefsRepo.updateBackupFolder(uri.toString(), label)
        emitMessage("Backup folder set to $label.")
        val currentSchedule = preferences.value.backupSchedule
        if (currentSchedule != BackupSchedule.OFF) {
            ScheduledBackupScheduler.scheduleOrCancel(context, currentSchedule)
        }
    }

    fun setBackupSchedule(context: Context, schedule: BackupSchedule) = viewModelScope.launch {
        if (schedule != BackupSchedule.OFF && preferences.value.backupFolderUri.isNullOrBlank()) {
            emitMessage("Choose a backup folder first.")
            return@launch
        }
        prefsRepo.updateBackupSchedule(schedule)
        ScheduledBackupScheduler.scheduleOrCancel(context, schedule)
        emitMessage(
            when (schedule) {
                BackupSchedule.OFF -> "Scheduled backups turned off."
                BackupSchedule.DAILY -> "Daily backups enabled (keeps last 5)."
                BackupSchedule.WEEKLY -> "Weekly backups enabled (keeps last 5)."
            }
        )
    }

    fun runScheduledBackupNow(context: Context) {
        if (preferences.value.backupFolderUri.isNullOrBlank()) {
            emitMessage("Choose a backup folder first.")
            return
        }
        ScheduledBackupScheduler.runNow(context)
        emitMessage("Running backup in background…")
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
