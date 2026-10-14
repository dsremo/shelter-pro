package com.shelterpro.dsremo

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Periodically runs DsremoCloudCommon.headlessBackup() so app prefs survive an uninstall.
 *
 * Without this, the only path to backup was DsremoCloudCommon.backupClicked() which fires only
 * when the user taps a "Backup" button in Settings — meaning prefs go stale the moment the user
 * forgets to tap it. The user expectation is "backup just works", so this worker is essential.
 *
 * Cadence: every 24 hours, network-required, retries on failure (max 3 attempts via WorkManager
 * default backoff).
 *
 * To enable in an app, call DsremoAutoBackupWorker.schedule(context) from your Application.onCreate().
 */
class DsremoAutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val result = runCatching { DsremoCloudCommon.headlessBackup(applicationContext) }
        return if (result.isSuccess) {
            Log.i("DsremoAutoBackup", "ran: ${result.getOrNull()}")
            Result.success()
        } else {
            Log.w("DsremoAutoBackup", "failed; will retry on next periodic tick", result.exceptionOrNull())
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NAME = "dsremo-auto-backup-daily"

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<DsremoAutoBackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    androidx.work.Constraints.Builder()
                        .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        /** Optional: cancel scheduled backups (e.g. user disables sync). */
        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
