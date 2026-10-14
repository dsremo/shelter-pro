package com.shelterpro.util

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.provider.Settings
import com.shelterpro.admin.ShelterDeviceAdminReceiver

object PermissionAuditor {

    data class AppPermission(
        val packageName: String,
        val label: String,
        val grantedDangerousPermissions: List<String>,
    )

    fun loadAppsWithDangerousPermissions(context: Context): List<AppPermission> {
        val packageManager = context.packageManager
        @Suppress("DEPRECATION")
        val packageInfos = packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val results = mutableListOf<AppPermission>()
        for (packageInfo in packageInfos) {
            val granted = collectGrantedDangerous(packageManager, packageInfo)
            if (granted.isEmpty()) continue
            val label = runCatching {
                packageManager.getApplicationLabel(packageInfo.applicationInfo!!).toString()
            }.getOrElse { packageInfo.packageName }
            results.add(AppPermission(packageInfo.packageName, label, granted))
        }
        results.sortBy { entry -> entry.label.lowercase() }
        return results
    }

    private fun collectGrantedDangerous(
        packageManager: PackageManager,
        packageInfo: PackageInfo,
    ): List<String> {
        val requestedPermissions = packageInfo.requestedPermissions ?: return emptyList()
        val requestedFlags = packageInfo.requestedPermissionsFlags ?: return emptyList()
        val granted = mutableListOf<String>()
        for (index in requestedPermissions.indices) {
            val permissionName = requestedPermissions[index]
            val isGranted = (requestedFlags[index] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            if (!isGranted) continue
            val isDangerous = runCatching {
                val permissionInfo: PermissionInfo = packageManager.getPermissionInfo(permissionName, 0)
                val protectionLevel = permissionInfo.protection
                protectionLevel == PermissionInfo.PROTECTION_DANGEROUS
            }.getOrElse { false }
            if (isDangerous) granted.add(permissionName)
        }
        return granted
    }

    fun shortPermissionLabel(fullPermission: String): String {
        val tail = fullPermission.substringAfterLast('.')
        return tail.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }

    fun tryRevoke(context: Context, packageName: String, permission: String): Boolean {
        val devicePolicyManager = context.getSystemService(Context.DEVICE_POLICY_SERVICE)
            as? DevicePolicyManager ?: return false
        if (!devicePolicyManager.isDeviceOwnerApp(context.packageName)) return false
        val adminComponent = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        return runCatching {
            devicePolicyManager.setPermissionGrantState(
                adminComponent, packageName, permission,
                DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
            )
        }.getOrElse { false }
    }

    data class SpecialAccessApp(val packageName: String, val label: String)

    fun loadNotificationListenerApps(context: Context): List<SpecialAccessApp> {
        val rawList = Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        ) ?: return emptyList()
        val packages = rawList.split(":").mapNotNull { entry ->
            entry.takeIf { it.isNotBlank() }?.substringBefore("/")
        }.distinct()
        return packagesToApps(context, packages)
    }

    fun loadAccessibilityApps(context: Context): List<SpecialAccessApp> {
        val rawList = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return emptyList()
        val packages = rawList.split(":").mapNotNull { entry ->
            entry.takeIf { it.isNotBlank() }?.substringBefore("/")
        }.distinct()
        return packagesToApps(context, packages)
    }

    private fun packagesToApps(context: Context, packageNames: List<String>): List<SpecialAccessApp> {
        val packageManager = context.packageManager
        return packageNames.mapNotNull { packageName ->
            runCatching {
                val appInfo = packageManager.getApplicationInfo(packageName, 0)
                SpecialAccessApp(packageName, packageManager.getApplicationLabel(appInfo).toString())
            }.getOrNull()
        }
    }
}
