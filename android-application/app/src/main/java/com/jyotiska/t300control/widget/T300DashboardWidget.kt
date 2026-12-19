package com.jyotiska.t300control.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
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

class T300DashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300DashboardWidget()
}

class T300DashboardWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as T300Application).repository
        provideContent {
            val state by repo.state.collectAsState()
            GlanceTheme {
                DashboardWidgetContent(state)
            }
        }
    }
}

@Composable
private fun DashboardWidgetContent(state: T300State) {
    val connected = state.isConnected

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(26.dp)
            .padding(14.dp)
    ) {
        // Header: clean buds icon, device title + green dot status, circular refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EarbudsHeroIcon(size = 46.dp)
                Spacer(modifier = GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = state.deviceName,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = GlanceModifier
                                .size(6.dp)
                                .background(statusDotColor(connected, GlanceTheme.colors.outline))
                                .cornerRadius(3.dp)
                        ) {}
                        Spacer(modifier = GlanceModifier.width(5.dp))
                        Text(
                            text = if (connected) {
                                "Connected  •  ${shortEqLabel(state)}"
                            } else {
                                "Disconnected  •  Tap sync"
                            },
                            style = TextStyle(
                                color = if (connected) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            RefreshCircleButton(size = 34.dp, iconSize = 17.dp)
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Battery Cards ("Left Bud 80%", "Right Bud 70%", "Case 70%")
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BatteryDashboardCard(
                label = "Left Bud",
                level = state.leftBattery.level,
                connected = connected,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            BatteryDashboardCard(
                label = "Right Bud",
                level = state.rightBattery.level,
                connected = connected,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            BatteryDashboardCard(
                label = "Case",
                level = state.caseBattery.displayLevel,
                connected = connected,
                modifier = GlanceModifier.defaultWeight()
            )
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 3-way horizontal Noise control pill bar
        NoiseControlSegmentedRow(
            state = state,
            stacked = false,
            segmentVerticalPadding = 8.dp
        )

        Spacer(modifier = GlanceModifier.height(7.dp))

        // 4 horizontal quick-action pills: Game Mode, Spatial 3D, EQ, Find Buds
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizontalActionPill(
                iconRes = R.drawable.ic_widget_game,
                label = "Game Mode",
                active = connected && state.gameMode,
                enabled = connected,
                action = actionRunCallback<WidgetControlActionCallback>(
                    actionParametersOf(WidgetParamKeys.ACTION_TYPE to "game")
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            HorizontalActionPill(
                iconRes = R.drawable.ic_widget_spatial,
                label = "Spatial 3D",
                active = connected && state.spatialAudio,
                enabled = connected,
                action = actionRunCallback<WidgetControlActionCallback>(
                    actionParametersOf(WidgetParamKeys.ACTION_TYPE to "spatial")
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            HorizontalActionPill(
                iconRes = R.drawable.ic_widget_eq,
                label = if (connected) compactEqPillLabel(state) else "EQ Mode",
                active = connected && state.isCustomEqActive,
                enabled = connected,
                action = actionRunCallback<WidgetControlActionCallback>(
                    actionParametersOf(WidgetParamKeys.ACTION_TYPE to "eq_cycle")
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            HorizontalActionPill(
                iconRes = R.drawable.ic_widget_find,
                label = if (connected && state.isFindingEarbuds) "Ringing" else "Find Buds",
                active = connected && state.isFindingEarbuds,
                enabled = connected,
                action = actionRunCallback<WidgetControlActionCallback>(
                    actionParametersOf(WidgetParamKeys.ACTION_TYPE to "find")
                ),
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }
}
