package com.yourapp.hiddencam.fusion

enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH
}

enum class SignalType {
    SSID,
    LAN_DEVICE,
    BLE,
    GLINT,
    IR,
    CHECKLIST
}

data class Finding(
    val id: String,
    val type: SignalType,
    val title: String,
    val detail: String,
    val weight: Int,
    val rssi: Int? = null,
    val photoPath: String? = null,
    val dismissed: Boolean = false,
    val strong: Boolean = false,
    val baselineKey: String? = null,
    val knownBaseline: Boolean = false,
)

enum class CoverageState {
    NOT_RUN,
    PARTIAL,
    DONE
}

data class ScanCoverage(
    val wifi: CoverageState = CoverageState.NOT_RUN,
    val ble: CoverageState = CoverageState.NOT_RUN,
    val lan: CoverageState = CoverageState.NOT_RUN,
    val glint: CoverageState = CoverageState.NOT_RUN,
    val ir: CoverageState = CoverageState.NOT_RUN,
    val checklist: CoverageState = CoverageState.NOT_RUN,
)

data class ReportData(
    val score: Int,
    val level: RiskLevel,
    val findings: List<Finding>,
    val coverage: ScanCoverage,
    val timestamp: Long,
    val notes: Map<String, String> = emptyMap(),
    val startedAt: Long = timestamp,
)
