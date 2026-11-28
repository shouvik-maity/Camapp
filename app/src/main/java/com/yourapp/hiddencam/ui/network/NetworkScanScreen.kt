package com.yourapp.hiddencam.ui.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yourapp.hiddencam.scan.LanDevice
import com.yourapp.hiddencam.viewmodel.LanScanViewModel

@Composable
fun NetworkScanScreen(viewModel: LanScanViewModel) {
    val state by viewModel.uiState.collectAsState()
    var selectedHost by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.devices.firstOrNull { it.host == selectedHost }

    DisposableEffect(viewModel) {
        viewModel.start()
        onDispose { viewModel.cancel() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Network sweep",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(text = "Connected network devices, ports, and suspicious camera endpoints.")
        val message = state.message
        if (message != null) {
            Text(text = message)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.start() },
                modifier = Modifier.weight(1f),
                enabled = !state.running,
            ) {
                Text(if (state.complete) "Scan again" else "Scan")
            }
            if (state.running) {
                Button(onClick = viewModel::cancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
            }
        }
        if (state.running) {
            LinearProgressIndicator(
                progress = { state.hostsScanned.toFloat() / state.totalHosts.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "LAN hosts scanned: ${state.hostsScanned} of ${state.totalHosts}"
                },
            )
            Text("Hosts scanned: ${state.hostsScanned} / ${state.totalHosts}")
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.devices.isEmpty() && state.complete) {
                item { Text("No camera-like network devices identified in this scan.") }
            }
            items(state.devices) { device ->
                LanDeviceCard(device) { selectedHost = device.host }
            }
        }
    }
    selected?.let { device ->
        AlertDialog(
            onDismissRequest = { selectedHost = null },
            confirmButton = { Button(onClick = { selectedHost = null }) { Text("Close") } },
            title = { Text("Device details: ${device.host}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Open ports: ${device.openPorts.joinToString().ifBlank { "None" }}")
                    device.title?.let { Text("Title: $it") }
                    device.serverHeader?.let { Text("Server: $it") }
                    device.rtspBanner?.let { Text("RTSP: $it") }
                    Text("Why flagged: ${device.detail ?: "No additional details"}")
                }
            },
        )
    }
}

@Composable
private fun LanDeviceCard(device: LanDevice, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = device.host, fontWeight = FontWeight.Bold)
                Text(text = "score ${device.score}")
            }
            if (device.port != 0) {
                Text(text = "Port: ${device.port}")
            }
            if (device.title != null) {
                Text(text = "Title: ${device.title}")
            }
            if (device.serverHeader != null) {
                Text(text = "Server: ${device.serverHeader}")
            }
            if (device.rtspBanner != null) {
                Text(text = "RTSP banner: ${device.rtspBanner}")
            }
            if (device.onvif) {
                Text(text = "ONVIF response detected")
            }
            Text(text = "Tap for ports and detection details")
        }
    }
}
