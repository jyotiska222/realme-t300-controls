package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State

internal fun noiseModeIconRes(mode: NoiseMode): Int = when (mode) {
    NoiseMode.ANC -> R.drawable.ic_widget_anc
    NoiseMode.NORMAL -> R.drawable.ic_widget_off
    NoiseMode.TRANSPARENCY -> R.drawable.ic_widget_transp
}

internal fun shortEqLabel(state: T300State): String {
    if (state.isCustomEqActive) return "Custom"
    return when (state.eqPreset) {
        EqPreset.CLEAR -> "Clear"
        EqPreset.BASS_BOOST -> "Bass+"
        EqPreset.BALANCED -> "Balanced"
        EqPreset.PURE_BASS -> "Pure Bass"
    }
}

internal fun compactEqPillLabel(state: T300State): String {
    if (state.isCustomEqActive) return "EQ: Custom"
    return when (state.eqPreset) {
        EqPreset.CLEAR -> "EQ: Clear"
        EqPreset.BASS_BOOST -> "EQ: Bass+"
        EqPreset.BALANCED -> "EQ: Bal"
        EqPreset.PURE_BASS -> "EQ: Pure"
    }
}

@Composable
internal fun EarbudsHeroIcon(
    size: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    Image(
        provider = ImageProvider(R.drawable.buds_t300_hero_final),
        contentDescription = "realme Buds T300",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

@Composable
internal fun RefreshCircleButton(
    size: Dp = 32.dp,
    iconSize: Dp = 16.dp,
    cornerRadius: Dp = size / 2,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .size(size)
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(cornerRadius)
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
            modifier = GlanceModifier.size(iconSize)
        )
    }
}

/**
 * 2x2 vertical mini battery card (left-aligned label + bold % + progress bar).
 */
@Composable
internal fun BatterySquareCard(
    label: String,
    level: Int?,
    connected: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    val pctText = if (connected && level != null) "$level%" else "--"
    val progress = if (connected && level != null) (level.coerceIn(0, 100) / 100f) else 0f
    val barColor = when {
        !connected || level == null -> GlanceTheme.colors.outline
        level <= 20 -> GlanceTheme.colors.error
        else -> GlanceTheme.colors.primary
    }

    Column(
        modifier = modifier
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(13.dp)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .clickable(actionStartActivity<MainActivity>()),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(1.dp))
        Text(
            text = pctText,
            style = TextStyle(
                color = if (connected) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(5.dp))
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(3.5.dp)
                .cornerRadius(2.dp),
            color = barColor,
            backgroundColor = GlanceTheme.colors.surface
        )
    }
}

/**
 * 4x2 wide horizontal battery card ("Left Bud" on left, "80%" bold on right, full-width progress bar).
 */
@Composable
internal fun BatteryDashboardCard(
    label: String,
    level: Int?,
    connected: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    val pctText = if (connected && level != null) "$level%" else "--"
    val progress = if (connected && level != null) (level.coerceIn(0, 100) / 100f) else 0f
    val barColor = when {
        !connected || level == null -> GlanceTheme.colors.outline
        level <= 20 -> GlanceTheme.colors.error
        else -> GlanceTheme.colors.primary
    }

    Column(
        modifier = modifier
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(14.dp)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .clickable(actionStartActivity<MainActivity>())
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1
            )
            Text(
                text = pctText,
                style = TextStyle(
                    color = if (connected) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(4.5.dp)
                .cornerRadius(3.dp),
            color = barColor,
            backgroundColor = GlanceTheme.colors.surface
        )
    }
}

/**
 * 3-way segmented Noise Control track matching the exact mockup proportions.
 */
@Composable
internal fun NoiseControlSegmentedRow(
    state: T300State,
    stacked: Boolean,
    modifier: GlanceModifier = GlanceModifier,
    segmentVerticalPadding: Dp = if (stacked) 6.dp else 8.dp
) {
    val connected = state.isConnected

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(17.dp)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NoiseMode.primaryModes.forEachIndexed { index, mode ->
            val selected = connected && state.noiseMode == mode
            val bg = if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant
            val fg = when {
                selected -> GlanceTheme.colors.onPrimary
                connected -> GlanceTheme.colors.onSurfaceVariant
                else -> GlanceTheme.colors.outline
            }
            val label = if (stacked) {
                when (mode) {
                    NoiseMode.ANC -> "ANC"
                    NoiseMode.NORMAL -> "Off"
                    NoiseMode.TRANSPARENCY -> "Transp"
                }
            } else {
                mode.label
            }

            if (stacked) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .background(bg)
                        .cornerRadius(14.dp)
                        .padding(vertical = segmentVerticalPadding, horizontal = 2.dp)
                        .clickable(
                            actionRunCallback<SetNoiseActionCallback>(
                                actionParametersOf(WidgetParamKeys.NOISE_CODE to mode.wireCode)
                            )
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(noiseModeIconRes(mode)),
                        contentDescription = mode.label,
                        colorFilter = ColorFilter.tint(fg),
                        modifier = GlanceModifier.size(15.dp)
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = label,
                        style = TextStyle(
                            color = fg,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            } else {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .background(bg)
                        .cornerRadius(14.dp)
                        .padding(vertical = segmentVerticalPadding, horizontal = 4.dp)
                        .clickable(
                            actionRunCallback<SetNoiseActionCallback>(
                                actionParametersOf(WidgetParamKeys.NOISE_CODE to mode.wireCode)
                            )
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(noiseModeIconRes(mode)),
                        contentDescription = mode.label,
                        colorFilter = ColorFilter.tint(fg),
                        modifier = GlanceModifier.size(15.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = label,
                        style = TextStyle(
                            color = fg,
                            fontSize = 9.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }

            if (index < NoiseMode.primaryModes.lastIndex) {
                Spacer(modifier = GlanceModifier.width(2.dp))
            }
        }
    }
}

/**
 * Horizontal compact pill button for 4x2 bottom quick toggles (Game Mode, Spatial 3D, EQ, Find Buds).
 */
@Composable
internal fun HorizontalActionPill(
    iconRes: Int,
    label: String,
    active: Boolean,
    enabled: Boolean,
    action: Action,
    modifier: GlanceModifier = GlanceModifier
) {
    val bg = when {
        !enabled -> GlanceTheme.colors.surfaceVariant
        active -> GlanceTheme.colors.primary
        else -> GlanceTheme.colors.surfaceVariant
    }
    val fg = when {
        !enabled -> GlanceTheme.colors.outline
        active -> GlanceTheme.colors.onPrimary
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .background(bg)
            .cornerRadius(14.dp)
            .padding(horizontal = 6.dp, vertical = 9.dp)
            .clickable(action),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = label,
            colorFilter = ColorFilter.tint(fg),
            modifier = GlanceModifier.size(14.dp)
        )
        Spacer(modifier = GlanceModifier.width(4.dp))
        Text(
            text = label,
            style = TextStyle(
                color = fg,
                fontSize = 9.5.sp,
                fontWeight = if (active && enabled) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1
        )
    }
}

internal fun statusDotColor(connected: Boolean, fallback: ColorProvider): ColorProvider =
    if (connected) ColorProvider(Color(0xFF81E6A6)) else fallback
