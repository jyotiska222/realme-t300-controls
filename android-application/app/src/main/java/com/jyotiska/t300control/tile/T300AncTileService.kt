package com.jyotiska.t300control.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.NoiseMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class T300AncTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val repo = (applicationContext as T300Application).repository
        val connected = repo.isTargetAclConnected()
        updateTileUi(repo.state.value.noiseMode, connected)
    }

    override fun onClick() {
        super.onClick()
        val repo = (applicationContext as T300Application).repository
        if (!repo.isTargetAclConnected()) {
            updateTileUi(repo.state.value.noiseMode, false)
            return
        }
        val scope = tileScope ?: CoroutineScope(Dispatchers.Main + SupervisorJob()).also { tileScope = it }
        scope.launch {
            val next = repo.cycleNoiseMode(fromWidget = true)
            updateTileUi(next, repo.isTargetAclConnected())
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        tileScope?.cancel()
        tileScope = null
    }

    private fun updateTileUi(mode: NoiseMode, connected: Boolean) {
        val tile = qsTile ?: return
        tile.label = "Buds T300"
        if (!connected) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Disconnected"
            }
            tile.state = Tile.STATE_UNAVAILABLE
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = mode.label
            }
            tile.state = when (mode) {
                NoiseMode.ANC, NoiseMode.TRANSPARENCY -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
        }
        tile.updateTile()
    }
}
