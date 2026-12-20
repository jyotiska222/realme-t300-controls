package com.jyotiska.t300control.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.jyotiska.t300control.protocol.EarbudSide
import com.jyotiska.t300control.protocol.GestureAction
import com.jyotiska.t300control.protocol.KeyFunctionMapping
import com.jyotiska.t300control.protocol.T300State
import com.jyotiska.t300control.protocol.TouchFunction
import com.jyotiska.t300control.ui.components.StockCard
import com.jyotiska.t300control.ui.theme.layoutSpecFor

private val defaultButtonSlots = listOf(
    KeyFunctionMapping(EarbudSide.LEFT, 1, GestureAction.DOUBLE_TAP, TouchFunction.PLAY_PAUSE),
    KeyFunctionMapping(EarbudSide.LEFT, 1, GestureAction.TRIPLE_TAP, TouchFunction.NEXT_TRACK),
    KeyFunctionMapping(EarbudSide.LEFT, 1, GestureAction.LONG_PRESS, TouchFunction.NOISE_CONTROL),
    KeyFunctionMapping(EarbudSide.RIGHT, 1, GestureAction.DOUBLE_TAP, TouchFunction.PLAY_PAUSE),
    KeyFunctionMapping(EarbudSide.RIGHT, 1, GestureAction.TRIPLE_TAP, TouchFunction.NEXT_TRACK),
    KeyFunctionMapping(EarbudSide.RIGHT, 1, GestureAction.LONG_PRESS, TouchFunction.NOISE_CONTROL)
)

@Composable
fun ButtonSettingsScreen(
    state: T300State,
    onUpdateMapping: (KeyFunctionMapping) -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = state.isConnected
    val haptics = LocalHapticFeedback.current
    var editingMapping by remember { mutableStateOf<KeyFunctionMapping?>(null) }

    val mappings = state.keyMappings.ifEmpty { defaultButtonSlots }
    val leftMappings = mappings.filter { it.side == EarbudSide.LEFT }
    val rightMappings = mappings.filter { it.side == EarbudSide.RIGHT }
    val otherMappings = mappings.filter { it.side == EarbudSide.BOTH }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .alpha(if (isConnected) 1f else 0.45f),
        contentAlignment = Alignment.TopCenter
    ) {
        val spec = layoutSpecFor(maxWidth, maxHeight)

        LazyColumn(
            modifier = Modifier
                .widthIn(max = spec.contentMaxWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = spec.hPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(spec.gap)
        ) {
            item(key = "left_card") {
                ButtonSectionCard(
                    title = "Left earbud actions",
                    mappings = leftMappings,
                    enabled = isConnected,
                    onEdit = { editingMapping = it }
                )
            }

            item(key = "right_card") {
                ButtonSectionCard(
                    title = "Right earbud actions",
                    mappings = rightMappings,
                    enabled = isConnected,
                    onEdit = { editingMapping = it }
                )
            }

            if (otherMappings.isNotEmpty()) {
                item(key = "other_card") {
                    ButtonSectionCard(
                        title = "Shared actions",
                        mappings = otherMappings,
                        enabled = isConnected,
                        onEdit = { editingMapping = it }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    editingMapping?.let { target ->
        ModalBottomSheet(onDismissRequest = { editingMapping = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "${if (target.side == EarbudSide.LEFT) "Left" else "Right"} • ${target.action.label}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Choose action",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                TouchFunction.entries.forEach { fn ->
                    val selected = target.function == fn
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateMapping(target.copy(function = fn, rawFunctionCode = fn.wireCode))
                                editingMapping = null
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fn.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = fn.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun ButtonSectionCard(
    title: String,
    mappings: List<KeyFunctionMapping>,
    enabled: Boolean,
    onEdit: (KeyFunctionMapping) -> Unit
) {
    StockCard {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
            mappings.forEachIndexed { idx, mapping ->
                ButtonActionRow(
                    mapping = mapping,
                    enabled = enabled,
                    onClick = { onEdit(mapping) }
                )
                if (idx < mappings.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ButtonActionRow(
    mapping: KeyFunctionMapping,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mapping.action.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = mapping.function.label,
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
}
