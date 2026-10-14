package com.shelterpro.dsremo

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.shelterpro.admin.ShelterDeviceAdminReceiver

/**
 * External callers (dsremo-shield, automation) launch this activity with:
 *   - `package_name`: target app
 *   - `permissions` (String[]): manifest permission names to DENY via DPM
 *   - `duration_minutes` (int, optional): if > 0, auto-restore to GRANT_DEFAULT
 *     after that many minutes
 *
 * User sees a confirmation dialog naming the caller, the target, the permissions,
 * and the duration. On accept, we DPM-deny each requested permission that the
 * target app currently has; on a timer, we schedule an AlarmManager wakeup
 * pointing at [PermissionRestoreAlarmReceiver].
 *
 * Tap "Cancel" or the back gesture finishes without touching anything.
 */
class PermissionRevokeRequestActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() }
        val rawPermissions = intent.getStringArrayExtra(EXTRA_PERMISSIONS)?.toList()?.distinct() ?: emptyList()
        val durationMinutes = intent.getIntExtra(EXTRA_DURATION_MINUTES, 0).coerceAtLeast(0)
        if (targetPackage == null || rawPermissions.isEmpty()) {
            Log.w(TAG, "PermissionRevokeRequest with missing package_name or permissions — ignoring")
            finish()
            return
        }
        val callerLabel = callingPackage ?: "an external app"
        val applicablePermissions = filterToCurrentlyGranted(targetPackage, rawPermissions)
        if (applicablePermissions.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Nothing to revoke")
                .setMessage("$targetPackage does not currently hold any of the requested permissions.")
                .setPositiveButton("OK") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        showConfirmation(targetPackage, applicablePermissions, durationMinutes, callerLabel)
    }

    private fun filterToCurrentlyGranted(packageName: String, permissions: List<String>): List<String> {
        val pm = packageManager
        return permissions.filter { perm ->
            runCatching { pm.checkPermission(perm, packageName) == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false)
        }
    }

    private fun showConfirmation(
        targetPackage: String,
        permissions: List<String>,
        durationMinutes: Int,
        callerLabel: String,
    ) {
        val durationLabel = if (durationMinutes <= 0) "indefinitely (until you restore)"
        else if (durationMinutes < 60) "for $durationMinutes minute${if (durationMinutes == 1) "" else "s"}"
        else if (durationMinutes < 60 * 24) "for ${durationMinutes / 60} hour${if (durationMinutes / 60 == 1) "" else "s"}"
        else "for ${durationMinutes / (60 * 24)} day${if (durationMinutes / (60 * 24) == 1) "" else "s"}"
        val permissionLines = permissions.joinToString("\n") { "  • ${it.substringAfterLast('.')}" }
        val message = buildString {
            append("$callerLabel is requesting to revoke these permissions from\n\n")
            append(targetPackage).append("\n\n")
            append(permissionLines).append("\n\n")
            append("Revoke ").append(durationLabel).append(". The app keeps running — it just can't use these permissions until restored.")
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Revoke permissions?")
            .setMessage(message)
            .setPositiveButton("Revoke") { _: DialogInterface, _: Int ->
                executeRevoke(targetPackage, permissions, durationMinutes)
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .create()
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
    }

    private fun executeRevoke(targetPackage: String, permissions: List<String>, durationMinutes: Int) {
        val applicationContext = applicationContext
        val devicePolicyManager = applicationContext
            .getSystemService(Context.DEVICE_POLICY_SERVICE) as? android.app.admin.DevicePolicyManager
        if (devicePolicyManager == null) {
            Log.w(TAG, "DPM not available — cannot revoke")
            return
        }
        val adminComponent = ComponentName(applicationContext, ShelterDeviceAdminReceiver::class.java)
        var revokedCount = 0
        for (permission in permissions) {
            val ok = runCatching {
                devicePolicyManager.setPermissionGrantState(
                    adminComponent, targetPackage, permission,
                    android.app.admin.DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
                )
            }.getOrDefault(false)
            if (ok) revokedCount += 1
            else Log.w(TAG, "setPermissionGrantState failed for $targetPackage / $permission")
        }
        Log.i(TAG, "revoked $revokedCount of ${permissions.size} permissions for $targetPackage")
        persistRevocation(applicationContext, targetPackage, permissions, durationMinutes)
        if (durationMinutes > 0) {
            scheduleRestoreAlarm(applicationContext, targetPackage, durationMinutes)
        }
    }

    companion object {
        private const val TAG = "PermRevokeRequest"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_PERMISSIONS = "permissions"
        const val EXTRA_DURATION_MINUTES = "duration_minutes"

        private const val PREFS_NAME = "dsremo_permission_revocations"
        private const val PREF_PACKAGE_KEY_PREFIX = "rev:"
        private const val PREF_RESTORE_AT_SUFFIX = ":restore_at_ms"
        private const val PREF_PERMS_SUFFIX = ":perms"
        private const val ALARM_REQUEST_BASE = 0x40010000

        internal fun persistRevocation(
            context: Context,
            packageName: String,
            permissions: List<String>,
            durationMinutes: Int,
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val restoreAtMs = if (durationMinutes > 0)
                System.currentTimeMillis() + durationMinutes * 60_000L else 0L
            prefs.edit()
                .putLong(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_RESTORE_AT_SUFFIX, restoreAtMs)
                .putStringSet(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_PERMS_SUFFIX, permissions.toSet())
                .apply()
        }

        internal fun readRevocation(context: Context, packageName: String): Pair<Long, Set<String>>? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val restoreAtMs = prefs.getLong(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_RESTORE_AT_SUFFIX, -1L)
            val perms = prefs.getStringSet(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_PERMS_SUFFIX, null)
            if (restoreAtMs < 0 || perms == null) return null
            return restoreAtMs to perms
        }

        internal fun clearRevocation(context: Context, packageName: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .remove(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_RESTORE_AT_SUFFIX)
                .remove(PREF_PACKAGE_KEY_PREFIX + packageName + PREF_PERMS_SUFFIX)
                .apply()
        }

        internal fun listAllPendingRestorations(context: Context): List<Triple<String, Long, Set<String>>> {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val all = prefs.all
            val out = mutableListOf<Triple<String, Long, Set<String>>>()
            for ((key, _) in all) {
                if (!key.startsWith(PREF_PACKAGE_KEY_PREFIX) || !key.endsWith(PREF_RESTORE_AT_SUFFIX)) continue
                val pkg = key.removePrefix(PREF_PACKAGE_KEY_PREFIX).removeSuffix(PREF_RESTORE_AT_SUFFIX)
                val pair = readRevocation(context, pkg) ?: continue
                if (pair.first > 0) out.add(Triple(pkg, pair.first, pair.second))
            }
            return out
        }

        internal fun scheduleRestoreAlarm(context: Context, packageName: String, durationMinutes: Int) {
            val triggerAtMs = System.currentTimeMillis() + durationMinutes * 60_000L
            val intent = Intent(context, PermissionRestoreAlarmReceiver::class.java)
                .setAction(PermissionRestoreAlarmReceiver.ACTION_RESTORE)
                .putExtra(EXTRA_PACKAGE_NAME, packageName)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_BASE + packageName.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
                }
            }.onFailure { Log.w(TAG, "could not schedule restore alarm for $packageName: ${it.message}") }
        }

        internal fun cancelRestoreAlarm(context: Context, packageName: String) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, PermissionRestoreAlarmReceiver::class.java)
                .setAction(PermissionRestoreAlarmReceiver.ACTION_RESTORE)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_BASE + packageName.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            alarmManager.cancel(pendingIntent)
        }
    }
}
