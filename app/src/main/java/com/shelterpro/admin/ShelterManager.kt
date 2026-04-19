package com.shelterpro.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.shelterpro.ShelterApplication

/**
 * Core shelter operations.
 *
 * Requires the app to be Device Owner (set once via ADB):
 *   adb shell dpm set-device-owner com.shelterpro/.admin.ShelterDeviceAdminReceiver
 *
 * When an app is "sheltered":
 *   1. setApplicationHidden(true)   → removed from launcher, invisible to other apps
 *   2. setPackagesSuspended(true)   → all processes killed, cannot restart, no background work
 *   3. Privacy permissions denied   → camera, mic, location, contacts force-denied
 *
 * When "unsheltered":
 *   1. setPackagesSuspended(false)  → processes can start again
 *   2. setApplicationHidden(false)  → reappears in launcher instantly
 *   (permissions restored to user-default if desired)
 */
class ShelterManager(private val context: Context) {

    private val dpm: DevicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private val admin: ComponentName = ShelterApplication.adminComponent

    val isDeviceOwner: Boolean
        get() = dpm.isDeviceOwnerApp(context.packageName)

    // ── Shelter (freeze) an app ────────────────────────────────────────────────

    fun shelterApp(packageName: String): Boolean {
        if (!isDeviceOwner) return false
        return runCatching {
            // Kill all processes and prevent restart
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                dpm.setPackagesSuspended(admin, arrayOf(packageName), true)
            }
            // Hide from launcher and other apps
            dpm.setApplicationHidden(admin, packageName, true)
            // Force-deny privacy permissions
            PRIVACY_PERMISSIONS.forEach { perm ->
                runCatching {
                    dpm.setPermissionGrantState(
                        admin, packageName, perm,
                        DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
                    )
                }
            }
            Log.i(TAG, "Sheltered: $packageName")
            true
        }.getOrElse {
            Log.e(TAG, "Failed to shelter $packageName: $it")
            false
        }
    }

    // ── Unshelter (thaw) an app — instantly usable ────────────────────────────

    fun unshelterApp(packageName: String): Boolean {
        if (!isDeviceOwner) return false
        return runCatching {
            // Resume processes first so the app can start immediately
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                dpm.setPackagesSuspended(admin, arrayOf(packageName), false)
            }
            // Restore to launcher
            dpm.setApplicationHidden(admin, packageName, false)
            Log.i(TAG, "Unsheltered: $packageName")
            true
        }.getOrElse {
            Log.e(TAG, "Failed to unshelter $packageName: $it")
            false
        }
    }

    // ── Bulk operations ───────────────────────────────────────────────────────

    fun shelterAll() {
        getUserApps(includeHidden = false).forEach { shelterApp(it) }
    }

    fun unshelterAll() {
        getUserApps(includeHidden = true)
            .filter { isAppSheltered(it) }
            .forEach { unshelterApp(it) }
    }

    // ── Status queries ─────────────────────────────────────────────────────────

    fun isAppSheltered(packageName: String): Boolean =
        runCatching { dpm.isApplicationHidden(admin, packageName) }.getOrElse { false }

    /** All user-installed apps that are currently sheltered (hidden/suspended). */
    fun getShelteredApps(): List<String> =
        getUserApps(includeHidden = true).filter { isAppSheltered(it) }

    /** All user-installed apps that are currently active (visible, not sheltered). */
    fun getActiveApps(): List<String> =
        getUserApps(includeHidden = false).filter { !isAppSheltered(it) }

    /** All user apps — active + sheltered. */
    fun getAllUserApps(): List<String> = getUserApps(includeHidden = true)

    // ── Permission control ────────────────────────────────────────────────────

    fun revokePermission(packageName: String, permission: String) {
        runCatching {
            dpm.setPermissionGrantState(
                admin, packageName, permission,
                DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
            )
        }
    }

    fun restorePermission(packageName: String, permission: String) {
        runCatching {
            dpm.setPermissionGrantState(
                admin, packageName, permission,
                DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
            )
        }
    }

    fun getGrantedDangerousPermissions(packageName: String): List<String> {
        return runCatching {
            val info = context.packageManager.getPackageInfo(
                packageName, PackageManager.GET_PERMISSIONS
            )
            info.requestedPermissions?.filterIndexed { i, perm ->
                val flags = info.requestedPermissionsFlags?.get(i) ?: 0
                val granted = (flags and PackageManager.PERMISSION_GRANTED) != 0
                if (!granted) return@filterIndexed false
                runCatching {
                    context.packageManager.getPermissionInfo(perm, 0).protection ==
                            android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
                }.getOrElse { false }
            } ?: emptyList()
        }.getOrElse { emptyList() }
    }

    // ── System apps ───────────────────────────────────────────────────────────

    /**
     * System apps that ShelterPro can suspend (e.g. bloatware).
     * We only show ones that have a launcher intent so the list isn't overwhelming.
     */
    fun getShelterableSystemApps(): List<String> {
        if (!isDeviceOwner) return emptyList()
        val pm = context.packageManager
        val launchable = pm.queryIntentActivities(
            android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            }, 0
        ).map { it.activityInfo.packageName }.toSet()

        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { app ->
                (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                app.packageName != context.packageName &&
                app.packageName in launchable &&
                app.packageName !in PROTECTED_SYSTEM_APPS
            }
            .map { it.packageName }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun getUserApps(includeHidden: Boolean): List<String> {
        val flags = if (includeHidden)
            PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS
        else
            PackageManager.GET_META_DATA
        return context.packageManager
            .getInstalledApplications(flags)
            .filter { app ->
                (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
                app.packageName != context.packageName
            }
            .map { it.packageName }
    }

    companion object {
        private const val TAG = "ShelterManager"

        /** Permissions force-denied when an app is sheltered. */
        val PRIVACY_PERMISSIONS = listOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.BODY_SENSORS",
        )

        /** System apps that must never be hidden (would brick the device). */
        private val PROTECTED_SYSTEM_APPS = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.launcher",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.inputmethod.latin",
        )
    }
}
