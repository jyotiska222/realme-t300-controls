package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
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
import com.jyotiska.t300control.protocol.NoiseMode

class T300CompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = T300CompactWidget()
}

/**
 * 2×1 compact widget:
 *  * Wide pill (< 96dp tall): buds thumbnail, "Buds T300" + battery summary, and a clickable ANC pill.
 *  * Tall/square (>= 96dp tall): buds thumbnail, "Buds T300", clickable "ANC ON" badge, and "100% · 90%".
 */
class T300CompactWidget : T300BaseWidget() {
    @Composable
    override fun Content(ui: WidgetUiState) {
        CompactWidgetContent(ui)
    }
}

@Composable
private fun CompactWidgetContent(ui: WidgetUiState) {
    val tall = LocalSize.current.height >= 96.dp
    if (tall) {
        CompactSquareLayout(ui)
    } else {
        CompactPillLayout(ui)
    }
}

@Composable
private fun CompactSquareLayout(ui: WidgetUiState) {
    val m = rememberWidgetMetrics(designWidth = 110f, designHeight = 118f)
    val connected = ui.connected
    val pad = m.d(10f)
    val innerW = m.width - pad * 2 - 2.dp

    val badgeText = when {
        !connected -> "OFFLINE"
        ui.noiseMode == NoiseMode.ANC -> "ANC ON"
        ui.noiseMode == NoiseMode.TRANSPARENCY -> "TRANSP"
        else -> "ANC OFF"
    }
    val ancActive = connected && ui.noiseMode != NoiseMode.NORMAL
    val badgeBg = when {
        !connected -> GlanceTheme.colors.surfaceVariant
        ancActive -> GlanceTheme.colors.primary
        else -> GlanceTheme.colors.secondaryContainer
    }
    val badgeFg = when {
        !connected -> GlanceTheme.colors.outline
        ancActive -> GlanceTheme.colors.onPrimary
        else -> GlanceTheme.colors.onSecondaryContainer
    }

    val title = m.fit(listOf("Buds T300", "T300"), innerW, 12.5f, bold = true)
    val batteryLine = m.fit(
        variants = if (connected) {
            listOf(
                "${pct(ui.leftLevel)} · ${pct(ui.rightLevel)}",
                "L ${num(ui.leftLevel)} · R ${num(ui.rightLevel)}"
            )
        } else {
            listOf("Tap to sync", "Sync")
        },
        available = innerW,
        baseSp = 10.5f
    )

    WidgetCardFrame(ui = ui, cornerRadius = m.d(22f), pad = pad) {
        Column(
            modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
            horizontalAlignment = Alignment.Start
        ) {
            EarbudsHeroIcon(size = m.d(32f))
            if (title != null) {
                Spacer(modifier = GlanceModifier.height(m.d(5f)))
                Text(
                    text = title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = m.sp(12.5f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        Box(
            modifier = GlanceModifier
                .background(badgeBg)
                .cornerRadius(m.d(12f))
                .padding(horizontal = m.d(8f), vertical = m.d(3f))
                .clickable(controlAction(if (connected) "cycle_anc" else "refresh")),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeText,
                style = TextStyle(
                    color = badgeFg,
                    fontSize = m.sp(9.5f),
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }

        if (batteryLine != null) {
            Spacer(modifier = GlanceModifier.height(m.d(4f)))
            Text(
                text = batteryLine,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = m.sp(10.5f)
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactPillLayout(ui: WidgetUiState) {
    val m = rememberWidgetMetrics(designWidth = 176f, designHeight = 64f)
    val connected = ui.connected

    val padH = m.d(10f)
    val padV = m.d(8f).coerceAtLeast(4.dp)
    val innerH = (m.height - padV * 2 - 2.dp).coerceAtLeast(24.dp)
    val hero = innerH.coerceIn(24.dp, 40.dp)
    val gap = m.d(7f)

    val ancActive = connected && ui.noiseMode != NoiseMode.NORMAL
    val buttonBg = when {
        !connected -> GlanceTheme.colors.surfaceVariant
        ancActive -> GlanceTheme.colors.primary
        else -> GlanceTheme.colors.secondaryContainer
    }
    val buttonFg = when {
        !connected -> GlanceTheme.colors.outline
        ancActive -> GlanceTheme.colors.onPrimary
        else -> GlanceTheme.colors.onSecondaryContainer
    }

    val pillText = when {
        !connected -> null
        ui.noiseMode == NoiseMode.ANC -> "ANC"
        ui.noiseMode == NoiseMode.TRANSPARENCY -> "Transp"
        else -> "Off"
    }
    val showPillLabel = m.width >= 156.dp && pillText != null
    val buttonW = if (showPillLabel) m.d(64f) else innerH.coerceIn(28.dp, 44.dp)
    val buttonH = innerH.coerceIn(28.dp, 42.dp)

    val showHero = m.width >= 132.dp
    val textAvail = m.width - padH * 2 - 2.dp - buttonW - gap - (if (showHero) hero + gap else 0.dp)

    val line1 = m.fit(
        variants = if (connected) {
            listOf(
                "L ${pct(ui.leftLevel)} · R ${pct(ui.rightLevel)}",
                "L ${num(ui.leftLevel)} · R ${num(ui.rightLevel)}",
                "${num(ui.leftLevel)} · ${num(ui.rightLevel)}"
            )
        } else {
            listOf("Buds T300", "Offline")
        },
        available = textAvail,
        baseSp = 12.5f,
        bold = true
    )
    val line2 = if (line1 == null) null else m.fit(
        variants = if (connected) {
            listOf(
                "Case ${pct(ui.caseLevel)} • ${ui.noiseMode.shortLabel}",
                "Case ${pct(ui.caseLevel)}",
                "C ${pct(ui.caseLevel)}"
            )
        } else {
            listOf("Tap to sync", "Sync")
        },
        available = textAvail,
        baseSp = 10f
    )

    WidgetRowFrame(ui = ui, cornerRadius = m.d(24f), padH = padH, padV = padV) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showHero) {
                EarbudsHeroIcon(size = hero)
                if (line1 != null) Spacer(modifier = GlanceModifier.width(gap))
            }
            if (line1 != null) {
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = line1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = m.sp(12.5f),
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (line2 != null) {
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

        Row(
            modifier = GlanceModifier
                .width(buttonW)
                .height(buttonH)
                .background(buttonBg)
                .cornerRadius(buttonH * 0.36f)
                .padding(horizontal = m.d(6f))
                .clickable(controlAction(if (connected) "cycle_anc" else "refresh")),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(
                    if (connected) noiseModeIconRes(ui.noiseMode) else R.drawable.ic_widget_refresh
                ),
                contentDescription = if (connected) ui.noiseMode.label else "Sync",
                colorFilter = ColorFilter.tint(buttonFg),
                modifier = GlanceModifier.size(m.d(15f))
            )
            if (showPillLabel) {
                Spacer(modifier = GlanceModifier.width(m.d(4f)))
                Text(
                    text = pillText!!,
                    style = TextStyle(
                        color = buttonFg,
                        fontSize = m.sp(10f),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
