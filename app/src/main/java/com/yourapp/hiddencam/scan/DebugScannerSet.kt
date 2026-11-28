package com.yourapp.hiddencam.scan

data class DebugScannerSet(
    val wifi: WifiScanner?,
    val ble: BleScanner?,
    val lan: LanScanner?,
    val camera: CameraSweepScanner?,
)
