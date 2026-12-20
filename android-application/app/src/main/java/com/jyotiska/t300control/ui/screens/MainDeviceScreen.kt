package com.jyotiska.t300control.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State
import com.jyotiska.t300control.ui.components.BudsT300HeroIllustration
import com.jyotiska.t300control.ui.components.CompactBatteryStrip
import com.jyotiska.t300control.ui.components.NoiseControlCirclesRow
import com.jyotiska.t300control.ui.components.StockCard
import com.jyotiska.t300control.ui.components.StockSwitchRow
import com.jyotiska.t300control.ui.theme.LayoutSpec
import com.jyotiska.t300control.ui.theme.layoutSpecFor

@Composable
fun MainDeviceScreen(
    state: T300State,
    heroPlayId: Int,
    heroCompletedPlayId: Int,
    onHeroAnimationFinished: (Int) -> Unit,
    onSelectNoiseMode: (NoiseMode) -> Unit,
    onOpenEqScreen: () -> Unit,
    onToggleSpatialAudio: (Boolean) -> Unit,
    onToggleVolumeBoost: (Boolean) -> Unit,
    onToggleGameMode: (Boolean) -> Unit,
    onToggleFindBuds: () -> Unit,
    onOpenButtonSettings: () -> Unit,
    onCalibrateCaseBattery: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.isConnected
    var showNoiseHelp by remember { mutableStateOf(false) }
    var showCaseDialog by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val spec = layoutSpecFor(maxWidth, maxHeight)

        val hero: @Composable () -> Unit = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BudsT300HeroIllustration(
                    isConnected = isConnected,
                    noiseMode = state.noiseMode,
                    heroPlayId = heroPlayId,
                    heroCompletedPlayId = heroCompletedPlayId,
                    onHeroAnimationFinished = onHeroAnimationFinished,
                    stageHeight = spec.heroHeight,
                    imageSize = spec.heroImage
                )
                Spacer(modifier = Modifier.height(6.dp))
                CompactBatteryStrip(
                    left = state.leftBattery,
                    right = state.rightBattery,
                    case = state.caseBattery,
                    isConnected = isConnected,
                    onCaseClick = { showCaseDialog = true }
                )
            }
        }

        val cards: LazyListScope.() -> Unit = {
        item(key = "noise_control") {
            StockCard {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Noise control",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = { showNoiseHelp = true },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = "Noise control help",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    NoiseControlCirclesRow(
                        selectedMode = state.noiseMode,
                        enabled = isConnected,
                        onSelect = onSelectNoiseMode,
                        circleSize = spec.noiseCircle
                    )
                }
            }
        }
        item(key = "sound_effects") {
            StockCard {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = "Sound effects",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )

                    // EQ mode >
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isConnected) Modifier.clickable { onOpenEqScreen() } else Modifier)
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .alpha(if (isConnected) 1f else 0.45f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "EQ mode",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (state.isCustomEqActive) "Custom (${state.customEq.name})"
                                else state.eqPreset.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )

                    // Spatial Audio
                    StockSwitchRow(
                        title = "Spatial Audio",
                        subtitle = "Brand new 360° immersive surround sound experience, so you feel like you're right at the centre of the action.",
                        checked = state.spatialAudio,
                        enabled = isConnected,
                        onCheckedChange = onToggleSpatialAudio
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )

                    // Volume enhancer
                    StockSwitchRow(
                        title = "Volume enhancer",
                        subtitle = "Further increase the volume of your audio device.",
                        checked = state.volumeBoost,
                        enabled = isConnected,
                        onCheckedChange = onToggleVolumeBoost
                    )
                }
            }
        }
        item(key = "other_section") {
            StockCard {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text = "Other",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )

                    // Game mode
                    StockSwitchRow(
                        title = "Game mode",
                        subtitle = "Provides a seamless gaming experience with reduced latency and perfectly synchronised sound and visuals.",
                        checked = state.gameMode,
                        enabled = isConnected,
                        onCheckedChange = onToggleGameMode
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )

                    // Find earbuds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .alpha(if (isConnected) 1f else 0.45f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Find earbuds",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (state.isFindingEarbuds) "Ringing earbuds..."
                                else "Play a chime to locate misplaced earbuds",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        FilledTonalButton(
                            onClick = onToggleFindBuds,
                            enabled = isConnected
                        ) {
                            Text(if (state.isFindingEarbuds) "Stop" else "Ring")
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )

                    // Button settings >
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isConnected) Modifier.clickable { onOpenButtonSettings() } else Modifier)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .alpha(if (isConnected) 1f else 0.45f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Button settings",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        }

        if (spec.twoPane) {
            // Tablets / unfolded foldables / landscape phones: hero on the left, controls on the right.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spec.hPadding),
                horizontalArrangement = Arrangement.spacedBy(spec.gap + 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) { hero() }
                LazyColumn(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(spec.gap),
                    content = { cards() }
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = spec.contentMaxWidth)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = spec.hPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(spec.gap)
                ) {
                    item(key = "hero_battery") { hero() }
                    cards()
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        }
    }

    if (showNoiseHelp) {
        AlertDialog(
            onDismissRequest = { showNoiseHelp = false },
            title = { Text("Noise control") },
            text = {
                Text(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    text = "• Noise cancellation: Actively reduces ambient noise.\n" +
                        "• Off: Standard passive isolation with maximum battery life.\n" +
                        "• Transparency: Lets outside voices and surroundings pass through clearly."
                )
            },
            confirmButton = {
                TextButton(onClick = { showNoiseHelp = false }) { Text("OK") }
            }
        )
    }

    if (showCaseDialog) {
        var sliderVal by remember {
            mutableFloatStateOf((state.caseBattery.displayLevel ?: 50).toFloat())
        }
        AlertDialog(
            onDismissRequest = { showCaseDialog = false },
            title = { Text("Case battery") },
            text = {
                Column {
                    Text(
                        text = "The charging case reports live battery only when open with buds inside. You can manually set the cached level below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "${sliderVal.toInt()}%",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Slider(
                        value = sliderVal,
                        onValueChange = { sliderVal = it },
                        valueRange = 0f..100f,
                        steps = 19
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onCalibrateCaseBattery(sliderVal.toInt())
                    showCaseDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCaseDialog = false }) { Text("Cancel") }
            }
        )
    }
}
