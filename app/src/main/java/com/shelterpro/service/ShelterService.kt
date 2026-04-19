package com.shelterpro.service

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Process
import android.os.UserManager
import android.util.Log
import androidx.lifecycle.LifecycleService
import com.shelterpro.IShelterHostService
import com.shelterpro.IShelterService
import com.shelterpro.ShelterApplication
import com.shelterpro.admin.ShelterDeviceAdminReceiver

/**
 * Runs INSIDE the work profile as Profile Owner.
 *
 * On startup it binds back to ShelterHostService in the parent (main) profile
 * using DevicePolicyManager.bindDeviceAdminServiceAsUser(), then hands its own
 * AIDL binder to the host so the main-profile UI can call into this service.
 */
class ShelterService : LifecycleService() {

    private val dpm: DevicePolicyManager by lazy { ShelterApplication.dpm() }
    private val adminComponent: ComponentName by lazy { ShelterApplication.adminComponent }
    private val isProfileOwner: Boolean by lazy { ShelterApplication.isProfileOwner() }

    // ── AIDL implementation ───────────────────────────────────────────────────

    private val binder = object : IShelterService.Stub() {

        override fun ping() {
            // No-op connectivity check
        }

        override fun stop() = stopSelf()

        // ── App discovery ────────────────────────────────────────────────────

        override fun getInstalledPackages(): List<String> =
            pm().getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { it.packageName }

        override fun getAllPackagesIncludingFrozen(): List<String> {
            if (!isProfileOwner) return emptyList()
            return pm().getInstalledApplications(
                PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS
            ).filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { it.packageName }
        }

        override fun getAvailableSystemApps(): List<String> {
            if (!isProfileOwner) return emptyList()
            return pm().getInstalledApplications(
                PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS
            ).filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
                .map { it.packageName }
        }

        // ── Freeze / thaw ────────────────────────────────────────────────────

        override fun freezeApp(packageName: String): Boolean {
            if (!isProfileOwner) return false
            return runCatching {
                dpm.setApplicationHidden(adminComponent, packageName, true)
                true
            }.getOrElse { false }
        }

        override fun unfreezeApp(packageName: String): Boolean {
            if (!isProfileOwner) return false
            return runCatching {
                dpm.setApplicationHidden(adminComponent, packageName, false)
                true
            }.getOrElse { false }
        }

        override fun isAppFrozen(packageName: String): Boolean {
            if (!isProfileOwner) return false
            return dpm.isApplicationHidden(adminComponent, packageName)
        }

        override fun freezeAll() {
            if (!isProfileOwner) return
            getInstalledPackages().forEach { pkg ->
                if (pkg != packageName) {
                    runCatching { dpm.setApplicationHidden(adminComponent, pkg, true) }
                }
            }
        }

        override fun unfreezeAll() {
            if (!isProfileOwner) return
            getAllPackagesIncludingFrozen().forEach { pkg ->
                if (pkg != packageName) {
                    runCatching { dpm.setApplicationHidden(adminComponent, pkg, false) }
                }
            }
        }

        // ── System apps ──────────────────────────────────────────────────────

        override fun enableSystemApp(packageName: String): Boolean {
            if (!isProfileOwner) return false
            return runCatching {
                dpm.enableSystemApp(adminComponent, packageName)
                true
            }.getOrElse { false }
        }

        override fun removeApp(packageName: String): Boolean {
            return runCatching {
                val intent = Intent(Intent.ACTION_DELETE).apply {
                    data = android.net.Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                true
            }.getOrElse { false }
        }

        // ── Permission management ────────────────────────────────────────────

        override fun getGrantedDangerousPermissions(packageName: String): List<String> {
            return runCatching {
                val info = pm().getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
                info.requestedPermissions?.filterIndexed { i, perm ->
                    val flags = info.requestedPermissionsFlags?.get(i) ?: 0
                    val granted = (flags and PackageManager.PERMISSION_GRANTED) != 0
                    if (!granted) return@filterIndexed false
                    runCatching {
                        pm().getPermissionInfo(perm, 0).protection ==
                                android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
                    }.getOrElse { false }
                } ?: emptyList()
            }.getOrElse { emptyList() }
        }

        override fun revokePermission(packageName: String, permission: String) {
            if (!isProfileOwner) return
            runCatching {
                dpm.setPermissionGrantState(
                    adminComponent, packageName, permission,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
                )
            }
        }

        override fun restorePermission(packageName: String, permission: String) {
            if (!isProfileOwner) return
            runCatching {
                dpm.setPermissionGrantState(
                    adminComponent, packageName, permission,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
                )
            }
        }

        // ── Work-profile toggle ──────────────────────────────────────────────

        override fun setWorkProfileEnabled(enabled: Boolean): Boolean {
            if (!isProfileOwner) return false
            return runCatching {
                // API 28+: suspend / unsuspend the entire profile
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    dpm.setProfileEnabled(adminComponent)
                }
                true
            }.getOrElse { false }
        }

        override fun isWorkProfileEnabled(): Boolean {
            return runCatching {
                !dpm.isOrganizationOwnedDeviceWithManagedProfile
            }.getOrElse { true }
        }

        // ── Metadata ─────────────────────────────────────────────────────────

        override fun getAppLabel(packageName: String): String {
            return runCatching {
                val info = pm().getApplicationInfo(packageName, PackageManager.GET_META_DATA)
                pm().getApplicationLabel(info).toString()
            }.getOrElse { packageName }
        }
    }

    // ── Service lifecycle ─────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "ShelterService created (isProfileOwner=$isProfileOwner)")
        if (isProfileOwner) {
            connectToMainProfile()
        }
    }

    override fun onBind(intent: Intent): IBinder {
        super.onBind(intent)
        return binder
    }

    /**
     * As Profile Owner, bind to ShelterHostService in the parent (main) profile
     * and register our binder so the main UI can call us.
     */
    private fun connectToMainProfile() {
        val um = getSystemService(Context.USER_SERVICE) as UserManager
        val parentHandle = um.getProfileParent(Process.myUserHandle()) ?: run {
            Log.w(TAG, "Could not find parent profile handle")
            return
        }

        val hostIntent = Intent(this, ShelterHostService::class.java)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                runCatching {
                    val host = IShelterHostService.Stub.asInterface(service)
                    host.registerWorkProfileService(binder)
                    Log.i(TAG, "Registered with ShelterHostService in main profile")
                }.onFailure { Log.e(TAG, "Failed to register with host: $it") }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.w(TAG, "Disconnected from ShelterHostService")
            }
        }

        val bound = dpm.bindDeviceAdminServiceAsUser(
            adminComponent,
            hostIntent,
            conn,
            Context.BIND_AUTO_CREATE,
            parentHandle
        )
        if (!bound) Log.e(TAG, "bindDeviceAdminServiceAsUser returned false")
    }

    private fun pm(): PackageManager = packageManager

    companion object {
        private const val TAG = "ShelterService"
    }
}
