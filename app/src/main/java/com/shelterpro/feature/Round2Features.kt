package com.shelterpro.feature

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.util.Log
import com.shelterpro.admin.ShelterDeviceAdminReceiver
import com.shelterpro.admin.ShelterManager
import com.shelterpro.model.ShelterPrefs
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

object LauncherHider {

    fun setHidden(context: Context, packageName: String, hide: Boolean): Boolean {
        if (packageName == context.packageName) return false
        val devicePolicyManager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        if (!devicePolicyManager.isDeviceOwnerApp(context.packageName)) return false
        return runCatching {
            devicePolicyManager.setApplicationHidden(adminComponent, packageName, hide)
        }.getOrElse {
            Log.e("LauncherHider", "setApplicationHidden failed for $packageName: $it")
            false
        }
    }

    suspend fun toggle(context: Context, packageName: String) {
        val prefs = ShelterPrefs(context.applicationContext)
        val current = prefs.launcherHiddenPackages.first().toMutableSet()
        val wantHidden = packageName !in current
        if (setHidden(context, packageName, wantHidden)) {
            if (wantHidden) current.add(packageName) else current.remove(packageName)
            prefs.setLauncherHiddenPackages(current)
        }
    }
}

object RuntimePermissionControl {

    val SUPPORTED_PERMISSIONS = listOf(
        "android.permission.CAMERA" to "Camera",
        "android.permission.RECORD_AUDIO" to "Microphone",
        "android.permission.ACCESS_FINE_LOCATION" to "Location (fine)",
        "android.permission.ACCESS_COARSE_LOCATION" to "Location (coarse)",
        "android.permission.READ_CONTACTS" to "Contacts",
        "android.permission.READ_SMS" to "SMS",
        "android.permission.READ_CALL_LOG" to "Call log",
        "android.permission.BODY_SENSORS" to "Body sensors",
    )

    fun setPermissionDenied(context: Context, packageName: String, permission: String, denied: Boolean): Boolean {
        val devicePolicyManager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        if (!devicePolicyManager.isDeviceOwnerApp(context.packageName)) return false
        val grantState = if (denied)
            DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
        else
            DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
        return runCatching {
            devicePolicyManager.setPermissionGrantState(adminComponent, packageName, permission, grantState)
        }.getOrElse { false }
    }

    suspend fun loadRevokes(context: Context): Map<String, Set<String>> {
        val prefs = ShelterPrefs(context.applicationContext)
        val rawJson = prefs.runtimePermissionRevokesJson.first()
        return parseRevokes(rawJson)
    }

    fun parseRevokes(rawJson: String): Map<String, Set<String>> = runCatching {
        val rootObject = JSONObject(rawJson)
        val outputMap = mutableMapOf<String, Set<String>>()
        val keys = rootObject.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            val permissionArray = rootObject.getJSONArray(packageName)
            val permissions = mutableSetOf<String>()
            for (index in 0 until permissionArray.length()) {
                permissions.add(permissionArray.getString(index))
            }
            outputMap[packageName] = permissions
        }
        outputMap
    }.getOrElse { emptyMap() }

    suspend fun saveRevokes(context: Context, revokes: Map<String, Set<String>>) {
        val rootObject = JSONObject()
        for ((packageName, permissions) in revokes) {
            val permissionArray = JSONArray()
            for (permission in permissions) permissionArray.put(permission)
            rootObject.put(packageName, permissionArray)
        }
        ShelterPrefs(context.applicationContext).setRuntimePermissionRevokesJson(rootObject.toString())
    }

    suspend fun toggle(context: Context, packageName: String, permission: String) {
        val current = loadRevokes(context).toMutableMap()
        val perPackage = current[packageName]?.toMutableSet() ?: mutableSetOf()
        val wantDenied = permission !in perPackage
        if (setPermissionDenied(context, packageName, permission, wantDenied)) {
            if (wantDenied) perPackage.add(permission) else perPackage.remove(permission)
            if (perPackage.isEmpty()) current.remove(packageName) else current[packageName] = perPackage
            saveRevokes(context, current)
        }
    }
}

data class Geofence(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val packagesToFreeze: Set<String>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("latitude", latitude)
        put("longitude", longitude)
        put("radius", radiusMeters)
        put("packages", JSONArray().also { for (pkg in packagesToFreeze) it.put(pkg) })
    }
    companion object {
        fun fromJson(jsonObject: JSONObject): Geofence {
            val packageArray = jsonObject.getJSONArray("packages")
            val packageSet = mutableSetOf<String>()
            for (index in 0 until packageArray.length()) packageSet.add(packageArray.getString(index))
            return Geofence(
                id = jsonObject.getString("id"),
                name = jsonObject.getString("name"),
                latitude = jsonObject.getDouble("latitude"),
                longitude = jsonObject.getDouble("longitude"),
                radiusMeters = jsonObject.getDouble("radius"),
                packagesToFreeze = packageSet,
            )
        }
    }
}

