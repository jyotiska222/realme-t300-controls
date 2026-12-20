package com.jyotiska.t300control.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jyotiska.t300control.T300Application
import com.jyotiska.t300control.protocol.AppThemeMode
import com.jyotiska.t300control.protocol.BondedBtDevice
import com.jyotiska.t300control.protocol.CustomEqState
import com.jyotiska.t300control.protocol.EqPreset
import com.jyotiska.t300control.protocol.KeyFunctionMapping
import com.jyotiska.t300control.protocol.NoiseMode
import com.jyotiska.t300control.protocol.T300State
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class T300ViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as T300Application).repository

    val state: StateFlow<T300State> = repo.state

    private val _bondedDevices = MutableStateFlow<List<BondedBtDevice>>(emptyList())
    val bondedDevices: StateFlow<List<BondedBtDevice>> = _bondedDevices.asStateFlow()

    private val _heroPlayId = MutableStateFlow(0)
    val heroPlayId: StateFlow<Int> = _heroPlayId.asStateFlow()

    private val _heroCompletedPlayId = MutableStateFlow(0)
    val heroCompletedPlayId: StateFlow<Int> = _heroCompletedPlayId.asStateFlow()

    private var foregroundSyncJob: Job? = null
    private var refreshJob: Job? = null

    fun onForegroundChanged(isForeground: Boolean) {
        repo.isAppForeground = isForeground
        if (isForeground) {
            _heroPlayId.value += 1
            refreshBondedDevices()
            refresh()
            startForegroundSync()
        } else {
            foregroundSyncJob?.cancel()
            foregroundSyncJob = null
            // Persistence is debounced in the repository; make sure nothing is lost when we leave.
            repo.flushPersist()
        }
    }

    fun markHeroAnimationCompleted(playId: Int) {
        if (playId > _heroCompletedPlayId.value) {
            _heroCompletedPlayId.value = playId
        }
    }

    private fun startForegroundSync() {
        foregroundSyncJob?.cancel()
        foregroundSyncJob = viewModelScope.launch {
            while (isActive) {
                delay(12_000L)
                // Skip the tick if a user-triggered refresh is still running instead of queueing another.
                if (refreshJob?.isActive != true &&
                    repo.hasBluetoothPermission() && repo.isBluetoothEnabled()
                ) {
                    repo.connectAndRefresh(disconnectAfter = false)
                }
            }
        }
    }

    fun refreshBondedDevices() {
        _bondedDevices.value = repo.getBondedDevices()
    }

    fun refresh() {
        // Spamming the refresh button used to queue one full telemetry round-trip per tap.
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            repo.connectAndRefresh(disconnectAfter = false)
        }
    }

    fun selectDevice(device: BondedBtDevice) {
        repo.selectDevice(device)
    }

    fun setNoiseMode(mode: NoiseMode) {
        viewModelScope.launch { repo.setNoiseMode(mode) }
    }

    fun setEqPreset(preset: EqPreset) {
        viewModelScope.launch { repo.setEqPreset(preset) }
    }

    fun updateCustomEqBand(index: Int, db: Int) {
        repo.updateCustomEqBandOptimistic(index, db)
    }

    fun applyCustomEq(custom: CustomEqState) {
        viewModelScope.launch { repo.applyCustomEqNow(custom) }
    }

    fun updateBassLevel(level: Int) {
        repo.updateBassLevelOptimistic(level)
    }

    fun setGameMode(enabled: Boolean) {
        viewModelScope.launch { repo.setGameMode(enabled) }
    }

    fun setSpatialAudio(enabled: Boolean) {
        viewModelScope.launch { repo.setSpatialAudio(enabled) }
    }

    fun setVolumeBoost(enabled: Boolean) {
        viewModelScope.launch { repo.setVolumeBoost(enabled) }
    }

    fun setFindEarbuds(ring: Boolean) {
        viewModelScope.launch { repo.setFindEarbuds(ring) }
    }

    fun updateKeyMapping(mapping: KeyFunctionMapping) {
        viewModelScope.launch { repo.updateKeyMapping(mapping) }
    }

    fun calibrateCaseBattery(level: Int) {
        repo.calibrateCaseBattery(level)
    }

    fun setUseDynamicColors(enabled: Boolean) {
        repo.setUseDynamicColors(enabled)
    }

    fun setThemeMode(mode: AppThemeMode) {
        repo.setThemeMode(mode)
    }
}
