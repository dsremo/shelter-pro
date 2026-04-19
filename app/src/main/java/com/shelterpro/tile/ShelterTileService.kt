package com.shelterpro.tile

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.shelterpro.IShelterHostService
import com.shelterpro.IShelterService
import com.shelterpro.service.ShelterHostService

/**
 * Quick-Settings tile that toggles the work profile on/off in one tap.
 * Appears in the notification shade after the user adds it via QS editing.
 */
class ShelterTileService : TileService() {

    private var hostService: IShelterHostService? = null

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            hostService = IShelterHostService.Stub.asInterface(binder)
            updateTile()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            hostService = null
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        bindService(
            Intent(this, ShelterHostService::class.java),
            conn,
            Context.BIND_AUTO_CREATE
        )
    }

    override fun onStopListening() {
        super.onStopListening()
        runCatching { unbindService(conn) }
        hostService = null
    }

    override fun onClick() {
        super.onClick()
        val shelterService = hostService?.workProfileService
        if (shelterService == null) {
            qsTile?.state = Tile.STATE_UNAVAILABLE
            qsTile?.updateTile()
            return
        }
        Thread {
            runCatching {
                val current = shelterService.isWorkProfileEnabled()
                shelterService.setWorkProfileEnabled(!current)
                updateTile()
            }.onFailure { Log.e(TAG, "Toggle failed: $it") }
        }.start()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        Thread {
            val shelterService = hostService?.workProfileService
            val enabled = runCatching { shelterService?.isWorkProfileEnabled() }.getOrElse { true } ?: true
            tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.subtitle = if (enabled) "Active" else "Frozen"
            tile.updateTile()
        }.start()
    }

    companion object {
        private const val TAG = "ShelterTile"
    }
}
