package com.yourapp.hiddencam.scan

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.yourapp.hiddencam.data.OuiDatabase
import com.yourapp.hiddencam.data.Signatures
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.SignalType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

class AndroidWifiScanner(
    private val context: Context,
) : WifiScanner {
    private val wifiManager = context.getSystemService(WifiManager::class.java)
    private var lastResults: List<ApInfo> = emptyList()

    override suspend fun scan(): ScanOutcome<List<ApInfo>> {
        val locationManager = context.getSystemService(LocationManager::class.java)
        if (locationManager == null ||
            (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
                !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
        ) {
            return ScanOutcome.Unavailable("Turn on Location services to scan nearby Wi‑Fi networks.")
        }
        if (wifiManager == null) return ScanOutcome.Unavailable("Wi‑Fi is unavailable on this device.")
        runCatching { context.assets.open("camera_ssid_patterns.json").use(Signatures::loadPatterns) }
        OuiDatabase.load(context.assets)
        val freshResult = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION &&
                    intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                ) {
                    freshResult.complete(true)
                }
            }
        }
        var registered = false
        return try {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            registered = true
            wifiManager.startScan()
            val fresh = withTimeoutOrNull(8_000) { freshResult.await() } == true
            val current = wifiManager.scanResults?.map { it.toApInfo() }.orEmpty()
            if (fresh && current.isNotEmpty()) {
                lastResults = current
                ScanOutcome.Success(current, fromCache = false)
            } else {
                if (current.isNotEmpty()) lastResults = current
                if (lastResults.isNotEmpty()) {
                    ScanOutcome.Success(lastResults, fromCache = true)
                } else {
                    ScanOutcome.Unavailable("No Wi‑Fi scan results were available within 8 seconds.")
                }
            }
        } catch (_: SecurityException) {
            ScanOutcome.Unavailable("Wi‑Fi permission missing.")
        } catch (error: Exception) {
            ScanOutcome.Unavailable("Wi‑Fi scan failed: ${error.message ?: "unknown error"}")
        } finally {
            if (registered) context.unregisterReceiver(receiver)
        }
    }

    override fun findingsFrom(result: List<ApInfo>): List<Finding> = result.mapNotNull { ap ->
        val patternWeight = Signatures.patternWeight(ap.ssid)
        val vendor = OuiDatabase.lookupVendor(ap.bssid)
        val hidden = ap.ssid.isBlank() || ap.ssid == "<unknown ssid>"
        val vendorWeight = when (vendor) {
            "Espressif" -> 5
            null -> 0
            else -> 15
        }
        val hiddenWeight = if (hidden) 5 else 0
        val weight = minOf(40, patternWeight + vendorWeight + hiddenWeight)
        if (weight <= 0) return@mapNotNull null
        Finding(
            id = "wifi-${ap.bssid}-${ap.ssid.ifBlank { "hidden" }}",
            type = SignalType.SSID,
            title = when {
                hidden -> "Hidden network"
                vendor == "Espressif" && patternWeight == 0 -> "Generic IoT network vendor"
                else -> "Camera-like Wi‑Fi network"
            },
            detail = buildString {
                val reasons = buildList {
                    if (patternWeight > 0) add("SSID matched a camera-related name pattern")
                    if (vendor == "Espressif") add("Generic Espressif hardware is a weak, non-camera-specific signal")
                    else if (vendor != null) add("registered vendor: $vendor")
                    if (hidden) add("hidden SSID alone is a weak signal")
                }
                append(reasons.joinToString("; "))
            },
            weight = weight,
            rssi = ap.rssi,
            strong = patternWeight > 0,
            baselineKey = "wifi:${ap.bssid.lowercase()}",
        )
    }

    @SuppressLint("MissingPermission")
    private fun ScanResult.toApInfo(): ApInfo {
        val ssid = when {
            Build.VERSION.SDK_INT >= 33 -> wifiSsid?.toString() ?: SSID ?: ""
            else -> SSID ?: ""
        }
        return ApInfo(
            ssid = ssid,
            bssid = BSSID ?: "",
            rssi = level,
            vendor = OuiDatabase.lookupVendor(BSSID),
            hidden = ssid.isBlank() || ssid == "<unknown ssid>",
            flaggedByPattern = Signatures.matchesCameraPattern(ssid),
            flaggedByVendor = OuiDatabase.lookupVendor(BSSID) != null,
        )
    }
}
