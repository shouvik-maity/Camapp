package com.yourapp.hiddencam.fusion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineFilterTest {
    @Test
    fun baselineKeysAreGeneratedFromScannerIdentityKeys() {
        val findings = listOf(
            finding(SignalType.SSID, "wifi:aa:bb:cc:dd:ee:ff"),
            finding(SignalType.BLE, "ble:IPCam|42"),
            finding(SignalType.LAN_DEVICE, "lan:192.168.1.8|80,554"),
            finding(SignalType.GLINT, null),
        )
        assertEquals(
            setOf("wifi:aa:bb:cc:dd:ee:ff", "ble:IPCam|42", "lan:192.168.1.8|80,554"),
            BaselineKeys.fromFindings(findings),
        )
    }

    @Test
    fun matchingFindingsAreMarkedKnownAndExcludedFromScore() {
        val known = finding(SignalType.SSID, "wifi:aa").copy(weight = 30, strong = true)
        val fresh = finding(SignalType.BLE, "ble:new").copy(weight = 12)
        val filtered = BaselineFilter.apply(listOf(known, fresh), setOf("wifi:aa"))
        assertEquals(0, filtered.first().weight)
        assertTrue(filtered.first().knownBaseline)
        assertTrue(filtered.first().detail.contains("Known (baseline)"))
        assertFalse(filtered.last().knownBaseline)
        assertEquals(12, DefaultRiskScorer().score(filtered).first)
    }

    private fun finding(type: SignalType, key: String?) = Finding(
        id = "test-$type",
        type = type,
        title = "Finding",
        detail = "",
        weight = 1,
        baselineKey = key,
    )
}
