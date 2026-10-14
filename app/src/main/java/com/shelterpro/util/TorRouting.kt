package com.shelterpro.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log

object TorRouting {
    private const val TAG = "TorRouting"
    const val ORBOT_PACKAGE = "org.torproject.android"
    private const val ORBOT_FDROID_PACKAGE_URL =
        "https://f-droid.org/packages/org.torproject.android/"
    private const val ORBOT_PLAY_URL =
        "https://play.google.com/store/apps/details?id=org.torproject.android"
    const val ACTION_START_TOR = "org.torproject.android.intent.action.START"
    const val ACTION_STATUS = "org.torproject.android.intent.action.STATUS"
    const val EXTRA_STATUS = "org.torproject.android.intent.extra.STATUS"
    const val STATUS_ON = "ON"
    const val STATUS_STARTING = "STARTING"
    const val STATUS_OFF = "OFF"

    fun isInstalled(ctx: Context): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(ORBOT_PACKAGE, 0)
        true
    }.getOrElse { false }

    fun openOrLaunchOrbot(ctx: Context): Boolean {
        if (!isInstalled(ctx)) return false
        val launch = ctx.packageManager.getLaunchIntentForPackage(ORBOT_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false
        return runCatching {
            ctx.startActivity(launch)
            try {
                ctx.sendBroadcast(
                    Intent(ACTION_START_TOR).setPackage(ORBOT_PACKAGE)
                )
            } catch (e: Throwable) {
                Log.w(TAG, "START broadcast send failed (non-fatal): $e")
            }
            true
        }.onFailure { Log.w(TAG, "Could not launch Orbot: $it") }.getOrDefault(false)
    }

    fun openInstallPage(ctx: Context) {
        val fdroid = Intent(Intent.ACTION_VIEW, Uri.parse(ORBOT_FDROID_PACKAGE_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val play = Intent(Intent.ACTION_VIEW, Uri.parse(ORBOT_PLAY_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { ctx.startActivity(fdroid); true }.getOrDefault(false)
        if (!ok) runCatching { ctx.startActivity(play) }
    }
}
