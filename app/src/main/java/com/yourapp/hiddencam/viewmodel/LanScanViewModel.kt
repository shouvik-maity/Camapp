package com.yourapp.hiddencam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourapp.hiddencam.scan.LanDevice
import com.yourapp.hiddencam.scan.LanScanner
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
import kotlin.coroutines.coroutineContext

data class LanUiState(
    val devices: List<LanDevice> = emptyList(),
    val running: Boolean = false,
    val message: String? = null,
    val hostsScanned: Int = 0,
    val totalHosts: Int = 254,
    val complete: Boolean = false,
)

class LanScanViewModel(
    private val lanScanner: LanScanner,
) : ViewModel() {
    private val _state = MutableStateFlow(LanUiState())
    val uiState: StateFlow<LanUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            _state.value = LanUiState(running = true, message = "Scanning local subnet…")
            try {
                lanScanner.sweep().collectLatest { result ->
                    if (result.complete && result.scanPerformed) {
                        ScanSession.publish(
                            "lan",
                            result.devices.map { device ->
                                Finding(
                                    id = "lan-${device.host}",
                                    type = SignalType.LAN_DEVICE,
                                    title = "Camera-like network device",
                                    detail = "${device.host}: ${device.detail.orEmpty()}",
                                    weight = device.score,
                                    strong = device.rtspBanner != null || device.onvif ||
                                        device.detail.orEmpty().contains("RTSP service", ignoreCase = true) ||
                                        device.detail.orEmpty().contains("camera-related", ignoreCase = true),
                                    baselineKey = "lan:${device.host}|${device.openPorts.sorted().joinToString(",")}",
                                )
                            },
                        )
                        ScanSession.setLanChecked(
                            completedOnWifi = result.wifiConnected,
                            networkIsolated = result.networkIsolated,
                            onlyGatewayResponded = result.onlyGatewayResponded,
                            additionalReason = result.coverageReason,
                        )
                    }
                    _state.value = LanUiState(
                        devices = result.devices,
                        running = !result.complete,
                        message = result.message,
                        hostsScanned = result.hostsScanned,
                        totalHosts = 254,
                        complete = result.complete,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(running = false, message = error.message ?: "LAN scan failed.")
            } finally {
                if (job === coroutineContext[Job]) job = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.value = _state.value.copy(running = false, message = "Scan cancelled.")
    }

    override fun onCleared() {
        cancel()
        super.onCleared()
    }
}
