package com.yourapp.hiddencam.scan

import android.content.Context
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

val Context.scanSettings by preferencesDataStore(name = "scan_settings")
val GLINT_THRESHOLD = intPreferencesKey("glint_threshold")

enum class SweepMode { GLINT, IR }

data class GlintPoint(
    val id: Int,
    val x: Float,
    val y: Float,
    val confirmed: Boolean,
    val azimuth: Float = 0f,
    val elevation: Float = 0f,
)

data class SweepMetrics(val durationSeconds: Long, val yawRangeDegrees: Float, val meanOffFrameLuma: Float)

class GlintAnalyzer(
    private val onTorchRequested: (Boolean) -> Unit,
    private val onPoints: (List<GlintPoint>) -> Unit,
    private val onSweepCompleted: (SweepMode, SweepMetrics) -> Unit,
    private val onError: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val tracker = GlintTracker()
    @Volatile private var threshold = 200
    @Volatile private var yaw = 0f
    @Volatile private var mode: SweepMode? = null
    @Volatile private var startedAt = 0L
    @Volatile private var horizontalFovDeg = 55f
    @Volatile private var verticalFovDeg = 40f
    @Volatile private var minBlobArea = 3
    @Volatile private var maxBlobArea = 400
    @Volatile private var sweepDurationMs = 10_000L
    private var phase = 0
    private var skippedFrames = 0
    private var offFrame: Mat? = null
    private var lastYaw = 0f
    private var unwrappedYaw = 0f
    private var minimumYaw = 0f
    private var maximumYaw = 0f
    private var lumaTotal = 0.0
    private var lumaSamples = 0
    private val frameLock = Any()
    private val openCvAvailable by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OpenCVLoader.initLocal() }

    fun setThreshold(value: Int) {
        threshold = value.coerceIn(1, 255)
    }

    @Synchronized
    fun setYaw(value: Float) {
        if (startedAt > 0L) {
            val delta = ((value - lastYaw + 540f) % 360f) - 180f
            unwrappedYaw += delta
            minimumYaw = minOf(minimumYaw, unwrappedYaw)
            maximumYaw = maxOf(maximumYaw, unwrappedYaw)
        }
        lastYaw = value
        yaw = value
    }

    fun setFieldOfView(horizontal: Float, vertical: Float) {
        horizontalFovDeg = horizontal
        verticalFovDeg = vertical
    }

    fun setConfiguration(minimumArea: Int, maximumArea: Int, sweepSeconds: Int) {
        minBlobArea = minimumArea.coerceAtLeast(1)
        maxBlobArea = maximumArea.coerceAtLeast(minBlobArea)
        sweepDurationMs = sweepSeconds.coerceIn(10, 30) * 1_000L
    }

    @Synchronized
    fun start(mode: SweepMode) {
        synchronized(frameLock) {
            offFrame?.release()
            offFrame = null
            this.mode = mode
            startedAt = SystemClock.elapsedRealtime()
            lastYaw = yaw
            unwrappedYaw = 0f
            minimumYaw = 0f
            maximumYaw = 0f
            lumaTotal = 0.0
            lumaSamples = 0
            phase = 0
            skippedFrames = 0
            tracker.clear()
        }
        onTorchRequested(false)
        onPoints(emptyList())
    }

    @Synchronized
    fun stop() {
        synchronized(frameLock) {
            mode = null
            startedAt = 0L
            offFrame?.release()
            offFrame = null
        }
        onTorchRequested(false)
    }

    fun dismiss(pointId: Int) {
        tracker.dismiss(pointId)
        onPoints(tracker.currentPoints())
    }

    override fun analyze(image: ImageProxy) {
        var gray: Mat? = null
        try {
            val activeMode = mode ?: return
            if (!openCvAvailable) {
                onError("OpenCV could not be initialized on this device.")
                stop()
                return
            }
            val data = readLumaFrame(image)
            gray = Mat(data.height, data.width, CvType.CV_8UC1)
            gray.put(0, 0, data.pixels)
            if (activeMode == SweepMode.IR) {
                synchronized(frameLock) {
                    lumaTotal += Core.mean(gray).`val`[0]
                    lumaSamples++
                }
                detect(gray, image, SweepMode.IR)
            } else {
                analyzeGlintFrame(gray, image)
            }
            if (mode == activeMode && SystemClock.elapsedRealtime() - startedAt >= sweepDurationMs) {
                val metrics = sweepMetrics()
                stop()
                onSweepCompleted(activeMode, metrics)
            }
        } catch (error: Exception) {
            onError("Camera sweep failed: ${error.message ?: "image analysis error"}")
        } finally {
            gray?.release()
            image.close()
        }
    }

    private fun analyzeGlintFrame(gray: Mat, image: ImageProxy) {
        synchronized(frameLock) {
            when (phase) {
                0 -> {
                    offFrame?.release()
                    offFrame = gray.clone()
                    lumaTotal += Core.mean(gray).`val`[0]
                    lumaSamples++
                    phase = 1
                    skippedFrames = 0
                    onTorchRequested(true)
                }
                1 -> {
                    if (++skippedFrames >= 3) phase = 2
                }
                else -> {
                    val before = offFrame ?: return
                    val difference = Mat()
                    try {
                        Core.absdiff(gray, before, difference)
                        detect(difference, image, SweepMode.GLINT)
                    } finally {
                        difference.release()
                        before.release()
                        offFrame = null
                        phase = 0
                        onTorchRequested(false)
                    }
                }
            }
        }
    }

    private fun detect(source: Mat, image: ImageProxy, activeMode: SweepMode?) {
        val binary = Mat()
        val opened = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(2.0, 2.0))
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            Imgproc.threshold(source, binary, threshold.toDouble(), 255.0, Imgproc.THRESH_BINARY)
            Imgproc.morphologyEx(binary, opened, Imgproc.MORPH_OPEN, kernel)
            Imgproc.connectedComponentsWithStats(opened, labels, stats, centroids, 8, CvType.CV_32S)
            val candidates = buildList {
                for (index in 1 until stats.rows()) {
                    val area = stats.get(index, Imgproc.CC_STAT_AREA)[0].toInt()
                    val width = stats.get(index, Imgproc.CC_STAT_WIDTH)[0].toInt()
                    val height = stats.get(index, Imgproc.CC_STAT_HEIGHT)[0].toInt()
                    val aspect = if (height == 0) 0.0 else width.toDouble() / height
                    if (area in minBlobArea..maxBlobArea && aspect in 0.6..1.6) {
                        val x = centroids.get(index, 0)[0].toFloat() / source.cols()
                        val y = centroids.get(index, 1)[0].toFloat() / source.rows()
                        if (activeMode != SweepMode.IR || hasPurpleTint(image, x, y)) {
                            add(x to y)
                        }
                    }
                }
            }
            onPoints(tracker.observe(candidates, yaw, horizontalFovDeg, verticalFovDeg))
        } finally {
            binary.release()
            opened.release()
            kernel.release()
            labels.release()
            stats.release()
            centroids.release()
        }
    }

    private fun hasPurpleTint(image: ImageProxy, x: Float, y: Float): Boolean {
        if (image.planes.size < 3) return true
        val u = sampleChroma(image.planes[1], x, y)
        val v = sampleChroma(image.planes[2], x, y)
        return u > 145 && v > 145
    }

    private fun sampleChroma(plane: ImageProxy.PlaneProxy, x: Float, y: Float): Int {
        val row = (y * (plane.buffer.limit() / plane.rowStride)).toInt()
        val column = (x * (plane.rowStride / plane.pixelStride)).toInt()
        val index = row * plane.rowStride + column * plane.pixelStride
        return (plane.buffer.get(index).toInt() and 0xff).coerceIn(0, 255)
    }

    @Synchronized
    private fun sweepMetrics(): SweepMetrics {
        val duration = if (startedAt == 0L) 0L else (SystemClock.elapsedRealtime() - startedAt) / 1_000
        return SweepMetrics(
            durationSeconds = duration,
            yawRangeDegrees = maximumYaw - minimumYaw,
            meanOffFrameLuma = if (lumaSamples == 0) 255f else (lumaTotal / lumaSamples).toFloat(),
        )
    }

}

