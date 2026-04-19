package com.shelterpro.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
    }

    val autoFreezeOnLock: Flow<Boolean> = pref(Keys.AUTO_FREEZE_ON_LOCK, true)
    val blockInternet: Flow<Boolean> = pref(Keys.BLOCK_INTERNET, true)
    val blockCamera: Flow<Boolean> = pref(Keys.BLOCK_CAMERA, true)
    val blockMicrophone: Flow<Boolean> = pref(Keys.BLOCK_MICROPHONE, true)
    val blockLocation: Flow<Boolean> = pref(Keys.BLOCK_LOCATION, true)
    val blockContacts: Flow<Boolean> = pref(Keys.BLOCK_CONTACTS, true)

    suspend fun setAutoFreezeOnLock(v: Boolean) = set(Keys.AUTO_FREEZE_ON_LOCK, v)
    suspend fun setBlockInternet(v: Boolean) = set(Keys.BLOCK_INTERNET, v)
    suspend fun setBlockCamera(v: Boolean) = set(Keys.BLOCK_CAMERA, v)
    suspend fun setBlockMicrophone(v: Boolean) = set(Keys.BLOCK_MICROPHONE, v)
    suspend fun setBlockLocation(v: Boolean) = set(Keys.BLOCK_LOCATION, v)
    suspend fun setBlockContacts(v: Boolean) = set(Keys.BLOCK_CONTACTS, v)

    private fun <T> pref(key: Preferences.Key<T>, default: T): Flow<T> =
        context.dataStore.data.map { it[key] ?: default }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
