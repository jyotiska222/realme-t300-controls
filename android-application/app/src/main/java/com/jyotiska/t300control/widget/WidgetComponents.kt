package com.jyotiska.t300control.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.color.ColorProviders
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.jyotiska.t300control.MainActivity
import com.jyotiska.t300control.R
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.AppThemeMode
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.ui.theme.T300DarkColorScheme
import com.jyotiska.t300control.ui.theme.T300LightColorScheme
import com.jyotiska.t300control.ui.theme.T300Palette

private val T300WidgetLightScheme = T300LightColorScheme.copy(
    surface = Color(0xFFFBF7F4),
    surfaceVariant = Color(0xFFF0E7DF),
    background = Color(0xFFE4D8CE)
)

private val T300WidgetDarkScheme = T300DarkColorScheme.copy(
    surface = Color(0xFF191512),
    surfaceVariant = Color(0xFF231D19),
    background = Color(0xFF312822)
)

private val T300WidgetSystemColors: ColorProviders = ColorProviders(
    light = T300WidgetLightScheme,
    dark = T300WidgetDarkScheme
)
private val T300WidgetDarkColors: ColorProviders = ColorProviders(T300WidgetDarkScheme)
private val T300WidgetLightColors: ColorProviders = ColorProviders(T300WidgetLightScheme)

/**
 * Base class for all four widgets.
 *
 *  * `SizeMode.Exact` → the composable receives the REAL size the launcher gave the widget
 *    (`LocalSize`), and is re-rendered whenever the user resizes the widget or the phone
 *    rotates / unfolds.
 *  * Observes `repo.widgetState` (a de-duplicated projection) instead of the full app state, so the
 *    widget is only redrawn when something it actually shows has changed.
 */
