package com.yourapp.hiddencam

import com.yourapp.hiddencam.fusion.DefaultRiskScorer
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.RiskLevel
import com.yourapp.hiddencam.fusion.SignalType
import org.junit.Assert.assertEquals
import org.junit.Test

class RiskScorerTest {
    @Test
    fun riskIsLowAt29() {
        val (score, level) = DefaultRiskScorer().score(listOf(finding(29)))
        assertEquals(29, score)
        assertEquals(RiskLevel.LOW, level)
    }

    @Test
    fun riskIsMediumAt30And59() {
        val scorer = DefaultRiskScorer()
        val (score30, level30) = scorer.score(listOf(finding(30)))
        val (score59, level59) = scorer.score(listOf(finding(59)))
        assertEquals(30, score30)
        assertEquals(RiskLevel.MEDIUM, level30)
        assertEquals(59, score59)
        assertEquals(RiskLevel.MEDIUM, level59)
    }

    @Test
    fun riskIsHighAt60() {
        val (score, level) = DefaultRiskScorer().score(listOf(finding(60)))
        assertEquals(60, score)
        assertEquals(RiskLevel.HIGH, level)
    }

    @Test
    fun scoreIsCappedAt100() {
        val (score, level) = DefaultRiskScorer().score(listOf(finding(70), finding(50)))
        assertEquals(100, score)
        assertEquals(RiskLevel.HIGH, level)
    }

    @Test
    fun dismissedFindingsAreExcluded() {
        val (score, level) = DefaultRiskScorer().score(
            listOf(finding(29), finding(90).copy(dismissed = true)),
        )
        assertEquals(29, score)
        assertEquals(RiskLevel.LOW, level)
    }

    private fun finding(weight: Int) = Finding(
        id = "test-$weight",
        type = SignalType.SSID,
        title = "Test",
        detail = "",
        weight = weight,
    )
}
