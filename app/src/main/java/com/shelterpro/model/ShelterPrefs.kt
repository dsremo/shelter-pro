package com.shelterpro.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("shelter_prefs")

/** Persists user settings using DataStore. */
class ShelterPrefs(private val context: Context) {

    private object Keys {
        val AUTO_FREEZE_ON_LOCK = booleanPreferencesKey("auto_freeze_on_lock")
        val BLOCK_INTERNET = booleanPreferencesKey("block_internet")
        val BLOCK_CAMERA = booleanPreferencesKey("block_camera")
        val BLOCK_MICROPHONE = booleanPreferencesKey("block_microphone")
        val BLOCK_LOCATION = booleanPreferencesKey("block_location")
        val BLOCK_CONTACTS = booleanPreferencesKey("block_contacts")
        val PLAY_STORE_UNINSTALL_INITIALIZED = booleanPreferencesKey("play_store_uninstall_initialized")
        val AUTO_FREEZE_EXCEPTIONS = stringSetPreferencesKey("auto_freeze_exceptions")
        val THAW_ON_SCREEN_ON = booleanPreferencesKey("thaw_on_screen_on")
        val LAST_AUTO_FROZEN_SET = stringSetPreferencesKey("last_auto_frozen_set")
        val AUTO_FREEZE_DELAY_SEC = intPreferencesKey("auto_freeze_delay_sec")
        val EXEMPT_CURRENT_APP_ON_LOCK = booleanPreferencesKey("exempt_current_app_on_lock")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val PROTECT_RECOMMENDED_APPS = booleanPreferencesKey("protect_recommended_apps")
        val TOR_ROUTING_ENABLED = booleanPreferencesKey("tor_routing_enabled")
        val SHOW_SYSTEM_APPS_IN_LIST = booleanPreferencesKey("show_system_apps_in_list")
        val FREEZE_SCHEDULES_JSON = stringPreferencesKey("freeze_schedules_json")
        val FREEZE_PRESETS_JSON = stringPreferencesKey("freeze_presets_json")
        val NETWORK_POLICIES_JSON = stringPreferencesKey("network_policies_json")
        val NOTIFICATION_SUPPRESS_PACKAGES = stringSetPreferencesKey("notification_suppress_packages")
        val ACTIVITY_LOG_JSON = stringPreferencesKey("activity_log_json")
        val SUGGEST_FREEZE_THRESHOLD_DAYS = intPreferencesKey("suggest_freeze_threshold_days")
        val SUGGEST_FREEZE_DISMISSED = stringSetPreferencesKey("suggest_freeze_dismissed")
        val VPN_BYPASS_PACKAGES = stringSetPreferencesKey("vpn_bypass_packages")
        val ACTIVITY_LOG_ENABLED = booleanPreferencesKey("activity_log_enabled")
        val NOTIFICATION_LISTENER_ENABLED = booleanPreferencesKey("notification_listener_enabled")
        val APP_LOCK_LOCKED_PACKAGES = stringSetPreferencesKey("app_lock_locked_packages")
        val APP_LOCK_OVERLAY_ENABLED = booleanPreferencesKey("app_lock_overlay_enabled")
        val LAUNCHER_HIDDEN_PACKAGES = stringSetPreferencesKey("launcher_hidden_packages")
        val RUNTIME_PERMISSION_REVOKES_JSON = stringPreferencesKey("runtime_permission_revokes_json")
        val GEOFENCES_JSON = stringPreferencesKey("geofences_json")
        val WIFI_WHITELIST_JSON = stringPreferencesKey("wifi_whitelist_json")
        val DATA_USAGE_LIMITS_JSON = stringPreferencesKey("data_usage_limits_json")
        val LOCKDOWN_KEEP_PACKAGES = stringSetPreferencesKey("lockdown_keep_packages")
        val STEALTH_MODE_ENABLED = booleanPreferencesKey("stealth_mode_enabled")
        val NOTIFICATION_SNOOZE_JSON = stringPreferencesKey("notification_snooze_json")
        val LOCKDOWN_PRE_SNAPSHOT_JSON = stringPreferencesKey("lockdown_pre_snapshot_json")
    }

