package com.yourapp.hiddencam.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.data.ScanDatabase
import com.yourapp.hiddencam.data.ScanSettings
import com.yourapp.hiddencam.data.ScanSettingsRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(database: ScanDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by ScanSettingsRepository.observe(context).collectAsState(initial = ScanSettings())
    val baselines by database.scanDao().baselines().collectAsState(initial = emptyList())
    var pendingThreshold by rememberSaveable { mutableFloatStateOf(settings.glintThreshold.toFloat()) }
    fun update(next: ScanSettings) {
        scope.launch { ScanSettingsRepository.update(context, next) }
    }
    androidx.compose.runtime.LaunchedEffect(settings.glintThreshold) {
        pendingThreshold = settings.glintThreshold.toFloat()
    }
    androidx.compose.runtime.LaunchedEffect(pendingThreshold) {
        delay(500)
        if (pendingThreshold.toInt() != settings.glintThreshold) {
            update(settings.copy(glintThreshold = pendingThreshold.toInt()))
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("These on-device preferences control scan sensitivity and coverage.")
            SettingSlider("Glint threshold", pendingThreshold, 50f..255f) {
                pendingThreshold = it
            }
            SettingSlider("Minimum blob area", settings.minBlobArea.toFloat(), 1f..400f) {
                update(settings.copy(minBlobArea = it.toInt().coerceAtMost(settings.maxBlobArea)))
            }
            SettingSlider("Maximum blob area", settings.maxBlobArea.toFloat(), 1f..4_000f) {
                update(settings.copy(maxBlobArea = it.toInt().coerceAtLeast(settings.minBlobArea)))
            }
            SettingSlider("Hunt smoothing alpha", settings.huntSmoothingAlpha.toFloat(), 0.05f..0.95f) {
                update(settings.copy(huntSmoothingAlpha = it.toDouble()))
            }
            SettingSlider("Sweep seconds", settings.sweepSeconds.toFloat(), 10f..30f) {
                update(settings.copy(sweepSeconds = it.toInt()))
            }
            SettingSlider("Required yaw range", settings.requiredYawRange.toFloat(), 60f..180f) {
                update(settings.copy(requiredYawRange = it.toInt()))
            }
            Text("Selected baseline", style = MaterialTheme.typography.titleMedium)
            if (baselines.isEmpty()) Text("No baselines saved.")
        }
        items(baselines, key = { it.id }) { baseline ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch { ScanSettingsRepository.setSelectedBaseline(context, baseline.id) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (settings.selectedBaselineId == baseline.id) "Selected: ${baseline.placeName}"
                        else "Select: ${baseline.placeName}",
                    )
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        database.scanDao().deleteBaseline(baseline)
                        if (settings.selectedBaselineId == baseline.id) {
                            ScanSettingsRepository.setSelectedBaseline(context, null)
                        }
                    }
                }) { Text("Delete") }
            }
        }
        item {
            Button(
                onClick = { scope.launch { ScanSettingsRepository.reset(context) } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Reset to defaults") }
        }
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("$label: ${"%.2f".format(value)}")
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
