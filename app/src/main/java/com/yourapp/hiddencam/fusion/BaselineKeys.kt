package com.yourapp.hiddencam.fusion

object BaselineKeys {
    fun keyFor(finding: Finding): String? = finding.baselineKey

    fun fromFindings(findings: List<Finding>): Set<String> =
        findings.mapNotNull(::keyFor).toSet()
}

object BaselineFilter {
    fun apply(findings: List<Finding>, baselineKeys: Set<String>): List<Finding> =
        findings.map { finding ->
            if (finding.baselineKey?.let(baselineKeys::contains) == true) {
                finding.copy(
                    weight = 0,
                    knownBaseline = true,
                    detail = if (finding.detail.contains("Known (baseline)")) finding.detail
                    else "${finding.detail} Known (baseline).",
                )
            } else {
                finding
            }
        }
}
