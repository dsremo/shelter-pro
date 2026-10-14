package com.shelterpro.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shelterpro.admin.ShelterManager
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.service.AutoFreezeService
import com.shelterpro.service.NetworkVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ShelterDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin enabled")
    }

    /**
     * Called by the system when the admin is about to be disabled — happens
     * during uninstall or when DO gets cleared. This is the LAST opportunity
     * to thaw frozen apps before we lose DPM access. If we skip this, the
     * user ends up with apps stuck in `pm disable-user` state that only
     * another DO-enabled app can reverse.
     *
     * goAsync() gives us a short grace window (~10s) to do the thaw before
     * the broadcast pipeline forcibly releases us. Best-effort: if a user
     * has hundreds of frozen apps the work may not complete, but most setups
     * come out clean.
     */
    override fun onDisabled(context: Context, intent: Intent) {
        Log.i(TAG, "Device admin being disabled — stopping services then thawing all frozen apps")
        ShelterManager.shutdownInProgress = true
        runCatching { AutoFreezeService.stop(context) }
        runCatching { NetworkVpnService.stop(context) }
        val pending = goAsync()
        Thread({
            try {
                val shelterManager = ShelterManager(context)
                val frozen = runCatching { shelterManager.getShelteredApps() }
                    .getOrElse { error ->
                        Log.e(TAG, "Failed to list frozen apps during onDisabled: $error")
                        emptyList()
                    }
                if (frozen.isEmpty()) {
                    Log.i(TAG, "onDisabled: no frozen apps to thaw")
                    return@Thread
                }
                Log.i(TAG, "onDisabled: bulk-thawing ${frozen.size} apps in single batch")
                if (frozen.size > 400) {
                    Log.w(TAG, "onDisabled: ${frozen.size} apps exceeds safe goAsync window — best-effort only")
                }
                runCatching { shelterManager.unshelterBatch(frozen) }
                    .onFailure { error -> Log.e(TAG, "onDisabled unshelterBatch failed: $error") }
            } finally {
                pending.finish()
            }
        }, "shelter-admin-disabled-thaw").start()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefs = ShelterPrefs(context)
                    val needsService = prefs.autoFreezeOnLock.first() || prefs.thawOnScreenOn.first()
                    if (needsService) AutoFreezeService.start(context)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    companion object {
        private const val TAG = "ShelterAdminReceiver"
    }
}
