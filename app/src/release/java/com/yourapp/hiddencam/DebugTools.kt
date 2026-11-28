package com.yourapp.hiddencam

import com.yourapp.hiddencam.scan.DebugScannerSet

object DebugTools {
    val scanners = DebugScannerSet(wifi = null, ble = null, lan = null, camera = null)
    fun injectMockSession() = Unit
}
