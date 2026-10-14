package com.shelterpro.util

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

object NetworkStatsHelper {

    data class TrafficInfo(
        val packageName: String,
        val bytesReceived: Long,
        val bytesSent: Long,
    ) {
        val totalBytes: Long get() = bytesReceived + bytesSent
    }

    fun queryUsageSince(context: Context, startMs: Long): Map<String, TrafficInfo> {
        if (!ForegroundApp.hasUsageAccess(context)) return emptyMap()
        val networkStatsManager = context.getSystemService(Context.NETWORK_STATS_SERVICE)
            as? NetworkStatsManager ?: return emptyMap()
        val packageManager = context.packageManager
        @Suppress("DEPRECATION")
        val installedApps = packageManager.getInstalledApplications(0)
        val now = System.currentTimeMillis()
        val uidToPackage = mutableMapOf<Int, String>()
        for (appInfo in installedApps) {
            uidToPackage[appInfo.uid] = appInfo.packageName
        }
        val accumulator = mutableMapOf<Int, Pair<Long, Long>>()
        for (networkType in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            val networkStats = runCatching {
                @Suppress("DEPRECATION")
                networkStatsManager.querySummary(networkType, null, startMs, now)
            }.getOrNull() ?: continue
            val bucket = NetworkStats.Bucket()
            while (networkStats.hasNextBucket()) {
                networkStats.getNextBucket(bucket)
                val previous = accumulator[bucket.uid] ?: (0L to 0L)
                accumulator[bucket.uid] = (previous.first + bucket.rxBytes) to
                    (previous.second + bucket.txBytes)
            }
            runCatching { networkStats.close() }
        }
        val results = mutableMapOf<String, TrafficInfo>()
        for ((uid, totals) in accumulator) {
            val packageName = uidToPackage[uid] ?: continue
            if (totals.first + totals.second > 0) {
                results[packageName] = TrafficInfo(packageName, totals.first, totals.second)
            }
        }
        return results
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.size - 1) {
            value /= 1024
            index += 1
        }
        return "%.1f %s".format(value, units[index])
    }

    fun isOnWifi(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
            return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
        @Suppress("DEPRECATION")
        return connectivityManager.activeNetworkInfo?.type == ConnectivityManager.TYPE_WIFI
    }
}
