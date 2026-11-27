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
    val dismissed: Boolean = false
)

data class ScanCoverage(
    val wifiChecked: Boolean = false,
    val bleChecked: Boolean = false,
    val lanChecked: Boolean = false,
    val glintChecked: Boolean = false,
    val irChecked: Boolean = false,
    val checklistChecked: Boolean = false,
)

data class ReportData(
    val score: Int,
    val level: RiskLevel,
    val findings: List<Finding>,
    val coverage: ScanCoverage,
    val timestamp: Long,
    val notes: Map<String, String> = emptyMap(),
)
