package com.jyotiska.t300control.protocol

import androidx.compose.runtime.Immutable

enum class NoiseMode(val wireCode: Int, val label: String, val shortLabel: String) {
    ANC(T300Constants.NOISE_ANC, "Noise cancellation", "ANC"),
    NORMAL(T300Constants.NOISE_NORMAL, "Off", "Off"),
    TRANSPARENCY(T300Constants.NOISE_TRANSPARENCY, "Transparency", "Transp");

    companion object {
        // Order matching reference screenshot: Noise cancellation | Off | Transparency
        val primaryModes = listOf(ANC, NORMAL, TRANSPARENCY)

        fun fromWire(code: Int): NoiseMode = entries.firstOrNull { it.wireCode == code } ?: NORMAL
    }
}

enum class EqPreset(val wireId: Int, val label: String, val subtitle: String, val previewBands: List<Int>) {
    CLEAR(T300Constants.EQ_CLEAR, "Clear Bass", "Crisp vocals with clean punchy bass", listOf(2, 1, 0, 2, 3)),
    BASS_BOOST(T300Constants.EQ_BASS_BOOST, "Bass Boost+", "Warm low-end emphasis", listOf(4, 3, 0, 1, 1)),
    BALANCED(T300Constants.EQ_BALANCED, "Balanced", "Natural studio tuning", listOf(0, 0, 0, 0, 0)),
    PURE_BASS(T300Constants.EQ_PURE_BASS, "Pure Bass", "Deep sub-bass focus", listOf(5, 4, 1, 0, 1));

    companion object {
        fun fromWire(id: Int): EqPreset? = entries.firstOrNull { it.wireId == id }
    }
}

enum class EarbudSide(val wireCode: Int, val label: String) {
    LEFT(1, "Left earbud actions"),
    RIGHT(2, "Right earbud actions"),
    BOTH(4, "Shared actions");

    companion object {
        fun fromWire(code: Int): EarbudSide = entries.firstOrNull { it.wireCode == code } ?: LEFT
    }
}

enum class GestureAction(val wireCode: Int, val label: String) {
    SINGLE_TAP(1, "Single-tap"),
    DOUBLE_TAP(2, "Double-tap"),
    TRIPLE_TAP(3, "Triple-tap"),
    LONG_PRESS(4, "Touch and hold"),
    LONG_PRESS_2S(5, "Hold (2s)"),
    LONG_PRESS_3S(6, "Hold (3s)");

    companion object {
        fun fromWire(code: Int): GestureAction = entries.firstOrNull { it.wireCode == code } ?: DOUBLE_TAP
    }
}

enum class TouchFunction(val wireCode: Int, val label: String, val description: String) {
    PLAY_PAUSE(1, "Play/Pause", "Toggle media playback"),
    NEXT_TRACK(6, "Next track", "Skip to next song"),
    PREVIOUS_TRACK(5, "Previous track", "Return to previous song"),
    VOICE_ASSISTANT(3, "Voice assistant", "Trigger phone assistant"),
    NOISE_CONTROL(8, "Switch noise control modes", "Cycle Noise cancellation, Off, Transparency"),
    VOLUME_UP(11, "Volume up", "Increase volume one step"),
    VOLUME_DOWN(12, "Volume down", "Decrease volume one step"),
    GAME_MODE(17, "Game mode", "Toggle low-latency mode"),
    NONE(0, "None", "Disable this gesture");

    companion object {
        fun fromWire(code: Int): TouchFunction = when (code) {
            0 -> NONE
            1 -> PLAY_PAUSE
            3, 4 -> VOICE_ASSISTANT
            5 -> PREVIOUS_TRACK
            6 -> NEXT_TRACK
            8 -> NOISE_CONTROL
            11 -> VOLUME_UP
            12 -> VOLUME_DOWN
            17 -> GAME_MODE
            else -> NONE
        }
    }
}

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String?): AppThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

@Immutable
data class KeyFunctionMapping(
    val side: EarbudSide,
    val button: Int,
    val action: GestureAction,
    val function: TouchFunction,
    val rawFunctionCode: Int = function.wireCode
)

@Immutable
data class BatteryReading(
    val level: Int? = null,
    val isCharging: Boolean = false
)

@Immutable
data class CaseBatteryState(
    val liveLevel: Int? = null,
    val liveCharging: Boolean = false,
    val lastKnownLevel: Int? = null,
    val lastKnownCharging: Boolean = false,
    val lastKnownTimestamp: Long? = null
) {
    val isLive: Boolean get() = liveLevel != null && liveLevel > 0
    val displayLevel: Int? get() = if (isLive) liveLevel else lastKnownLevel
    val displayCharging: Boolean get() = if (isLive) liveCharging else lastKnownCharging
}

@Immutable
data class FirmwareInfo(
    val leftVersion: String = "--",
    val rightVersion: String = "--",
    val caseVersion: String = "--",
    val raw: String = ""
)

@Immutable
data class CustomEqBand(
    val frequencyHz: Int,
    val dbValue: Int
)

@Immutable
data class CustomEqState(
    val eqId: Int = 4,
    val name: String = "Custom",
    val minDb: Int = -6,
    val maxDb: Int = 6,
    val isSelected: Boolean = false,
    val supported: Boolean = false,
    val bands: List<CustomEqBand> = listOf(
        CustomEqBand(60, 0),
        CustomEqBand(230, 0),
        CustomEqBand(910, 0),
        CustomEqBand(3600, 0),
        CustomEqBand(14000, 0)
    )
)

@Immutable
data class BassEngineState(
    val min: Int = -6,
    val max: Int = 6,
    val current: Int = 0,
    val type: Int = 0,
    val supported: Boolean = false
)

@Immutable
data class BondedBtDevice(
    val name: String,
    val mac: String,
    val isLikelyT300: Boolean
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    PERMISSION_REQUIRED,
    BLUETOOTH_OFF,
    ERROR
}

@Immutable
data class T300State(
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val statusMessage: String = "Earbuds not connected",
    val deviceName: String = "realme Buds T300",
    val macAddress: String = T300Constants.DEFAULT_MAC,
    val leftBattery: BatteryReading = BatteryReading(),
    val rightBattery: BatteryReading = BatteryReading(),
    val caseBattery: CaseBatteryState = CaseBatteryState(),
    val noiseMode: NoiseMode = NoiseMode.NORMAL,
    val eqPreset: EqPreset = EqPreset.CLEAR,
    val isCustomEqActive: Boolean = false,
    val customEq: CustomEqState = CustomEqState(),
    val bassEngine: BassEngineState = BassEngineState(),
    val gameMode: Boolean = false,
    val spatialAudio: Boolean = false,
    val volumeBoost: Boolean = false,
    val isFindingEarbuds: Boolean = false,
    val keyMappings: List<KeyFunctionMapping> = emptyList(),
    val firmware: FirmwareInfo = FirmwareInfo(),
    val lastUpdatedMillis: Long = 0L,
    val isRefreshing: Boolean = false,
    val pendingCommand: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val useDynamicColors: Boolean = false
) {
    val isConnected: Boolean get() = connectionStatus == ConnectionStatus.CONNECTED
}
