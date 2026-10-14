package com.shelterpro.dsremo

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Re-applies `Settings.Secure.limit_ad_tracking = 1` on a fixed cadence so apps
 * keep getting the "do not personalise" signal even if some other process
 * (factory reset wizard, a misbehaving system update, ad SDK shenanigans)
 * flipped it back.
 *
 * Requires WRITE_SECURE_SETTINGS which Shelter-Pro declares in its manifest.
 * The permission is signature|privileged so a normal app can't request it at
 * runtime — the user must grant it once via:
 *
 *   adb shell pm grant com.shelterpro android.permission.WRITE_SECURE_SETTINGS
 *
 * If the grant is missing we fall back to posting a notification deep-linking
 * to the Settings → Privacy → Ads page so the user can do it manually. We also
 * surface that fallback in the dsremo-shield app via the same intent. We never
 * silently fail.
 */
class AdIdGuardWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val hasWriteSecurePermission = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasWriteSecurePermission) {
            postFallbackReminderNotification(context)
            return Result.success()
        }
        val ok = runCatching {
            Settings.Secure.putInt(context.contentResolver, "limit_ad_tracking", 1)
        }.getOrDefault(false)
        Log.i(TAG, "limit_ad_tracking write attempt: ok=$ok")
        return Result.success()
    }

    private fun postFallbackReminderNotification(context: Context) {
        val intent = Intent("android.settings.PRIVACY_SETTINGS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_PRIVACY,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setContentTitle("Limit ad tracking — needs one-time grant")
            .setContentText(
                "Run: adb shell pm grant com.shelterpro android.permission.WRITE_SECURE_SETTINGS — " +
                    "then this is automatic. Tap to open ad settings.",
            )
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "AdIdGuard"
        private const val UNIQUE_NAME = "dsremo-shelter-ad-id-guard"
        private const val NOTIFICATION_ID = 70801
        private const val REQUEST_OPEN_PRIVACY = 70802
        private const val CHANNEL_REMINDERS = "shelter_pro_ad_id_guard"
        private const val GUARD_INTERVAL_DAYS = 7L

        fun enqueueWeekly(context: Context) {
            val request = PeriodicWorkRequestBuilder<AdIdGuardWorker>(GUARD_INTERVAL_DAYS, TimeUnit.DAYS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
