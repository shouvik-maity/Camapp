package com.yourapp.hiddencam

import com.yourapp.hiddencam.fusion.CoverageState
import com.yourapp.hiddencam.fusion.ScanSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanSessionTest {
    @Test
    fun newSessionStartsUnrunAndResetClearsEverything() {
        ScanSession.reset()
        ScanSession.publish("test", emptyList())
        ScanSession.setWifiChecked(fromCache = true)
        ScanSession.reset()
        val state = ScanSession.state.value
        assertEquals(CoverageState.NOT_RUN, state.coverage.wifi)
        assertTrue(state.findings.isEmpty())
        assertTrue(state.notes.isEmpty())
        assertTrue(state.checklistReviewed.isEmpty())
    }

    @Test
    fun wifiAndBleCoverageReflectFreshnessAndDuration() {
        ScanSession.reset()
        ScanSession.setWifiChecked(fromCache = true)
        ScanSession.setBleChecked(14)
        assertEquals(CoverageState.PARTIAL, ScanSession.state.value.coverage.wifi)
        assertEquals("cached results", ScanSession.state.value.notes["wifi"])
        assertEquals(CoverageState.PARTIAL, ScanSession.state.value.coverage.ble)
        ScanSession.setWifiChecked(fromCache = false)
        ScanSession.setBleChecked(15)
        assertEquals(CoverageState.DONE, ScanSession.state.value.coverage.wifi)
        assertEquals(CoverageState.DONE, ScanSession.state.value.coverage.ble)
    }

    @Test
    fun lanAndSweepCoverageRequireFullConditions() {
        ScanSession.reset()
        ScanSession.setLanChecked(true, networkIsolated = true, onlyGatewayResponded = false)
        ScanSession.setGlintChecked(10, 90f, 80f)
        assertEquals(CoverageState.PARTIAL, ScanSession.state.value.coverage.lan)
        assertEquals(CoverageState.PARTIAL, ScanSession.state.value.coverage.glint)
        assertEquals("room too bright", ScanSession.state.value.notes["glint"])
        ScanSession.setLanChecked(true, networkIsolated = false, onlyGatewayResponded = false)
        ScanSession.setGlintChecked(10, 90f, 79f)
        assertEquals(CoverageState.DONE, ScanSession.state.value.coverage.lan)
        assertEquals(CoverageState.DONE, ScanSession.state.value.coverage.glint)
    }

    @Test
    fun checklistIsDoneOnlyWhenEveryItemIsReviewed() {
        ScanSession.reset()
        ScanSession.reviewChecklistItem("one", false, 2)
        assertEquals(CoverageState.PARTIAL, ScanSession.state.value.coverage.checklist)
        ScanSession.reviewChecklistItem("two", true, 2)
        assertEquals(CoverageState.DONE, ScanSession.state.value.coverage.checklist)
        assertEquals(2, ScanSession.state.value.checklistReviewed.size)
    }
}
