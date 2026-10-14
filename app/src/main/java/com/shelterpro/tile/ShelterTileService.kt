package com.shelterpro.tile

import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.shelterpro.admin.ShelterManager
import com.shelterpro.model.DangerousPermissions
import com.shelterpro.model.ShelterPrefs
import com.shelterpro.util.ActivityLog
import com.shelterpro.util.SchedulesStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class ShelterTileService : TileService() {

    private val shelterManager by lazy { ShelterManager(this) }
    private val prefs by lazy { ShelterPrefs(this) }

    @Volatile private var isListening = false

    override fun onStartListening() {
        super.onStartListening()
        isListening = true
        // Do the package-manager scan off the main thread — QS must not block on ANR-sensitive callbacks
        Thread {
            if (isListening) updateTile()
        }.start()
    }

    override fun onStopListening() {
        isListening = false
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        // All checks (including isAdbReady TCP probe + getShelteredApps PM scan) are expensive.
        // Move the entire handler off the main thread to avoid ANR in QuickSettings.
        Thread {
            if (!shelterManager.isDeviceOwner && !shelterManager.isAdbReady) {
                qsTile?.state = Tile.STATE_UNAVAILABLE
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    qsTile?.subtitle = "Setup required"
                }
                qsTile?.updateTile()
                return@Thread
            }
            runCatching {
                val presets = runBlocking { SchedulesStore.loadPresets(applicationContext) }
                    .filter { it.packages.isNotEmpty() }
                if (presets.isNotEmpty()) {
                    val sharedPrefs = applicationContext
                        .getSharedPreferences("tile_state", Context.MODE_PRIVATE)
                    val lastIndex = sharedPrefs.getInt("last_preset_index", -1)
                    val nextIndex = (lastIndex + 1) % (presets.size + 1)
                    sharedPrefs.edit().putInt("last_preset_index", nextIndex).apply()
                    if (nextIndex == presets.size) {
                        shelterManager.unshelterAll()
                        ActivityLog.record(applicationContext, ActivityLog.Actions.BULK_THAW,
                            "", "QS tile cycle")
                        Log.i(TAG, "QS tile: thaw-all (cycle end)")
                    } else {
                        val preset = presets[nextIndex]
                        for (packageName in preset.packages) {
                            shelterManager.shelterApp(packageName, effectivePermissionsToBlock())
                        }
                        ActivityLog.record(applicationContext, ActivityLog.Actions.PRESET_APPLY,
                            "", "${preset.name} (QS tile)")
                        Log.i(TAG, "QS tile: applied preset '${preset.name}'")
                    }
                } else {
                    val hasSheltered = shelterManager.getShelteredApps().isNotEmpty()
                    if (hasSheltered) {
                        shelterManager.unshelterAll()
                        Log.i(TAG, "QS tile: unsheltered all")
                    } else {
                        shelterManager.shelterAll(effectivePermissionsToBlock())
                        Log.i(TAG, "QS tile: sheltered all")
                    }
                }
            }.onFailure { Log.e(TAG, "QS tile operation failed: $it") }
            // Only update tile if still listening — tile may have been dismissed
            if (isListening) updateTile()
        }.start()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val sheltered = runCatching { shelterManager.getShelteredApps().size }.getOrElse { 0 }
        tile.state = if (sheltered > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = if (sheltered > 0) "$sheltered frozen" else "All active"
        }
        tile.updateTile()
    }

    // runBlocking is OK here — we're already off the main thread (onClick wraps everything in
    // a Thread). DataStore reads are fast (microseconds for cached values).
    private fun effectivePermissionsToBlock(): List<String> = runBlocking {
        buildList {
            if (prefs.blockCamera.first()) add(DangerousPermissions.CAMERA)
            if (prefs.blockMicrophone.first()) add(DangerousPermissions.MICROPHONE)
            if (prefs.blockLocation.first()) {
                add(DangerousPermissions.LOCATION_FINE)
                add(DangerousPermissions.LOCATION_COARSE)
            }
            if (prefs.blockContacts.first()) {
                add(DangerousPermissions.CONTACTS_READ)
                add(DangerousPermissions.CONTACTS_WRITE)
            }
        }
    }

    companion object {
        private const val TAG = "ShelterTile"
    }
}
