package com.jyotiska.t300control.ui.components

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.NoiseControlOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jyotiska.t300control.R
import com.jyotiska.t300control.protocol.CustomEqBand
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State

@Composable
fun BudsT300HeroIllustration(
    isConnected: Boolean,
    noiseMode: NoiseMode = NoiseMode.NORMAL,
    heroPlayId: Int = 1,
    heroCompletedPlayId: Int = 0,
    onHeroAnimationFinished: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val shouldPlayOnce = heroPlayId > 0 && heroCompletedPlayId < heroPlayId
    val auraProgress = remember { Animatable(if (shouldPlayOnce) 0f else 1f) }
    var activePlayId by remember { mutableIntStateOf(0) }

    LaunchedEffect(heroPlayId, shouldPlayOnce) {
        if (shouldPlayOnce && heroPlayId != activePlayId) {
            activePlayId = heroPlayId
            auraProgress.snapTo(0f)
            auraProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 2900, easing = FastOutSlowInEasing)
            )
            onHeroAnimationFinished(heroPlayId)
        } else if (!shouldPlayOnce) {
            auraProgress.snapTo(1f)
        }
    }

    val targetPrimaryAura = when {
        !isConnected -> MaterialTheme.colorScheme.outlineVariant
        noiseMode == NoiseMode.ANC -> MaterialTheme.colorScheme.primary
        noiseMode == NoiseMode.TRANSPARENCY -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val targetSecondaryAura = when {
        !isConnected -> MaterialTheme.colorScheme.surfaceVariant
        noiseMode == NoiseMode.ANC -> MaterialTheme.colorScheme.tertiary
        noiseMode == NoiseMode.TRANSPARENCY -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.primary
    }

    val auraColor by animateColorAsState(
        targetValue = targetPrimaryAura,
        animationSpec = tween(550),
        label = "aura_primary_color"
    )
    val secondaryAuraColor by animateColorAsState(
        targetValue = targetSecondaryAura,
        animationSpec = tween(550),
        label = "aura_secondary_color"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(268.dp),
        contentAlignment = Alignment.Center
    ) {
        // 360° all-sides gradual radial aura synchronized with 1st -> last frame progress
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val p = auraProgress.value.coerceIn(0f, 1f)

            // Expand radius gradually from 30% to 100% of full all-sides aura
            val fullRadius = (minOf(size.width, size.height) / 2f) * 0.96f
            val currentRadius = fullRadius * (0.30f + 0.70f * p)

            // Ramp intensity gradually from 12% at frame 1 to 100% at final frame
            val baseConnectAlpha = if (isConnected) 1f else 0.45f
            val intensity = baseConnectAlpha * (0.12f + 0.88f * p)

            // Outer symmetrical radial aura (comes evenly from top, bottom, left, and right)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to auraColor.copy(alpha = 0.46f * intensity),
                        0.32f to auraColor.copy(alpha = 0.32f * intensity),
                        0.58f to secondaryAuraColor.copy(alpha = 0.18f * intensity),
                        0.80f to auraColor.copy(alpha = 0.07f * intensity),
                        0.93f to auraColor.copy(alpha = 0.015f * intensity),
                        1.00f to Color.Transparent
                    ),
                    center = center,
                    radius = currentRadius
                ),
                radius = currentRadius,
                center = center
            )

            // Wide soft horizontal/vertical ambient halo so edges never look pinched
            val haloRadius = currentRadius * 1.06f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to secondaryAuraColor.copy(alpha = 0.20f * intensity),
                        0.55f to auraColor.copy(alpha = 0.10f * intensity),
                        1.00f to Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )
        }

        if (shouldPlayOnce) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        tag = 0
                    }
                },
                update = { view ->
                    view.alpha = if (isConnected) 1f else 0.72f
                    val renderedId = (view.tag as? Int) ?: 0
                    if (renderedId != heroPlayId) {
                        view.tag = heroPlayId
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val source = ImageDecoder.createSource(view.resources, R.drawable.buds_t300_hero)
                            val decoded = ImageDecoder.decodeDrawable(source)
                            view.setImageDrawable(decoded)
                            (decoded as? AnimatedImageDrawable)?.apply {
                                repeatCount = 0 // Play exactly once and stop on final frame
                                start()
                            }
                        } else {
                            view.setImageResource(R.drawable.buds_t300_hero_final)
                        }
                    }
                },
                modifier = Modifier.size(168.dp)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.buds_t300_hero_final),
                contentDescription = "realme Buds T300",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(168.dp)
                    .alpha(if (isConnected) 1f else 0.72f)
            )
        }
    }
}

