package com.yourapp.hiddencam.ui.camera

import android.hardware.camera2.CaptureRequest
import android.os.Process
import androidx.camera.camera2.interop.Camera2Interop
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@Composable
fun CameraPreviewPanel(
    hasPermission: Boolean,
    isIrMode: Boolean,
    active: Boolean,
    threshold: Int,
    yaw: Float,
    onPoints: (List<GlintPoint>) -> Unit,
    onAnalyzer: (GlintAnalyzer) -> Unit,
    onCameraReady: (Boolean) -> Unit,
    onSweepCompleted: (SweepMode) -> Unit,
    onError: (String) -> Unit,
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
            onSweepCompleted = { latestSweepCompleted(it) },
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
        analyzer.setYaw(yaw)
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