object GeofenceStore {

    suspend fun load(context: Context): List<Geofence> {
        val rawJson = ShelterPrefs(context.applicationContext).geofencesJson.first()
        return parse(rawJson)
    }

    fun parse(rawJson: String): List<Geofence> = runCatching {
        val jsonArray = JSONArray(rawJson)
        val outputList = mutableListOf<Geofence>()
        for (index in 0 until jsonArray.length()) {
            outputList.add(Geofence.fromJson(jsonArray.getJSONObject(index)))
        }
        outputList
    }.getOrElse { emptyList() }

    suspend fun save(context: Context, geofences: List<Geofence>) {
        val jsonArray = JSONArray()
        for (fence in geofences) jsonArray.put(fence.toJson())
        ShelterPrefs(context.applicationContext).setGeofencesJson(jsonArray.toString())
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusMeters = 6_371_000.0
        val deltaLat = Math.toRadians(lat2 - lat1)
        val deltaLon = Math.toRadians(lon2 - lon1)
        val haversine = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2)
        val centralAngle = 2 * Math.atan2(Math.sqrt(haversine), Math.sqrt(1 - haversine))
        return earthRadiusMeters * centralAngle
    }
}

object WifiWhitelistStore {

    suspend fun load(context: Context): Map<String, Set<String>> {
        val rawJson = ShelterPrefs(context.applicationContext).wifiWhitelistJson.first()
        return parse(rawJson)
    }

    fun parse(rawJson: String): Map<String, Set<String>> = runCatching {
        val rootObject = JSONObject(rawJson)
        val outputMap = mutableMapOf<String, Set<String>>()
        val keys = rootObject.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            val ssidArray = rootObject.getJSONArray(packageName)
            val ssidSet = mutableSetOf<String>()
            for (index in 0 until ssidArray.length()) ssidSet.add(ssidArray.getString(index))
            outputMap[packageName] = ssidSet
        }
        outputMap
    }.getOrElse { emptyMap() }

    suspend fun save(context: Context, whitelist: Map<String, Set<String>>) {
        val rootObject = JSONObject()
        for ((packageName, ssidSet) in whitelist) {
            val ssidArray = JSONArray()
            for (ssid in ssidSet) ssidArray.put(ssid)
            rootObject.put(packageName, ssidArray)
        }
        ShelterPrefs(context.applicationContext).setWifiWhitelistJson(rootObject.toString())
    }

    @Suppress("DEPRECATION")
    fun currentSsid(context: Context): String? = runCatching {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return@runCatching null
        val rawSsid = wifiManager.connectionInfo?.ssid ?: return@runCatching null
        if (rawSsid == "<unknown ssid>") return@runCatching null
        rawSsid.trim('"')
    }.getOrElse { null }

    fun shouldFreezeOnCurrentNetwork(currentSsid: String?, allowedSsids: Set<String>): Boolean {
        if (allowedSsids.isEmpty()) return false
        return currentSsid !in allowedSsids
    }
}

data class DataUsageLimit(
    val packageName: String,
    val dailyLimitMb: Int,
    val freezeOnExceed: Boolean,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("packageName", packageName)
        put("dailyLimitMb", dailyLimitMb)
        put("freezeOnExceed", freezeOnExceed)
    }
    companion object {
        fun fromJson(jsonObject: JSONObject) = DataUsageLimit(
            packageName = jsonObject.getString("packageName"),
            dailyLimitMb = jsonObject.getInt("dailyLimitMb"),
            freezeOnExceed = jsonObject.getBoolean("freezeOnExceed"),
        )
    }
}

object DataUsageLimitStore {

    suspend fun load(context: Context): Map<String, DataUsageLimit> {
        val rawJson = ShelterPrefs(context.applicationContext).dataUsageLimitsJson.first()
        return parse(rawJson)
    }

    fun parse(rawJson: String): Map<String, DataUsageLimit> = runCatching {
        val rootObject = JSONObject(rawJson)
        val outputMap = mutableMapOf<String, DataUsageLimit>()
        val keys = rootObject.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            outputMap[packageName] = DataUsageLimit.fromJson(rootObject.getJSONObject(packageName))
        }
        outputMap
    }.getOrElse { emptyMap() }

    suspend fun save(context: Context, limits: Map<String, DataUsageLimit>) {
        val rootObject = JSONObject()
        for ((packageName, limit) in limits) {
            rootObject.put(packageName, limit.toJson())
        }
        ShelterPrefs(context.applicationContext).setDataUsageLimitsJson(rootObject.toString())
    }
}

