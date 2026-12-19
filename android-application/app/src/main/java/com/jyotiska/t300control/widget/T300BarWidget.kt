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
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.T300State

class T300BarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300BarWidget()
}

class T300BarWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as T300Application).repository
        provideContent {
            val state by repo.state.collectAsState()
            GlanceTheme {
                BarWidgetContent(state)
            }
        }
    }
}

@Composable
private fun BarWidgetContent(state: T300State) {
    val connected = state.isConnected
    val lText = state.leftBattery.level?.let { "$it%" } ?: "--"
    val rText = state.rightBattery.level?.let { "$it%" } ?: "--"
    val cText = state.caseBattery.displayLevel?.let { "$it%" } ?: "--"

    val gameActive = connected && state.gameMode
    val gameBg = when {
        !connected -> GlanceTheme.colors.surfaceVariant
        gameActive -> GlanceTheme.colors.primary
        else -> GlanceTheme.colors.surfaceVariant
    }
    val gameFg = when {
        !connected -> GlanceTheme.colors.outline
        gameActive -> GlanceTheme.colors.onPrimary
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(24.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: clean buds thumbnail + L/R/Case readout
        Row(
            modifier = GlanceModifier
                .clickable(actionStartActivity<MainActivity>())
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EarbudsHeroIcon(size = 40.dp)
            Spacer(modifier = GlanceModifier.width(7.dp))
            Column(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (connected) "L $lText · R $rText" else "Disconnected",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = if (connected) "Case $cText" else "Tap to open",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.5.sp
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Middle: 3-way ANC | Off | Transp pill track
        NoiseControlSegmentedRow(
            state = state,
            stacked = true,
            modifier = GlanceModifier.defaultWeight(),
            segmentVerticalPadding = 5.dp
        )

        Spacer(modifier = GlanceModifier.width(6.dp))

        // Right: Game Mode pill + vertical Refresh capsule
        Column(
            modifier = GlanceModifier
                .width(46.dp)
                .fillMaxHeight()
                .background(gameBg)
                .cornerRadius(15.dp)
                .padding(vertical = 4.dp)
                .clickable(
                    actionRunCallback<WidgetControlActionCallback>(
                        actionParametersOf(WidgetParamKeys.ACTION_TYPE to "game")
                    )
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_game),
                contentDescription = "Game mode",
                colorFilter = ColorFilter.tint(gameFg),
                modifier = GlanceModifier.size(16.dp)
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = "Game",
                style = TextStyle(
                    color = gameFg,
                    fontSize = 10.sp,
                    fontWeight = if (gameActive) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.width(5.dp))

        Box(
            modifier = GlanceModifier
                .width(32.dp)
                .fillMaxHeight()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(16.dp)
                .clickable(
                    actionRunCallback<WidgetControlActionCallback>(
                        actionParametersOf(WidgetParamKeys.ACTION_TYPE to "refresh")
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_refresh),
                contentDescription = "Sync earbuds",
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(17.dp)
            )
        }
    }
}
