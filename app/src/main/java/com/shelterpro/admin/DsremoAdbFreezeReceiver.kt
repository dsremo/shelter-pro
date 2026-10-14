package com.shelterpro.admin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.HandlerThread
import android.os.Handler
import android.util.Log
import java.io.File

class DsremoAdbFreezeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        if (!DsremoCliAuth.verify(appContext, intent)) return
        val pkg = intent.getStringExtra("package") ?: ""
        val op = intent.action ?: return
        val pendingResult = goAsync()
        val thread = HandlerThread("shelter-adb-freeze").apply { start() }
        Handler(thread.looper).post {
            try {
                runCatching {
                    val shelterManager = ShelterManager(appContext)
                    val ssoDir = appContext.filesDir
                    when (op) {
                        ACTION_FREEZE -> {
                            val ok = shelterManager.shelterApp(pkg)
                            Log.i(TAG, "freeze $pkg → $ok")
                        }
                        ACTION_THAW -> {
                            val ok = shelterManager.unshelterApp(pkg)
                            Log.i(TAG, "thaw $pkg → $ok")
                        }
                        ACTION_LIST_FROZEN -> {
                            val frozen = shelterManager.getShelteredApps()
                            val outFile = File(ssoDir, "dsremo-shelter-frozen.json")
                            outFile.writeText("[" + frozen.joinToString(",") { "\"$it\"" } + "]")
                            Log.i(TAG, "list-frozen wrote ${frozen.size} pkgs to ${outFile.absolutePath}")
                        }
                        ACTION_THAW_ALL -> {
                            val frozen = shelterManager.getShelteredApps()
                            shelterManager.unshelterBatch(frozen)
                            Log.i(TAG, "thaw-all unfroze ${frozen.size} pkgs")
                        }
                        ACTION_PANIC -> {
                            val frozen = shelterManager.getShelteredApps()
                            shelterManager.unshelterBatch(frozen)
                            Log.w(TAG, "PANIC thawed ${frozen.size} pkgs")
                        }
                        ACTION_SSO_STATUS -> {
                            File(ssoDir, "sso-status.json")
                                .writeText(com.shelterpro.dsremo.DsremoCloudCommon.headlessStatus(appContext))
                        }
                        ACTION_SSO_BACKUP -> {
                            File(ssoDir, "sso-bundle.json")
                                .writeText(com.shelterpro.dsremo.DsremoCloudCommon.headlessBackup(appContext))
                        }
                        ACTION_SSO_RESTORE -> {
                            File(ssoDir, "sso-restore.json")
                                .writeText(com.shelterpro.dsremo.DsremoCloudCommon.headlessRestore(appContext))
                        }
                        ACTION_FREEZE_RECOMMENDED_BLOAT -> {
                            // Freeze the curated bloat list — Chrome, Maps, Google Search,
                            // YouTube, YT Music, Drive, Photos, Duo, Activity History. Only
                            // touches packages that are actually installed.
                            val targets = listOf(
                                "com.android.chrome",
                                "com.google.android.apps.maps",
                                "com.google.android.googlequicksearchbox",
                                "com.google.android.youtube",
                                "com.google.android.apps.youtube.music",
                                "com.google.android.apps.docs",
                                "com.google.android.apps.photos",
                                "com.google.android.apps.tachyon",
                                "com.google.android.gms.location.history"
                            )
                            val pm = appContext.packageManager
                            val installed = targets.filter { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
                            val frozen = installed.filter { shelterManager.shelterApp(it) }
                            File(ssoDir, "dsremo-shelter-recommended-bloat.json").writeText(
                                "{\"requested\":${installed.size},\"frozen\":${frozen.size},\"packages\":[" +
                                    frozen.joinToString(",") { "\"$it\"" } + "]}"
                            )
                            Log.i(TAG, "freeze-recommended-bloat: ${frozen.size}/${installed.size}")
                        }
                        ACTION_DPM_STATUS -> {
                            val isOwner = shelterManager.isDeviceOwner
                            val adbReady = shelterManager.isAdbReady
                            File(ssoDir, "dsremo-shelter-dpm-status.json").writeText(
                                "{\"is_device_owner\":$isOwner,\"is_adb_ready\":$adbReady,\"frozen_count\":${shelterManager.getShelteredApps().size}}"
                            )
                            Log.i(TAG, "dpm-status: owner=$isOwner adb=$adbReady")
                        }
                        ACTION_AUTO_BACKUP_NOW -> {
                            // On-demand trigger of the DsremoAutoBackupWorker payload (instead of
                            // waiting for the daily PeriodicWork tick). Used by `dsremo-phone shelter
                            // auto-backup-now` and the per-app `--all auto-backup-now` sweep.
                            val result = com.shelterpro.dsremo.DsremoCloudCommon.headlessBackup(appContext)
                            File(ssoDir, "dsremo-shelter-auto-backup-now.json").writeText(result)
                            Log.i(TAG, "auto-backup-now: $result")
                        }
                        else -> Log.w(TAG, "unknown action: $op")
                    }
                }.onFailure { Log.e(TAG, "op=$op pkg=$pkg failed: $it") }
            } finally {
                runCatching { thread.quitSafely() }
                runCatching { pendingResult.finish() }
            }
        }
    }

    companion object {
        private const val TAG = "DsremoAdbFreezeRx"
        const val ACTION_FREEZE = "com.shelterpro.action.DSREMO_FREEZE"
        const val ACTION_THAW = "com.shelterpro.action.DSREMO_THAW"
        const val ACTION_LIST_FROZEN = "com.shelterpro.action.DSREMO_LIST_FROZEN"
        const val ACTION_THAW_ALL = "com.shelterpro.action.DSREMO_THAW_ALL"
        const val ACTION_PANIC = "com.shelterpro.action.DSREMO_PANIC"
        const val ACTION_SSO_STATUS = "com.shelterpro.dsremo.SSO_STATUS"
        const val ACTION_SSO_BACKUP = "com.shelterpro.dsremo.SSO_BACKUP"
        const val ACTION_SSO_RESTORE = "com.shelterpro.dsremo.SSO_RESTORE"
        const val ACTION_FREEZE_RECOMMENDED_BLOAT = "com.shelterpro.action.DSREMO_FREEZE_BLOAT"
        const val ACTION_DPM_STATUS = "com.shelterpro.action.DSREMO_DPM_STATUS"
        const val ACTION_AUTO_BACKUP_NOW = "com.shelterpro.dsremo.AUTO_BACKUP_NOW"
    }
}