object LockdownMode {

    val ESSENTIAL_PACKAGE_PATTERNS = setOf(
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.messaging",
        "com.google.android.apps.messaging",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.motorola.dialer",
        "com.motorola.messaging",
        "com.samsung.android.dialer",
        "com.samsung.android.messaging",
    )

    suspend fun enterLockdown(context: Context, shelterManager: ShelterManager) {
        val prefs = ShelterPrefs(context.applicationContext)
        val userKeepers = prefs.lockdownKeepPackages.first()
        val packageManager = context.packageManager
        val priorFrozen = shelterManager.getShelteredApps().toSet()
        runCatching {
            prefs.setLockdownPreSnapshotJson(
                JSONArray().also { for (pkg in priorFrozen) it.put(pkg) }.toString()
            )
        }
        @Suppress("DEPRECATION")
        val installedApps = packageManager.getInstalledApplications(0)
        val targetsToFreeze = installedApps
            .map { it.packageName }
            .filter { candidate ->
                candidate !in ESSENTIAL_PACKAGE_PATTERNS &&
                    candidate !in userKeepers &&
                    candidate != context.packageName &&
                    shelterManager.rejectShelterReason(candidate) == null
            }
        for (target in targetsToFreeze) {
            shelterManager.shelterApp(target)
        }
    }

    suspend fun exitLockdown(context: Context, shelterManager: ShelterManager) {
        val prefs = ShelterPrefs(context.applicationContext)
        val snapshotJson = prefs.lockdownPreSnapshotJson.first()
        val priorFrozen = runCatching {
            val jsonArray = JSONArray(snapshotJson)
            val outputSet = mutableSetOf<String>()
            for (index in 0 until jsonArray.length()) outputSet.add(jsonArray.getString(index))
            outputSet
        }.getOrElse { emptySet<String>() }
        val currentlyFrozen = shelterManager.getShelteredApps()
        val toThaw = currentlyFrozen.filter { it !in priorFrozen }
        shelterManager.unshelterBatch(toThaw)
        prefs.setLockdownPreSnapshotJson("[]")
    }
}

object StealthMode {

    fun setSelfHidden(context: Context, hide: Boolean): Boolean {
        val packageManager = context.packageManager
        val launcherComponent = ComponentName(context, "com.shelterpro.MainActivity")
        val newState = if (hide)
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        else
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        return runCatching {
            packageManager.setComponentEnabledSetting(
                launcherComponent, newState, PackageManager.DONT_KILL_APP
            )
            true
        }.getOrElse {
            Log.e("StealthMode", "setComponentEnabledSetting failed: $it")
            false
        }
    }
}

data class NotificationSnooze(
    val packageName: String,
    val snoozeUntilEpochMs: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("packageName", packageName)
        put("snoozeUntilEpochMs", snoozeUntilEpochMs)
    }
    companion object {
        fun fromJson(jsonObject: JSONObject) = NotificationSnooze(
            packageName = jsonObject.getString("packageName"),
            snoozeUntilEpochMs = jsonObject.getLong("snoozeUntilEpochMs"),
        )
    }
}

object NotificationSnoozeStore {

    suspend fun load(context: Context): Map<String, NotificationSnooze> {
        val rawJson = ShelterPrefs(context.applicationContext).notificationSnoozeJson.first()
        return parse(rawJson)
    }

    fun parse(rawJson: String): Map<String, NotificationSnooze> = runCatching {
        val rootObject = JSONObject(rawJson)
        val outputMap = mutableMapOf<String, NotificationSnooze>()
        val keys = rootObject.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            outputMap[packageName] = NotificationSnooze.fromJson(rootObject.getJSONObject(packageName))
        }
        outputMap
    }.getOrElse { emptyMap() }

    suspend fun save(context: Context, entries: Map<String, NotificationSnooze>) {
        val rootObject = JSONObject()
        for ((packageName, snooze) in entries) {
            rootObject.put(packageName, snooze.toJson())
        }
        ShelterPrefs(context.applicationContext).setNotificationSnoozeJson(rootObject.toString())
    }

    suspend fun pruneExpired(context: Context) {
        val current = load(context)
        val now = System.currentTimeMillis()
        val pruned = current.filter { (_, snooze) -> snooze.snoozeUntilEpochMs > now }
        if (pruned.size != current.size) save(context, pruned)
    }

    suspend fun isSnoozed(context: Context, packageName: String): Boolean {
        val current = load(context)
        val snooze = current[packageName] ?: return false
        return snooze.snoozeUntilEpochMs > System.currentTimeMillis()
    }
}

object CountdownFreeze {

    val DEFAULT_COUNTDOWN_SEC = 5
}
