package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R

class T300BarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300BarWidget()
}

/** 4×1 control bar: earbuds + battery summary on the left, noise control + sync on the right. */
class T300BarWidget : T300BaseWidget() {
    @Composable
    override fun Content(ui: WidgetUiState) {
        BarWidgetContent(ui)
    }
}

@Composable
private fun BarWidgetContent(ui: WidgetUiState) {
    val m = rememberWidgetMetrics(designWidth = 340f, designHeight = 66f)
    val connected = ui.connected

    val padH = m.d(12f)
    val padV = m.d(8f).coerceAtLeast(4.dp)
    val innerW = m.width - padH * 2 - 2.dp
    val innerH = (m.height - padV * 2 - 2.dp).coerceAtLeast(28.dp)
    val gap = m.d(8f)

    // Prioritize: Noise control + Sync, then Device Name & Battery summary, then Buds artwork.
    val stacked = innerH >= 42.dp && innerW < 300.dp
    val noiseStyle = when {
        innerW >= 300.dp -> SegmentStyle.INLINE
        stacked -> SegmentStyle.STACKED
        else -> SegmentStyle.ICON_ONLY
    }
    val segmentMin = when (noiseStyle) {
        SegmentStyle.INLINE -> m.d(48f)
        SegmentStyle.STACKED -> m.d(40f)
        SegmentStyle.ICON_ONLY -> m.d(32f)
    }
    val noiseMin = segmentMin * 3 + m.d(2f) * 2 + m.d(3f) * 2 + 2.dp
    val refreshWidth = m.d(30f)
    val heroSize = innerH.coerceIn(28.dp, 40.dp)

    var left = innerW - noiseMin
    fun take(w: Dp): Boolean {
        if (left >= w + gap) {
            left -= w + gap
            return true
        }
        return false
    }

    val showRefresh = take(refreshWidth)
    val showHero = take(heroSize)
    val textWidth = left.coerceIn(0.dp, m.d(140f))
    val showText = textWidth >= m.d(72f)
    val noiseAvail = if (showText) {
        (innerW - (if (showHero) heroSize + m.d(7f) else 0.dp) - textWidth - gap -
            (if (showRefresh) refreshWidth + m.d(6f) else 0.dp)).coerceAtLeast(noiseMin)
    } else {
        (left + noiseMin).coerceAtLeast(noiseMin)
    }

    val line1 = if (!showText) null else m.fit(
        variants = listOf(ui.deviceName, "Buds T300", "T300"),
        available = textWidth,
        baseSp = 12f,
        bold = true
    )
    val line2 = if (!showText) null else m.fit(
        variants = if (connected) {
            listOf(
                "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)} · Case ${pct(ui.caseLevel)}",
                "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)} · C ${pct(ui.caseLevel)}",
                "L ${num(ui.leftLevel)} · R ${num(ui.rightLevel)} · C ${num(ui.caseLevel)}",
                "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)}"
            )
        } else {
            listOf("Disconnected · Sync", "Disconnected", "Offline")
        },
        available = textWidth,
        baseSp = 10f
    )

    WidgetRowFrame(ui = ui, cornerRadius = m.d(24f), padH = padH, padV = padV) {
        if (showHero || (showText && (line1 != null || line2 != null))) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showHero) {
                    EarbudsHeroIcon(size = heroSize)
                    if (showText && (line1 != null || line2 != null)) {
                        Spacer(modifier = GlanceModifier.width(m.d(7f)))
                    }
                }
                if (showText && (line1 != null || line2 != null)) {
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (line1 != null) {
                            Text(
                                text = line1,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = m.sp(12f),
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                        if (line2 != null) {
                            Spacer(modifier = GlanceModifier.height(m.d(1f)))
                            Text(
                                text = line2,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = m.sp(10f)
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(modifier = GlanceModifier.width(gap))
        }

        NoiseControlSegmentedRow(
            ui = ui,
            style = noiseStyle,
            m = m,
            availWidth = noiseAvail,
            modifier = if (showText) GlanceModifier.width(noiseAvail) else GlanceModifier.defaultWeight(),
            fillHeight = true
        )

        if (showRefresh) {
            Spacer(modifier = GlanceModifier.width(m.d(6f)))
            val tokens = widgetTokens(ui)
            val busy = ui.busy
            Box(
                modifier = GlanceModifier
                    .width(refreshWidth)
                    .fillMaxHeight()
                    .background(if (busy) tokens.activePillBorder else tokens.cardBorder)
                    .cornerRadius(m.d(16f))
                    .padding(1.dp)
                    .clickable(controlAction("refresh")),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = GlanceModifier
                        .width(refreshWidth - 2.dp)
                        .fillMaxHeight()
                        .background(if (busy) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant)
                        .cornerRadius(m.d(15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = "Sync earbuds",
                        colorFilter = ColorFilter.tint(
                            if (busy) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant
                        ),
                        modifier = GlanceModifier.size(m.d(16f))
                    )
                }
            }
        }
    }
}
