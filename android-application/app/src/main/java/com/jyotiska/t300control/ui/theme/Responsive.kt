package com.jyotiska.t300control.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Layout numbers derived from the space a screen is *actually given* (BoxWithConstraints), not from
 * the device: this keeps the UI correct on small phones, large phones, landscape, foldables,
 * tablets and split-screen alike.
 */
@Immutable
data class LayoutSpec(
    val twoPane: Boolean,
    val contentMaxWidth: Dp,
    val hPadding: Dp,
    val gap: Dp,
    val heroHeight: Dp,
    val heroImage: Dp,
    val noiseCircle: Dp
)

fun layoutSpecFor(maxWidth: Dp, maxHeight: Dp): LayoutSpec {
    val landscape = maxWidth > maxHeight
    val twoPane = maxWidth >= 840.dp || (maxWidth >= 560.dp && landscape)

    val hPad = when {
        maxWidth < 360.dp -> 12.dp
        maxWidth < 600.dp -> 16.dp
        else -> 24.dp
    }
    val gap = if (maxWidth < 360.dp) 10.dp else 14.dp

    // Hero art keeps a balanced image-to-stage proportion across screen heights.
    val heroHeight = if (twoPane) {
        (maxHeight * 0.56f).coerceIn(184.dp, 344.dp)
    } else {
        (maxHeight * 0.32f).coerceIn(156.dp, 290.dp)
    }
    val heroImage = (heroHeight * 0.72f).coerceIn(108.dp, 236.dp)

    val paneWidth = if (twoPane) maxWidth * 0.5f else minOf(maxWidth, 640.dp)
    val noiseCircle = ((paneWidth - hPad * 2 - 36.dp) / 3f * 0.62f).coerceIn(44.dp, 64.dp)

    return LayoutSpec(
        twoPane = twoPane,
        contentMaxWidth = if (twoPane) maxWidth else 640.dp,
        hPadding = hPad,
        gap = gap,
        heroHeight = heroHeight,
        heroImage = heroImage,
        noiseCircle = noiseCircle
    )
}
