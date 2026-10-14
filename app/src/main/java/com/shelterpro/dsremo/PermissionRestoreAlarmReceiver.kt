package com.shelterpro.dsremo

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.shelterpro.admin.ShelterDeviceAdminReceiver

/**
 * Fires when a [PermissionRevokeRequestActivity] timer expires. Reads the
 * persisted revocation entry from SharedPreferences, flips each permission
 * back to GRANT_DEFAULT (so the app falls back to user-toggleable behaviour),
 * and clears the persisted entry.
 *
 * Also handles ACTION_BOOT_COMPLETED — on reboot we walk every pending
 * revocation and either re-arm its alarm (if still in the future) or restore
 * immediately (if the deadline has already passed during the boot delay).
 */
class PermissionRestoreAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_RESTORE -> {
                val targetPackage = intent.getStringExtra(PermissionRevokeRequestActivity.EXTRA_PACKAGE_NAME)
                    ?.takeIf { it.isNotBlank() } ?: return
                restoreOne(appContext, targetPackage)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pending = PermissionRevokeRequestActivity.listAllPendingRestorations(appContext)
                val nowMs = System.currentTimeMillis()
                for ((targetPackage, restoreAtMs, _) in pending) {
                    if (restoreAtMs <= nowMs) {
                        restoreOne(appContext, targetPackage)
                    } else {
                        val remainingMinutes = ((restoreAtMs - nowMs) / 60_000L).toInt().coerceAtLeast(1)
                        PermissionRevokeRequestActivity.scheduleRestoreAlarm(appContext, targetPackage, remainingMinutes)
                    }
                }
            }
        }
    }

    private fun restoreOne(appContext: Context, targetPackage: String) {
        val pair = PermissionRevokeRequestActivity.readRevocation(appContext, targetPackage) ?: return
        val (_, permissions) = pair
        val devicePolicyManager = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        if (devicePolicyManager == null) {
            Log.w(TAG, "DPM not available — cannot restore $targetPackage")
            return
        }
        val adminComponent = ComponentName(appContext, ShelterDeviceAdminReceiver::class.java)
        var restoredCount = 0
        for (permission in permissions) {
            val ok = runCatching {
                devicePolicyManager.setPermissionGrantState(
                    adminComponent, targetPackage, permission,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
                )
            }.getOrDefault(false)
            if (ok) restoredCount += 1
        }
        Log.i(TAG, "restored $restoredCount of ${permissions.size} permissions for $targetPackage on timer")
        PermissionRevokeRequestActivity.clearRevocation(appContext, targetPackage)
        PermissionRevokeRequestActivity.cancelRestoreAlarm(appContext, targetPackage)
    }

    companion object {
        const val ACTION_RESTORE = "com.shelterpro.dsremo.action.RESTORE_PERMISSIONS"
        private const val TAG = "PermRestoreRx"
    }
}
