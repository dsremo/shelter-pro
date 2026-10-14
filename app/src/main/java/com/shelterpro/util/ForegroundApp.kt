package com.shelterpro.util

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * Helpers for identifying which app was in the foreground just before SCREEN_OFF.
 * Used by auto-freeze to optionally exempt the most recent app from the freeze
 * batch ("keep the app you were just using alive").
 *
 * The foreground-app query needs `PACKAGE_USAGE_STATS` — a "special access"
 * permission the user grants in Settings. If not granted, callers should
 * treat the result as empty and skip the exemption.
 */
object ForegroundApp {

    /** True if the user has granted the Usage Access permission for this app. */
    fun hasUsageAccess(ctx: Context): Boolean = runCatching {
        val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return@runCatching false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrElse { false }

    /**
     * Returns the package that was in the foreground most recently (within
     * [lookbackMs]), or null if none or permission not granted.
     */
    fun lastForegroundPackage(ctx: Context, lookbackMs: Long = 60_000L): String? = runCatching {
        if (!hasUsageAccess(ctx)) return@runCatching null
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@runCatching null
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - lookbackMs, now)
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val eventType = event.eventType
            val isForegroundMove = eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    eventType == UsageEvents.Event.ACTIVITY_RESUMED)
            if (isForegroundMove && event.timeStamp >= latestTs) {
                latestTs = event.timeStamp
                latestPkg = event.packageName
            }
        }
        latestPkg
    }.getOrNull()
}
