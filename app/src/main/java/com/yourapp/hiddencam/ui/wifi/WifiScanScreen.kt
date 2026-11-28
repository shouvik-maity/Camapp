package com.yourapp.hiddencam.ui.wifi

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.data.OuiDatabase
import com.yourapp.hiddencam.data.Signatures
import com.yourapp.hiddencam.scan.ApInfo
import com.yourapp.hiddencam.viewmodel.WifiScanViewModel

@Composable
fun WifiScanScreen(viewModel: WifiScanViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.scan()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Wi‑Fi scan",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )

        val message = state.message
        if (message != null) {
            Text(text = message)
            if (message.contains("Location services", ignoreCase = true)) {
                Button(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    },
                ) {
                    Text("Open Location settings")
                }
            }
        }

        Button(onClick = { viewModel.scan() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.loading) "Scanning…" else "Refresh")
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.aps.isEmpty() && !state.loading) {
                item { Text("No access points found in the latest available results.") }
            }
            items(state.aps) { ap ->
                WifiAccessPointRow(ap = ap)
            }
        }
    }
}

@Composable
private fun WifiAccessPointRow(ap: ApInfo) {
    val patternWeight = if (ap.flaggedByPattern) 25 else 0
    val vendorWeight = when (ap.vendor) {
        "Espressif" -> 5
        null -> 0
        else -> 15
    }
    val hiddenWeight = if (ap.hidden) 5 else 0
    val signalWeight = minOf(
        40,
        patternWeight + vendorWeight + hiddenWeight,
    )
    val vendor = ap.vendor ?: OuiDatabase.lookupVendor(ap.bssid)
    val badge = when {
        ap.flaggedByPattern || (ap.flaggedByVendor && vendor != "Espressif") -> "Camera-related signal"
        vendor == "Espressif" || ap.hidden -> "Weak signal"
        else -> "No signature match"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (ap.hidden) "Hidden network" else ap.ssid,
                    fontWeight = FontWeight.Bold,
                )
                Text(text = "$signalWeight pts")
            }
            Text(text = "BSSID: ${ap.bssid.ifBlank { "unknown" }}")
            Text(text = "Signal: ${ap.rssi} dBm")
            if (vendor != null) {
                Text(text = "Vendor: $vendor")
            }
            if (ap.flaggedByPattern) {
                Text(text = "Pattern match: ${Signatures.defaultPatterns().firstOrNull { p -> Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(ap.ssid) } ?: "camera-like"}")
            }
            Text(text = "Badge: $badge")
            if (ap.hidden) {
                Text(text = "Hidden SSID is only a weak signal.")
            }
        }
    }
}
