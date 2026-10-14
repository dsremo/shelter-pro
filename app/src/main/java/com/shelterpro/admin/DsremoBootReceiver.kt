package com.shelterpro.admin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.HandlerThread
import android.os.Handler
import android.os.UserManager
import android.util.Log
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.AutoFreezeService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DsremoBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isLockedBoot = action == Intent.ACTION_LOCKED_BOOT_COMPLETED
        val isFullBoot = action == Intent.ACTION_BOOT_COMPLETED
        val isQuickBoot = action == "android.intent.action.QUICKBOOT_POWERON"
        val isUserUnlocked = action == Intent.ACTION_USER_UNLOCKED
        if (!isLockedBoot && !isFullBoot && !isQuickBoot && !isUserUnlocked) return
        Log.i(TAG, "boot received ($action)")

        val appContext = context.applicationContext
        val thread = HandlerThread("shelter-bootloop-detect").apply { start() }
        Handler(thread.looper).post {
            runCatching { checkBootloopAndPanic(appContext) }
            if (isFullBoot || isUserUnlocked || isQuickBoot) {
                runCatching { DsremoAutoFreezeReceiver.rescheduleAllAfterBoot(appContext) }
                runCatching { ScheduledFreezeReceiver.rescheduleAllFromStore(appContext) }
                runCatching { restartAutoFreezeIfEnabled(appContext) }
            } else if (isLockedBoot) {
                runCatching { restartAutoFreezeIfEnabledFromDeStorage(appContext) }
            }
            thread.quitSafely()
        }
    }

    private fun restartAutoFreezeIfEnabledFromDeStorage(context: Context) {
        val thawOnScreenOn = ShelterPrefs.readDeviceProtectedBoolean(
            context, ShelterPrefs.KEY_THAW_ON_SCREEN_ON_DE, false
        )
        if (thawOnScreenOn) {
            Log.i(TAG, "LOCKED_BOOT: thawOnScreenOn (DE) enabled — starting AutoFreezeService early")
            runCatching { AutoFreezeService.start(context) }
                .onFailure { Log.e(TAG, "Failed to restart AutoFreezeService (locked-boot): $it") }
        }
    }

    private fun restartAutoFreezeIfEnabled(context: Context) {
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        val isUnlocked = userManager?.isUserUnlocked ?: true
        val thawOnScreenOn = if (isUnlocked) {
            runBlocking {
                runCatching { ShelterPrefs(context).thawOnScreenOn.first() }.getOrDefault(false)
            }
        } else {
            ShelterPrefs.readDeviceProtectedBoolean(
                context, ShelterPrefs.KEY_THAW_ON_SCREEN_ON_DE, false
            )
        }
        if (thawOnScreenOn) {
            Log.i(TAG, "thawOnScreenOn enabled — restarting AutoFreezeService after boot")
            runCatching { AutoFreezeService.start(context) }
                .onFailure { Log.e(TAG, "Failed to restart AutoFreezeService: $it") }
        }
    }

    private fun deviceProtectedPrefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun checkBootloopAndPanic(context: Context) {
        runCatching {
            context.createDeviceProtectedStorageContext()
                .moveSharedPreferencesFrom(context, PREFS_NAME)
        }
        val prefs = deviceProtectedPrefs(context)
        val now = System.currentTimeMillis()
        val raw = prefs.getString(KEY_BOOTS, "") ?: ""
        val recent = raw.split(",")
            .mapNotNull { token -> token.toLongOrNull() }
            .filter { timestamp -> now - timestamp < WINDOW_MS }
            .toMutableList()
        if (recent.isNotEmpty() && now - recent.last() < DEDUPE_MS) {
            Log.i(TAG, "boot $now within ${DEDUPE_MS}ms of previous — skipping duplicate counter increment")
            return
        }
        recent.add(now)
        prefs.edit().putString(KEY_BOOTS, recent.joinToString(",")).apply()
        if (recent.size < THRESHOLD_BOOTS) {
            Log.i(TAG, "boot $now recorded; recent boots in window: ${recent.size}/$THRESHOLD_BOOTS")
            return
        }
        Log.w(TAG, "BOOTLOOP DETECTED (${recent.size} boots in ${WINDOW_MS}ms) — panic-thawing everything")
        runCatching {
            val shelterManager = ShelterManager(context)
            val frozen = shelterManager.getShelteredApps()
            if (frozen.isNotEmpty()) {
                Log.w(TAG, "Panic-thawing ${frozen.size} apps")
                shelterManager.unshelterBatch(frozen)
            }
            disableAutoFreeze(context)
        }.onFailure { Log.e(TAG, "panic-thaw failed: $it") }
        prefs.edit().putString(KEY_BOOTS, "").apply()
    }

    private fun disableAutoFreeze(context: Context) {
        ShelterPrefs.writeDeviceProtectedBoolean(
            context, ShelterPrefs.KEY_AUTO_FREEZE_ON_LOCK_DE, false
        )
        ShelterPrefs.writeDeviceProtectedBoolean(
            context, ShelterPrefs.KEY_THAW_ON_SCREEN_ON_DE, false
        )
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        if (userManager?.isUserUnlocked == true) {
            runCatching {
                runBlocking {
                    val prefs = ShelterPrefs(context.applicationContext)
                    prefs.setAutoFreezeOnLock(false)
                    prefs.setThawOnScreenOn(false)
                }
                Log.w(TAG, "Panic: auto-freeze + thaw-on-screen-on prefs disabled to break the loop")
            }.onFailure { error ->
                Log.e(TAG, "Panic: failed to disable auto-freeze CE prefs: $error")
            }
        } else {
            Log.w(TAG, "Panic: user locked — DE prefs disabled; CE prefs will be reconciled on first set after unlock")
        }
    }

    companion object {
        private const val TAG = "DsremoBootReceiver"
        private const val PREFS_NAME = "shelter_boot_history"
        private const val KEY_BOOTS = "recent_boot_timestamps"
        private const val WINDOW_MS = 60_000L
        private const val THRESHOLD_BOOTS = 3
        private const val DEDUPE_MS = 5_000L
    }
}
