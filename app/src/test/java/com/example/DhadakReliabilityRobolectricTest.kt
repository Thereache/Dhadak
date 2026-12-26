package com.example

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupFileEntry
import com.example.data.backup.SafBackupWriter
import com.example.data.db.ActiveSessionEntity
import com.example.data.db.ActiveTrackPointEntity
import com.example.data.db.DhadakDatabase
import com.example.data.map.MapStyle
import com.example.data.prefs.BackupSchedule
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UnitSystem
import com.example.data.repository.DhadakRepository
import com.example.domain.model.GearCategory
import com.example.domain.model.SimplePoint
import com.example.domain.model.SportType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DhadakReliabilityRobolectricTest {

    private lateinit var context: Context
    private val createdDbNames = mutableListOf<String>()
    private val openedDbs = mutableListOf<DhadakDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        openedDbs.forEach { runCatching { it.close() } }
        openedDbs.clear()
        createdDbNames.forEach { name -> runCatching { context.deleteDatabase(name) } }
        createdDbNames.clear()
    }

    private fun newInMemoryDb(): DhadakDatabase {
        return Room.inMemoryDatabaseBuilder(context, DhadakDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { openedDbs += it }
    }

    private fun loadSchemaJson(version: Int): JSONObject {
        val candidates = listOf(
            File("schemas/com.example.data.db.DhadakDatabase/$version.json"),
            File("app/schemas/com.example.data.db.DhadakDatabase/$version.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not find exported Room schema v$version in ${candidates.map { it.path }}")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun createV1Database(dbName: String) {
        val schema = loadSchemaJson(1).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        val setupQueries = schema.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            val createSql = entity.getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = entity.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    val idxSql = indices.getJSONObject(j)
                                        .getString("createSql")
                                        .replace("\${TABLE_NAME}", tableName)
                                    db.execSQL(idxSql)
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val v1Db = helper.writableDatabase
        v1Db.insert(
            "gear_items",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 7L)
                put("name", "Pegasus 41")
                put("brandModel", "Nike")
                put("categoryCode", GearCategory.SHOES.code)
                put("initialDistanceMeters", 50_000.0)
                put("accumulatedDistanceMeters", 5_000.0)
                put("maxDistanceMeters", 600_000.0)
                put("isDefaultForSport", 1)
                put("isRetired", 0)
                put("notes", "")
                put("createdAtMs", 1_700_000_000_000L)
            }
        )
        v1Db.insert(
            "activities",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 11L)
                put("title", "Legacy V1 Run")
                put("notes", "Must survive migration")
                put("sportCode", "RUN")
                put("startTimeMs", 1_700_000_000_000L)
                put("endTimeMs", 1_700_001_800_000L)
                put("elapsedMillis", 1_800_000L)
                put("movingMillis", 1_750_000L)
                put("distanceMeters", 5_000.0)
                put("elevationGainMeters", 35.0)
                put("elevationLossMeters", 32.0)
                put("avgSpeedMps", 2.86)
                put("maxSpeedMps", 3.9)
                put("calories", 340)
                put("effortRating", 6)
                put("gearId", 7L)
                put("source", "RECORDED")
                put("previewPathEncoded", "")
                put("prCount", 0)
            }
        )
        v1Db.insert(
            "track_points",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("activityId", 11L)
                put("seqIndex", 0)
                put("latitude", 23.0225)
                put("longitude", 72.5714)
                put("elevation", 53.0)
                put("timestampMs", 1_700_000_000_000L)
                put("accuracy", 4.5f)
                put("speedMps", 2.9)
                put("isPausedSegment", 0)
            }
        )
        v1Db.insert(
            "saved_routes",
            SQLiteDatabase.CONFLICT_ABORT,
            ContentValues().apply {
                put("id", 3L)
                put("name", "Riverfront Loop")
                put("description", "Saved in v1")
                put("sportCode", "RUN")
                put("distanceMeters", 5_000.0)
                put("elevationGainMeters", 20.0)
                put("pointsJson", "[]")
                put("createdAtMs", 1_700_000_000_000L)
            }
        )
        helper.close()
    }

    @Test
    fun migration1To2_preservesExistingDataAndEnablesActiveSessions() = runBlocking {
        val dbName = "migration_test_${UUID.randomUUID()}.db"
        createdDbNames += dbName
        createV1Database(dbName)

        // Room validates every table, column, FK, and index against compiled v2 on open after MIGRATION_1_2.
        val migratedDb = Room.databaseBuilder(context, DhadakDatabase::class.java, dbName)
            .addMigrations(DhadakDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
            .also { openedDbs += it }

        val activity = migratedDb.activityDao().getById(11L)
        assertNotNull(activity)
        assertEquals("Legacy V1 Run", activity!!.title)
        assertEquals(7L, activity.gearId)

        val points = migratedDb.activityDao().getTrackPoints(11L)
        assertEquals(1, points.size)
        assertEquals(23.0225, points.first().latitude, 1e-6)

        val route = migratedDb.routeDao().getById(3L)
        assertNotNull(route)
        assertEquals("Riverfront Loop", route!!.name)

        val gear = migratedDb.gearDao().getById(7L)
        assertNotNull(gear)
        assertEquals("Pegasus 41", gear!!.name)

        // Verify the newly created v2 tables and cascading FK delete work.
        val sessionDao = migratedDb.activeSessionDao()
        sessionDao.upsertSession(
            ActiveSessionEntity(
                id = 1L,
                sportCode = SportType.RUN.code,
                gearId = 7L,
                followRouteId = 3L,
                followRouteName = "Riverfront Loop",
                startTimeMs = 1_700_100_000_000L,
                lastUpdatedAtMs = 1_700_100_060_000L,
                elapsedMillis = 60_000L,
                movingMillis = 55_000L,
                autoBreakMillis = 5_000L,
                breakCount = 1,
                distanceMeters = 250.0,
                elevationGainMeters = 4.0,
                elevationLossMeters = 1.0,
                maxSpeedMps = 4.2,
                statusCode = "RECORDING"
            )
        )
        sessionDao.insertPoints(
            listOf(
                ActiveTrackPointEntity(
                    sessionId = 1L,
                    seqIndex = 0,
                    latitude = 23.0225,
                    longitude = 72.5714,
                    elevation = 53.0,
                    timestampMs = 1_700_100_000_000L,
                    accuracy = 4f,
                    speedMps = 3.0,
                    isPausedSegment = false
                )
            )
        )
        assertEquals(1, sessionDao.getPoints(1L).size)

        sessionDao.deleteAll()
        assertNull(sessionDao.getSession())
        assertTrue(sessionDao.getPoints(1L).isEmpty())
    }

    @Test
    fun crashRecovery_persistsBatchesRecoversActivityAndClearsActiveSession() = runBlocking {
        val db = newInMemoryDb()
        val prefs = PreferencesRepository(context)
        val repo = DhadakRepository(db, prefs)

        repo.saveGear(
            name = "Tempo Next",
            brandModel = "Nike",
            category = GearCategory.SHOES,
            initialDistanceMeters = 10_000.0,
            maxDistanceMeters = 500_000.0,
            isDefault = true,
            isRetired = false,
            notes = ""
        )
        val gearId = repo.gearItems.first().first().id

        val startMs = 1_700_200_000_000L
        val initialSession = ActiveSessionEntity(
            id = 1L,
            sportCode = SportType.RUN.code,
            gearId = gearId,
            followRouteId = null,
            followRouteName = null,
            startTimeMs = startMs,
            lastUpdatedAtMs = startMs,
            elapsedMillis = 0L,
            movingMillis = 0L,
            autoBreakMillis = 0L,
            breakCount = 0,
            distanceMeters = 0.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 0.0,
            maxSpeedMps = 0.0,
            statusCode = "RECORDING"
        )
        repo.startNewActiveSession(initialSession)

        // Simulate two periodic flush batches before an unexpected process kill.
        val batch1 = (0..2).map { i ->
            ActiveTrackPointEntity(
                sessionId = 1L,
                seqIndex = i,
                latitude = 23.0200 + i * 0.001,
                longitude = 72.5700,
                elevation = 50.0 + i,
                timestampMs = startMs + i * 30_000L,
                accuracy = 5f,
                speedMps = 3.5,
                isPausedSegment = false
            )
        }
        repo.saveActiveSessionBatch(
            initialSession.copy(
                lastUpdatedAtMs = startMs + 60_000L,
                elapsedMillis = 60_000L,
                movingMillis = 60_000L,
                distanceMeters = 222.0,
                elevationGainMeters = 2.0,
                maxSpeedMps = 3.8
            ),
            batch1
        )

        val batch2 = (3..5).map { i ->
            ActiveTrackPointEntity(
                sessionId = 1L,
                seqIndex = i,
                latitude = 23.0200 + i * 0.001,
                longitude = 72.5700,
                elevation = 50.0 + i,
                timestampMs = startMs + i * 30_000L,
                accuracy = 4.5f,
                speedMps = 3.7,
                isPausedSegment = false
            )
        }
        repo.saveActiveSessionBatch(
            initialSession.copy(
                lastUpdatedAtMs = startMs + 150_000L,
                elapsedMillis = 150_000L,
                movingMillis = 140_000L,
                distanceMeters = 555.0,
                elevationGainMeters = 5.0,
                elevationLossMeters = 1.0,
                maxSpeedMps = 4.1
            ),
            batch2
        )

        val recoverable = repo.getRecoverableWorkout()
        assertNotNull(recoverable)
        assertEquals(6, recoverable!!.points.size)
        assertEquals(555.0, recoverable.session.distanceMeters, 1e-6)
        assertEquals(startMs, recoverable.points.first().timestampMs)
        assertEquals(startMs + 150_000L, recoverable.points.last().timestampMs)

        val recoveredId = repo.recoverWorkout(recoverable)
        val savedActivity = repo.getActivityById(recoveredId)
        assertNotNull(savedActivity)
        assertEquals("RECOVERED", savedActivity!!.source)
        assertEquals("Recovered Run", savedActivity.title)
        assertEquals(555.0, savedActivity.distanceMeters, 1e-6)
        assertEquals(gearId, savedActivity.gearId)

        val savedPoints = repo.getTrackPoints(recoveredId)
        assertEquals(6, savedPoints.size)
        assertEquals((0..5).toList(), savedPoints.map { it.seqIndex })

        val updatedGear = db.gearDao().getById(gearId)
        assertEquals(555.0, updatedGear!!.accumulatedDistanceMeters, 1e-6)

        // Recovery must clear the active session so the prompt does not reappear.
        assertNull(repo.getRecoverableWorkout())
    }

    @Test
    fun crashRecovery_discardClearsSessionAndCascadesPoints() = runBlocking {
        val db = newInMemoryDb()
        val repo = DhadakRepository(db, PreferencesRepository(context))

        repo.startNewActiveSession(
            ActiveSessionEntity(
                id = 1L,
                sportCode = SportType.WALK.code,
                gearId = null,
                followRouteId = null,
                followRouteName = null,
                startTimeMs = 1_700_300_000_000L,
                lastUpdatedAtMs = 1_700_300_030_000L,
                elapsedMillis = 30_000L,
                movingMillis = 30_000L,
                autoBreakMillis = 0L,
                breakCount = 0,
                distanceMeters = 50.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 0.0,
                maxSpeedMps = 1.6,
                statusCode = "PAUSED"
            )
        )
        db.activeSessionDao().insertPoints(
            listOf(
                ActiveTrackPointEntity(
                    sessionId = 1L,
                    seqIndex = 0,
                    latitude = 23.01,
                    longitude = 72.55,
                    elevation = 45.0,
                    timestampMs = 1_700_300_000_000L,
                    accuracy = 6f,
                    speedMps = 1.5,
                    isPausedSegment = false
                )
            )
        )

        assertNotNull(repo.getRecoverableWorkout())
        repo.clearActiveSession()
        assertNull(repo.getRecoverableWorkout())
        assertTrue(db.activeSessionDao().getPoints(1L).isEmpty())
    }

    @Test
    fun backupThenRestore_roundTripsEntitiesAndPreservesLocalBackupFolderSettings() = runBlocking {
        val db = newInMemoryDb()
        val prefs = PreferencesRepository(context)
        val repo = DhadakRepository(db, prefs)

        prefs.updateAthleteName("Aarav")
        prefs.updateThemeMode(ThemeMode.DARK)
        prefs.updateUnitSystem(UnitSystem.IMPERIAL)
        prefs.updateMapStyle(MapStyle.BRIGHT)
        prefs.updateBodyWeight(68.5)
        prefs.updateBackupFolder("content://com.android.externalstorage.documents/tree/primary%3ABackups", "Backups")
        prefs.updateBackupSchedule(BackupSchedule.WEEKLY)

        repo.saveGear(
            name = "Endorphin Speed",
            brandModel = "Saucony",
            category = GearCategory.SHOES,
            initialDistanceMeters = 20_000.0,
            maxDistanceMeters = 650_000.0,
            isDefault = true,
            isRetired = false,
            notes = "Tempo shoes"
        )
        val gearId = repo.gearItems.first().first().id

        val startMs = 1_700_400_000_000L
        val points = (0..14).map { i ->
            SimplePoint(
                latitude = 23.0200 + i * 0.0009, // ~100m apart -> ~1.4km total -> generates 1km split
                longitude = 72.5700,
                elevation = 50.0 + i * 0.5,
                timestampMs = startMs + i * 30_000L,
                accuracy = 4.0f,
                speedMps = 3.33
            )
        }
        val actId = repo.saveRecordedActivity(
            title = "Evening Tempo",
            notes = "Strong finish",
            sport = SportType.RUN,
            startTimeMs = startMs,
            endTimeMs = points.last().timestampMs,
            elapsedMillis = points.last().timestampMs - startMs,
            movingMillis = points.last().timestampMs - startMs,
            distanceMeters = 1_400.0,
            elevationGainMeters = 7.0,
            elevationLossMeters = 0.0,
            avgSpeedMps = 3.33,
            maxSpeedMps = 4.1,
            effortRating = 8,
            gearId = gearId,
            points = points
        )
        val savedActivity = repo.getActivityById(actId)!!
        val originalSplitCount = db.activityDao().getAllSplits().size
        assertTrue(originalSplitCount >= 1)

        repo.saveActivityAsRoute(savedActivity)
        val segId = repo.createSegmentFromActivity("Canal Sprint", savedActivity, 0.1f, 0.7f)
        assertNotNull(segId)

        val backupJson = repo.createFullBackupJson()

        // Wipe DB and change preferences to verify restore brings everything back.
        db.activityDao().deleteAll()
        db.routeDao().deleteAll()
        db.segmentDao().deleteAllSegments()
        db.personalRecordDao().deleteAll()
        db.gearDao().deleteAll()
        prefs.updateAthleteName("Temp User")
        prefs.updateThemeMode(ThemeMode.LIGHT)
        prefs.updateUnitSystem(UnitSystem.METRIC)
        prefs.updateMapStyle(MapStyle.AUTO)
        prefs.updateBodyWeight(80.0)

        assertTrue(repo.activities.first().isEmpty())

        val restoreResult = repo.restoreFullBackupJson(backupJson)
        assertTrue(restoreResult.isSuccess)
        assertEquals(1, restoreResult.getOrNull())

        val restoredActivities = repo.activities.first()
        assertEquals(1, restoredActivities.size)
        val restoredAct = restoredActivities.first()
        assertEquals("Evening Tempo", restoredAct.title)
        assertEquals(1_400.0, restoredAct.distanceMeters, 1e-6)
        assertEquals(gearId, restoredAct.gearId)

        assertEquals(points.size, repo.getTrackPoints(restoredAct.id).size)
        assertEquals(originalSplitCount, db.activityDao().getAllSplits().size)
        assertEquals(1, repo.routes.first().size)
        assertEquals("Evening Tempo Route", repo.routes.first().first().name)
        assertEquals(1, repo.segments.first().size)
        assertEquals("Canal Sprint", repo.segments.first().first().name)
        assertTrue(repo.allSegmentEfforts.first().isNotEmpty())
        assertTrue(repo.personalRecords.first().isNotEmpty())

        val restoredGear = repo.gearItems.first().single()
        assertEquals("Endorphin Speed", restoredGear.name)
        assertEquals(1_400.0, restoredGear.accumulatedDistanceMeters, 1e-6)

        val restoredPrefs = prefs.preferences.first()
        assertEquals("Aarav", restoredPrefs.athleteName)
        assertEquals(ThemeMode.DARK, restoredPrefs.themeMode)
        assertEquals(UnitSystem.IMPERIAL, restoredPrefs.unitSystem)
        assertEquals(MapStyle.BRIGHT, restoredPrefs.mapStyle)
        assertEquals(68.5, restoredPrefs.bodyWeightKg, 1e-6)

        // Device-local scheduled backup settings must survive restore untouched.
        assertEquals(BackupSchedule.WEEKLY, restoredPrefs.backupSchedule)
        assertEquals("Backups", restoredPrefs.backupFolderLabel)
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3ABackups",
            restoredPrefs.backupFolderUri
        )
    }

    @Test
    fun safBackupPruning_keepsNewestFiveManagedFilesAndIgnoresOtherFiles() {
        val entries = listOf(
            BackupFileEntry("1", "dhadak_backup_20261201_010000.json", 1_000L),
            BackupFileEntry("2", "dhadak_backup_20261202_010000.json", 2_000L),
            BackupFileEntry("3", "dhadak_backup_20261203_010000.json", 3_000L),
            BackupFileEntry("4", "dhadak_backup_20261204_010000.json", 4_000L),
            BackupFileEntry("5", "dhadak_backup_20261205_010000.json", 5_000L),
            BackupFileEntry("6", "dhadak_backup_20261206_010000.json", 6_000L),
            BackupFileEntry("7", "dhadak_backup_20261207_010000.json", 7_000L),
            BackupFileEntry("8", "notes.txt", 500L),
            BackupFileEntry("9", "other_backup.json", 100L)
        )
        val toDelete = SafBackupWriter.selectBackupsToDelete(entries, maxKeep = 5)
        assertEquals(listOf("2", "1"), toDelete.map { it.documentId })
    }
}
