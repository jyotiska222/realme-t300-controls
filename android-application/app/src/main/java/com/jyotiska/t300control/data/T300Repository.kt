package com.jyotiska.t300control.data

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.jyotiska.t300control.protocol.AppThemeMode
import com.jyotiska.t300control.protocol.BatteryReading
import com.jyotiska.t300control.protocol.BondedBtDevice
import com.jyotiska.t300control.protocol.CaseBatteryState
import com.jyotiska.t300control.protocol.ConnectionStatus
import com.jyotiska.t300control.protocol.CustomEqBand
import com.jyotiska.t300control.protocol.CustomEqState
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.FirmwareInfo
import com.jyotiska.t300control.protocol.KeyFunctionMapping
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300Constants
import com.jyotiska.t300control.protocol.T300ProtocolClient
import com.jyotiska.t300control.protocol.T300State
import com.jyotiska.t300control.protocol.TlPacket
import com.jyotiska.t300control.tile.T300AncTileService
import com.jyotiska.t300control.widget.T300WidgetUpdater
import com.jyotiska.t300control.widget.WidgetUiState
import com.jyotiska.t300control.widget.toWidgetUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

class T300Repository(private val context: Context) {

    private val prefs = context.getSharedPreferences("t300_state_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private val userPriorityCounter = AtomicInteger(0)

    private var widgetUpdateJob: Job? = null
    private var persistJob: Job? = null
    private var eqDebounceJob: Job? = null
    private var bassDebounceJob: Job? = null

    @Volatile
    var isAppForeground: Boolean = false

    @Volatile
    private var sessionProbed: Boolean = false

    private val _state = MutableStateFlow(loadPersistedState())
    val state: StateFlow<T300State> = _state.asStateFlow()

    /**
     * What home-screen widgets draw, de-duplicated. Widgets observe this instead of [state], so they
     * are only recomposed / re-pushed to the launcher when something visible actually changed.
     */
    val widgetState: StateFlow<WidgetUiState> = _state
        .map { it.toWidgetUi(appInForeground = isAppForeground) }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = _state.value.toWidgetUi(appInForeground = false)
        )

