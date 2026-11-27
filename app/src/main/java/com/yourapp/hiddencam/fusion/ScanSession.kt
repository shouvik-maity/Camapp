package com.yourapp.hiddencam.fusion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ScanSessionState(
    val findings: Map<String, List<Finding>> = emptyMap(),
    val coverage: ScanCoverage = ScanCoverage(),
    val notes: Map<String, String> = emptyMap(),
)

object ScanSession {
    private val _state = MutableStateFlow(ScanSessionState())
    val state = _state.asStateFlow()

    fun publish(source: String, findings: List<Finding>) {
        _state.update { it.copy(findings = it.findings + (source to findings)) }
    }

    fun clearSources(prefix: String) {
        _state.update { current ->
            current.copy(findings = current.findings.filterKeys { !it.startsWith(prefix) })
        }
    }

    fun setWifiChecked(note: String? = null) = updateCoverage(
        coverage = { it.copy(wifiChecked = true) },
        noteKey = "wifi",
        note = note,
    )

    fun setBleChecked() = updateCoverage(coverage = { it.copy(bleChecked = true) })

    fun setLanChecked(note: String? = null) = updateCoverage(
        coverage = { it.copy(lanChecked = true) },
        noteKey = "lan",
        note = note,
    )

    fun setGlintChecked() = updateCoverage(coverage = { it.copy(glintChecked = true) })

    fun setIrChecked() = updateCoverage(coverage = { it.copy(irChecked = true) })

    fun setChecklistChecked() = updateCoverage(coverage = { it.copy(checklistChecked = true) })

    private fun updateCoverage(
        coverage: (ScanCoverage) -> ScanCoverage,
        noteKey: String? = null,
        note: String? = null,
    ) {
        _state.update { current ->
            val notes = if (noteKey != null && note != null) {
                current.notes + (noteKey to note)
            } else if (noteKey != null) {
                current.notes - noteKey
            } else {
                current.notes
            }
            current.copy(coverage = coverage(current.coverage), notes = notes)
        }
    }
}
