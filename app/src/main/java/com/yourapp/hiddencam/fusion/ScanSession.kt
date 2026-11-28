package com.yourapp.hiddencam.fusion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class ScanSessionState(
    val findings: Map<String, List<Finding>> = emptyMap(),
    val coverage: ScanCoverage = ScanCoverage(),
    val notes: Map<String, String> = emptyMap(),
    val startedAt: Long = System.currentTimeMillis(),
    val checklistReviewed: Map<String, Boolean> = emptyMap(),
)

object ScanSession {
    private val _state = MutableStateFlow(ScanSessionState())
    val state = _state.asStateFlow()

    fun reset(flagDirectory: File? = null): Boolean {
        val previousStartedAt = _state.value.startedAt
        val cleanupSucceeded = flagDirectory?.listFiles()
            ?.filter { it.isFile && it.lastModified() < previousStartedAt }
            ?.map(File::delete)
            ?.all { it } ?: true
        _state.value = ScanSessionState()
        return cleanupSucceeded
    }

    fun publish(source: String, findings: List<Finding>) {
        _state.update { it.copy(findings = it.findings + (source to findings)) }
    }

    fun clearSources(prefix: String) {
        _state.update { current ->
            current.copy(findings = current.findings.filterKeys { !it.startsWith(prefix) })
        }
    }

    fun setWifiChecked(fromCache: Boolean = false) = updateCoverage(
        "wifi",
        if (fromCache) CoverageState.PARTIAL else CoverageState.DONE,
        if (fromCache) "cached results" else null,
    )

    fun setBleChecked(durationSeconds: Long) = updateCoverage(
        "ble",
        if (durationSeconds >= 15) CoverageState.DONE else CoverageState.PARTIAL,
        if (durationSeconds >= 15) null else "scan ran for less than 15 seconds",
    )

    fun setLanChecked(
        completedOnWifi: Boolean,
        networkIsolated: Boolean,
        onlyGatewayResponded: Boolean,
        additionalReason: String? = null,
    ) {
        val reasons = buildList {
            if (!completedOnWifi) add("LAN scan requires Wi-Fi")
            if (networkIsolated) add("network appears isolated")
            else if (onlyGatewayResponded) add("only the gateway responded")
            additionalReason?.let(::add)
        }
        val reason = reasons.joinToString("; ").ifEmpty { null }
        updateCoverage("lan", if (reason == null) CoverageState.DONE else CoverageState.PARTIAL, reason)
    }

    fun setGlintChecked(
        durationSeconds: Long = 0,
        yawRangeDegrees: Float = 0f,
        meanOffFrameLuma: Float = 100f,
        requiredSeconds: Long = 10,
        requiredYawDegrees: Float = 90f,
    ) =
        setSweepCoverage("glint", durationSeconds, yawRangeDegrees, meanOffFrameLuma, requiredSeconds, requiredYawDegrees)

    fun setIrChecked(
        durationSeconds: Long = 0,
        yawRangeDegrees: Float = 0f,
        meanOffFrameLuma: Float = 100f,
        requiredSeconds: Long = 10,
        requiredYawDegrees: Float = 90f,
    ) =
        setSweepCoverage("ir", durationSeconds, yawRangeDegrees, meanOffFrameLuma, requiredSeconds, requiredYawDegrees)

    fun reviewChecklistItem(id: String, suspicious: Boolean, totalItems: Int) {
        _state.update { current ->
            val reviewed = current.checklistReviewed + (id to suspicious)
            val state = when {
                reviewed.size >= totalItems -> CoverageState.DONE
                reviewed.isNotEmpty() -> CoverageState.PARTIAL
                else -> CoverageState.NOT_RUN
            }
            current.copy(checklistReviewed = reviewed, coverage = current.coverage.copy(checklist = state))
        }
    }

    private fun setSweepCoverage(
        key: String,
        duration: Long,
        yaw: Float,
        luma: Float,
        requiredSeconds: Long,
        requiredYawDegrees: Float,
    ) {
        val reason = when {
            luma >= 80f -> "room too bright"
            duration < requiredSeconds || yaw < requiredYawDegrees -> "move the phone more"
            else -> null
        }
        updateCoverage(
            key,
            if (reason == null) CoverageState.DONE else CoverageState.PARTIAL,
            reason,
        )
    }

    private fun updateCoverage(key: String, value: CoverageState, reason: String?) {
        _state.update { current ->
            val coverage = when (key) {
                "wifi" -> current.coverage.copy(wifi = value)
                "ble" -> current.coverage.copy(ble = value)
                "lan" -> current.coverage.copy(lan = value)
                "glint" -> current.coverage.copy(glint = value)
                "ir" -> current.coverage.copy(ir = value)
                else -> current.coverage
            }
            val notes = if (reason == null) current.notes - key else current.notes + (key to reason)
            current.copy(coverage = coverage, notes = notes)
        }
    }
}
