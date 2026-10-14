package com.shelterpro.util

import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.Calendar

object UsageStatsHelper {

    data class UsageInfo(
        val packageName: String,
        val foregroundTimeMs: Long,
        val lastTimeUsedMs: Long,
    )

    fun queryTodayUsage(context: Context): Map<String, UsageInfo> =
        queryUsageSince(context, startOfDayMs())

    fun queryUsageSince(context: Context, startMs: Long): Map<String, UsageInfo> {
        if (!ForegroundApp.hasUsageAccess(context)) return emptyMap()
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE)
            as? UsageStatsManager ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = runCatching {
            usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, now)
        }.getOrElse { return emptyMap() } ?: return emptyMap()
        val result = mutableMapOf<String, UsageInfo>()
        for (statsEntry in stats) {
            val existing = result[statsEntry.packageName]
            if (existing == null) {
                result[statsEntry.packageName] = UsageInfo(
                    packageName = statsEntry.packageName,
                    foregroundTimeMs = statsEntry.totalTimeInForeground,
                    lastTimeUsedMs = statsEntry.lastTimeUsed,
                )
            } else {
                result[statsEntry.packageName] = existing.copy(
                    foregroundTimeMs = existing.foregroundTimeMs + statsEntry.totalTimeInForeground,
                    lastTimeUsedMs = maxOf(existing.lastTimeUsedMs, statsEntry.lastTimeUsed),
                )
            }
        }
        return result
    }

    fun queryLastUsedMap(context: Context, lookbackDays: Int = 90): Map<String, Long> {
        val startMs = System.currentTimeMillis() - lookbackDays.toLong() * 24L * 60L * 60L * 1000L
        return queryUsageSince(context, startMs).mapValues { entry -> entry.value.lastTimeUsedMs }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0) return "0m"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m"
            else -> "${totalSeconds}s"
        }
    }

    fun formatRelativeTime(timestamp: Long): String {
        if (timestamp <= 0) return "Never"
        val deltaMs = System.currentTimeMillis() - timestamp
        if (deltaMs < 0) return "In future"
        val seconds = deltaMs / 1000L
        val minutes = seconds / 60L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            seconds < 60 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days < 30 -> "${days}d ago"
            days < 365 -> "${days / 30}mo ago"
            else -> "${days / 365}y ago"
        }
    }

    private fun startOfDayMs(): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }
}
