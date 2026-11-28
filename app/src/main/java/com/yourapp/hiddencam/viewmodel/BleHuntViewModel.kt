package com.yourapp.hiddencam.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import com.yourapp.hiddencam.data.ScanSettingsRepository
import com.yourapp.hiddencam.scan.BleHit
import com.yourapp.hiddencam.scan.BleScanner
import com.yourapp.hiddencam.scan.RssiSmoother
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val cameraKeywordPatterns = listOf(
    "camera", "ipcam", "dvr", "nvr", "ezviz", "hikvision", "dahua", "reolink", "tapo", "yi",
).map { Regex("\\b${Regex.escape(it)}\\b", RegexOption.IGNORE_CASE) }

data class BleDeviceUi(
    val address: String,
    val name: String,
    val rssi: Int,
    val smoothedRssi: Double,
    val heat: Float,
    val manufacturerId: Int?,
    val peakRssi: Double = smoothedRssi,
    val flagged: Boolean = false,
    val mayChangeAddress: Boolean = true,
    val lastSeenAt: Long = System.currentTimeMillis(),
    val stale: Boolean = false,
)

data class BleUiState(
    val devices: List<BleDeviceUi> = emptyList(),
    val message: String? = null,
)

class BleHuntViewModel(context: Context? = null) : ViewModel() {
    private val smoother = RssiSmoother()
    private val latest = linkedMapOf<String, BleDeviceUi>()
    private val peaks = mutableMapOf<String, Double>()
    private val lastPublishedAt = mutableMapOf<String, Long>()
    private var scanJob: Job? = null
    private val _uiState = MutableStateFlow(BleUiState())
    val uiState: StateFlow<BleUiState> = _uiState.asStateFlow()

    init {
        context?.let { appContext ->
            viewModelScope.launch {
                ScanSettingsRepository.observe(appContext).collectLatest {
                    smoother.alpha = it.huntSmoothingAlpha
                }
            }
        }
    }

    fun startScan(scanner: BleScanner) {
        if (scanJob?.isActive == true) return
        ScanSession.clearSources("ble-")
        latest.clear()
        peaks.clear()
        lastPublishedAt.clear()
        smoother.clear()
        _uiState.value = BleUiState(message = "Scanning nearby BLE adverts.")
        scanJob = viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            val staleRefresh = launch {
                while (isActive) {
                    delay(1_000)
                    refreshStaleDevices()
                }
            }
            try {
                scanner.scan().collectLatest(::updateHit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    message = error.message ?: "Bluetooth scan failed.",
                )
            } finally {
                ScanSession.setBleChecked((System.currentTimeMillis() - startedAt) / 1_000)
                staleRefresh.cancel()
                if (scanJob === currentCoroutineContext()[Job]) scanJob = null
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
    }

    override fun onCleared() {
        stopScan()
        super.onCleared()
    }

    private fun updateHit(hit: BleHit) {
        val filtered = smoother.filterAndSmooth(hit.address, hit.rssi)
        val name = hit.name?.takeIf { it.isNotBlank() } ?: "Unnamed BLE device"
        val keywordMatch = cameraKeywordPatterns.any { it.containsMatchIn(name) }
        val heat = ((filtered.second + 100.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
        val peak = maxOf(peaks[hit.address] ?: filtered.second, filtered.second)
        peaks[hit.address] = peak
        latest[hit.address] = BleDeviceUi(
            address = hit.address,
            name = name,
            rssi = filtered.first,
            smoothedRssi = filtered.second,
            heat = heat,
            manufacturerId = hit.manufacturerId,
            peakRssi = peak,
            flagged = keywordMatch,
            lastSeenAt = System.currentTimeMillis(),
        )
        if (keywordMatch) publishFinding(name, hit.manufacturerId, filtered.first)
        publishDevices()
    }

    private fun publishFinding(name: String, manufacturerId: Int?, rssi: Int) {
        val now = System.currentTimeMillis()
        val key = "${name.lowercase()}|$manufacturerId"
        if (now - (lastPublishedAt[key] ?: 0L) < 1_000L) return
        lastPublishedAt[key] = now
        val source = "ble-${key.hashCode()}"
        ScanSession.publish(
            source,
            listOf(
                Finding(
                    id = source,
                    type = SignalType.BLE,
                    title = "Camera-like BLE device",
                    detail = "Advertised name \"$name\" matched a whole-word camera-related keyword.",
                    weight = 10,
                    rssi = rssi,
                    strong = false,
                    baselineKey = "ble:$name|${manufacturerId?.toString().orEmpty()}",
                ),
            ),
        )
    }

    private fun refreshStaleDevices() {
        val now = System.currentTimeMillis()
        latest.replaceAll { _, device ->
            val stale = now - device.lastSeenAt >= STALE_AFTER_MS
            device.copy(heat = if (stale) 0f else device.heat, stale = stale)
        }
        publishDevices()
    }

    private fun publishDevices() {
        _uiState.value = _uiState.value.copy(
            devices = latest.values.sortedByDescending { it.heat },
        )
    }

    private companion object {
        const val STALE_AFTER_MS = 10_000L
    }
}
