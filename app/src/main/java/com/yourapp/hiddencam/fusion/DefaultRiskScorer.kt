package com.yourapp.hiddencam.fusion

class DefaultRiskScorer {
    fun score(findings: List<Finding>): Pair<Int, RiskLevel> {
        val active = findings.filterNot { it.dismissed || it.knownBaseline }
        val strong = active.filter { it.strong }
        val weakScore = active.filterNot { it.strong }.sumOf { it.weight }.coerceAtMost(20)
        val corroboration = if (strong.map { it.type }.distinct().size >= 2) 15 else 0
        val total = (strong.sumOf { it.weight } + weakScore + corroboration).coerceAtMost(100)

        val level = when {
            total >= 60 && strong.isNotEmpty() -> RiskLevel.HIGH
            total >= 30 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }
        return total to level
    }
}
