package com.jyotiska.t300control.widget

import androidx.compose.runtime.Immutable
import com.jyotiska.t300control.protocol.AppThemeMode
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State

/**
 * The only slice of [T300State] that home-screen widgets actually draw.
 *
 * The repository state changes constantly (status text, timestamps, firmware, EQ bands, ...).
 * Widgets observe this projection through `distinctUntilChanged`, so a RemoteViews update is only
 * pushed to the launcher when something visible really changed.
 */
@Immutable
data class WidgetUiState(
    val connected: Boolean = false,
    val deviceName: String = "realme Buds T300",
    val leftLevel: Int? = null,
    val leftCharging: Boolean = false,
    val rightLevel: Int? = null,
    val rightCharging: Boolean = false,
    val caseLevel: Int? = null,
    val caseCharging: Boolean = false,
    val noiseMode: NoiseMode = NoiseMode.NORMAL,
    val eqPreset: EqPreset = EqPreset.CLEAR,
    val customEqActive: Boolean = false,
    val gameMode: Boolean = false,
    val spatialAudio: Boolean = false,
    val finding: Boolean = false,
    /** A command or a widget-triggered sync is in flight. */
    val busy: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val useDynamicColors: Boolean = false
)

internal fun T300State.toWidgetUi(appInForeground: Boolean): WidgetUiState = WidgetUiState(
    connected = isConnected,
    deviceName = deviceName,
    leftLevel = leftBattery.level,
    leftCharging = leftBattery.isCharging,
    rightLevel = rightBattery.level,
    rightCharging = rightBattery.isCharging,
    caseLevel = caseBattery.displayLevel,
    caseCharging = caseBattery.displayCharging,
    noiseMode = noiseMode,
    eqPreset = eqPreset,
    customEqActive = isCustomEqActive,
    gameMode = gameMode,
    spatialAudio = spatialAudio,
    finding = isFindingEarbuds,
    // While the app is open the periodic foreground sync toggles isRefreshing every few seconds;
    // that must not cause widget redraws, so only count it when the app is in the background.
    busy = pendingCommand || (isRefreshing && !appInForeground),
    themeMode = themeMode,
    useDynamicColors = useDynamicColors
)
