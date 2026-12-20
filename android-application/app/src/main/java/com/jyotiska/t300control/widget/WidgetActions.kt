package com.jyotiska.t300control.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.NoiseMode
import kotlinx.coroutines.CancellationException

object WidgetParamKeys {
    val NOISE_CODE = ActionParameters.Key<Int>("noise_code")
    val ACTION_TYPE = ActionParameters.Key<String>("action_type")
}

object T300WidgetUpdater {

    private val widgets: List<GlanceAppWidget> by lazy {
        listOf(
            T300CompactWidget(),
            T300SquareWidget(),
            T300BarWidget(),
            T300DashboardWidget()
        )
    }

    /** What we last pushed to the launcher; identical states are not pushed again. */
    @Volatile
    private var lastPushed: WidgetUiState? = null

    /**
     * Pushes the current state to every widget type that actually has placed instances.
     *
     *  * widget types nobody added to their home screen are skipped (no wasted sessions),
     *  * an unchanged [WidgetUiState] is not re-pushed (no redundant RemoteViews updates),
     *  * a cancelled run (the repository debounces) never marks the state as pushed.
     */
    suspend fun updateAll(context: Context, force: Boolean = false) {
        val repo = (context.applicationContext as T300Application).repository
        val current = repo.widgetState.value
        if (!force && current == lastPushed) return

        val manager = GlanceAppWidgetManager(context)
        for (widget in widgets) {
            try {
                if (manager.getGlanceIds(widget.javaClass).isNotEmpty()) {
                    widget.updateAll(context)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // One broken widget must never stop the others from updating.
            }
        }
        lastPushed = current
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
        repo.flushPersist()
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
            repo.flushPersist()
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
        repo.flushPersist()
        T300WidgetUpdater.updateAll(context)
    }
}
