package com.jyotiska.t300control.protocol

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "T300Protocol"

class T300ProtocolClient(
    private val context: Context,
    private val onPushPacket: ((TlPacket) -> Unit)? = null,
    private val onDisconnected: ((String) -> Unit)? = null
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val ioMutex = Mutex()
    private val connectMutex = Mutex()
    private val seqCounter = AtomicInteger(1)
    private val pendingResponses = ConcurrentHashMap<Int, CompletableDeferred<TlPacket>>()

    @Volatile
    private var socket: BluetoothSocket? = null
    private var readerJob: Job? = null

    @Volatile
    private var preferDirectChannel = false

    val isConnected: Boolean
        get() = socket?.isConnected == true

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private fun nextSeq(): Int {
        return seqCounter.getAndUpdate { cur ->
            val n = (cur + 1) and 0xFF
            if (n == 0) 1 else n
        } and 0xFF
    }

    @SuppressLint("MissingPermission")
    fun getBondedDevices(): List<BondedBtDevice> {
        val adapter = bluetoothAdapter ?: return emptyList()
        return try {
            adapter.bondedDevices
                .orEmpty()
                .map { dev ->
                    val name = dev.name ?: dev.address
                    val likely = name.contains("realme", ignoreCase = true) ||
                        name.contains("t300", ignoreCase = true) ||
                        name.contains("buds", ignoreCase = true) ||
                        dev.address.equals(T300Constants.DEFAULT_MAC, ignoreCase = true)
                    BondedBtDevice(name = name, mac = dev.address, isLikelyT300 = likely)
                }
                .sortedWith(compareByDescending<BondedBtDevice> { it.isLikelyT300 }.thenBy { it.name })
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun findTargetDevice(preferredMac: String?): BluetoothDevice? {
        val adapter = bluetoothAdapter ?: return null
        val bonded = try {
            adapter.bondedDevices.orEmpty()
        } catch (_: SecurityException) {
            return null
        }

        if (!preferredMac.isNullOrBlank()) {
            bonded.firstOrNull { it.address.equals(preferredMac, ignoreCase = true) }?.let { return it }
        }

        bonded.firstOrNull {
            val n = it.name.orEmpty()
            n.contains("t300", ignoreCase = true) || n.contains("realme buds", ignoreCase = true)
        }?.let { return it }

        bonded.firstOrNull {
            it.address.equals(T300Constants.DEFAULT_MAC, ignoreCase = true)
        }?.let { return it }

        return if (!preferredMac.isNullOrBlank() && BluetoothAdapter.checkBluetoothAddress(preferredMac)) {
            adapter.getRemoteDevice(preferredMac)
        } else null
    }

    @SuppressLint("MissingPermission")
    fun isDeviceAclConnected(device: BluetoothDevice): Boolean {
        val byMethod = try {
            val method = device.javaClass.getMethod("isConnected")
            (method.invoke(device) as? Boolean) ?: false
        } catch (_: Exception) {
            false
        }
        if (byMethod) return true

        val adapter = bluetoothAdapter ?: return false
        return try {
            val a2dp = adapter.getProfileConnectionState(BluetoothProfile.A2DP)
            val hfp = adapter.getProfileConnectionState(BluetoothProfile.HEADSET)
            (a2dp == BluetoothProfile.STATE_CONNECTED || hfp == BluetoothProfile.STATE_CONNECTED) &&
                device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(macAddress: String?, forceWhenAclUnknown: Boolean = false): Result<String> = connectMutex.withLock {
        withContext(Dispatchers.IO) {
            val adapter = bluetoothAdapter
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth not supported"))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth is turned off"))
            }

            val device = findTargetDevice(macAddress)
                ?: return@withContext Result.failure(IllegalStateException("Pair Realme Buds T300 in Bluetooth settings first"))

            if (!forceWhenAclUnknown && !isDeviceAclConnected(device)) {
                disconnectInternal(notify = false, reason = "Earbuds not connected")
                return@withContext Result.failure(IllegalStateException("Earbuds are not connected via Bluetooth"))
            }

            if (isConnected && socket?.remoteDevice?.address.equals(device.address, ignoreCase = true)) {
                return@withContext Result.success(device.address)
            }

            disconnectInternal(notify = false, reason = "Reconnecting")

            try {
                adapter.cancelDiscovery()
            } catch (_: SecurityException) {
            }

            val sdpAttempt: Pair<Boolean, () -> BluetoothSocket?> = true to {
                device.createRfcommSocketToServiceRecord(T300Constants.CUSTOM_SPP_UUID)
            }
            val directAttempt: Pair<Boolean, () -> BluetoothSocket?> = false to {
                @Suppress("DiscouragedPrivateApi")
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, T300Constants.DEFAULT_RFCOMM_CHANNEL) as BluetoothSocket
            }
            val insecureSdpAttempt: Pair<Boolean, () -> BluetoothSocket?> = true to {
                device.createInsecureRfcommSocketToServiceRecord(T300Constants.CUSTOM_SPP_UUID)
            }

            val orderedAttempts = if (preferDirectChannel) {
                listOf(directAttempt, sdpAttempt, insecureSdpAttempt)
            } else {
                listOf(sdpAttempt, directAttempt, insecureSdpAttempt)
            }

            var connectedSocket: BluetoothSocket? = null
            var lastError: Throwable? = null

            for ((isSdp, factory) in orderedAttempts) {
                var candidate: BluetoothSocket? = null
                try {
                    val startMs = System.currentTimeMillis()
                    candidate = factory()
                    candidate?.connect()
                    if (candidate?.isConnected == true) {
                        connectedSocket = candidate
                        preferDirectChannel = !isSdp
                        Log.d(TAG, "RFCOMM connected in ${System.currentTimeMillis() - startMs}ms (direct=${!isSdp})")
                        break
                    }
                } catch (e: Throwable) {
                    lastError = e
                    Log.w(TAG, "RFCOMM attempt failed: ${e.message}")
                    try {
                        candidate?.close()
                    } catch (_: IOException) {
                    }
                }
            }

            val finalSocket = connectedSocket
                ?: return@withContext Result.failure(
                    lastError ?: IOException("Could not open control channel to ${device.name ?: device.address}")
                )

            socket = finalSocket
            startReaderLoop(finalSocket)
            delay(35)
            Result.success(device.address)
        }
    }

    private fun startReaderLoop(activeSocket: BluetoothSocket) {
        readerJob?.cancel()
        readerJob = scope.launch {
            try {
                val input = activeSocket.inputStream
                while (isActive && activeSocket.isConnected) {
                    val inner = OppoV1Framing.readFrame(input) ?: break
                    if (inner.isEmpty()) continue
                    val packet = TlPacket.decode(inner) ?: continue
                    val deferred = pendingResponses.remove(packet.baseCmdId)
                    if (deferred != null && !deferred.isCompleted) {
                        deferred.complete(packet)
                    } else {
                        onPushPacket?.invoke(packet)
                    }
                }
            } catch (e: Throwable) {
                if (socket === activeSocket) {
                    disconnectInternal(notify = true, reason = "Earbuds disconnected")
                }
            } finally {
                if (socket === activeSocket && isActive) {
                    disconnectInternal(notify = true, reason = "Earbuds disconnected")
                }
            }
        }
    }

    fun disconnect() {
        disconnectInternal(notify = false, reason = "Disconnected")
    }

    private fun disconnectInternal(notify: Boolean, reason: String) {
        val cur = socket
        socket = null
        readerJob?.cancel()
        readerJob = null
        pendingResponses.values.forEach { it.cancel() }
        pendingResponses.clear()
        try {
            cur?.close()
        } catch (_: IOException) {
        }
        if (notify) {
            onDisconnected?.invoke(reason)
        }
    }

    suspend fun sendCommand(
        cmdId: Int,
        payload: ByteArray = ByteArray(0),
        timeoutMs: Long = 900L,
        expectResponse: Boolean = true
    ): TlPacket? = ioMutex.withLock {
        withContext(Dispatchers.IO) {
            val activeSocket = socket ?: return@withContext null
            if (!activeSocket.isConnected) return@withContext null

            val pkt = TlPacket(cmdId, nextSeq(), payload)
            val frame = OppoV1Framing.wrapFrame(pkt.encode())
            val baseId = cmdId and 0x7FFF

            val deferred = if (expectResponse) {
                CompletableDeferred<TlPacket>().also { pendingResponses[baseId] = it }
            } else null

            try {
                val out = activeSocket.outputStream
                out.write(frame)
                out.flush()
            } catch (e: IOException) {
                pendingResponses.remove(baseId)
                disconnectInternal(notify = true, reason = "Control socket closed")
                return@withContext null
            }

            if (deferred == null) return@withContext null

            val result = withTimeoutOrNull(timeoutMs) {
                deferred.await()
            }
            if (result == null) {
                pendingResponses.remove(baseId)
            }
            result
        }
    }

    // ========================================================================
    // High-level Protocol Queries & Setters
    // ========================================================================

    suspend fun registerNotifications() {
        for (ev in intArrayOf(1, 2, 3)) {
            sendCommand(T300Constants.CMD_REG_NOTIFICATION, byteArrayOf(ev.toByte()), expectResponse = false)
            delay(20)
        }
    }

    suspend fun getBattery(): Triple<BatteryReading, BatteryReading, Pair<Int, Boolean>>? {
        val resp = sendCommand(T300Constants.CMD_GET_BATTERY, timeoutMs = 800L) ?: return null
        return parseBatteryPayload(resp.payload)
    }

    fun parseBatteryPayload(payload: ByteArray): Triple<BatteryReading, BatteryReading, Pair<Int, Boolean>>? {
        if (payload.size < 2 || payload[0].toInt() != 0) return null
        val count = payload[1].toInt() and 0xFF
        var left = BatteryReading()
        var right = BatteryReading()
        var caseLevel = 0
        var caseCharging = false

        var idx = 2
        repeat(count) {
            if (idx + 2 > payload.size) return@repeat
            val devType = payload[idx].toInt() and 0xFF
            val rawVal = payload[idx + 1].toInt() and 0xFF
            val level = rawVal and 0x7F
            val charging = (rawVal and 0x80) != 0
            when (devType) {
                1 -> left = BatteryReading(level, charging)
                2 -> right = BatteryReading(level, charging)
                3 -> {
                    caseLevel = level
                    caseCharging = charging
                }
            }
            idx += 2
        }
        return Triple(left, right, Pair(caseLevel, caseCharging))
    }

    suspend fun getFirmwareVersion(): FirmwareInfo? {
        val resp = sendCommand(T300Constants.CMD_GET_FW_VER, timeoutMs = 700L) ?: return null
        val payload = resp.payload
        if (payload.size < 3 || payload[0].toInt() != 0) return null
        val rawStr = String(payload, 2, payload.size - 2, Charsets.UTF_8).trim('\u0000', ' ')
        val parts = rawStr.split(",")
        return FirmwareInfo(
            leftVersion = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "--",
            rightVersion = parts.getOrNull(5)?.takeIf { it.isNotBlank() } ?: "--",
            caseVersion = parts.getOrNull(8)?.takeIf { it.isNotBlank() } ?: "--",
            raw = rawStr
        )
    }

    suspend fun getMtu(): Int? {
        val resp = sendCommand(T300Constants.CMD_GET_MTU, timeoutMs = 450L) ?: return null
        val p = resp.payload
        if (p.size < 3 || p[0].toInt() != 0) return null
        return ByteBuffer.wrap(p, 1, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    }

    suspend fun getProtocolVersion(): String? {
        val resp = sendCommand(T300Constants.CMD_GET_PROTO_VER, timeoutMs = 450L) ?: return null
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return null
        return String(p, 1, p.size - 1, Charsets.UTF_8).trim('\u0000', ' ')
            .ifBlank { p.drop(1).joinToString(".") { (it.toInt() and 0xFF).toString() } }
    }

    suspend fun getCapabilitiesHex(): String? {
        val resp = sendCommand(T300Constants.CMD_GET_CAPABILITIES, timeoutMs = 450L) ?: return null
        return resp.payload.joinToString(" ") { "%02X".format(it) }
    }

    suspend fun getNoiseMode(): NoiseMode? {
        val resp = sendCommand(T300Constants.CMD_GET_NOISE_LEVEL, byteArrayOf(0x01, 0x01), timeoutMs = 700L) ?: return null
        val p = resp.payload
        if (p.size < 4 || p[0].toInt() != 0) return null
        return NoiseMode.fromWire(p[3].toInt() and 0xFF)
    }

    suspend fun setNoiseMode(mode: NoiseMode): Boolean {
        val resp = sendCommand(
            T300Constants.CMD_SET_NOISE_MODE,
            byteArrayOf(0x01, 0x01, mode.wireCode.toByte()),
            timeoutMs = 900L
        )
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getSwitchStatusSingle(featureId: Int): Boolean? {
        val resp = sendCommand(
            T300Constants.CMD_GET_SWITCH_STATUS,
            byteArrayOf(0x01, featureId.toByte()),
            timeoutMs = 550L
        ) ?: return null
        val p = resp.payload
        if (p.size < 4 || p[0].toInt() != 0) return null
        return (p[3].toInt() and 0xFF) == 1
    }

    suspend fun getSwitchStatuses(featureIds: IntArray): Map<Int, Boolean> {
        val req = ByteArray(1 + featureIds.size)
        req[0] = featureIds.size.toByte()
        featureIds.forEachIndexed { idx, id -> req[idx + 1] = id.toByte() }
        val resp = sendCommand(T300Constants.CMD_GET_SWITCH_STATUS, req, timeoutMs = 650L) ?: return emptyMap()
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return emptyMap()
        val count = p[1].toInt() and 0xFF
        val result = mutableMapOf<Int, Boolean>()
        var idx = 2
        repeat(count) {
            if (idx + 2 > p.size) return@repeat
            val fid = p[idx].toInt() and 0xFF
            val enabled = (p[idx + 1].toInt() and 0xFF) == 1
            result[fid] = enabled
            idx += 2
        }
        return result
    }

    suspend fun setSwitchFeature(featureId: Int, enabled: Boolean): Boolean {
        val resp = sendCommand(
            T300Constants.CMD_SET_SWITCH_FEATURE,
            byteArrayOf(featureId.toByte(), if (enabled) 0x01 else 0x00),
            timeoutMs = 900L
        )
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getEqStatus(): Int? {
        val resp = sendCommand(T300Constants.CMD_GET_EQ_STATUS, timeoutMs = 700L) ?: return null
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return null
        return p[1].toInt() and 0xFF
    }

    suspend fun setEqPreset(preset: EqPreset): Boolean {
        val resp = sendCommand(T300Constants.CMD_SET_EQ_STATUS, byteArrayOf(preset.wireId.toByte()), timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun setEqId(eqId: Int): Boolean {
        val resp = sendCommand(T300Constants.CMD_SET_EQ_STATUS, byteArrayOf(eqId.toByte()), timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getCustomEqList(): List<CustomEqState> {
        val resp = sendCommand(T300Constants.CMD_GET_CUSTOM_EQ, timeoutMs = 450L) ?: return emptyList()
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return emptyList()
        val eqCount = p[1].toInt() and 0xFF
        if (eqCount <= 0) return emptyList()

        val list = mutableListOf<CustomEqState>()
        var offset = 2
        try {
            repeat(eqCount) {
                if (offset + 5 > p.size) return list
                val isSelected = (p[offset++].toInt() and 0xFF) != 0
                val minVal = p[offset++].toInt()
                val maxVal = p[offset++].toInt()
                val eqId = p[offset++].toInt() and 0xFF
                val nameLen = p[offset++].toInt() and 0xFF
                if (offset + nameLen >= p.size) return list
                val name = if (nameLen > 0) String(p, offset, nameLen, Charsets.UTF_8) else "Custom"
                offset += nameLen
                val bandCount = p[offset++].toInt() and 0xFF
                val bands = mutableListOf<CustomEqBand>()
                repeat(bandCount) {
                    if (offset + 3 > p.size) return list
                    val freq = ((p[offset].toInt() and 0xFF)) or ((p[offset + 1].toInt() and 0xFF) shl 8)
                    offset += 2
                    val db = p[offset++].toInt()
                    bands.add(CustomEqBand(freq, db))
                }
                list.add(
                    CustomEqState(
                        eqId = eqId,
                        name = name,
                        minDb = minVal,
                        maxDb = maxVal,
                        isSelected = isSelected,
                        supported = true,
                        bands = bands
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    suspend fun setCustomEq(state: CustomEqState): Boolean {
        val nameBytes = state.name.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(1)
        out.write(state.minDb and 0xFF)
        out.write(state.maxDb and 0xFF)
        out.write(state.eqId and 0xFF)
        out.write(nameBytes.size and 0xFF)
        out.write(nameBytes)
        out.write(state.bands.size and 0xFF)
        for (band in state.bands) {
            out.write(band.frequencyHz and 0xFF)
            out.write((band.frequencyHz ushr 8) and 0xFF)
            out.write(band.dbValue and 0xFF)
        }
        val resp = sendCommand(T300Constants.CMD_SET_EQ_INFO, out.toByteArray(), timeoutMs = 1000L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getBassEngine(): BassEngineState? {
        val resp = sendCommand(T300Constants.CMD_GET_BASS_ENGINE, timeoutMs = 450L) ?: return null
        val p = resp.payload
        if (p.size < 4 || p[0].toInt() != 0) return null
        val min = p[1].toInt()
        val max = p[2].toInt()
        val cur = p[3].toInt()
        val type = if (p.size >= 5) p[4].toInt() else -1
        return BassEngineState(min = min, max = max, current = cur, type = type, supported = true)
    }

    suspend fun setBassEngine(state: BassEngineState): Boolean {
        val payload = if (state.type > 0) {
            byteArrayOf(state.min.toByte(), state.max.toByte(), state.current.toByte(), state.type.toByte())
        } else {
            byteArrayOf(state.min.toByte(), state.max.toByte(), state.current.toByte())
        }
        val resp = sendCommand(T300Constants.CMD_SET_BASS_ENGINE, payload, timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getVolumeBoost(): Boolean? {
        val resp = sendCommand(T300Constants.CMD_GET_VOLUME, timeoutMs = 450L) ?: return null
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return null
        return (p[1].toInt() and 0xFF) == 1
    }

    suspend fun setVolumeBoost(enabled: Boolean): Boolean {
        val resp = sendCommand(
            T300Constants.CMD_SET_VOLUME_BOOST,
            byteArrayOf(if (enabled) 0x01 else 0x00),
            timeoutMs = 900L
        )
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun setSpatialAudio(enabled: Boolean): Boolean {
        val okSwitch = setSwitchFeature(T300Constants.FEATURE_SPATIAL_3D, enabled)
        if (okSwitch) return true
        val resp = sendCommand(
            T300Constants.CMD_SET_SPATIAL_AUDIO,
            byteArrayOf(if (enabled) 0x01 else 0x00),
            timeoutMs = 900L
        )
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun setFindMode(ring: Boolean): Boolean {
        val resp = sendCommand(
            T300Constants.CMD_SET_FIND_MODE,
            byteArrayOf(if (ring) 0x01 else 0x00),
            timeoutMs = 900L
        )
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getAutoPowerOff(): Int? {
        val resp = sendCommand(T300Constants.CMD_GET_AUTO_POWEROFF, timeoutMs = 450L) ?: return null
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return null
        return p[1].toInt() and 0xFF
    }

    suspend fun setAutoPowerOff(minutes: Int): Boolean {
        val resp = sendCommand(T300Constants.CMD_SET_AUTO_POWEROFF_TIME, byteArrayOf(minutes.toByte()), timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun setAncCycleMask(mask: Int): Boolean {
        val resp = sendCommand(T300Constants.CMD_SET_ANC_CYCLE, byteArrayOf(0x03, 0x01, mask.toByte()), timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }

    suspend fun getKeyFunctions(): List<KeyFunctionMapping> {
        val resp = sendCommand(T300Constants.CMD_GET_KEY_FUNCTIONS, timeoutMs = 600L) ?: return emptyList()
        val p = resp.payload
        if (p.size < 2 || p[0].toInt() != 0) return emptyList()
        val count = p[1].toInt() and 0xFF
        if (count <= 0 || p.size < 2 + count * 4) return emptyList()
        val list = mutableListOf<KeyFunctionMapping>()
        var idx = 2
        repeat(count) {
            val sideCode = p[idx].toInt() and 0xFF
            val button = p[idx + 1].toInt() and 0xFF
            val actionCode = p[idx + 2].toInt() and 0xFF
            val funcCode = p[idx + 3].toInt() and 0xFF
            list.add(
                KeyFunctionMapping(
                    side = EarbudSide.fromWire(sideCode),
                    button = button,
                    action = GestureAction.fromWire(actionCode),
                    function = TouchFunction.fromWire(funcCode),
                    rawFunctionCode = funcCode
                )
            )
            idx += 4
        }
        return list
    }

    suspend fun setKeyFunctions(mappings: List<KeyFunctionMapping>): Boolean {
        if (mappings.isEmpty()) return false
        val payload = ByteArray(1 + mappings.size * 4)
        payload[0] = (mappings.size and 0xFF).toByte()
        var idx = 1
        for (m in mappings) {
            payload[idx++] = m.side.wireCode.toByte()
            payload[idx++] = m.button.toByte()
            payload[idx++] = m.action.wireCode.toByte()
            payload[idx++] = m.function.wireCode.toByte()
        }
        val resp = sendCommand(T300Constants.CMD_SET_KEY_FUNCTION, payload, timeoutMs = 900L)
        return resp?.payload?.firstOrNull()?.toInt() == 0
    }
}
