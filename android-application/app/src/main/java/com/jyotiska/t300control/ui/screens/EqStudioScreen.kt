package com.jyotiska.t300control.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jyotiska.t300control.protocol.CustomEqBand
import com.jyotiska.t300control.protocol.CustomEqState
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.T300State
import com.jyotiska.t300control.ui.components.DetailedEqualizerCurveCanvas
import com.jyotiska.t300control.ui.components.StockCard
import com.jyotiska.t300control.ui.theme.layoutSpecFor
import kotlin.math.roundToInt

private data class EqCurveTemplate(
    val name: String,
    val dbs: List<Int>
)

private val EQ_TEMPLATES = listOf(
    EqCurveTemplate("Studio Flat", listOf(0, 0, 0, 0, 0)),
    EqCurveTemplate("V-Shape Punch", listOf(4, 2, -2, 2, 4)),
    EqCurveTemplate("Deep Sub-Bass", listOf(6, 4, 0, -1, 1)),
    EqCurveTemplate("Vocal Clarity", listOf(-2, -1, 3, 4, 2)),
    EqCurveTemplate("Warm Acoustic", listOf(2, 3, 1, 1, -1)),
    EqCurveTemplate("Gaming Footsteps", listOf(-2, 0, 2, 5, 4))
)

@Composable
fun EqStudioScreen(
    state: T300State,
    onSelectEqPreset: (EqPreset) -> Unit,
    onUpdateCustomBand: (Int, Int) -> Unit,
    onApplyCustomEq: (CustomEqState) -> Unit,
    onUpdateBassLevel: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.isConnected
    val haptics = LocalHapticFeedback.current
    val custom = state.customEq

    // Compute live acoustic signature metadata from bands
    val lowAvg = custom.bands.take(2).map { it.dbValue }.average()
    val midAvg = custom.bands.drop(2).take(1).map { it.dbValue }.average()
    val highAvg = custom.bands.takeLast(2).map { it.dbValue }.average()
    val signatureLabel = when {
        custom.bands.all { it.dbValue == 0 } -> "Neutral / Flat"
        lowAvg >= 2.5 && highAvg >= 2.0 && midAvg <= 0.0 -> "V-Shaped"
        lowAvg >= 2.5 && highAvg < 1.5 -> "Bass Forward"
        midAvg >= 2.0 || (highAvg >= 2.5 && lowAvg <= 0.5) -> "Vocal & Detail"
        else -> "Custom Curve"
    }
    val peakBand = custom.bands.maxByOrNull { kotlin.math.abs(it.dbValue) }
    val avgGain = if (custom.bands.isNotEmpty()) custom.bands.map { it.dbValue }.average() else 0.0

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val spec = layoutSpecFor(maxWidth, maxHeight)

        val presetsItem: LazyListScope.() -> Unit = {
        item(key = "presets_card") {
            StockCard {
                Column(
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .alpha(if (isConnected) 1f else 0.45f)
                ) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )

                    EqPreset.entries.forEachIndexed { idx, preset ->
                        val selected = !state.isCustomEqActive && state.eqPreset == preset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isConnected) Modifier.clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectEqPreset(preset)
                                    } else Modifier
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                enabled = isConnected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectEqPreset(preset)
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (idx < EqPreset.entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        }

        // 2. Detailed Custom EQ Studio
        }
        val customItem: LazyListScope.() -> Unit = {
        item(key = "custom_eq_studio") {
            StockCard {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .alpha(if (isConnected) 1f else 0.45f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Custom EQ",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (state.isCustomEqActive) "Active on earbuds • $signatureLabel"
                                else "Profile: $signatureLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isCustomEqActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "${custom.bands.size}-Band",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Curve + dB / Hz axis display
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "+${custom.maxDb}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "0 dB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${custom.minDb}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                DetailedEqualizerCurveCanvas(
                                    bands = custom.bands,
                                    minDb = custom.minDb,
                                    maxDb = custom.maxDb,
                                    lineColor = MaterialTheme.colorScheme.primary,
                                    gridColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    dotInnerColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    custom.bands.forEach { band ->
                                        Text(
                                            text = shortFreqLabel(band.frequencyHz),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Acoustic Summary Strip
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Range: ${custom.minDb} to +${custom.maxDb} dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Avg: ${"%+.1f".format(avgGain)} dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        peakBand?.let {
                            val sign = if (it.dbValue > 0) "+" else ""
                            Text(
                                text = "Peak: ${shortFreqLabel(it.frequencyHz)} ($sign${it.dbValue} dB)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Quick Starting Templates
                    Text(
                        text = "Quick curve templates",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EQ_TEMPLATES.forEach { tpl ->
                            AssistChip(
                                enabled = isConnected,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val newBands = custom.bands.mapIndexed { idx, b ->
                                        val v = tpl.dbs.getOrElse(idx) { 0 }.coerceIn(custom.minDb, custom.maxDb)
                                        CustomEqBand(b.frequencyHz, v)
                                    }
                                    onApplyCustomEq(custom.copy(name = tpl.name, bands = newBands))
                                },
                                label = { Text(tpl.name) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Detailed Per-Band Sliders + Stepper Controls
                    custom.bands.forEachIndexed { idx, band ->
                        val role = bandRoleName(band.frequencyHz, idx)
                        val sign = if (band.dbValue > 0) "+" else ""
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$role (${fullFreqLabel(band.frequencyHz)})",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "$sign${band.dbValue} dB",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (band.dbValue == 0) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.primary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateCustomBand(idx, band.dbValue - 1)
                                    },
                                    enabled = isConnected && band.dbValue > custom.minDb,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease dB", modifier = Modifier.size(16.dp))
                                }

                                Slider(
                                    value = band.dbValue.toFloat(),
                                    enabled = isConnected,
                                    onValueChange = { onUpdateCustomBand(idx, it.roundToInt()) },
                                    valueRange = custom.minDb.toFloat()..custom.maxDb.toFloat(),
                                    steps = (custom.maxDb - custom.minDb - 1).coerceAtLeast(0),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                )

                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateCustomBand(idx, band.dbValue + 1)
                                    },
                                    enabled = isConnected && band.dbValue < custom.maxDb,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase dB", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        if (idx < custom.bands.lastIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    if (state.bassEngine.supported) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Dynamic Bass Engine",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val sign = if (state.bassEngine.current > 0) "+" else ""
                            Text(
                                text = "$sign${state.bassEngine.current}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = state.bassEngine.current.toFloat(),
                            enabled = isConnected,
                            onValueChange = { onUpdateBassLevel(it.roundToInt()) },
                            valueRange = state.bassEngine.min.toFloat()..state.bassEngine.max.toFloat(),
                            steps = (state.bassEngine.max - state.bassEngine.min - 1).coerceAtLeast(0)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val flat = custom.copy(
                                    name = "Custom",
                                    bands = custom.bands.map { it.copy(dbValue = 0) }
                                )
                                onApplyCustomEq(flat)
                            },
                            enabled = isConnected,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset flat")
                        }
                        Button(
                            onClick = { onApplyCustomEq(custom) },
                            enabled = isConnected,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Apply custom")
                        }
                    }
                }
            }
        }

        }

        if (spec.twoPane) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spec.hPadding),
                horizontalArrangement = Arrangement.spacedBy(spec.gap + 6.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(0.4f).fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(spec.gap),
                    content = { presetsItem() }
                )
                LazyColumn(
                    modifier = Modifier.weight(0.6f).fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(spec.gap),
                    content = { customItem() }
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = spec.contentMaxWidth).fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = spec.hPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(spec.gap)
                ) {
                    presetsItem()
                    customItem()
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        }
    }
}

private fun shortFreqLabel(hz: Int): String = if (hz >= 1000) {
    val khz = hz / 1000f
    if (khz % 1f == 0f) "${khz.toInt()}k" else "${"%.1f".format(khz)}k"
} else {
    "$hz"
}

private fun fullFreqLabel(hz: Int): String = if (hz >= 1000) {
    val khz = hz / 1000f
    if (khz % 1f == 0f) "${khz.toInt()} kHz" else "${"%.1f".format(khz)} kHz"
} else {
    "$hz Hz"
}

private fun bandRoleName(hz: Int, idx: Int): String = when {
    hz <= 100 || idx == 0 -> "Sub-Bass"
    hz <= 400 || idx == 1 -> "Bass"
    hz <= 1500 || idx == 2 -> "Midrange"
    hz <= 6000 || idx == 3 -> "Presence"
    else -> "Brilliance"
}
