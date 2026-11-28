package com.yourapp.hiddencam.ui.camera

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.camera.view.PreviewView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.data.ScanSettings
import com.yourapp.hiddencam.data.ScanSettingsRepository
import com.yourapp.hiddencam.scan.GLINT_THRESHOLD
import com.yourapp.hiddencam.scan.GlintAnalyzer
import com.yourapp.hiddencam.scan.GlintPoint
import com.yourapp.hiddencam.scan.SweepMode
import com.yourapp.hiddencam.scan.SweepMetrics
import com.yourapp.hiddencam.scan.scanSettings
import com.yourapp.hiddencam.viewmodel.CameraSweepViewModel
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay

@Composable
fun CameraSweepScreen(viewModel: CameraSweepViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val settings by ScanSettingsRepository.observe(context).collectAsState(initial = ScanSettings())
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    var irMode by rememberSaveable { mutableStateOf(false) }
    var active by rememberSaveable { mutableStateOf(false) }
    var threshold by rememberSaveable { mutableStateOf(200f) }
    var yaw by remember { mutableStateOf(0f) }
    var points by remember { mutableStateOf<List<GlintPoint>>(emptyList()) }
    var selectedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var analyzer by remember { mutableStateOf<GlintAnalyzer?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var torchAvailable by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = points.firstOrNull { it.id == selectedId }

    LaunchedEffect(settings.glintThreshold) {
        threshold = settings.glintThreshold.toFloat()
    }

    LaunchedEffect(Unit) {
        viewModel.runSweep()
    }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rotation = FloatArray(9)
                val orientation = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                val remapped = FloatArray(9)
                SensorManager.remapCoordinateSystem(
                    rotation,
                    SensorManager.AXIS_X,
                    SensorManager.AXIS_Z,
                    remapped,
                )
                SensorManager.getOrientation(remapped, orientation)
                yaw = Math.toDegrees(orientation[0].toDouble()).toFloat()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sensorManager.unregisterListener(listener) }
    }

    LaunchedEffect(threshold) {
        delay(500)
        context.scanSettings.edit { it[GLINT_THRESHOLD] = threshold.toInt() }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Camera sweep", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Camera and torch availability are capability information only and do not affect the risk score.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { irMode = false }, enabled = !active) { Text("Glint / torch") }
            OutlinedButton(onClick = { irMode = true }, enabled = !active) { Text("IR / front camera") }
        }
        Text(if (irMode) state.irHint else state.glintHint, style = MaterialTheme.typography.bodySmall)

        if (!hasPermission) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Camera permission is required for this sweep.")
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Grant camera permission")
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                CameraPreviewPanel(
                    hasPermission = true,
                    isIrMode = irMode,
                    active = active,
                    threshold = threshold.toInt(),
                    minBlobArea = settings.minBlobArea,
                    maxBlobArea = settings.maxBlobArea,
                    sweepSeconds = settings.sweepSeconds,
                    yaw = yaw,
                    onPoints = { points = it },
                    onAnalyzer = { analyzer = it },
                    onPreviewView = { previewView = it },
                    onCameraReady = { torchAvailable = it },
                    onSweepCompleted = { completedMode, metrics ->
                        active = false
                        updateSweepCoverage(completedMode, metrics, settings)
                        message = "Sweep completed. Review any highlighted points; this check cannot confirm a room is free of cameras."
                    },
                    onError = {
                        if (active) {
                            val mode = if (irMode) SweepMode.IR else SweepMode.GLINT
                            updateSweepCoverage(mode, SweepMetrics(0, 0f, 0f), settings)
                        }
                        message = it
                        active = false
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                GlintOverlay(points, onSelected = { selectedId = it?.id }, modifier = Modifier.fillMaxSize())
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
                    else {
                        message = null
                        active = true
                    }
                },
                enabled = !active && hasPermission && (irMode || torchAvailable),
                modifier = Modifier.weight(1f),
            ) {
                Text(if (active) "Sweep running…" else "Start ${settings.sweepSeconds}-second sweep")
            }
            if (active) {
                OutlinedButton(
                    onClick = {
                        active = false
                        val mode = if (irMode) SweepMode.IR else SweepMode.GLINT
                        analyzer?.currentSweepMetrics()?.let { updateSweepCoverage(mode, it, settings) }
                        analyzer?.stop()
                    },
                ) { Text("Cancel") }
            }
        }

        if (!irMode && !torchAvailable) {
            Text("No torch is available; glint sweep is disabled. Try IR mode if a front camera is available.")
        }

        Text("Sensitivity / difference threshold: ${threshold.toInt()}")
        Slider(
            value = threshold,
            onValueChange = { threshold = it },
            valueRange = 50f..255f,
        )
        message?.let { Text(it) }
        Text("IR mode is best-effort: purple-tinted or persistent luma blobs may be highlighted; results are not confirmation.")
        if (points.isEmpty()) Text("No reflection points detected in the current camera frames.")
        Text("Unconfirmed points are faint. Confirmed points require repeated frames and at least 10° of device yaw change.")
        Text("Limitations: cellular cameras, offline SD-card cameras without IR LEDs, and wired cameras on other network segments cannot be detected.")
    }

    selected?.let { point ->
        FlagPointDialog(
            context,
            point,
            if (irMode) SweepMode.IR else SweepMode.GLINT,
            previewView,
            analyzer,
            onDismiss = { selectedId = null },
            onFailure = {
                message = "Could not save an image, so this point was not added to the report."
                selectedId = null
            },
        )
    }
}

private fun updateSweepCoverage(mode: SweepMode, metrics: SweepMetrics, settings: ScanSettings) {
    val update = if (mode == SweepMode.IR) ScanSession::setIrChecked else ScanSession::setGlintChecked
    update(
        metrics.durationSeconds,
        metrics.yawRangeDegrees,
        metrics.meanOffFrameLuma,
        settings.sweepSeconds.toLong(),
        settings.requiredYawRange.toFloat(),
    )
}
