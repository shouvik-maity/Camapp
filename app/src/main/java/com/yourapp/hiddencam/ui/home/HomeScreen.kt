package com.yourapp.hiddencam.ui.home

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalWifiStatusbar4Bar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.yourapp.hiddencam.fusion.ScanSession
import java.io.File
import com.yourapp.hiddencam.BuildConfig
import com.yourapp.hiddencam.DebugTools
import com.yourapp.hiddencam.util.PermissionHelper

@Composable
fun HomeScreen(navController: NavController) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var resetFailed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val wifiReady = PermissionHelper.isGranted(context, android.Manifest.permission.ACCESS_FINE_LOCATION) &&
        PermissionHelper.isLocationEnabled(context)
    val bluetoothPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PermissionHelper.isGranted(context, android.Manifest.permission.BLUETOOTH_SCAN)
    } else {
        PermissionHelper.isGranted(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val bluetoothReady = bluetoothPermission && PermissionHelper.isBluetoothEnabled(context)
    val activeNetwork = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork
    val lanReady = activeNetwork != null &&
        context.getSystemService(ConnectivityManager::class.java)
            ?.getNetworkCapabilities(activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val cameraReady = PermissionHelper.isGranted(context, android.Manifest.permission.CAMERA)
    val tiles = listOf(
        HomeTile(
            title = "Wi‑Fi",
            subtitle = "SSID scan",
            route = "wifi",
            icon = Icons.Filled.SignalWifiStatusbar4Bar,
        ),
        HomeTile(
            title = "Bluetooth",
            subtitle = "BLE hunt",
            route = "bluetooth",
            icon = Icons.Filled.Cable,
        ),
        HomeTile(
            title = "Network",
            subtitle = "LAN sweep",
            route = "network",
            icon = Icons.Filled.NetworkCheck,
        ),
        HomeTile(
            title = "Camera sweep",
            subtitle = "Glint + IR",
            route = "camera",
            icon = Icons.Filled.CameraAlt,
        ),
        HomeTile(
            title = "Checklist",
            subtitle = "Manual inspection",
            route = "checklist",
            icon = Icons.Filled.Checklist,
        ),
        HomeTile(
            title = "Report",
            subtitle = "Risk summary",
            route = "report",
            icon = Icons.Filled.NetworkCheck,
        ),
        HomeTile(
            title = "History",
            subtitle = "Saved reports",
            route = "history",
            icon = Icons.Filled.History,
        ),
        HomeTile(
            title = "Settings",
            subtitle = "Scan preferences",
            route = "settings",
            icon = Icons.Filled.Settings,
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "HiddenCamDetector",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Risk estimate",
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(
                listOf(
                    "Wi-Fi ${if (wifiReady) "ready" else "limited"}",
                    "BLE ${if (bluetoothReady) "ready" else "off / permission needed"}",
                    "LAN ${if (lanReady) "Wi-Fi connected" else "Wi-Fi needed"}",
                    "Camera ${if (cameraReady) "ready" else "permission needed"}",
                    "Checklist ready",
                ),
            ) { readiness ->
                AssistChip(onClick = {}, label = { Text(readiness) })
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "Disclaimer",
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "This app estimates hidden-camera risk only from phone sensors. It cannot detect all concealed cameras or guarantee room safety."
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Checks run only when you open them. The report lists checks that actually completed. Cellular cameras, offline SD-card cameras without IR LEDs, and wired cameras on other segments cannot be detected by these phone checks.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Button(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
            Text("New room / new scan")
        }
        if (BuildConfig.DEBUG) {
            Button(onClick = DebugTools::injectMockSession, modifier = Modifier.fillMaxWidth()) {
                Text("Inject debug findings")
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(tiles) { tile ->
                HomeTileCard(
                    tile = tile,
                    onClick = { navController.navigate(tile.route) },
                )
            }
        }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text("Start a new room scan?") },
                text = { Text("This clears the current findings, checklist answers, and coverage.") },
                confirmButton = {
                    TextButton(onClick = {
                        resetFailed = !ScanSession.reset(File(context.filesDir, "flags"))
                        confirmReset = false
                    }) { Text("Start new scan") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmReset = false }) { Text("Cancel") }
                },
            )
        }
        if (resetFailed) {
            AlertDialog(
                onDismissRequest = { resetFailed = false },
                title = { Text("Scan reset") },
                text = { Text("The scan was reset, but some old flag photos could not be removed.") },
                confirmButton = { TextButton(onClick = { resetFailed = false }) { Text("OK") } },
            )
        }
    }
}
