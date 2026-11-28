package com.yourapp.hiddencam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourapp.hiddencam.scan.ApInfo
import com.yourapp.hiddencam.scan.ScanOutcome
import com.yourapp.hiddencam.scan.WifiScanner
import com.yourapp.hiddencam.fusion.ScanSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WifiUiState(
    val aps: List<ApInfo> = emptyList(),
    val loading: Boolean = false,
    val message: String? = null,
)

class WifiScanViewModel(
    private val wifiScanner: WifiScanner,
) : ViewModel() {
    private val _uiState = MutableStateFlow(WifiUiState())
    val uiState: StateFlow<WifiUiState> = _uiState.asStateFlow()

    fun scan() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, message = null)
            when (val outcome = wifiScanner.scan()) {
                is ScanOutcome.Success -> {
                    val findings = wifiScanner.findingsFrom(outcome.data)
                    ScanSession.publish("wifi", findings)
                    ScanSession.setWifiChecked(fromCache = outcome.fromCache)
                    _uiState.value = _uiState.value.copy(
                        aps = outcome.data.sortedByDescending { ap ->
                            val weight = findings.firstOrNull { it.id.startsWith("wifi-${ap.bssid}-") }?.weight ?: 0
                            weight * 100 + ap.rssi.coerceAtLeast(-100)
                        },
                        loading = false,
                        message = if (outcome.fromCache) "Using cached scan results; Wi‑Fi scan was throttled." else null,
                    )
                }
                is ScanOutcome.Unavailable -> {
                    _uiState.value = _uiState.value.copy(
                        loading = false,
                        message = outcome.reason,
                    )
                }
            }
        }
    }
}
