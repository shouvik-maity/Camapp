package com.yourapp.hiddencam.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.yourapp.hiddencam.fusion.ScanSession
import java.io.File

@Composable
fun HomeScreen(navController: NavController) {
    var confirmReset by remember { mutableStateOf(false) }
    var resetFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current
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

private data class HomeTile(
    val title: String,
    val subtitle: String,
    val route: String,
    val icon: ImageVector,
)

@Composable
private fun HomeTileCard(tile: HomeTile, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = tile.title,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = tile.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = tile.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
