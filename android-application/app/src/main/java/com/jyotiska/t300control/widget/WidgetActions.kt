package com.jyotiska.t300control.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.NoiseMode

object WidgetParamKeys {
    val NOISE_CODE = ActionParameters.Key<Int>("noise_code")
    val ACTION_TYPE = ActionParameters.Key<String>("action_type")
}

object T300WidgetUpdater {
    suspend fun updateAll(context: Context) {
        runCatching { T300CompactWidget().updateAll(context) }
        runCatching { T300SquareWidget().updateAll(context) }
        runCatching { T300BarWidget().updateAll(context) }
        runCatching { T300DashboardWidget().updateAll(context) }
    }
}

class SetNoiseActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val code = parameters[WidgetParamKeys.NOISE_CODE] ?: return
        val mode = NoiseMode.fromWire(code)
        val repo = (context.applicationContext as T300Application).repository
        if (!repo.isTargetAclConnected()) {
            repo.connectAndRefresh(disconnectAfter = true)
        } else {
            repo.setNoiseMode(mode, fromWidget = true)
        }
        T300WidgetUpdater.updateAll(context)
    }
}

class WidgetControlActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val action = parameters[WidgetParamKeys.ACTION_TYPE] ?: return
        val repo = (context.applicationContext as T300Application).repository
        if (action == "refresh" || !repo.isTargetAclConnected()) {
            repo.connectAndRefresh(disconnectAfter = true)
            T300WidgetUpdater.updateAll(context)
            return
        }
        val cur = repo.state.value
        when (action) {
            "cycle_anc" -> repo.cycleNoiseMode(fromWidget = true)
            "game" -> repo.setGameMode(!cur.gameMode, fromWidget = true)
            "spatial" -> repo.setSpatialAudio(!cur.spatialAudio, fromWidget = true)
            "boost" -> repo.setVolumeBoost(!cur.volumeBoost, fromWidget = true)
            "eq_cycle" -> repo.cycleEqPreset(fromWidget = true)
            "find" -> repo.setFindEarbuds(!cur.isFindingEarbuds, fromWidget = true)
        }
        T300WidgetUpdater.updateAll(context)
    }
}
