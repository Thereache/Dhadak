package com.example.data.backup

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.DhadakApplication
import com.example.data.logging.LocalErrorLogger
import com.example.data.prefs.BackupSchedule
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.concurrent.TimeUnit

class ScheduledBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DhadakApplication ?: return Result.failure()
        val prefsRepo = app.container.preferencesRepository
        val repo = app.container.repository
        val prefs = prefsRepo.preferences.first()
        val isManualTrigger = inputData.getBoolean(KEY_MANUAL_TRIGGER, false)

        if (!isManualTrigger && prefs.backupSchedule == BackupSchedule.OFF) {
            return Result.success()
        }

        val folderUriString = prefs.backupFolderUri
        val now = System.currentTimeMillis()
        if (folderUriString.isNullOrBlank()) {
            prefsRepo.recordBackupResult(now, false, "No backup folder selected.")
            return Result.failure()
        }

        val folderUri = runCatching { Uri.parse(folderUriString) }.getOrNull()
        if (folderUri == null) {
            prefsRepo.recordBackupResult(now, false, "Saved backup folder is invalid.")
            return Result.failure()
        }

        val json = runCatching { repo.createFullBackupJson() }.getOrElse { err ->
            val msg = err.message?.takeIf { it.isNotBlank() } ?: "Could not export data."
            LocalErrorLogger.error("ScheduledBackup", "Export failed: $msg", err)
            prefsRepo.recordBackupResult(now, false, msg)
            return Result.failure()
        }

        val writeResult = SafBackupWriter.writeAndPrune(
            context = applicationContext,
            treeUri = folderUri,
            jsonContent = json,
            timestampMs = now
        )

        return writeResult.fold(
            onSuccess = { fileName ->
                prefsRepo.recordBackupResult(now, true, fileName)
                Result.success()
            },
            onFailure = { err ->
                val msg = err.message?.takeIf { it.isNotBlank() } ?: "Scheduled backup failed."
                LocalErrorLogger.error("ScheduledBackup", "Write failed: $msg", err)
                prefsRepo.recordBackupResult(now, false, msg)
                if (err is IOException && runAttemptCount < 2) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
        )
    }

    companion object {
        const val KEY_MANUAL_TRIGGER = "manual_trigger"
    }
}

object ScheduledBackupScheduler {
    const val UNIQUE_PERIODIC_WORK = "dhadak_scheduled_backup"
    const val UNIQUE_IMMEDIATE_WORK = "dhadak_immediate_backup"

    fun scheduleOrCancel(context: Context, schedule: BackupSchedule) {
        val wm = WorkManager.getInstance(context.applicationContext)
        when (schedule) {
            BackupSchedule.OFF -> wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            BackupSchedule.DAILY, BackupSchedule.WEEKLY -> {
                val intervalDays = if (schedule == BackupSchedule.DAILY) 1L else 7L
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<ScheduledBackupWorker>(intervalDays, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
        }
    }

    fun runNow(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val input = androidx.work.Data.Builder()
            .putBoolean(ScheduledBackupWorker.KEY_MANUAL_TRIGGER, true)
            .build()
        val request = OneTimeWorkRequestBuilder<ScheduledBackupWorker>()
            .setInputData(input)
            .build()
        wm.enqueueUniqueWork(UNIQUE_IMMEDIATE_WORK, ExistingWorkPolicy.REPLACE, request)
    }
}