@Composable
fun CompactBatteryStrip(
    state: T300State,
    onCaseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.isConnected
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .alpha(if (isConnected) 1f else 0.5f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactBatteryBadge(
            tag = "L",
            level = if (isConnected) state.leftBattery.level else null,
            isCharging = isConnected && state.leftBattery.isCharging
        )
        Spacer(modifier = Modifier.width(24.dp))
        CompactBatteryBadge(
            tag = "R",
            level = if (isConnected) state.rightBattery.level else null,
            isCharging = isConnected && state.rightBattery.isCharging
        )
        Spacer(modifier = Modifier.width(24.dp))
        CompactBatteryBadge(
            tag = "Case",
            level = state.caseBattery.displayLevel,
            isCharging = isConnected && state.caseBattery.displayCharging,
            isDimmed = !isConnected || !state.caseBattery.isLive,
            onClick = onCaseClick
        )
    }
}

@Composable
private fun CompactBatteryBadge(
    tag: String,
    level: Int?,
    isCharging: Boolean,
    isDimmed: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .alpha(if (isDimmed) 0.65f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(22.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (tag == "Case") "C" else tag,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when {
                    isCharging -> Icons.Rounded.BatteryChargingFull
                    (level ?: 0) >= 85 -> Icons.Rounded.BatteryFull
                    else -> Icons.Rounded.BatteryStd
                },
                contentDescription = null,
                tint = if ((level ?: 100) <= 15 && !isCharging) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = level?.let { "$it%" } ?: "--%",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun NoiseControlCirclesRow(
    selectedMode: NoiseMode,
    enabled: Boolean,
    onSelect: (NoiseMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top
    ) {
        NoiseMode.primaryModes.forEach { mode ->
            val selected = mode == selectedMode
            val bg by animateColorAsState(
                targetValue = if (selected && enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = tween(180),
                label = "anc_circle_bg_${mode.name}"
            )
            val fg by animateColorAsState(
                targetValue = if (selected && enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(180),
                label = "anc_circle_fg_${mode.name}"
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .then(
                        if (enabled) Modifier.clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        } else Modifier
                    )
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(bg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (mode) {
                            NoiseMode.ANC -> Icons.Rounded.NoiseControlOff
                            NoiseMode.NORMAL -> Icons.Rounded.RecordVoiceOver
                            NoiseMode.TRANSPARENCY -> Icons.Rounded.Hearing
                        },
                        contentDescription = mode.label,
                        tint = fg,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (selected && enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
fun StockCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        content()
    }
}

@Composable
fun StockSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (enabled) Modifier.clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(!checked)
                } else Modifier
            )
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            }
        )
    }
}

@Composable
fun DetailedEqualizerCurveCanvas(
    bands: List<CustomEqBand>,
    minDb: Int,
    maxDb: Int,
    lineColor: Color,
    gridColor: Color,
    dotInnerColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (bands.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val padH = 22.dp.toPx()
        val padV = 16.dp.toPx()
        val usableW = (w - padH * 2).coerceAtLeast(1f)
        val usableH = (h - padV * 2).coerceAtLeast(1f)
        val span = (maxDb - minDb).coerceAtLeast(1).toFloat()

        // Horizontal dB gridlines (max, 0, min)
        val zeroY = padV + usableH * (maxDb / span)
        listOf(padV, zeroY, h - padV).forEachIndexed { idx, y ->
            drawLine(
                color = gridColor.copy(alpha = if (idx == 1) 0.35f else 0.14f),
                start = Offset(padH, y),
                end = Offset(w - padH, y),
                strokeWidth = if (idx == 1) 1.2.dp.toPx() else 0.8.dp.toPx()
            )
        }

        // Vertical frequency lines + curve points
        val points = bands.mapIndexed { idx, band ->
            val x = if (bands.size == 1) w / 2f else padH + usableW * (idx.toFloat() / (bands.size - 1))
            drawLine(
                color = gridColor.copy(alpha = 0.12f),
                start = Offset(x, padV),
                end = Offset(x, h - padV),
                strokeWidth = 0.8.dp.toPx()
            )
            val norm = (band.dbValue - minDb).toFloat() / span
            val y = padV + usableH * (1f - norm.coerceIn(0f, 1f))
            Offset(x, y)
        }

        val strokePath = Path()
        val fillPath = Path()

        points.forEachIndexed { i, pt ->
            if (i == 0) {
                strokePath.moveTo(pt.x, pt.y)
                fillPath.moveTo(pt.x, h - padV)
                fillPath.lineTo(pt.x, pt.y)
            } else {
                val prev = points[i - 1]
                val cx = (prev.x + pt.x) / 2f
                strokePath.cubicTo(cx, prev.y, cx, pt.y, pt.x, pt.y)
                fillPath.cubicTo(cx, prev.y, cx, pt.y, pt.x, pt.y)
            }
        }
        fillPath.lineTo(points.last().x, h - padV)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.25f), lineColor.copy(alpha = 0.0f)),
                startY = padV,
                endY = h - padV
            )
        )

        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
        )

        points.forEach { pt ->
            drawCircle(color = lineColor, radius = 5.dp.toPx(), center = pt)
            drawCircle(color = dotInnerColor, radius = 2.2.dp.toPx(), center = pt)
        }
    }
}
