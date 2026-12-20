package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R

class T300SquareWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300SquareWidget()
}

/** 2×2 card: header, L/R/Case icon battery cards and the 3-way noise control. */
class T300SquareWidget : T300BaseWidget() {
    @Composable
    override fun Content(ui: WidgetUiState) {
        SquareWidgetContent(ui)
    }
}

@Composable
private fun SquareWidgetContent(ui: WidgetUiState) {
    // 2x2 cells are anywhere between ~110dp and ~170dp. Below ~128dp tall there is no room for the
    // battery cards, so they collapse into a single text line.
    val tall = LocalSize.current.height >= 128.dp
    val m = rememberWidgetMetrics(designWidth = 156f, designHeight = if (tall) 156f else 112f)
    val connected = ui.connected

    val pad = m.d(10f).coerceAtLeast(6.dp)
    val innerW = m.width - pad * 2 - 2.dp
    val innerH = m.height - pad * 2 - 2.dp
    val gap = m.d(6f)

    val heroSize = m.d(32f).coerceAtMost(innerH * 0.30f)
    val refreshSize = m.d(28f)
    val headerTextAvail = innerW - heroSize - refreshSize - gap * 2
    val title = m.fit(listOf("Buds T300", "T300"), headerTextAvail, 12.5f, bold = true)
    val dotSpace = m.d(10f)
    val status = m.fit(
        if (connected) listOf("Connected") else listOf("Disconnected", "Offline"),
        headerTextAvail - dotSpace,
        10f
    )

    WidgetCardFrame(ui = ui, cornerRadius = m.d(26f), pad = pad) {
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
                if (title != null) {
                    Spacer(modifier = GlanceModifier.width(gap))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = title,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = m.sp(12.5f),
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        if (status != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(ui = ui, size = m.d(6f))
                                Spacer(modifier = GlanceModifier.width(m.d(4f)))
                                Text(
                                    text = status,
                                    style = TextStyle(
                                        color = if (connected) GlanceTheme.colors.onSurfaceVariant
                                        else GlanceTheme.colors.outline,
                                        fontSize = m.sp(10f)
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = GlanceModifier.width(gap))
            RefreshCircleButton(ui = ui, size = refreshSize)
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        if (tall) {
            val cardWidth = (innerW - gap * 2) / 3f
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BatteryMiniCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_bud_left,
                    tag = "L",
                    level = ui.leftLevel,
                    charging = ui.leftCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(gap))
                BatteryMiniCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_bud_right,
                    tag = "R",
                    level = ui.rightLevel,
                    charging = ui.rightCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(modifier = GlanceModifier.width(gap))
                BatteryMiniCard(
                    ui = ui,
                    iconRes = R.drawable.ic_widget_case,
                    tag = "Case",
                    level = ui.caseLevel,
                    charging = ui.caseCharging,
                    m = m,
                    cardWidth = cardWidth,
                    modifier = GlanceModifier.defaultWeight()
                )
            }
        } else {
            val line = m.fit(
                variants = if (connected) {
                    listOf(
                        "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)} · C ${pct(ui.caseLevel)}",
                        "L ${num(ui.leftLevel)} · R ${num(ui.rightLevel)} · C ${num(ui.caseLevel)}",
                        "${num(ui.leftLevel)} · ${num(ui.rightLevel)} · ${num(ui.caseLevel)}"
                    )
                } else {
                    listOf("Tap sync to connect", "Not connected")
                },
                available = innerW,
                baseSp = 10.5f,
                bold = true
            )
            if (line != null) {
                Text(
                    text = line,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = m.sp(10.5f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        NoiseControlSegmentedRow(
            ui = ui,
            style = if (m.height >= 118.dp) SegmentStyle.STACKED else SegmentStyle.ICON_ONLY,
            m = m,
            availWidth = innerW,
            modifier = GlanceModifier.fillMaxWidth()
        )
    }
}
