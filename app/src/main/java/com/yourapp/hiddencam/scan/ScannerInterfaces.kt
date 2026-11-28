package com.yourapp.hiddencam.scan

import kotlinx.coroutines.flow.Flow
import com.yourapp.hiddencam.fusion.Finding

interface WifiScanner {
    suspend fun scan(): ScanOutcome<List<ApInfo>>
    fun findingsFrom(result: List<ApInfo>): List<Finding> = emptyList()
}

interface BleScanner {
    fun scan(): Flow<BleHit>
}

interface LanScanner {
    fun sweep(): Flow<LanScanResult>
}

interface CameraSweepScanner {
    fun sweep(): CameraSweepResult
}

sealed interface ScanOutcome<out T> {
    data class Success<T>(val data: T, val fromCache: Boolean = false) : ScanOutcome<T>
    data class Unavailable(val reason: String) : ScanOutcome<Nothing>
}

data class ApInfo(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val vendor: String? = null,
    val hidden: Boolean = false,
    val flaggedByPattern: Boolean = false,
    val flaggedByVendor: Boolean = false,
)

data class BleHit(
    val address: String,
    val name: String?,
    val rssi: Int,
    val manufacturerId: Int? = null,
    val timestamp: Long = 0L,
)

data class LanDevice(
    val host: String,
    val port: Int,
    val title: String? = null,
    val serverHeader: String? = null,
    val rtspBanner: String? = null,
    val onvif: Boolean = false,
    val score: Int = 0,
    val openPorts: List<Int> = listOf(port).filter { it > 0 },
    val detail: String? = null,
)

data class LanScanResult(
    val devices: List<LanDevice> = emptyList(),
    val hostsScanned: Int = 0,
    val complete: Boolean = false,
    val message: String? = null,
    val networkIsolated: Boolean = false,
    val scanPerformed: Boolean = true,
    val wifiConnected: Boolean = true,
    val onlyGatewayResponded: Boolean = false,
    val largerNetwork: Boolean = false,
    val coverageReason: String? = null,
)
