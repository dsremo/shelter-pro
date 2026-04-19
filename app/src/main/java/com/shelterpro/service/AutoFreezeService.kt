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
import com.shelterpro.admin.WorkProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Foreground service that listens for screen-lock events and auto-freezes
 * all work-profile apps when the screen locks (if enabled in Settings).
 */
class AutoFreezeService : LifecycleService() {

    private val workProfileManager by lazy { WorkProfileManager(this) }

    private val screenLockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                Log.i(TAG, "Screen locked — auto-freezing work profile")
                lifecycleScope.launch(Dispatchers.IO) {
                    workProfileManager.connectToWorkProfile { service ->
                        runCatching { service?.freezeAll() }
                    }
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
        val tapIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, ShelterApplication.CHANNEL_AUTOFREEZE)
            .setSmallIcon(R.drawable.ic_shelter_tile)
            .setContentTitle(getString(R.string.notification_autofreeze_title))
            .setContentText(getString(R.string.notification_autofreeze_text))
            .setContentIntent(tapIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 9001
        private const val TAG = "AutoFreezeService"

        fun start(context: Context) =
            context.startService(Intent(context, AutoFreezeService::class.java))

        fun stop(context: Context) =
            context.stopService(Intent(context, AutoFreezeService::class.java))
    }
}
