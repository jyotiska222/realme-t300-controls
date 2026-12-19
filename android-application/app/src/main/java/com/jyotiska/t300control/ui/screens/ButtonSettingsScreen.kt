package com.jyotiska.t300control.ui.screens

import androidx.compose.foundation.clickable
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .alpha(if (isConnected) 1f else 0.45f),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item(key = "left_header") {
            Text(
                text = "Left earbud actions",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }

        items(leftMappings.size, key = { "L_${leftMappings[it].action.wireCode}" }) { idx ->
            ButtonActionRow(
                mapping = leftMappings[idx],
                enabled = isConnected,
                onClick = { editingMapping = leftMappings[idx] }
            )
        }

        item(key = "divider_lr") {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        }

        item(key = "right_header") {
            Text(
                text = "Right earbud actions",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
        }

        items(rightMappings.size, key = { "R_${rightMappings[it].action.wireCode}" }) { idx ->
            ButtonActionRow(
                mapping = rightMappings[idx],
                enabled = isConnected,
                onClick = { editingMapping = rightMappings[idx] }
            )
        }

        if (otherMappings.isNotEmpty()) {
            item(key = "divider_other") {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            }
            item(key = "other_header") {
                Text(
                    text = "Shared actions",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
            items(otherMappings.size, key = { "O_${otherMappings[it].action.wireCode}" }) { idx ->
                ButtonActionRow(
                    mapping = otherMappings[idx],
                    enabled = isConnected,
                    onClick = { editingMapping = otherMappings[idx] }
                )
            }
        }
    }

    editingMapping?.let { target ->
        ModalBottomSheet(onDismissRequest = { editingMapping = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
private fun ButtonActionRow(
    mapping: KeyFunctionMapping,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(18.dp))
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
