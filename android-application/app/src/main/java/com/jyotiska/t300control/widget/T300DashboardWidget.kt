package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R

class T300DashboardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300DashboardWidget()
}

/**
 * 4×2 dashboard.
 *
 * Two layouts, chosen from the real height the launcher gives us (a "2-row" widget can be anywhere
 * between ~110dp and ~190dp tall):
 *  * FULL (>= 170dp): header, three battery cards, noise control, four labelled quick toggles.
 *  * COMPACT: header (with battery summary) and one row of noise control + icon toggles.
 */
class T300DashboardWidget : T300BaseWidget() {
    @Composable
    override fun Content(ui: WidgetUiState) {
        DashboardWidgetContent(ui)
    }
}

private class PillSpec(
    val iconRes: Int,
    val labels: List<String>,
    val active: Boolean,
    val action: Action
)

private fun pillSpecs(ui: WidgetUiState): List<PillSpec> = listOf(
    PillSpec(
        iconRes = R.drawable.ic_widget_game,
        labels = listOf("Game Mode", "Game"),
        active = ui.connected && ui.gameMode,
        action = controlAction("game")
    ),
    PillSpec(
        iconRes = R.drawable.ic_widget_spatial,
        labels = listOf("Spatial 3D", "Spatial", "3D"),
        active = ui.connected && ui.spatialAudio,
        action = controlAction("spatial")
    ),
    PillSpec(
        iconRes = R.drawable.ic_widget_eq,
        labels = if (ui.connected) eqPillLabels(ui) else listOf("EQ Mode", "EQ"),
        active = ui.connected && ui.customEqActive,
        action = controlAction("eq_cycle")
    ),
    PillSpec(
        iconRes = R.drawable.ic_widget_find,
        labels = if (ui.connected && ui.finding) listOf("Ringing", "Ring") else listOf("Find Buds", "Find", "Ring"),
        active = ui.connected && ui.finding,
        action = controlAction("find")
    )
)

@Composable
private fun DashboardWidgetContent(ui: WidgetUiState) {
    val full = LocalSize.current.height >= 170.dp
    val m = rememberWidgetMetrics(designWidth = 320f, designHeight = if (full) 192f else 120f)

    val pad = if (full) m.d(13f) else m.d(10f)
    val innerW = m.width - pad * 2 - 2.dp
    val gap = m.d(6f)
    val connected = ui.connected

    WidgetCardFrame(ui = ui, cornerRadius = m.d(26f), pad = pad) {
        DashboardHeader(ui = ui, m = m, innerW = innerW, full = full)

        Spacer(modifier = GlanceModifier.defaultWeight())

        if (full) {
            val cardWidth = (innerW - gap * 2) / 3f
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BatteryDashboardCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_bud_left,
                    labels = listOf("Left Bud", "Left", "L"),
                    level = ui.leftLevel,
                    charging = ui.leftCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(gap))
                BatteryDashboardCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_bud_right,
                    labels = listOf("Right Bud", "Right", "R"),
                    level = ui.rightLevel,
                    charging = ui.rightCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(gap))
                BatteryDashboardCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_case,
                    labels = listOf("Case", "C"),
                    level = ui.caseLevel,
                    charging = ui.caseCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            NoiseControlSegmentedRow(
                ui = ui,
                style = SegmentStyle.INLINE,
                m = m,
                availWidth = innerW,
                modifier = GlanceModifier.fillMaxWidth()
            )

            Spacer(modifier = GlanceModifier.height(m.d(7f)))

            val pills = pillSpecs(ui)
            val pillWidth = (innerW - gap * (pills.size - 1)) / pills.size
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pills.forEachIndexed { index, spec ->
                    ActionPill(
                        ui = ui,
                        iconRes = spec.iconRes,
                        labels = spec.labels,
                        active = spec.active,
                        enabled = connected,
                        action = spec.action,
                        m = m,
                        availWidth = pillWidth,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    if (index < pills.lastIndex) Spacer(modifier = GlanceModifier.width(gap))
                }
            }
        } else {
            val control = m.d(34f)
            val pills = pillSpecs(ui)
            val count = (4 downTo 2).firstOrNull { n ->
                innerW - (control + gap) * n >= m.d(120f)
            } ?: 2
            val shown = when (count) {
                4 -> pills
                3 -> listOf(pills[0], pills[1], pills[3])
                else -> listOf(pills[0], pills[1])
            }
            val noiseAvail = innerW - (control + gap) * count

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NoiseControlSegmentedRow(
                    ui = ui,
                    style = SegmentStyle.INLINE,
                    m = m,
                    availWidth = noiseAvail,
                    modifier = GlanceModifier.defaultWeight()
                )
                shown.forEach { spec ->
                    Spacer(modifier = GlanceModifier.width(gap))
                    ActionPill(
                        ui = ui,
                        iconRes = spec.iconRes,
                        labels = spec.labels,
                        active = spec.active,
                        enabled = connected,
                        action = spec.action,
                        m = m,
                        availWidth = control,
                        modifier = GlanceModifier.size(control),
                        square = true
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardHeader(
    ui: WidgetUiState,
    m: WidgetMetrics,
    innerW: Dp,
    full: Boolean
) {
    val connected = ui.connected
    val heroSize = if (full) m.d(42f) else m.d(34f)
    val refreshSize = if (full) m.d(32f) else m.d(28f)
    val gap = m.d(8f)
    val textAvail = innerW - heroSize - refreshSize - gap * 2

    val name = m.fit(listOf(ui.deviceName, "Buds T300", "T300"), textAvail, 14f, bold = true)
    val dotSpace = m.d(11f)
    val statusVariants = when {
        !connected -> listOf("Disconnected  •  Tap sync", "Disconnected", "Offline")
        full -> listOf("Connected  •  ${shortEqLabel(ui)}", "Connected")
        else -> listOf(
            "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)} · Case ${pct(ui.caseLevel)}",
            "L ${num(ui.leftLevel)} · R ${num(ui.rightLevel)} · C ${num(ui.caseLevel)}",
            "Connected"
        )
    }
    val status = m.fit(statusVariants, textAvail - dotSpace, 11f)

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
            EarbudsHeroIcon(size = heroSize)
            Spacer(modifier = GlanceModifier.width(gap))
            Column(modifier = GlanceModifier.defaultWeight()) {
                if (name != null) {
                    Text(
                        text = name,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = m.sp(14f),
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
                if (status != null) {
                    Spacer(modifier = GlanceModifier.height(m.d(2f)))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(ui = ui, size = m.d(6f))
                        Spacer(modifier = GlanceModifier.width(m.d(5f)))
                        Text(
                            text = status,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = m.sp(11f),
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(modifier = GlanceModifier.width(gap))
        RefreshCircleButton(ui = ui, size = refreshSize)
    }
}