    val autoFreezeOnLock: Flow<Boolean> = pref(Keys.AUTO_FREEZE_ON_LOCK, false)
    val blockInternet: Flow<Boolean> = pref(Keys.BLOCK_INTERNET, false)
    val blockCamera: Flow<Boolean> = pref(Keys.BLOCK_CAMERA, true)
    val blockMicrophone: Flow<Boolean> = pref(Keys.BLOCK_MICROPHONE, true)
    val blockLocation: Flow<Boolean> = pref(Keys.BLOCK_LOCATION, true)
    val blockContacts: Flow<Boolean> = pref(Keys.BLOCK_CONTACTS, true)
    val playStoreUninstallInitialized: Flow<Boolean> = pref(Keys.PLAY_STORE_UNINSTALL_INITIALIZED, false)
    val autoFreezeExceptions: Flow<Set<String>> = pref(Keys.AUTO_FREEZE_EXCEPTIONS, emptySet())
    val thawOnScreenOn: Flow<Boolean> = pref(Keys.THAW_ON_SCREEN_ON, false)
    val lastAutoFrozenSet: Flow<Set<String>> = pref(Keys.LAST_AUTO_FROZEN_SET, emptySet())
    val autoFreezeDelaySec: Flow<Int> = pref(Keys.AUTO_FREEZE_DELAY_SEC, 30)
    val exemptCurrentAppOnLock: Flow<Boolean> = pref(Keys.EXEMPT_CURRENT_APP_ON_LOCK, true)
    val appLockEnabled: Flow<Boolean> = pref(Keys.APP_LOCK_ENABLED, false)
    val protectRecommendedApps: Flow<Boolean> = pref(Keys.PROTECT_RECOMMENDED_APPS, false)
    val torRoutingEnabled: Flow<Boolean> = pref(Keys.TOR_ROUTING_ENABLED, false)
    val showSystemAppsInList: Flow<Boolean> = pref(Keys.SHOW_SYSTEM_APPS_IN_LIST, false)
    val freezeSchedulesJson: Flow<String> = pref(Keys.FREEZE_SCHEDULES_JSON, "[]")
    val freezePresetsJson: Flow<String> = pref(Keys.FREEZE_PRESETS_JSON, "[]")
    val networkPoliciesJson: Flow<String> = pref(Keys.NETWORK_POLICIES_JSON, "{}")
    val notificationSuppressPackages: Flow<Set<String>> = pref(Keys.NOTIFICATION_SUPPRESS_PACKAGES, emptySet())
    val activityLogJson: Flow<String> = pref(Keys.ACTIVITY_LOG_JSON, "[]")
    val suggestFreezeThresholdDays: Flow<Int> = pref(Keys.SUGGEST_FREEZE_THRESHOLD_DAYS, 14)
    val suggestFreezeDismissed: Flow<Set<String>> = pref(Keys.SUGGEST_FREEZE_DISMISSED, emptySet())
    val vpnBypassPackages: Flow<Set<String>> = pref(Keys.VPN_BYPASS_PACKAGES, emptySet())
    val activityLogEnabled: Flow<Boolean> = pref(Keys.ACTIVITY_LOG_ENABLED, true)
    val notificationListenerEnabled: Flow<Boolean> = pref(Keys.NOTIFICATION_LISTENER_ENABLED, false)
    val appLockLockedPackages: Flow<Set<String>> = pref(Keys.APP_LOCK_LOCKED_PACKAGES, emptySet())
    val appLockOverlayEnabled: Flow<Boolean> = pref(Keys.APP_LOCK_OVERLAY_ENABLED, false)
    val launcherHiddenPackages: Flow<Set<String>> = pref(Keys.LAUNCHER_HIDDEN_PACKAGES, emptySet())
    val runtimePermissionRevokesJson: Flow<String> = pref(Keys.RUNTIME_PERMISSION_REVOKES_JSON, "{}")
    val geofencesJson: Flow<String> = pref(Keys.GEOFENCES_JSON, "[]")
    val wifiWhitelistJson: Flow<String> = pref(Keys.WIFI_WHITELIST_JSON, "{}")
    val dataUsageLimitsJson: Flow<String> = pref(Keys.DATA_USAGE_LIMITS_JSON, "{}")
    val lockdownKeepPackages: Flow<Set<String>> = pref(Keys.LOCKDOWN_KEEP_PACKAGES, emptySet())
    val stealthModeEnabled: Flow<Boolean> = pref(Keys.STEALTH_MODE_ENABLED, false)
    val notificationSnoozeJson: Flow<String> = pref(Keys.NOTIFICATION_SNOOZE_JSON, "{}")
    val lockdownPreSnapshotJson: Flow<String> = pref(Keys.LOCKDOWN_PRE_SNAPSHOT_JSON, "[]")

