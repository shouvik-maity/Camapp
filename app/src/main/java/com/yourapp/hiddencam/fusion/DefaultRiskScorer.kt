package com.yourapp.hiddencam.fusion

class DefaultRiskScorer {
    fun score(findings: List<Finding>): Pair<Int, RiskLevel> {
        val total = findings.asSequence()
            .filterNot { it.dismissed }
            .sumOf { it.weight }
            .coerceAtMost(100)

        val level = when {
            total >= 60 -> RiskLevel.HIGH
            total >= 30 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        return total to level
    }
}
