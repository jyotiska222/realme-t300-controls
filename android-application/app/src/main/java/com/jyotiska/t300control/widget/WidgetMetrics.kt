package com.jyotiska.t300control.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import kotlin.math.min

/**
 * Responsive helper for Glance widgets.
 *
 * Launchers differ wildly in grid size (a "2x2" can be 110dp on one phone and 170dp on another),
 * so nothing in the widgets is hard-coded to one phone. Instead every size is expressed relative to
 * a *design* size and multiplied by [scale], which is derived from the real size the launcher gave
 * us ([LocalSize], valid because the widgets use `SizeMode.Exact`).
 *
 * Text is additionally capped so that a very large system font size cannot blow up a widget that
 * has a fixed amount of space (growth is limited to [MAX_FONT_GROWTH]).
 */
@Immutable
internal class WidgetMetrics(
    val width: Dp,
    val height: Dp,
    val scale: Float,
    private val systemFontScale: Float
) {
    private val fontEffective: Float = min(systemFontScale, MAX_FONT_GROWTH)
    private val fontCompensation: Float = fontEffective / systemFontScale

    /** Scaled dp. */
    fun d(value: Float): Dp = (value * scale).dp

    /** Scaled text size, with system font-scale growth capped. */
    fun sp(baseSp: Float): TextUnit = (baseSp * scale * fontCompensation).sp

    /** Approximate rendered width of [text] in dp (good enough to decide what fits). */
    fun textWidth(text: String, baseSp: Float, bold: Boolean = false): Dp =
        (text.length * baseSp * scale * fontEffective * (if (bold) 0.60f else 0.54f)).dp

    /** First variant (longest → shortest) that fits in [available], or null when none does. */
    fun fit(variants: List<String>, available: Dp, baseSp: Float, bold: Boolean = false): String? =
        variants.firstOrNull { textWidth(it, baseSp, bold) <= available }

    /**
     * Largest font size (<= [maxBaseSp]) at which [text] fits in [available]; never below [minBaseSp].
     * Used for battery percentages so "100%" still fits in a very narrow card.
     */
    fun fitSp(text: String, available: Dp, maxBaseSp: Float, minBaseSp: Float, bold: Boolean = true): TextUnit {
        val perChar = (if (bold) 0.60f else 0.54f) * scale * fontEffective
        val fitting = available.value / (text.length.coerceAtLeast(1) * perChar)
        return sp(fitting.coerceIn(minBaseSp, maxBaseSp))
    }

    companion object {
        const val MAX_FONT_GROWTH = 1.15f
    }
}

/**
 * @param designWidth / [designHeight] the size (dp) the layout was designed at. Scale is 1.0 there.
 */
@Composable
internal fun rememberWidgetMetrics(
    designWidth: Float,
    designHeight: Float,
    minScale: Float = 0.82f,
    maxScale: Float = 1.25f
): WidgetMetrics {
    val size = LocalSize.current
    val w = if (size.width.value > 0f && size.width.value.isFinite()) size.width else designWidth.dp
    val h = if (size.height.value > 0f && size.height.value.isFinite()) size.height else designHeight.dp
    val scale = min(w.value / designWidth, h.value / designHeight).coerceIn(minScale, maxScale)
    val fontScale = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(0.5f)
    return WidgetMetrics(width = w, height = h, scale = scale, systemFontScale = fontScale)
}
