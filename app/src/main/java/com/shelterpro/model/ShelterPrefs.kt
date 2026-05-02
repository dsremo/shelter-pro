package com.shelterpro.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

    suspend fun setAutoFreezeOnLock(v: Boolean) = set(Keys.AUTO_FREEZE_ON_LOCK, v)
    suspend fun setAutoFreezeExceptions(v: Set<String>) = set(Keys.AUTO_FREEZE_EXCEPTIONS, v)
    suspend fun setThawOnScreenOn(v: Boolean) = set(Keys.THAW_ON_SCREEN_ON, v)
    suspend fun setLastAutoFrozenSet(v: Set<String>) = set(Keys.LAST_AUTO_FROZEN_SET, v)
    suspend fun setAutoFreezeDelaySec(v: Int) = set(Keys.AUTO_FREEZE_DELAY_SEC, v)
    suspend fun setExemptCurrentAppOnLock(v: Boolean) = set(Keys.EXEMPT_CURRENT_APP_ON_LOCK, v)
    suspend fun setAppLockEnabled(v: Boolean) = set(Keys.APP_LOCK_ENABLED, v)
    suspend fun setBlockInternet(v: Boolean) = set(Keys.BLOCK_INTERNET, v)
    suspend fun setBlockCamera(v: Boolean) = set(Keys.BLOCK_CAMERA, v)
    suspend fun setBlockMicrophone(v: Boolean) = set(Keys.BLOCK_MICROPHONE, v)
    suspend fun setBlockLocation(v: Boolean) = set(Keys.BLOCK_LOCATION, v)
    suspend fun setBlockContacts(v: Boolean) = set(Keys.BLOCK_CONTACTS, v)
    suspend fun setPlayStoreUninstallInitialized(v: Boolean) = set(Keys.PLAY_STORE_UNINSTALL_INITIALIZED, v)

    private fun <T> pref(key: Preferences.Key<T>, default: T): Flow<T> =
        context.dataStore.data.map { it[key] ?: default }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
