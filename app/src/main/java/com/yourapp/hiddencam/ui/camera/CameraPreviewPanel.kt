package com.yourapp.hiddencam.ui.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Process
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yourapp.hiddencam.scan.GlintAnalyzer
import com.yourapp.hiddencam.scan.GlintPoint
import com.yourapp.hiddencam.scan.SweepMode
import com.yourapp.hiddencam.scan.SweepMetrics
import kotlin.math.atan
import kotlin.math.tan
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@Composable
fun CameraPreviewPanel(
    hasPermission: Boolean,
    isIrMode: Boolean,
    active: Boolean,
    threshold: Int,
    minBlobArea: Int,
    maxBlobArea: Int,
    sweepSeconds: Int,
    yaw: Float,
    onPoints: (List<GlintPoint>) -> Unit,
    onAnalyzer: (GlintAnalyzer) -> Unit,
    onCameraReady: (Boolean) -> Unit,
    onSweepCompleted: (SweepMode, SweepMetrics) -> Unit,
    onError: (String) -> Unit,
    onPreviewView: (PreviewView?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestPoints by rememberUpdatedState(onPoints)
    val latestSweepCompleted by rememberUpdatedState(onSweepCompleted)
    val latestError by rememberUpdatedState(onError)
    val cameraRef = remember { AtomicReference<Camera?>() }
    val analyzer = remember {
        GlintAnalyzer(
            onTorchRequested = { enabled ->
                try {
                    cameraRef.get()?.cameraControl?.enableTorch(enabled)
                } catch (error: Exception) {
                    latestError("Torch control failed: ${error.message ?: "unavailable"}")
                }
            },
            onPoints = { latestPoints(it) },
            onSweepCompleted = { mode, metrics -> latestSweepCompleted(mode, metrics) },
            onError = { latestError(it) },
        )
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember(context) { PreviewView(context) }
    val executor = remember(isIrMode) { Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            runnable.run()
        }, "glint-analysis")
    } }

    SideEffect {
        analyzer.setThreshold(threshold)
        analyzer.setConfiguration(minBlobArea, maxBlobArea, sweepSeconds)
        analyzer.setYaw(yaw)
        onPreviewView(previewView)
        onAnalyzer(analyzer)
    }

    if (hasPermission) {
        AndroidView(
            factory = { previewView },
            modifier = modifier,
        )
        DisposableEffect(previewView, isIrMode, lifecycleOwner) {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            var provider: ProcessCameraProvider? = null
            var disposed = false
            providerFuture.addListener(
                {
                    if (disposed) return@addListener
                    try {
                        provider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val builder = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        Camera2Interop.Extender(builder)
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
                        val analysis = builder.build().also { it.setAnalyzer(executor, analyzer) }
                        val selector = if (isIrMode) {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        } else {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        }
                        val boundCamera = provider!!.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            analysis,
                        )
                        cameraRef.set(boundCamera)
                        camera = boundCamera
                        setCameraFov(context, boundCamera, analyzer, previewView)
                        onCameraReady(boundCamera.cameraInfo.hasFlashUnit())
                    } catch (error: Exception) {
                        onError("Camera preview unavailable: ${error.message ?: "camera could not be opened"}")
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
            onDispose {
                disposed = true
                analyzer.stop()
                cameraRef.set(null)
                camera = null
                onPreviewView(null)
                onCameraReady(false)
                provider?.unbindAll()
                executor.shutdown()
            }

        }
    } else {
        Box(modifier)
    }

    LaunchedEffect(active, isIrMode, camera) {
        val boundCamera = camera
        if (!active || boundCamera == null) {
            analyzer.stop()
            return@LaunchedEffect
        }
        if (!isIrMode && !boundCamera.cameraInfo.hasFlashUnit()) {
            analyzer.stop()
            onError("This device has no torch; glint sweep is disabled.")
            return@LaunchedEffect
        }
        analyzer.start(if (isIrMode) SweepMode.IR else SweepMode.GLINT)
    }
}

private fun setCameraFov(
    context: android.content.Context,
    camera: Camera,
    analyzer: GlintAnalyzer,
    previewView: PreviewView,
) {
    val characteristics = runCatching {
        val cameraId = Camera2CameraInfo.from(camera.cameraInfo).cameraId
        context.getSystemService(android.hardware.camera2.CameraManager::class.java)
            .getCameraCharacteristics(cameraId)
    }.getOrNull() ?: return
    val physicalSize = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return
    val focalLength = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        ?.firstOrNull() ?: return
    val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: return
    val displayRotation = when (previewView.display?.rotation) {
        android.view.Surface.ROTATION_90 -> 90
        android.view.Surface.ROTATION_180 -> 180
        android.view.Surface.ROTATION_270 -> 270
        else -> 0
    }
    val mapsPortraitWidth = (sensorOrientation - displayRotation + 360) % 180 != 0
    val sensorWidth = if (mapsPortraitWidth) physicalSize.height else physicalSize.width
    val horizontal = Math.toDegrees(2.0 * atan((sensorWidth / (2f * focalLength)).toDouble())).toFloat()
    val vertical = Math.toDegrees(2.0 * atan(tan(Math.toRadians(horizontal.toDouble()) / 2.0) * 0.75)).toFloat()
    analyzer.setFieldOfView(horizontal, vertical)
}
