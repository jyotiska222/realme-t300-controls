package com.jyotiska.t300control.tile

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jyotiska.t300control.R
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.widget.T300WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 3-stage Control Center / Quick Settings tile cycling:
 * ANC (Noise cancellation) -> Off -> Transparency -> ANC.
 */
class T300AncTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope?.cancel()
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob()).also { tileScope = it }
        val repo = (applicationContext as T300Application).repository

        scope.launch {
            repo.state.collect { st ->
                val connected = st.isConnected || repo.isTargetAclConnected()
                updateTileUi(st.noiseMode, connected)
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val repo = (applicationContext as T300Application).repository
        val scope = tileScope ?: CoroutineScope(Dispatchers.Main + SupervisorJob()).also { tileScope = it }

        if (!repo.isTargetAclConnected() && !repo.state.value.isConnected) {
            updateTileUi(repo.state.value.noiseMode, connected = false)
            scope.launch {
                repo.connectAndRefresh(disconnectAfter = true)
                repo.flushPersist()
                val connected = repo.isTargetAclConnected() || repo.state.value.isConnected
                updateTileUi(repo.state.value.noiseMode, connected)
                T300WidgetUpdater.updateAll(applicationContext)
            }
            return
        }

        // Optimistically show the next stage in the 3-step cycle immediately.
        val order = NoiseMode.primaryModes
        val curIdx = order.indexOf(repo.state.value.noiseMode)
        val optimisticNext = order[(curIdx + 1) % order.size]
        updateTileUi(optimisticNext, connected = true)

        scope.launch {
            val confirmed = repo.cycleNoiseMode(fromWidget = true)
            repo.flushPersist()
            val connected = repo.isTargetAclConnected() || repo.state.value.isConnected
            updateTileUi(confirmed, connected)
            T300WidgetUpdater.updateAll(applicationContext)
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        tileScope?.cancel()
        tileScope = null
    }

    private fun updateTileUi(mode: NoiseMode, connected: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_anc_label)

        if (!connected) {
            tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_anc)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Disconnected"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tile.stateDescription = "Disconnected"
            }
            tile.contentDescription = "Buds T300 disconnected"
            tile.state = Tile.STATE_UNAVAILABLE
        } else {
            val iconRes = when (mode) {
                NoiseMode.ANC -> R.drawable.ic_widget_anc
                NoiseMode.NORMAL -> R.drawable.ic_widget_off
                NoiseMode.TRANSPARENCY -> R.drawable.ic_widget_transp
            }
            val stageSubtitle = when (mode) {
                NoiseMode.ANC -> "ANC"
                NoiseMode.NORMAL -> "Off"
                NoiseMode.TRANSPARENCY -> "Transparency"
            }
            tile.icon = Icon.createWithResource(this, iconRes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = stageSubtitle
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tile.stateDescription = mode.label
            }
            tile.contentDescription = "Buds T300: ${mode.label}"
            tile.state = when (mode) {
                NoiseMode.ANC, NoiseMode.TRANSPARENCY -> Tile.STATE_ACTIVE
                NoiseMode.NORMAL -> Tile.STATE_INACTIVE
            }
        }
        tile.updateTile()
    }
}
