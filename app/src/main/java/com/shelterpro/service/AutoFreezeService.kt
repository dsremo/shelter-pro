package com.shelterpro.service

import android.app.Notification
import android.app.PendingIntent
import android.os.Build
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
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.util.ForegroundApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Foreground service driving auto-freeze / auto-thaw.
 *
 * ## Behavior
 * - **SCREEN_OFF**: schedules a delayed freeze (delay = `autoFreezeDelaySec`).
 *   If the screen wakes within the window, the job is cancelled — quick
 *   glances never trigger a freeze. If the delay expires, freeze runs.
 * - **SCREEN_ON / USER_PRESENT**: cancels any pending freeze, and if the
 *   `thawOnScreenOn` pref is set + there are apps to thaw, restores them.
 *
 * ## Foreground-app exemption
 * When `exemptCurrentAppOnLock` is on, the app that was in the foreground
 * at SCREEN_OFF time is added to THIS run's exception set (not persisted).
 * So the app you were just using survives the freeze.
 */
class AutoFreezeService : LifecycleService() {

    private val shelterManager by lazy { ShelterManager(this) }

    /** Pending delayed-freeze job, cancelled if the screen wakes in time. */
    @Volatile private var pendingFreezeJob: Job? = null

    private val screenLockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null) return
            val action = intent?.action ?: return

            // ── Screen wake: cancel pending freeze + (optionally) thaw ───────────
            if (action == Intent.ACTION_SCREEN_ON || action == Intent.ACTION_USER_PRESENT) {
                // First: cancel any pending delayed-freeze that hadn't fired yet.
                pendingFreezeJob?.let { job ->
                    if (job.isActive) {
                        Log.i(TAG, "Screen woke inside delay window — cancelling pending freeze")
                        job.cancel()
                    }
                }
                pendingFreezeJob = null

                // Then: thaw any apps the previous freeze set aside for us.
                lifecycleScope.launch(Dispatchers.IO) {
                    val prefs = ShelterPrefs(context)
                    val thaw = runCatching { prefs.thawOnScreenOn.first() }
                        .getOrElse { false }
                    if (!thaw) return@launch
                    val toThaw = runCatching { prefs.lastAutoFrozenSet.first() }
                        .getOrElse { emptySet() }
                    if (toThaw.isEmpty()) {
                        Log.i(TAG, "Screen on — no auto-frozen apps to thaw")
                        return@launch
                    }
                    Log.i(TAG, "Screen on — thawing ${toThaw.size} auto-frozen apps")
                    runCatching { shelterManager.unshelterBatch(toThaw) }
                        .onFailure { Log.e(TAG, "Batch unshelter failed: $it") }
                    runCatching { prefs.setLastAutoFrozenSet(emptySet()) }
                }
                return
            }

            // ── Screen off: schedule delayed freeze ─────────────────────────────
            if (action == Intent.ACTION_SCREEN_OFF) {
                // Atomic swap: cancel prior job first, then assign new one.
                // Serialized against the SCREEN_ON path because both run on the
                // main thread (BroadcastReceiver.onReceive).
                val prior = pendingFreezeJob
                pendingFreezeJob = null
                prior?.cancel()
                pendingFreezeJob = lifecycleScope.launch(Dispatchers.IO) {
                    val prefs = ShelterPrefs(context)
                    val enabled = runCatching { prefs.autoFreezeOnLock.first() }
                        .getOrElse { false }
                    if (!enabled) {
                        Log.i(TAG, "Screen locked, but auto-freeze pref is OFF — skipping")
                        return@launch
                    }
                    // Capture the foreground app BEFORE we sleep — the OS may
                    // have moved on by the time the delay elapses.
                    val exemptForegroundPkg = run {
                        val useExempt = runCatching { prefs.exemptCurrentAppOnLock.first() }
                            .getOrElse { true }
                        if (!useExempt) null
                        else runCatching { ForegroundApp.lastForegroundPackage(context) }
                            .getOrNull()
                    }
                    if (exemptForegroundPkg != null) {
                        Log.i(TAG, "Foreground app at lock: $exemptForegroundPkg — will exempt")
                    }

                    val delaySec = runCatching { prefs.autoFreezeDelaySec.first() }
                        .getOrElse { 30 }
                    if (delaySec > 0) {
                        Log.i(TAG, "Screen off — waiting ${delaySec}s before freezing")
                        delay(delaySec * 1000L)
                    }

                    // Re-check the auto-freeze pref right before firing. The
                    // user may have disabled it during the delay window.
                    val stillEnabled = runCatching { prefs.autoFreezeOnLock.first() }
                        .getOrElse { false }
                    if (!stillEnabled) {
                        Log.i(TAG, "Auto-freeze disabled during delay — skipping")
                        return@launch
                    }

                    doFreeze(context, exemptForegroundPkg)
                }
            }
        }
    }

    /** Runs the actual freeze. Safe to cancel at any coroutine suspension point. */
    private suspend fun doFreeze(context: Context, exemptForegroundPkg: String?) {
        val prefs = ShelterPrefs(context)
        val perms = buildList {
            if (prefs.blockCamera.first())
                add(com.shelterpro.model.DangerousPermissions.CAMERA)
            if (prefs.blockMicrophone.first())
                add(com.shelterpro.model.DangerousPermissions.MICROPHONE)
            if (prefs.blockLocation.first()) {
                add(com.shelterpro.model.DangerousPermissions.LOCATION_FINE)
                add(com.shelterpro.model.DangerousPermissions.LOCATION_COARSE)
            }
            if (prefs.blockContacts.first()) {
                add(com.shelterpro.model.DangerousPermissions.CONTACTS_READ)
                add(com.shelterpro.model.DangerousPermissions.CONTACTS_WRITE)
            }
        }
        val persistentExceptions = runCatching { prefs.autoFreezeExceptions.first() }
            .getOrElse { emptySet() }
        val thisRunExceptions = persistentExceptions + listOfNotNull(exemptForegroundPkg)

        Log.i(TAG, "Sheltering all (persistent=${persistentExceptions.size}, " +
            "foreground-exempt=${if (exemptForegroundPkg != null) 1 else 0})")

        val thawEnabled = runCatching { prefs.thawOnScreenOn.first() }
            .getOrElse { false }
        val before: Set<String> = if (thawEnabled)
            runCatching { shelterManager.getShelteredApps().toSet() }
                .getOrElse { emptySet() }
        else emptySet()

        runCatching { shelterManager.shelterAll(perms, thisRunExceptions) }

        if (thawEnabled) {
            val after = runCatching { shelterManager.getShelteredApps().toSet() }
                .getOrElse { emptySet() }
            val newlyFrozen = after - before
            Log.i(TAG, "Recorded ${newlyFrozen.size} newly-frozen apps for auto-thaw")
            runCatching { prefs.setLastAutoFrozenSet(newlyFrozen) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildNotification())
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenLockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenLockReceiver, filter)
        }
        // Clear any stale lastAutoFrozenSet that survived a crash/reboot before
        // the prior unlock could consume it. The live state on disk is the
        // source of truth, not the historical set.
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val prefs = ShelterPrefs(this@AutoFreezeService)
                val stale = prefs.lastAutoFrozenSet.first()
                if (stale.isNotEmpty()) {
                    Log.i(TAG, "Clearing ${stale.size} stale entries from lastAutoFrozenSet")
                    prefs.setLastAutoFrozenSet(emptySet())
                }
            }
        }
        Log.i(TAG, "AutoFreezeService started")
    }

    override fun onDestroy() {
        // Unregister receiver FIRST so no late SCREEN_OFF can assign a new job
        // between the cancel and super.onDestroy().
        runCatching { unregisterReceiver(screenLockReceiver) }
        pendingFreezeJob?.cancel()
        pendingFreezeJob = null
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

        fun start(ctx: Context) {
            val intent = Intent(ctx, AutoFreezeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ctx.startForegroundService(intent)
            else
                ctx.startService(intent)
        }

        fun stop(ctx: Context) =
            ctx.stopService(Intent(ctx, AutoFreezeService::class.java))
    }
}