    val client = T300ProtocolClient(
        context = context,
        onPushPacket = { pkt -> handleUnsolicitedPacket(pkt) },
        onDisconnected = { reason ->
            sessionProbed = false
            _state.update {
                it.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    statusMessage = reason,
                    isRefreshing = false,
                    isFindingEarbuds = false
                )
            }
            scheduleWidgetUpdate()
        }
    )

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val stateInt = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (stateInt == BluetoothAdapter.STATE_OFF || stateInt == BluetoothAdapter.STATE_TURNING_OFF) {
                        sessionProbed = false
                        client.disconnect()
                        _state.update {
                            it.copy(
                                connectionStatus = ConnectionStatus.BLUETOOTH_OFF,
                                statusMessage = "Bluetooth is turned off",
                                isRefreshing = false
                            )
                        }
                        scheduleWidgetUpdate()
                    } else if (stateInt == BluetoothAdapter.STATE_ON && isAppForeground) {
                        scope.launch { connectAndRefresh(disconnectAfter = false) }
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val dev = getDeviceExtra(intent)
                    val targetMac = _state.value.macAddress
                    val matches = dev == null || dev.address.equals(targetMac, ignoreCase = true)
                    if (!matches) return

                    val profileState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED ||
                        profileState == BluetoothProfile.STATE_CONNECTED
                    ) {
                        if (isAppForeground && !client.isConnected) {
                            scope.launch { connectAndRefresh(disconnectAfter = false) }
                        }
                    } else if (profileState == BluetoothProfile.STATE_DISCONNECTED) {
                        handlePhysicalDisconnect()
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val dev = getDeviceExtra(intent)
                    if (dev == null || dev.address.equals(_state.value.macAddress, ignoreCase = true)) {
                        handlePhysicalDisconnect()
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, btReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    @Suppress("DEPRECATION")
    private fun getDeviceExtra(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun handlePhysicalDisconnect() {
        sessionProbed = false
        client.disconnect()
        _state.update {
            it.copy(
                connectionStatus = ConnectionStatus.DISCONNECTED,
                statusMessage = "Earbuds disconnected",
                isRefreshing = false,
                isFindingEarbuds = false
            )
        }
        scheduleWidgetUpdate()
    }

    private fun loadPersistedState(): T300State {
        val lastCaseLevel = if (prefs.contains("case_level")) prefs.getInt("case_level", -1).takeIf { it >= 0 } else null
        val lastCaseTime = if (prefs.contains("case_time")) prefs.getLong("case_time", 0L).takeIf { it > 0L } else null
        val lastCaseCharging = prefs.getBoolean("case_charging", false)

        val leftLvl = if (prefs.contains("left_level")) prefs.getInt("left_level", -1).takeIf { it >= 0 } else null
        val rightLvl = if (prefs.contains("right_level")) prefs.getInt("right_level", -1).takeIf { it >= 0 } else null

        val noiseCode = prefs.getInt("noise_mode", NoiseMode.NORMAL.wireCode)
        val eqId = prefs.getInt("eq_preset", EqPreset.CLEAR.wireId)
        val mac = prefs.getString("selected_mac", T300Constants.DEFAULT_MAC) ?: T300Constants.DEFAULT_MAC
        val name = prefs.getString("selected_name", "realme Buds T300") ?: "realme Buds T300"

        val savedBandsStr = prefs.getString("custom_eq_bands", null)
        val defaultBands = CustomEqState().bands
        val savedBands = if (!savedBandsStr.isNullOrBlank()) {
            savedBandsStr.split(",").mapIndexedNotNull { idx, v ->
                val freq = defaultBands.getOrNull(idx)?.frequencyHz ?: return@mapIndexedNotNull null
                val db = v.toIntOrNull() ?: 0
                CustomEqBand(freq, db)
            }.takeIf { it.size == defaultBands.size } ?: defaultBands
        } else defaultBands

        return T300State(
            macAddress = mac,
            deviceName = name,
            leftBattery = BatteryReading(leftLvl, prefs.getBoolean("left_charging", false)),
            rightBattery = BatteryReading(rightLvl, prefs.getBoolean("right_charging", false)),
            caseBattery = CaseBatteryState(
                liveLevel = null,
                liveCharging = false,
                lastKnownLevel = lastCaseLevel,
                lastKnownCharging = lastCaseCharging,
                lastKnownTimestamp = lastCaseTime
            ),
            noiseMode = NoiseMode.fromWire(noiseCode),
            eqPreset = EqPreset.fromWire(eqId) ?: EqPreset.CLEAR,
            isCustomEqActive = prefs.getBoolean("is_custom_eq", false),
            customEq = CustomEqState(
                name = prefs.getString("custom_eq_name", "Custom") ?: "Custom",
                bands = savedBands
            ),
            gameMode = prefs.getBoolean("game_mode", false),
            spatialAudio = prefs.getBoolean("spatial_audio", false),
            volumeBoost = prefs.getBoolean("volume_boost", false),
            themeMode = AppThemeMode.fromId(prefs.getString("theme_mode", AppThemeMode.SYSTEM.id)),
            useDynamicColors = prefs.getBoolean("dynamic_colors_v2", false),
            firmware = FirmwareInfo(
                leftVersion = prefs.getString("fw_left", "--") ?: "--",
                rightVersion = prefs.getString("fw_right", "--") ?: "--",
                caseVersion = prefs.getString("fw_case", "--") ?: "--"
            )
        )
    }

    /**
     * Persistence is debounced: dragging an EQ slider changes state dozens of times per second and
     * each change used to rewrite ~25 SharedPreferences keys. Now only the latest state is written,
     * ~250ms after the last change. [flushPersist] forces an immediate write (widget callbacks,
     * app going to background).
     */
    private fun persistState(@Suppress("UNUSED_PARAMETER") s: T300State) {
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(250)
            writePersisted(_state.value)
        }
    }

    fun flushPersist() {
        persistJob?.cancel()
        persistJob = null
        writePersisted(_state.value)
    }

    private fun writePersisted(s: T300State) {
        prefs.edit().apply {
            putString("selected_mac", s.macAddress)
            putString("selected_name", s.deviceName)
            s.leftBattery.level?.let { putInt("left_level", it) }
            putBoolean("left_charging", s.leftBattery.isCharging)
            s.rightBattery.level?.let { putInt("right_level", it) }
            putBoolean("right_charging", s.rightBattery.isCharging)
            s.caseBattery.lastKnownLevel?.let { putInt("case_level", it) }
            putBoolean("case_charging", s.caseBattery.lastKnownCharging)
            s.caseBattery.lastKnownTimestamp?.let { putLong("case_time", it) }
            putInt("noise_mode", s.noiseMode.wireCode)
            putInt("eq_preset", s.eqPreset.wireId)
            putBoolean("is_custom_eq", s.isCustomEqActive)
            putString("custom_eq_name", s.customEq.name)
            putString("custom_eq_bands", s.customEq.bands.joinToString(",") { it.dbValue.toString() })
            putBoolean("game_mode", s.gameMode)
            putBoolean("spatial_audio", s.spatialAudio)
            putBoolean("volume_boost", s.volumeBoost)
            putString("theme_mode", s.themeMode.id)
            putBoolean("dynamic_colors_v2", s.useDynamicColors)
            putString("fw_left", s.firmware.leftVersion)
            putString("fw_right", s.firmware.rightVersion)
            putString("fw_case", s.firmware.caseVersion)
            apply()
        }
    }

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothEnabled(): Boolean {
        val adapter: BluetoothAdapter? =
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        return adapter?.isEnabled == true
    }

    fun isTargetAclConnected(): Boolean {
        if (!hasBluetoothPermission() || !isBluetoothEnabled()) return false
        val dev = client.findTargetDevice(_state.value.macAddress) ?: return false
        return client.isDeviceAclConnected(dev)
    }

    fun getBondedDevices(): List<BondedBtDevice> {
        if (!hasBluetoothPermission()) return emptyList()
        return client.getBondedDevices()
    }

    fun selectDevice(device: BondedBtDevice) {
        sessionProbed = false
        client.disconnect()
        _state.update {
            it.copy(
                macAddress = device.mac,
                deviceName = device.name,
                connectionStatus = ConnectionStatus.DISCONNECTED,
                statusMessage = "Connecting to ${device.name}..."
            )
        }
        persistState(_state.value)
        scope.launch { connectAndRefresh(disconnectAfter = false, forceProbe = true) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        _state.update { it.copy(themeMode = mode) }
        persistState(_state.value)
    }

    fun setUseDynamicColors(enabled: Boolean) {
        _state.update { it.copy(useDynamicColors = enabled) }
        persistState(_state.value)
    }

    fun calibrateCaseBattery(level: Int) {
        val clamped = level.coerceIn(0, 100)
        _state.update { cur ->
            cur.copy(
                caseBattery = cur.caseBattery.copy(
                    liveLevel = null,
                    lastKnownLevel = clamped,
                    lastKnownTimestamp = System.currentTimeMillis()
                )
            )
        }
        persistState(_state.value)
        scheduleWidgetUpdate()
    }

    private fun handleUnsolicitedPacket(pkt: TlPacket) {
        when (pkt.baseCmdId) {
            T300Constants.CMD_GET_BATTERY -> {
                client.parseBatteryPayload(pkt.payload)?.let { (l, r, c) ->
                    applyBatteryUpdate(l, r, c.first, c.second)
                }
            }
            T300Constants.CMD_GET_NOISE_LEVEL -> {
                val p = pkt.payload
                if (p.size >= 4 && p[0].toInt() == 0) {
                    val mode = NoiseMode.fromWire(p[3].toInt() and 0xFF)
                    _state.update { it.copy(noiseMode = mode) }
                    persistState(_state.value)
                    scheduleWidgetUpdate()
                }
            }
        }
    }

    private fun applyBatteryUpdate(
        left: BatteryReading,
        right: BatteryReading,
        caseLevel: Int,
        caseCharging: Boolean
    ) {
        val now = System.currentTimeMillis()
        _state.update { cur ->
            val newCase = if (caseLevel > 0) {
                CaseBatteryState(
                    liveLevel = caseLevel,
                    liveCharging = caseCharging,
                    lastKnownLevel = caseLevel,
                    lastKnownCharging = caseCharging,
                    lastKnownTimestamp = now
                )
            } else {
                cur.caseBattery.copy(
                    liveLevel = null,
                    liveCharging = false
                )
            }
            cur.copy(
                leftBattery = left,
                rightBattery = right,
                caseBattery = newCase,
                lastUpdatedMillis = now
            )
        }
        persistState(_state.value)
        scheduleWidgetUpdate()
    }

    suspend fun connectAndRefresh(
        disconnectAfter: Boolean = false,
        forceProbe: Boolean = false
    ): Boolean {
        if (!hasBluetoothPermission()) {
            _state.update {
                it.copy(
                    connectionStatus = ConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Bluetooth permission required",
                    isRefreshing = false
                )
            }
            scheduleWidgetUpdate()
            return false
        }

        if (!isBluetoothEnabled()) {
            _state.update {
                it.copy(
                    connectionStatus = ConnectionStatus.BLUETOOTH_OFF,
                    statusMessage = "Bluetooth is turned off",
                    isRefreshing = false
                )
            }
            scheduleWidgetUpdate()
            return false
        }

        if (!isTargetAclConnected()) {
            sessionProbed = false
            client.disconnect()
            _state.update {
                it.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    statusMessage = "Earbuds not connected",
                    isRefreshing = false
                )
            }
            scheduleWidgetUpdate()
            return false
        }

        return syncMutex.withLock {
            _state.update {
                it.copy(
                    connectionStatus = if (client.isConnected) ConnectionStatus.CONNECTED else ConnectionStatus.CONNECTING,
                    isRefreshing = true,
                    statusMessage = if (client.isConnected) "Syncing..." else "Connecting..."
                )
            }

            val connResult = client.connect(_state.value.macAddress)
            if (connResult.isFailure) {
                sessionProbed = false
                val msg = connResult.exceptionOrNull()?.message ?: "Earbuds not reachable"
                _state.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        statusMessage = msg,
                        isRefreshing = false
                    )
                }
                scheduleWidgetUpdate()
                return@withLock false
            }

            val resolvedMac = connResult.getOrNull() ?: _state.value.macAddress
            val matchedName = client.findTargetDevice(resolvedMac)?.let {
                try { it.name } catch (_: SecurityException) { null }
            } ?: _state.value.deviceName

            _state.update {
                it.copy(
                    macAddress = resolvedMac,
                    deviceName = matchedName,
                    connectionStatus = ConnectionStatus.CONNECTED,
                    statusMessage = "Connected"
                )
            }

            val shouldProbe = (!sessionProbed || forceProbe) && !disconnectAfter
            refreshTelemetryInternal(probeExtended = shouldProbe)
            if (shouldProbe) sessionProbed = true

            if (disconnectAfter && !isAppForeground) {
                client.disconnect()
            }
            true
        }
    }

    private suspend fun refreshTelemetryInternal(probeExtended: Boolean) {
        try {
            if (userPriorityCounter.get() > 0) return
            client.getBattery()?.let { (l, r, c) ->
                applyBatteryUpdate(l, r, c.first, c.second)
            }

            if (userPriorityCounter.get() > 0) return
            client.getNoiseMode()?.let { mode ->
                _state.update { it.copy(noiseMode = mode) }
            }

            if (userPriorityCounter.get() > 0) return
            client.getEqStatus()?.let { eqId ->
                val preset = EqPreset.fromWire(eqId)
                _state.update {
                    it.copy(
                        eqPreset = preset ?: it.eqPreset,
                        isCustomEqActive = (preset == null && eqId >= 4)
                    )
                }
            }

            if (userPriorityCounter.get() > 0) return
            client.getSwitchStatusSingle(T300Constants.FEATURE_GAME_MODE)?.let { gm ->
                _state.update { it.copy(gameMode = gm) }
            }

            if (userPriorityCounter.get() > 0) return
            client.getSwitchStatusSingle(T300Constants.FEATURE_SPATIAL_3D)?.let { sp ->
                _state.update { it.copy(spatialAudio = sp) }
            }

            if (probeExtended && userPriorityCounter.get() == 0) {
                client.registerNotifications()

                if (userPriorityCounter.get() > 0) return
                client.getVolumeBoost()?.let { vol -> _state.update { it.copy(volumeBoost = vol) } }

                if (userPriorityCounter.get() > 0) return
                client.getKeyFunctions().takeIf { it.isNotEmpty() }?.let { maps ->
                    _state.update { it.copy(keyMappings = maps) }
                }

                if (userPriorityCounter.get() > 0) return
                if (_state.value.firmware.leftVersion == "--") {
                    client.getFirmwareVersion()?.let { fw -> _state.update { it.copy(firmware = fw) } }
                }

                if (userPriorityCounter.get() > 0) return
                client.getBassEngine()?.let { bass ->
                    _state.update { it.copy(bassEngine = bass) }
                }

                if (userPriorityCounter.get() > 0) return
                val customEqs = client.getCustomEqList()
                if (customEqs.isNotEmpty()) {
                    val active = customEqs.firstOrNull { it.isSelected } ?: customEqs.first()
                    _state.update {
                        it.copy(
                            customEq = active.copy(supported = true),
                            isCustomEqActive = customEqs.any { eq -> eq.isSelected }
                        )
                    }
                }
            }

            _state.update {
                it.copy(
                    isRefreshing = false,
                    lastUpdatedMillis = System.currentTimeMillis(),
                    statusMessage = "Connected"
                )
            }
            persistState(_state.value)
            scheduleWidgetUpdate()
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isRefreshing = false,
                    statusMessage = e.message ?: "Sync failed"
                )
            }
        } finally {
            _state.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun executeUserCommand(
        fromWidget: Boolean,
        block: suspend () -> Boolean
    ): Boolean {
        if (!hasBluetoothPermission() || !isBluetoothEnabled() || !isTargetAclConnected()) {
            handlePhysicalDisconnect()
            return false
        }

        userPriorityCounter.incrementAndGet()
        _state.update { it.copy(pendingCommand = true) }
        scheduleWidgetUpdate()
        try {
            val wasConnected = client.isConnected
            if (!wasConnected) {
                val res = client.connect(_state.value.macAddress)
                if (res.isFailure) {
                    handlePhysicalDisconnect()
                    return false
                }
                _state.update { it.copy(connectionStatus = ConnectionStatus.CONNECTED, statusMessage = "Connected") }
            }

            var ok = block()
            if (!ok && isTargetAclConnected()) {
                client.disconnect()
                if (client.connect(_state.value.macAddress).isSuccess) {
                    ok = block()
                }
            }

            if (fromWidget && !isAppForeground) {
                client.getBattery()?.let { (l, r, c) -> applyBatteryUpdate(l, r, c.first, c.second) }
                client.disconnect()
            }
            return ok
        } finally {
            userPriorityCounter.decrementAndGet()
            _state.update { it.copy(pendingCommand = false) }
        }
    }

    suspend fun setNoiseMode(mode: NoiseMode, fromWidget: Boolean = false): Boolean {
        val prev = _state.value.noiseMode
        _state.update { it.copy(noiseMode = mode) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setNoiseMode(mode) }
        if (!ok) _state.update { it.copy(noiseMode = prev) } else persistState(_state.value)
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun cycleNoiseMode(fromWidget: Boolean = false): NoiseMode {
        val order = NoiseMode.primaryModes
        val curIdx = order.indexOf(_state.value.noiseMode)
        val next = order[(curIdx + 1) % order.size]
        val ok = setNoiseMode(next, fromWidget = fromWidget)
        return if (ok) next else _state.value.noiseMode
    }

    suspend fun setEqPreset(preset: EqPreset, fromWidget: Boolean = false): Boolean {
        val prevPreset = _state.value.eqPreset
        val prevCustom = _state.value.isCustomEqActive
        _state.update { it.copy(eqPreset = preset, isCustomEqActive = false) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setEqPreset(preset) }
        if (!ok) _state.update { it.copy(eqPreset = prevPreset, isCustomEqActive = prevCustom) }
        else persistState(_state.value)
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun cycleEqPreset(fromWidget: Boolean = false): EqPreset {
        val all = EqPreset.entries
        val curIdx = all.indexOf(_state.value.eqPreset)
        val next = all[(curIdx + 1) % all.size]
        val ok = setEqPreset(next, fromWidget = fromWidget)
        return if (ok) next else _state.value.eqPreset
    }

    fun updateCustomEqBandOptimistic(bandIndex: Int, newDb: Int) {
        if (!_state.value.isConnected) return
        _state.update { cur ->
            val updatedBands = cur.customEq.bands.mapIndexed { idx, b ->
                if (idx == bandIndex) b.copy(dbValue = newDb.coerceIn(cur.customEq.minDb, cur.customEq.maxDb)) else b
            }
            cur.copy(
                customEq = cur.customEq.copy(bands = updatedBands, isSelected = true),
                isCustomEqActive = true
            )
        }
        persistState(_state.value)
        eqDebounceJob?.cancel()
        eqDebounceJob = scope.launch {
            delay(180)
            val custom = _state.value.customEq
            executeUserCommand(false) {
                client.setCustomEq(custom) && client.setEqId(custom.eqId)
            }
        }
    }

    suspend fun applyCustomEqNow(custom: CustomEqState): Boolean {
        _state.update { it.copy(customEq = custom.copy(isSelected = true), isCustomEqActive = true) }
        persistState(_state.value)
        return executeUserCommand(false) {
            client.setCustomEq(custom) && client.setEqId(custom.eqId)
        }
    }

    fun updateBassLevelOptimistic(level: Int) {
        if (!_state.value.isConnected) return
        _state.update { cur ->
            val clamped = level.coerceIn(cur.bassEngine.min, cur.bassEngine.max)
            cur.copy(bassEngine = cur.bassEngine.copy(current = clamped))
        }
        bassDebounceJob?.cancel()
        bassDebounceJob = scope.launch {
            delay(160)
            val bass = _state.value.bassEngine
            executeUserCommand(false) { client.setBassEngine(bass) }
        }
    }

    suspend fun setGameMode(enabled: Boolean, fromWidget: Boolean = false): Boolean {
        val prev = _state.value.gameMode
        _state.update { it.copy(gameMode = enabled) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setSwitchFeature(T300Constants.FEATURE_GAME_MODE, enabled) }
        if (!ok) _state.update { it.copy(gameMode = prev) } else persistState(_state.value)
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun setSpatialAudio(enabled: Boolean, fromWidget: Boolean = false): Boolean {
        val prev = _state.value.spatialAudio
        _state.update { it.copy(spatialAudio = enabled) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setSpatialAudio(enabled) }
        if (!ok) _state.update { it.copy(spatialAudio = prev) } else persistState(_state.value)
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun setVolumeBoost(enabled: Boolean, fromWidget: Boolean = false): Boolean {
        val prev = _state.value.volumeBoost
        _state.update { it.copy(volumeBoost = enabled) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setVolumeBoost(enabled) }
        if (!ok) _state.update { it.copy(volumeBoost = prev) } else persistState(_state.value)
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun setFindEarbuds(ring: Boolean, fromWidget: Boolean = false): Boolean {
        val prev = _state.value.isFindingEarbuds
        _state.update { it.copy(isFindingEarbuds = ring) }
        scheduleWidgetUpdate()
        val ok = executeUserCommand(fromWidget) { client.setFindMode(ring) }
        if (!ok) _state.update { it.copy(isFindingEarbuds = prev) }
        scheduleWidgetUpdate()
        return ok
    }

    suspend fun updateKeyMapping(updated: KeyFunctionMapping): Boolean {
        val prevList = _state.value.keyMappings
        val currentList = prevList.toMutableList()
        val idx = currentList.indexOfFirst {
            it.side == updated.side && it.button == updated.button && it.action == updated.action
        }
        if (idx >= 0) currentList[idx] = updated else currentList.add(updated)
        _state.update { it.copy(keyMappings = currentList) }
        val ok = executeUserCommand(false) { client.setKeyFunctions(listOf(updated)) }
        if (!ok) _state.update { it.copy(keyMappings = prevList) }
        return ok
    }

    fun scheduleWidgetUpdate() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = scope.launch {
            delay(50)
            T300WidgetUpdater.updateAll(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching {
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, T300AncTileService::class.java)
                    )
                }
            }
        }
    }
}
