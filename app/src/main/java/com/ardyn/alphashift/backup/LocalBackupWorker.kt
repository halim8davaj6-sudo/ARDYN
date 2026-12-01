package com.ardyn.alphashift.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class LocalBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        BackupManager.createLocalBackup(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}

object BackupScheduler {
    private const val PERIODIC_NAME = "alpha_shift_daily_local_backup"
    private const val CHANGE_NAME = "alpha_shift_backup_after_data_change"

    fun ensureScheduled(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()
        val request = PeriodicWorkRequestBuilder<LocalBackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
        requestNow(context)
    }

    fun requestNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<LocalBackupWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            CHANGE_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
