package com.yourapp.hiddencam.ui.bluetooth

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import com.yourapp.hiddencam.scan.AndroidBleScanner
import com.yourapp.hiddencam.viewmodel.BleDeviceUi
import com.yourapp.hiddencam.viewmodel.BleHuntViewModel

@Composable
fun HuntScreen(viewModel: BleHuntViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var selectedAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.devices.firstOrNull { it.address == selectedAddress }
    val tone = remember { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70) }
    DisposableEffect(viewModel) {
        viewModel.startScan(AndroidBleScanner(context))
        onDispose {
            viewModel.stopScan()
            tone.release()
        }
    }
    val heat by rememberUpdatedState(selected?.heat ?: 0f)
    LaunchedEffect(selectedAddress) {
        if (selectedAddress == null) return@LaunchedEffect
        val vibrator = context.getSystemService(Vibrator::class.java)
        while (true) {
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
            vibrator?.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
            delay((1200L - heat * 1050L).toLong().coerceAtLeast(150L))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "BLE hunt",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = "Names can rotate, so use name + manufacturer ID + service hints together."
        )

        val message = state.message
        if (message != null) {
            Text(text = message)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.devices.isEmpty()) item { Text("No BLE devices observed yet.") }
            selected?.let { device ->
                item {
                    val heatLabel = when {
                        device.heat < 0.34f -> "COLD"
                        device.heat < 0.67f -> "WARM"
                        else -> "HOT"
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Selected: ${device.name}", fontWeight = FontWeight.Bold)
                            Box(
                                Modifier.fillMaxWidth().height(48.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .semantics {
                                        contentDescription = "Signal strength meter, ${(device.heat * 100).toInt()} percent"
                                    },
                            ) {
                                Box(
                                    Modifier.fillMaxWidth(device.heat).height(48.dp).background(
                                        if (device.heat > 0.65f) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary,
                                    ),
                                )
                                Text(
                                    "$heatLabel ${(device.heat * 100).toInt()}%  •  peak ${"%.1f".format(device.peakRssi)} dBm",
                                    Modifier.padding(10.dp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            items(state.devices) { device ->
                BleDeviceCard(device = device, selected = device.address == selectedAddress) {
                    selectedAddress = if (selectedAddress == device.address) null else device.address
                }
            }
        }
    }
}

@Composable
private fun BleDeviceCard(device: BleDeviceUi, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (device.stale) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = device.name, fontWeight = FontWeight.Bold)
                Text(text = "${device.rssi} dBm")
            }
            Text(text = "Address: ${device.address}")
            if (device.stale) Text("Not seen for 10 seconds; signal is stale.")
            Text(text = "Smoothed: ${"%.1f".format(device.smoothedRssi)} dBm")
            Text(text = if (selected) "Selected · heat ${"%.2f".format(device.heat)}" else "Heat: ${"%.2f".format(device.heat)}")
            Text(text = "Peak hold: ${"%.1f".format(device.peakRssi)} dBm")
            if (device.flagged) Text("Keyword match: possible camera-related BLE name")
            if (device.manufacturerId != null) {
                Text(text = "Manufacturer ID: ${device.manufacturerId}")
            }
            Text(text = if (device.mayChangeAddress) "May change address" else "Stable address")
        }
    }
}
