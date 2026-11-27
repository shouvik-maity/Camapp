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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import com.yourapp.hiddencam.scan.GLINT_THRESHOLD
import com.yourapp.hiddencam.scan.GlintAnalyzer
import com.yourapp.hiddencam.scan.GlintPoint
import com.yourapp.hiddencam.scan.SweepMode
import com.yourapp.hiddencam.scan.scanSettings
import com.yourapp.hiddencam.viewmodel.CameraSweepViewModel
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun CameraSweepScreen(viewModel: CameraSweepViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    var irMode by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var threshold by remember { mutableStateOf(200f) }
    var yaw by remember { mutableStateOf(0f) }
    var points by remember { mutableStateOf<List<GlintPoint>>(emptyList()) }
    var selected by remember { mutableStateOf<GlintPoint?>(null) }
    var analyzer by remember { mutableStateOf<GlintAnalyzer?>(null) }
    var torchAvailable by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(context) {
        threshold = context.scanSettings.data.first()[GLINT_THRESHOLD]?.toFloat() ?: 200f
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
                SensorManager.getOrientation(rotation, orientation)
                yaw = Math.toDegrees(orientation[0].toDouble()).toFloat()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sensorManager.unregisterListener(listener) }
    }

    LaunchedEffect(threshold) {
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
                    yaw = yaw,
                    onPoints = { points = it },
                    onAnalyzer = { analyzer = it },
                    onCameraReady = { torchAvailable = it },
                    onSweepCompleted = { completedMode ->
                        active = false
                        if (completedMode == SweepMode.IR) ScanSession.setIrChecked()
                        else ScanSession.setGlintChecked()
                        message = "Sweep completed. Review any highlighted points; this check cannot confirm a room is free of cameras."
                    },
                    onError = {
                        message = it
                        active = false
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                GlintOverlay(points, onSelected = { selected = it }, modifier = Modifier.fillMaxSize())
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
                Text(if (active) "Sweep running…" else "Start 10-second sweep")
            }
            if (active) {
                OutlinedButton(
                    onClick = {
                        active = false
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
        Text("Unconfirmed points are faint. Confirmed points require repeated frames and more than 10° of device yaw change.")
        Text("Limitations: cellular cameras, offline SD-card cameras without IR LEDs, and wired cameras on other network segments cannot be detected.")
    }

    selected?.let { point ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (point.confirmed) "Persistent reflection" else "Unconfirmed reflection") },
            text = { Text("Position: ${(point.x * 100).toInt()}%, ${(point.y * 100).toInt()}%. A reflection is not proof of a camera.") },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        analyzer?.dismiss(point.id)
                        selected = null
                    },
                ) { Text("Dismiss") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val photoPath = analyzer?.saveLatestFrame(context)
                        if (photoPath != null) {
                            val type = if (irMode) SignalType.IR else SignalType.GLINT
                            val weight = if (irMode) 15 else 20
                            ScanSession.publish(
                                "glint-${point.id}",
                                listOf(
                                    Finding(
                                        id = "glint-${point.id}",
                                        type = type,
                                        title = if (irMode) "Flagged IR reflection" else "Flagged glint",
                                        detail = "A persistent point was manually flagged at ${(point.x * 100).toInt()}%, ${(point.y * 100).toInt()}% of the frame.",
                                        weight = weight,
                                        photoPath = photoPath,
                                    ),
                                ),
                            )
                            analyzer?.dismiss(point.id)
                            selected = null
                        } else {
                            message = "Could not save an image, so this point was not added to the report."
                            selected = null
                        }
                    },
                ) { Text("Flag") }
            },
        )
    }
}
