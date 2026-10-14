package com.shelterpro

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import com.shelterpro.admin.DsremoCliAuth
import com.shelterpro.admin.ShelterManager

class ShelterApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        DsremoCliAuth.ensureTokenExists(this)
        createNotificationChannels()
        runSelfHealOffThread()
        // Schedule daily auto-backup of shared_prefs to dsremo cloud. Without this
        // backups only happened when the user manually tapped "Backup" in Settings,
        // leaving prefs stale for weeks. Worker is no-op if not signed in.
        com.shelterpro.dsremo.DsremoAutoBackupWorker.schedule(this)
        // Weekly re-apply of Settings.Secure.limit_ad_tracking = 1.
        // No-op if WRITE_SECURE_SETTINGS wasn't granted via adb; the worker just
        // posts a low-priority reminder notification in that case.
        com.shelterpro.dsremo.AdIdGuardWorker.enqueueWeekly(this)
    }

    private fun runSelfHealOffThread() {
        if (selfHealAlreadyRanInProcess) return
        selfHealAlreadyRanInProcess = true

        val prefs = getSharedPreferences(SELF_HEAL_PREFS, Context.MODE_PRIVATE)
        val lastRunMs = runCatching { prefs.getLong(KEY_LAST_SELF_HEAL_MS, 0L) }.getOrElse { 0L }
        val now = System.currentTimeMillis()
        if (now - lastRunMs < SELF_HEAL_MIN_INTERVAL_MS) {
            return
        }

        val thread = HandlerThread("shelter-selfheal").apply { start() }
        Handler(thread.looper).post {
            runCatching {
                val manager = ShelterManager(this@ShelterApplication)
                if (!manager.isDeviceOwner && !manager.isAdbReady) return@runCatching
                manager.selfHealProtectedPackages()
                prefs.edit().putLong(KEY_LAST_SELF_HEAL_MS, System.currentTimeMillis()).apply()
            }
            thread.quitSafely()
        }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AUTOFREEZE,
                getString(R.string.channel_autofreeze_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.channel_autofreeze_desc)
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
                enableVibration(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setSound(null, null as AudioAttributes?)
                }
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_VPN, "Network Block", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ADB_SETUP, "ShelterPro Setup", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "ADB setup reminders" }
        )
    }

    companion object {
        const val CHANNEL_AUTOFREEZE = "autofreeze"
        const val CHANNEL_VPN = "vpn_block"
        const val CHANNEL_ADB_SETUP = "shelter_adb_setup"

        private const val SELF_HEAL_PREFS = "shelter_self_heal"
        private const val KEY_LAST_SELF_HEAL_MS = "last_self_heal_ms"
        private const val SELF_HEAL_MIN_INTERVAL_MS = 60L * 60L * 1000L

        @Volatile
        private var selfHealAlreadyRanInProcess: Boolean = false
    }
}
