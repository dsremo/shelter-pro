package com.shelterpro.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        // Check ADB port 60 s after boot — system needs time to settle.
        // Unique-work + KEEP ensures repeat BOOT_COMPLETED broadcasts don't stack duplicates.
        val req = OneTimeWorkRequestBuilder<AdbCheckWorker>()
            .setInitialDelay(60, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "adb-check-post-boot",
            ExistingWorkPolicy.KEEP,
            req
        )
    }
}
