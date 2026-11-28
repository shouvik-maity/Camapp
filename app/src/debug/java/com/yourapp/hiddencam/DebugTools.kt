package com.yourapp.hiddencam

import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import com.yourapp.hiddencam.scan.ApInfo
import com.yourapp.hiddencam.scan.CameraSweepResult
import com.yourapp.hiddencam.scan.DebugScannerSet
import com.yourapp.hiddencam.scan.LanDevice
import com.yourapp.hiddencam.scan.LanScanResult
import com.yourapp.hiddencam.scan.ScanOutcome
import com.yourapp.hiddencam.scan.BleHit
import com.yourapp.hiddencam.scan.WifiScanner
import com.yourapp.hiddencam.scan.BleScanner
import com.yourapp.hiddencam.scan.LanScanner
import com.yourapp.hiddencam.scan.CameraSweepScanner
import kotlinx.coroutines.flow.flowOf

object DebugTools {
    val scanners = DebugScannerSet(
        wifi = object : WifiScanner {
            override suspend fun scan() = ScanOutcome.Success(
                listOf(ApInfo("IPC-TEST123", "02:00:00:00:00:01", -45, flaggedByPattern = true)),
            )
            override fun findingsFrom(result: List<ApInfo>) = listOf(
                finding("debug-wifi", SignalType.SSID, "Mock camera-pattern Wi-Fi", 35, strong = true),
            )
        },
        ble = object : BleScanner {
            override fun scan() = flowOf(BleHit("02:00:00:00:00:02", "IPCam", -55, 42))
        },
        lan = object : LanScanner {
            override fun sweep() = flowOf(
                LanScanResult(
                    devices = listOf(
                        LanDevice("192.168.1.40", 554, rtspBanner = "RTSP/1.0 200 OK",
                            score = 50, openPorts = listOf(554), detail = "RTSP service discovered"),
                    ),
                    complete = true,
                ),
            )
        },
        camera = object : CameraSweepScanner {
            override fun sweep() = CameraSweepResult(
                checked = true,
                flashAvailable = true,
                cameraAvailable = true,
                glintHint = "Mock sweep ready",
                irHint = "Mock IR ready",
                findings = emptyList(),
            )
        },
    )

    fun injectMockSession() {
        ScanSession.reset()
        ScanSession.publish(
            "debug",
            listOf(
                finding("debug-ssid", SignalType.SSID, "Mock camera-pattern network", 35, true),
                finding("debug-lan", SignalType.LAN_DEVICE, "Mock RTSP device", 45, true),
                finding("debug-glint", SignalType.GLINT, "Mock flagged glint", 20, true),
            ),
        )
        ScanSession.setWifiChecked()
        ScanSession.setBleChecked(15)
        ScanSession.setLanChecked(true, false, false)
        ScanSession.setGlintChecked(10, 90f, 20f)
        ScanSession.setIrChecked(10, 90f, 20f)
        ScanSession.reviewChecklistItem("debug", false, 1)
    }

    private fun finding(id: String, type: SignalType, title: String, weight: Int, strong: Boolean = false) =
        Finding(id, type, title, "Debug-only sample finding.", weight, strong = strong)
}