    suspend fun setAutoFreezeOnLock(v: Boolean) {
        set(Keys.AUTO_FREEZE_ON_LOCK, v)
        writeDeviceProtectedBoolean(KEY_AUTO_FREEZE_ON_LOCK_DE, v)
    }
    suspend fun setAutoFreezeExceptions(v: Set<String>) = set(Keys.AUTO_FREEZE_EXCEPTIONS, v)
    suspend fun setThawOnScreenOn(v: Boolean) {
        set(Keys.THAW_ON_SCREEN_ON, v)
        writeDeviceProtectedBoolean(KEY_THAW_ON_SCREEN_ON_DE, v)
    }
    suspend fun setLastAutoFrozenSet(v: Set<String>) = set(Keys.LAST_AUTO_FROZEN_SET, v)
    suspend fun setAutoFreezeDelaySec(v: Int) = set(Keys.AUTO_FREEZE_DELAY_SEC, v)
    suspend fun setExemptCurrentAppOnLock(v: Boolean) = set(Keys.EXEMPT_CURRENT_APP_ON_LOCK, v)
    suspend fun setAppLockEnabled(v: Boolean) = set(Keys.APP_LOCK_ENABLED, v)
    suspend fun setProtectRecommendedApps(v: Boolean) = set(Keys.PROTECT_RECOMMENDED_APPS, v)
    suspend fun setTorRoutingEnabled(v: Boolean) = set(Keys.TOR_ROUTING_ENABLED, v)
    suspend fun setShowSystemAppsInList(v: Boolean) = set(Keys.SHOW_SYSTEM_APPS_IN_LIST, v)
    suspend fun setBlockInternet(v: Boolean) = set(Keys.BLOCK_INTERNET, v)
    suspend fun setBlockCamera(v: Boolean) = set(Keys.BLOCK_CAMERA, v)
    suspend fun setBlockMicrophone(v: Boolean) = set(Keys.BLOCK_MICROPHONE, v)
    suspend fun setBlockLocation(v: Boolean) = set(Keys.BLOCK_LOCATION, v)
    suspend fun setBlockContacts(v: Boolean) = set(Keys.BLOCK_CONTACTS, v)
    suspend fun setPlayStoreUninstallInitialized(v: Boolean) = set(Keys.PLAY_STORE_UNINSTALL_INITIALIZED, v)
    suspend fun setFreezeSchedulesJson(v: String) = set(Keys.FREEZE_SCHEDULES_JSON, v)
    suspend fun setFreezePresetsJson(v: String) = set(Keys.FREEZE_PRESETS_JSON, v)
    suspend fun setNetworkPoliciesJson(v: String) = set(Keys.NETWORK_POLICIES_JSON, v)
    suspend fun setNotificationSuppressPackages(v: Set<String>) = set(Keys.NOTIFICATION_SUPPRESS_PACKAGES, v)
    suspend fun setActivityLogJson(v: String) = set(Keys.ACTIVITY_LOG_JSON, v)
    suspend fun setSuggestFreezeThresholdDays(v: Int) = set(Keys.SUGGEST_FREEZE_THRESHOLD_DAYS, v)
    suspend fun setSuggestFreezeDismissed(v: Set<String>) = set(Keys.SUGGEST_FREEZE_DISMISSED, v)
    suspend fun setVpnBypassPackages(v: Set<String>) = set(Keys.VPN_BYPASS_PACKAGES, v)
    suspend fun setActivityLogEnabled(v: Boolean) = set(Keys.ACTIVITY_LOG_ENABLED, v)
    suspend fun setNotificationListenerEnabled(v: Boolean) = set(Keys.NOTIFICATION_LISTENER_ENABLED, v)
    suspend fun setAppLockLockedPackages(v: Set<String>) = set(Keys.APP_LOCK_LOCKED_PACKAGES, v)
    suspend fun setAppLockOverlayEnabled(v: Boolean) = set(Keys.APP_LOCK_OVERLAY_ENABLED, v)
    suspend fun setLauncherHiddenPackages(v: Set<String>) = set(Keys.LAUNCHER_HIDDEN_PACKAGES, v)
    suspend fun setRuntimePermissionRevokesJson(v: String) = set(Keys.RUNTIME_PERMISSION_REVOKES_JSON, v)
    suspend fun setGeofencesJson(v: String) = set(Keys.GEOFENCES_JSON, v)
    suspend fun setWifiWhitelistJson(v: String) = set(Keys.WIFI_WHITELIST_JSON, v)
    suspend fun setDataUsageLimitsJson(v: String) = set(Keys.DATA_USAGE_LIMITS_JSON, v)
    suspend fun setLockdownKeepPackages(v: Set<String>) = set(Keys.LOCKDOWN_KEEP_PACKAGES, v)
    suspend fun setStealthModeEnabled(v: Boolean) = set(Keys.STEALTH_MODE_ENABLED, v)
    suspend fun setNotificationSnoozeJson(v: String) = set(Keys.NOTIFICATION_SNOOZE_JSON, v)
    suspend fun setLockdownPreSnapshotJson(v: String) = set(Keys.LOCKDOWN_PRE_SNAPSHOT_JSON, v)

    private fun <T> pref(key: Preferences.Key<T>, default: T): Flow<T> =
        context.dataStore.data.map { it[key] ?: default }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    private fun writeDeviceProtectedBoolean(key: String, value: Boolean) {
        runCatching {
            val deCtx = context.createDeviceProtectedStorageContext()
            deCtx.getSharedPreferences(DE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(key, value)
                .apply()
        }
    }

    companion object {
        const val DE_PREFS_NAME = "shelter_prefs_de"
        const val KEY_AUTO_FREEZE_ON_LOCK_DE = "auto_freeze_on_lock"
        const val KEY_THAW_ON_SCREEN_ON_DE = "thaw_on_screen_on"

        fun readDeviceProtectedBoolean(context: Context, key: String, default: Boolean): Boolean = runCatching {
            val deCtx = context.createDeviceProtectedStorageContext()
            deCtx.getSharedPreferences(DE_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(key, default)
        }.getOrElse { default }

        fun writeDeviceProtectedBoolean(context: Context, key: String, value: Boolean) {
            runCatching {
                val deCtx = context.createDeviceProtectedStorageContext()
                deCtx.getSharedPreferences(DE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(key, value)
                    .apply()
            }
        }
    }
}
