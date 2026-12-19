package com.jyotiska.t300control.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State

class T300CompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300CompactWidget()
}

class T300CompactWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as T300Application).repository
        provideContent {
            val state by repo.state.collectAsState()
            GlanceTheme {
                CompactWidgetContent(state)
            }
        }
    }
}

@Composable
private fun CompactWidgetContent(state: T300State) {
    val connected = state.isConnected
    val lText = state.leftBattery.level?.let { "$it%" } ?: "--"
    val rText = state.rightBattery.level?.let { "$it%" } ?: "--"
    val cText = state.caseBattery.displayLevel?.let { "$it%" } ?: "--"

    val ancActive = connected && state.noiseMode != NoiseMode.NORMAL
    val pillBg = when {
        !connected -> GlanceTheme.colors.surfaceVariant
        ancActive -> GlanceTheme.colors.primary
        else -> GlanceTheme.colors.secondaryContainer
    }
    val pillFg = when {
        !connected -> GlanceTheme.colors.outline
        ancActive -> GlanceTheme.colors.onPrimary
        else -> GlanceTheme.colors.onSecondaryContainer
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(24.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EarbudsHeroIcon(size = 44.dp)
            Spacer(modifier = GlanceModifier.width(10.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (connected) "L $lText  ·  R $rText" else "Disconnected",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = if (connected) "Case $cText  •  ${state.noiseMode.shortLabel}" else "Tap to sync",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = GlanceModifier.width(8.dp))

        Box(
            modifier = GlanceModifier
                .size(46.dp)
                .background(pillBg)
                .cornerRadius(14.dp)
                .clickable(
                    actionRunCallback<WidgetControlActionCallback>(
                        actionParametersOf(
                            WidgetParamKeys.ACTION_TYPE to if (connected) "cycle_anc" else "refresh"
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(
                    if (connected) noiseModeIconRes(state.noiseMode) else R.drawable.ic_widget_refresh
                ),
                contentDescription = if (connected) state.noiseMode.label else "Sync",
                colorFilter = ColorFilter.tint(pillFg),
                modifier = GlanceModifier.size(22.dp)
            )
        }
    }
}