abstract class T300BaseWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    @Composable
    protected abstract fun Content(ui: WidgetUiState)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as T300Application).repository
        provideContent {
            val ui by repo.widgetState.collectAsState()
            if (ui.useDynamicColors) {
                GlanceTheme {
                    Content(ui)
                }
            } else {
                val colors = when (ui.themeMode) {
                    AppThemeMode.DARK -> T300WidgetDarkColors
                    AppThemeMode.LIGHT -> T300WidgetLightColors
                    AppThemeMode.SYSTEM -> T300WidgetSystemColors
                }
                GlanceTheme(colors = colors) {
                    Content(ui)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Theme tokens & framed containers
// ---------------------------------------------------------------------------------------------

internal class WidgetTokens(
    val outerBorder: ColorProvider,
    val cardBorder: ColorProvider,
    val activePillBorder: ColorProvider,
    val connectedDot: ColorProvider,
    val batteryBar: ColorProvider,
    val batteryPillBg: ColorProvider,
    val batteryPillFg: ColorProvider,
    val trackBg: ColorProvider
)

@Composable
internal fun widgetTokens(ui: WidgetUiState): WidgetTokens {
    if (ui.useDynamicColors) {
        return WidgetTokens(
            outerBorder = GlanceTheme.colors.surfaceVariant,
            cardBorder = GlanceTheme.colors.outline,
            activePillBorder = GlanceTheme.colors.primary,
            connectedDot = ColorProvider(T300Palette.ConnectedDot),
            batteryBar = GlanceTheme.colors.primary,
            batteryPillBg = GlanceTheme.colors.primaryContainer,
            batteryPillFg = GlanceTheme.colors.onPrimaryContainer,
            trackBg = GlanceTheme.colors.surface
        )
    }

    fun pick(light: Color, dark: Color): ColorProvider = when (ui.themeMode) {
        AppThemeMode.LIGHT -> ColorProvider(light)
        AppThemeMode.DARK -> ColorProvider(dark)
        AppThemeMode.SYSTEM -> ColorProvider(day = light, night = dark)
    }

    return WidgetTokens(
        outerBorder = pick(Color(0xFFDAD0C7), Color(0xFF382F28)),
        cardBorder = pick(Color(0xFFE1D6CC), Color(0xFF332B24)),
        activePillBorder = pick(T300Palette.ActivePillOutlineLight, T300Palette.ActivePillOutlineDark),
        connectedDot = ColorProvider(T300Palette.ConnectedDot),
        batteryBar = ColorProvider(T300Palette.BatteryAmber),
        batteryPillBg = pick(T300Palette.BatteryPillBgLight, T300Palette.BatteryPillBgDark),
        batteryPillFg = pick(T300Palette.BatteryPillFgLight, T300Palette.BatteryPillFgDark),
        trackBg = pick(Color(0xFFE0D5CA), Color(0xFF342B24))
    )
}

@Composable
internal fun WidgetCardFrame(
    ui: WidgetUiState,
    cornerRadius: Dp,
    pad: Dp,
    modifier: GlanceModifier = GlanceModifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = widgetTokens(ui)
    val innerRadius = (cornerRadius - 1.dp).coerceAtLeast(0.dp)
    Box(
        modifier = modifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(tokens.outerBorder)
            .cornerRadius(cornerRadius)
            .padding(1.dp)
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(innerRadius)
                .padding(pad),
            content = content
        )
    }
}

@Composable
internal fun WidgetRowFrame(
    ui: WidgetUiState,
    cornerRadius: Dp,
    padH: Dp,
    padV: Dp,
    modifier: GlanceModifier = GlanceModifier,
    content: @Composable RowScope.() -> Unit
) {
    val tokens = widgetTokens(ui)
    val innerRadius = (cornerRadius - 1.dp).coerceAtLeast(0.dp)
    Box(
        modifier = modifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(tokens.outerBorder)
            .cornerRadius(cornerRadius)
            .padding(1.dp)
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(innerRadius)
                .padding(horizontal = padH, vertical = padV),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Labels / icons
// ---------------------------------------------------------------------------------------------

internal fun noiseModeIconRes(mode: NoiseMode): Int = when (mode) {
    NoiseMode.ANC -> R.drawable.ic_widget_anc
    NoiseMode.NORMAL -> R.drawable.ic_widget_off
    NoiseMode.TRANSPARENCY -> R.drawable.ic_widget_transp
}

internal fun shortEqLabel(ui: WidgetUiState): String {
    if (ui.customEqActive) return "Custom"
    return when (ui.eqPreset) {
        EqPreset.CLEAR -> "Clear"
        EqPreset.BASS_BOOST -> "Bass+"
        EqPreset.BALANCED -> "Balanced"
        EqPreset.PURE_BASS -> "Pure Bass"
    }
}

/** EQ pill label candidates, longest first. */
internal fun eqPillLabels(ui: WidgetUiState): List<String> = when {
    ui.customEqActive -> listOf("EQ: Custom", "Custom", "EQ")
    else -> when (ui.eqPreset) {
        EqPreset.CLEAR -> listOf("EQ: Clear", "Clear", "EQ")
        EqPreset.BASS_BOOST -> listOf("EQ: Bass+", "Bass+", "EQ")
        EqPreset.BALANCED -> listOf("EQ: Balanced", "EQ: Bal", "Bal", "EQ")
        EqPreset.PURE_BASS -> listOf("EQ: Pure Bass", "EQ: Pure", "Pure", "EQ")
    }
}

internal fun pct(level: Int?): String = level?.let { "$it%" } ?: "--"
internal fun num(level: Int?): String = level?.toString() ?: "--"

/** Shorthand for [WidgetControlActionCallback] actions. */
internal fun controlAction(type: String): Action =
    actionRunCallback<WidgetControlActionCallback>(
        actionParametersOf(WidgetParamKeys.ACTION_TYPE to type)
    )

// ---------------------------------------------------------------------------------------------
// Small building blocks
// ---------------------------------------------------------------------------------------------

@Composable
internal fun EarbudsHeroIcon(
    size: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    Image(
        provider = ImageProvider(R.drawable.buds_t300_widget),
        contentDescription = "realme Buds T300",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

@Composable
internal fun StatusDot(ui: WidgetUiState, size: Dp) {
    val tokens = widgetTokens(ui)
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(if (ui.connected) tokens.connectedDot else GlanceTheme.colors.outline)
            .cornerRadius(size / 2),
        content = {}
    )
}

@Composable
internal fun ChargingBolt(tint: ColorProvider, size: Dp) {
    Image(
        provider = ImageProvider(R.drawable.ic_widget_bolt),
        contentDescription = "Charging",
        colorFilter = ColorFilter.tint(tint),
        modifier = GlanceModifier.size(size)
    )
}

/** Round "sync" button with subtle border. Tints while a command / sync is in flight. */
@Composable
internal fun RefreshCircleButton(
    ui: WidgetUiState,
    size: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    val tokens = widgetTokens(ui)
    val busy = ui.busy
    val bg = if (busy) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surfaceVariant
    val fg = if (busy) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurfaceVariant
    val border = if (busy) tokens.activePillBorder else tokens.cardBorder
    Box(
        modifier = modifier
            .size(size)
            .background(border)
            .cornerRadius(size / 2)
            .padding(1.dp)
            .clickable(controlAction("refresh")),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bg)
                .cornerRadius((size - 2.dp) / 2),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_refresh),
                contentDescription = "Sync earbuds",
                colorFilter = ColorFilter.tint(fg),
                modifier = GlanceModifier.size((size.value * 0.50f).dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Battery cards
// ---------------------------------------------------------------------------------------------

@Composable
private fun batteryBarColor(
    ui: WidgetUiState,
    level: Int?,
    charging: Boolean
): ColorProvider = when {
    !ui.connected || level == null -> GlanceTheme.colors.outline
    level <= 15 && !charging -> GlanceTheme.colors.error
    else -> widgetTokens(ui).batteryBar
}

/**
 * Compact vertical battery card for the 2×2 square widget:
 * centered bud/case icon, "L · 100%" text, and warm orange progress bar.
 */
@Composable
internal fun BatteryMiniCard(
    ui: WidgetUiState,
    iconRes: Int,
    tag: String,
    level: Int?,
    charging: Boolean,
    m: WidgetMetrics,
    cardWidth: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    val connected = ui.connected
    val tokens = widgetTokens(ui)
    val shown = level.takeIf { connected }
    val progress = (shown ?: 0).coerceIn(0, 100) / 100f
    val hPad = m.d(5f)
    val bolt = m.d(9f)
    val showBolt = charging && shown != null
    val textAvail = cardWidth - hPad * 2 - 2.dp - (if (showBolt) bolt else 0.dp)

    val valueText = when {
        shown == null -> "$tag · --"
        else -> m.fit(
            variants = listOf("$tag · $shown%", "$tag $shown%", "$shown%"),
            available = textAvail,
            baseSp = 10.5f,
            bold = true
        ) ?: "$shown%"
    }

    Box(
        modifier = modifier
            .background(tokens.cardBorder)
            .cornerRadius(m.d(14f))
            .padding(1.dp)
            .clickable(actionStartActivity<MainActivity>())
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(m.d(13f))
                .padding(horizontal = hPad, vertical = m.d(6f)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = tag,
                colorFilter = ColorFilter.tint(
                    if (connected) GlanceTheme.colors.onSurface else GlanceTheme.colors.outline
                ),
                modifier = GlanceModifier.size(m.d(16f))
            )
            Spacer(modifier = GlanceModifier.height(m.d(4f)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = valueText,
                    style = TextStyle(
                        color = if (connected) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                        fontSize = m.fitSp(valueText, textAvail, maxBaseSp = 10.5f, minBaseSp = 8f, bold = true),
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (showBolt) {
                    ChargingBolt(tint = GlanceTheme.colors.primary, size = bolt)
                }
            }
            Spacer(modifier = GlanceModifier.height(m.d(5f)))
            LinearProgressIndicator(
                progress = progress,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(m.d(3.5f))
                    .cornerRadius(m.d(2f)),
                color = batteryBarColor(ui, shown, charging),
                backgroundColor = tokens.trackBg
            )
        }
    }
}

/**
 * Wide battery card for the 4×2 dashboard:
 * [icon + Left Bud] on the left, warm-tinted [100%] badge on the right, over a progress bar.
 */
@Composable
internal fun BatteryDashboardCard(
    ui: WidgetUiState,
    iconRes: Int,
    labels: List<String>,
    level: Int?,
    charging: Boolean,
    m: WidgetMetrics,
    cardWidth: Dp,
    modifier: GlanceModifier = GlanceModifier
) {
    val connected = ui.connected
    val tokens = widgetTokens(ui)
    val shown = level.takeIf { connected }
    val pctText = pct(shown)
    val progress = (shown ?: 0).coerceIn(0, 100) / 100f
    val hPad = m.d(8f)
    val iconSize = m.d(13f)
    val bolt = m.d(9f)
    val showBolt = charging && shown != null
    val pillPadH = m.d(5f)
    val pillWidth = m.textWidth(pctText, 10f, bold = true) + pillPadH * 2 + (if (showBolt) bolt else 0.dp)
    val labelAvail = cardWidth - hPad * 2 - 2.dp - iconSize - m.d(4f) - pillWidth - m.d(4f)
    val label = m.fit(labels, labelAvail, 10f)

    val pillBg = if (connected && shown != null) tokens.batteryPillBg else GlanceTheme.colors.surface
    val pillFg = when {
        !connected || shown == null -> GlanceTheme.colors.outline
        shown <= 15 && !charging -> GlanceTheme.colors.error
        else -> tokens.batteryPillFg
    }

    Box(
        modifier = modifier
            .background(tokens.cardBorder)
            .cornerRadius(m.d(14f))
            .padding(1.dp)
            .clickable(actionStartActivity<MainActivity>())
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(m.d(13f))
                .padding(horizontal = hPad, vertical = m.d(7f))
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = labels.firstOrNull(),
                    colorFilter = ColorFilter.tint(
                        if (connected) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.outline
                    ),
                    modifier = GlanceModifier.size(iconSize)
                )
                Spacer(modifier = GlanceModifier.width(m.d(4f)))
                if (label != null) {
                    Text(
                        text = label,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = m.sp(10f),
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1
                    )
                } else {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
                Row(
                    modifier = GlanceModifier
                        .background(pillBg)
                        .cornerRadius(m.d(8f))
                        .padding(horizontal = pillPadH, vertical = m.d(2f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBolt) {
                        ChargingBolt(tint = pillFg, size = bolt)
                    }
                    Text(
                        text = pctText,
                        style = TextStyle(
                            color = pillFg,
                            fontSize = m.sp(10f),
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(m.d(6f)))
            LinearProgressIndicator(
                progress = progress,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(m.d(4f))
                    .cornerRadius(m.d(2.5f)),
                color = batteryBarColor(ui, shown, charging),
                backgroundColor = tokens.trackBg
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Noise control (ANC | Off | Transparency)
// ---------------------------------------------------------------------------------------------

internal enum class SegmentStyle {
    /** Icons only – used when the widget is too narrow for text. */
    ICON_ONLY,

    /** Icon above a short label ("ANC", "Off", "Transp"). */
    STACKED,

    /** Icon beside a label; long labels ("Noise cancellation") fall back to short ones. */
    INLINE
}

/**
 * 3-way segmented control inside a bordered pill track. Picks the richest presentation that fits
 * [availWidth] (long labels → short labels → icon only) so text is never clipped.
 */
@Composable
internal fun NoiseControlSegmentedRow(
    ui: WidgetUiState,
    style: SegmentStyle,
    m: WidgetMetrics,
    availWidth: Dp,
    modifier: GlanceModifier = GlanceModifier,
    fillHeight: Boolean = false
) {
    val connected = ui.connected
    val tokens = widgetTokens(ui)
    val modes = NoiseMode.primaryModes
    val trackPad = m.d(3f)
    val segGap = m.d(2f)
    val segmentWidth = (availWidth - 2.dp - trackPad * 2 - segGap * 2) / 3f
    val iconSize = m.d(if (style == SegmentStyle.ICON_ONLY) 16f else 14.5f)
    val labelSp = if (style == SegmentStyle.STACKED) 10f else 10f
    val inlineGap = m.d(5f)

    val textAvail = segmentWidth - m.d(6f) -
        (if (style == SegmentStyle.INLINE) iconSize + inlineGap else 0.dp)

    val candidates: List<List<String>> = when (style) {
        SegmentStyle.ICON_ONLY -> emptyList()
        SegmentStyle.STACKED -> listOf(modes.map { it.shortLabel })
        SegmentStyle.INLINE -> listOf(modes.map { it.label }, modes.map { it.shortLabel })
    }
    val labels: List<String>? = candidates.firstOrNull { set ->
        set.all { m.textWidth(it, labelSp, bold = true) <= textAvail }
    }
    val effectiveStyle = if (labels == null) SegmentStyle.ICON_ONLY else style

    val outerMod = if (fillHeight) modifier.fillMaxHeight() else modifier

    Box(
        modifier = outerMod
            .background(tokens.cardBorder)
            .cornerRadius(m.d(18f))
            .padding(1.dp)
    ) {
        Row(
            modifier = (if (fillHeight) GlanceModifier.fillMaxSize() else GlanceModifier.fillMaxWidth())
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(m.d(17f))
                .padding(trackPad),
            verticalAlignment = Alignment.CenterVertically
        ) {
            modes.forEachIndexed { index, mode ->
                val selected = connected && ui.noiseMode == mode
                val bg = if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant
                val fg = when {
                    selected -> GlanceTheme.colors.onPrimary
                    connected -> GlanceTheme.colors.onSurfaceVariant
                    else -> GlanceTheme.colors.outline
                }
                val label = labels?.get(index)
                val weight = if (selected) FontWeight.Bold else FontWeight.Medium
                val vPad = if (effectiveStyle == SegmentStyle.STACKED) m.d(5f) else m.d(7f)

                var seg = GlanceModifier.defaultWeight()
                if (fillHeight) seg = seg.fillMaxHeight()
                seg = seg
                    .background(bg)
                    .cornerRadius(m.d(14f))
                    .padding(vertical = if (fillHeight) 1.dp else vPad, horizontal = m.d(2f))
                    .clickable(
                        actionRunCallback<SetNoiseActionCallback>(
                            actionParametersOf(WidgetParamKeys.NOISE_CODE to mode.wireCode)
                        )
                    )

                when {
                    label == null -> Box(modifier = seg, contentAlignment = Alignment.Center) {
                        Image(
                            provider = ImageProvider(noiseModeIconRes(mode)),
                            contentDescription = mode.label,
                            colorFilter = ColorFilter.tint(fg),
                            modifier = GlanceModifier.size(iconSize)
                        )
                    }

                    effectiveStyle == SegmentStyle.STACKED -> Column(
                        modifier = seg,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(noiseModeIconRes(mode)),
                            contentDescription = mode.label,
                            colorFilter = ColorFilter.tint(fg),
                            modifier = GlanceModifier.size(iconSize)
                        )
                        Spacer(modifier = GlanceModifier.height(m.d(2f)))
                        Text(
                            text = label,
                            style = TextStyle(color = fg, fontSize = m.sp(labelSp), fontWeight = weight),
                            maxLines = 1
                        )
                    }

                    else -> Row(
                        modifier = seg,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(noiseModeIconRes(mode)),
                            contentDescription = mode.label,
                            colorFilter = ColorFilter.tint(fg),
                            modifier = GlanceModifier.size(iconSize)
                        )
                        Spacer(modifier = GlanceModifier.width(inlineGap))
                        Text(
                            text = label,
                            style = TextStyle(color = fg, fontSize = m.sp(labelSp), fontWeight = weight),
                            maxLines = 1
                        )
                    }
                }

                if (index < modes.lastIndex) {
                    Spacer(modifier = GlanceModifier.width(segGap))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Quick toggle pill (Game mode, Spatial, EQ, Find)
// ---------------------------------------------------------------------------------------------

/**
 * Bordered toggle pill. [labels] are candidates, longest first; the first one that fits [availWidth]
 * is used and if none fits the pill shows only its icon.
 */
@Composable
internal fun ActionPill(
    ui: WidgetUiState,
    iconRes: Int,
    labels: List<String>,
    active: Boolean,
    enabled: Boolean,
    action: Action,
    m: WidgetMetrics,
    availWidth: Dp,
    modifier: GlanceModifier = GlanceModifier,
    verticalPadding: Dp = m.d(7f),
    square: Boolean = false
) {
    val tokens = widgetTokens(ui)
    val border = if (enabled && active) tokens.activePillBorder else tokens.cardBorder
    val bg = when {
        !enabled -> GlanceTheme.colors.surfaceVariant
        active -> GlanceTheme.colors.primaryContainer
        else -> GlanceTheme.colors.surfaceVariant
    }
    val fg = when {
        !enabled -> GlanceTheme.colors.outline
        active -> GlanceTheme.colors.onPrimaryContainer
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    val hPad = m.d(6f)
    val iconSize = m.d(if (square) 15f else 13.5f)
    val gap = m.d(4f)
    val label = if (square) null else m.fit(labels, availWidth - 2.dp - hPad * 2 - iconSize - gap, 9.5f, bold = active)

    Box(
        modifier = modifier
            .background(border)
            .cornerRadius(m.d(14f))
            .padding(1.dp)
            .clickable(action),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = (if (square) GlanceModifier.fillMaxSize() else GlanceModifier.fillMaxWidth().padding(horizontal = hPad, vertical = verticalPadding))
                .background(bg)
                .cornerRadius(m.d(13f)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = labels.firstOrNull() ?: "",
                colorFilter = ColorFilter.tint(fg),
                modifier = GlanceModifier.size(iconSize)
            )
            if (label != null) {
                Spacer(modifier = GlanceModifier.width(gap))
                Text(
                    text = label,
                    style = TextStyle(
                        color = fg,
                        fontSize = m.sp(9.5f),
                        fontWeight = if (active && enabled) FontWeight.Bold else FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
