package com.shelterpro.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.shelterpro.MainActivity
import com.shelterpro.R
import com.shelterpro.ShelterApplication
import com.shelterpro.admin.ShelterManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Foreground service that auto-freezes all sheltered apps (and suspends any
 * live apps if configured) when the screen locks.
 */
class AutoFreezeService : LifecycleService() {

    private val shelterManager by lazy { ShelterManager(this) }

    private val screenLockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                Log.i(TAG, "Screen locked — sheltering all apps")
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { shelterManager.shelterAll() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildNotification())
        registerReceiver(screenLockReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        Log.i(TAG, "AutoFreezeService started")
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenLockReceiver) }
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val tap = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, ShelterApplication.CHANNEL_AUTOFREEZE)
            .setSmallIcon(R.drawable.ic_shelter_tile)
            .setContentTitle(getString(R.string.notification_autofreeze_title))
            .setContentText(getString(R.string.notification_autofreeze_text))
            .setContentIntent(tap)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 9001
        private const val TAG = "AutoFreezeService"

        fun start(ctx: Context) =
            ctx.startService(Intent(ctx, AutoFreezeService::class.java))

        fun stop(ctx: Context) =
            ctx.stopService(Intent(ctx, AutoFreezeService::class.java))
    }
}
