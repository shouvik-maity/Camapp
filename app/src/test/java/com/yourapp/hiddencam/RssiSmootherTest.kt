package com.yourapp.hiddencam

import com.yourapp.hiddencam.scan.RssiSmoother
import org.junit.Assert.assertEquals
import org.junit.Test

class RssiSmootherTest {
    @Test
    fun medianAndEmaHaveExactValuesWhenRejectingAnRssiSpike() {
        val smoother = RssiSmoother()
        val first = smoother.filterAndSmooth("aa", -60)
        val spike = smoother.filterAndSmooth("aa", -20)
        val stable = smoother.filterAndSmooth("aa", -50)
        assertEquals(-60, first.first)
        assertEquals(-60.0, first.second, 0.0001)
        assertEquals(-40, spike.first)
        assertEquals(-55.0, spike.second, 0.0001)
        assertEquals(-50, stable.first)
        assertEquals(-53.75, stable.second, 0.0001)
    }

    @Test
    fun configuredAlphaHasExactSmoothingValues() {
        val smoother = RssiSmoother(alpha = 0.25)
        val first = smoother.filterAndSmooth("bb", -70)
        assertEquals(-70, first.first)
        assertEquals(-70.0, first.second, 0.0001)
        val next = smoother.filterAndSmooth("bb", -50)
        assertEquals(-60, next.first)
        assertEquals(-67.5, next.second, 0.0001)
    }
}
