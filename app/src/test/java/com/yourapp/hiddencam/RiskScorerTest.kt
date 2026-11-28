package com.yourapp.hiddencam

import com.yourapp.hiddencam.fusion.DefaultRiskScorer
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.RiskLevel
import com.yourapp.hiddencam.fusion.SignalType
import org.junit.Assert.assertEquals
import org.junit.Test

class RiskScorerTest {
    private val scorer = DefaultRiskScorer()

    @Test
    fun levelsRespect29And30Boundary() {
        assertEquals(29 to RiskLevel.LOW, scorer.score(listOf(finding(29))))
        assertEquals(30 to RiskLevel.MEDIUM, scorer.score(listOf(finding(30))))
    }

    @Test
    fun mediumThrough59AndHighAt60() {
        assertEquals(59 to RiskLevel.MEDIUM, scorer.score(listOf(finding(59))))
        assertEquals(60 to RiskLevel.HIGH, scorer.score(listOf(finding(60))))
    }

    @Test
    fun weakFindingsAreCappedAt20() {
        val (score, level) = scorer.score(listOf(finding(40, strong = false), finding(40, strong = false)))
        assertEquals(20, score)
        assertEquals(RiskLevel.LOW, level)
    }

    @Test
    fun highRequiresStrongFinding() {
        val (_, weakLevel) = scorer.score(listOf(finding(100, strong = false)))
        val (_, strongLevel) = scorer.score(listOf(finding(60, strong = true)))
        assertEquals(RiskLevel.LOW, weakLevel)
        assertEquals(RiskLevel.HIGH, strongLevel)
    }

    @Test
    fun distinctStrongSignalTypesAddCorroborationBonus() {
        val (score, _) = scorer.score(
            listOf(finding(20, true, SignalType.SSID), finding(20, true, SignalType.LAN_DEVICE)),
        )
        assertEquals(55, score)
    }

    @Test
    fun dismissedFindingsAreExcluded() {
        assertEquals(10 to RiskLevel.LOW, scorer.score(listOf(finding(10), finding(90, true).copy(dismissed = true))))
    }

    @Test
    fun scoreIsCappedAt100() {
        val (score, level) = scorer.score(listOf(finding(70, true), finding(50, true)))
        assertEquals(100, score)
        assertEquals(RiskLevel.HIGH, level)
    }

    private fun finding(weight: Int, strong: Boolean = true, type: SignalType = SignalType.SSID) = Finding(
        id = "test-$weight-$strong-$type",
        type = type,
        title = "Test",
        detail = "",
        weight = weight,
        strong = strong,
    )
}
