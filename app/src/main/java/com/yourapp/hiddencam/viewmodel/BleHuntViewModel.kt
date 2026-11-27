package com.yourapp.hiddencam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourapp.hiddencam.scan.BleHit
import com.yourapp.hiddencam.scan.BleScanner
import com.yourapp.hiddencam.scan.RssiSmoother
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.coroutines.coroutineContext

private val cameraKeywords = listOf(
    "camera",
    "ipcam",
    "dvr",
    "nvr",
    "ezviz",
    "hikvision",
    "dahua",
    "reolink",
    "tapo",
    "yi",
)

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
)

data class BleUiState(
    val devices: List<BleDeviceUi> = emptyList(),
    val message: String? = null,
)

class BleHuntViewModel : ViewModel() {
    private val smoother = RssiSmoother()
    private val latest = linkedMapOf<String, BleDeviceUi>()
    private val peaks = mutableMapOf<String, Double>()
    private var scanJob: Job? = null

    private val _uiState = MutableStateFlow(BleUiState())
    val uiState: StateFlow<BleUiState> = _uiState.asStateFlow()

    fun startScan(scanner: BleScanner) {
        if (scanJob != null) return
        ScanSession.clearSources("ble-")
        latest.clear()
        peaks.clear()
        smoother.clear()
        _uiState.value = BleUiState()
        scanJob = viewModelScope.launch {
            var scanRanLongEnough = false
            val scanTimer = launch {
                delay(1_000)
                scanRanLongEnough = true
            }
            try {
                scanner.scan().collectLatest { hit -> updateHit(hit) }
                ScanSession.setBleChecked()
            } catch (cancelled: CancellationException) {
                if (scanRanLongEnough) ScanSession.setBleChecked()
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    message = error.message ?: "Bluetooth scan failed.",
                )
            } finally {
                scanTimer.cancel()
                if (scanJob === coroutineContext[Job]) scanJob = null
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
    }

    override fun onCleared() {
        stopScan()
        super.onCleared()
    }

    private fun updateHit(hit: BleHit) {
        val filtered = smoother.filterAndSmooth(hit.address, hit.rssi)
        val name = hit.name?.takeIf { it.isNotBlank() } ?: "Unnamed BLE device"
        val keywordMatch = cameraKeywords.any { keyword ->
            Regex("\\b${Regex.escape(keyword)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(name)
        }
        val heat = ((filtered.second + 100.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
        val peak = maxOf(peaks[hit.address] ?: filtered.second, filtered.second)
        peaks[hit.address] = peak
        val next = BleDeviceUi(
            address = hit.address,
            name = name,
            rssi = filtered.first,
            smoothedRssi = filtered.second,
            heat = heat,
            manufacturerId = hit.manufacturerId,
            peakRssi = peak,
            flagged = keywordMatch,
            mayChangeAddress = true,
        )
        latest[hit.address] = next
        if (keywordMatch) {
            ScanSession.publish(
                "ble-${hit.address}",
                listOf(
                    Finding(
                        id = "ble-${hit.address}",
                        type = SignalType.BLE,
                        title = "Camera-like BLE device",
                        detail = "Advertised name \"$name\" matched a whole-word camera-related keyword.",
                        weight = 10,
                        rssi = filtered.first,
                    ),
                ),
            )
        }
        val prioritized = latest.values
            .sortedByDescending { it.heat }
        _uiState.value = BleUiState(
            devices = prioritized,
            message = "Scanning nearby BLE adverts. Names and addresses may rotate.",
        )
    }
}
