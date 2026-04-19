package com.shelterpro.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.shelterpro.admin.ShelterManager

/**
 * Quick-Settings tile: tap to shelter all / unshelter all.
 * Long-press opens ShelterPro.
 */
class ShelterTileService : TileService() {

    private val shelterManager by lazy { ShelterManager(this) }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!shelterManager.isDeviceOwner) {
            qsTile?.state = Tile.STATE_UNAVAILABLE
            qsTile?.subtitle = "Setup required"
            qsTile?.updateTile()
            return
        }
        Thread {
            val hasSheltered = shelterManager.getShelteredApps().isNotEmpty()
            if (hasSheltered) {
                shelterManager.unshelterAll()
                Log.i(TAG, "QS tile: unsheltered all")
            } else {
                shelterManager.shelterAll()
                Log.i(TAG, "QS tile: sheltered all")
            }
            updateTile()
        }.start()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val sheltered = runCatching { shelterManager.getShelteredApps().size }.getOrElse { 0 }
        tile.state = if (sheltered > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (sheltered > 0) "$sheltered frozen" else "All active"
        tile.updateTile()
    }

    companion object {
        private const val TAG = "ShelterTile"
    }
}
