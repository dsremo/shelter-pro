package com.shelterpro.receiver

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.shelterpro.MainActivity
import com.shelterpro.ShelterApplication
import com.shelterpro.adb.AdbClient
import com.shelterpro.admin.ShelterManager

class AdbCheckWorker(private val ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        val manager = ShelterManager(ctx)
        if (manager.isDeviceOwner) {
            runCatching { WorkManager.getInstance(ctx).cancelUniqueWork("adb-check-periodic") }
            return Result.success()
        }
        val portOpen = runCatching { AdbClient(ctx).isPortOpen }.getOrElse { false }
        if (portOpen) {
            runCatching { WorkManager.getInstance(ctx).cancelUniqueWork("adb-check-periodic") }
            return Result.success()
        }
        showSetupNotification()
        return Result.success()
    }

    private fun showSetupNotification() {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openApp = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(ctx, ShelterApplication.CHANNEL_ADB_SETUP)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("ShelterPro: ADB setup needed")
            .setContentText("Connect USB and run  adb tcpip 5555  — takes 30 seconds.")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("After reboot, ADB TCP mode must be re-enabled once.\n\nConnect USB → run:  adb tcpip 5555\n\nThen open ShelterPro and tap Refresh."))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        nm.notify(NOTIF_ID, notif)
    }

    companion object {
        private const val NOTIF_ID = 1001
    }
}
