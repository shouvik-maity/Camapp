package com.yourapp.hiddencam.scan

import android.content.Context
import android.graphics.Bitmap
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
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

val Context.scanSettings by preferencesDataStore(name = "scan_settings")
val GLINT_THRESHOLD = intPreferencesKey("glint_threshold")

enum class SweepMode { GLINT, IR }

data class GlintPoint(
    val id: Int,
    val x: Float,
    val y: Float,
    val confirmed: Boolean,
)

class GlintAnalyzer(
    private val onTorchRequested: (Boolean) -> Unit,
    private val onPoints: (List<GlintPoint>) -> Unit,
    private val onSweepCompleted: (SweepMode) -> Unit,
    private val onError: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val tracker = GlintTracker()
    private val latestFrame = AtomicReference<FrameData?>()
    @Volatile private var threshold = 200
    @Volatile private var yaw = 0f
    @Volatile private var mode: SweepMode? = null
    @Volatile private var startedAt = 0L
    private var phase = 0
    private var skippedFrames = 0
    private var offFrame: Mat? = null
    private val openCvAvailable by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OpenCVLoader.initLocal() }

    fun setThreshold(value: Int) {
        threshold = value.coerceIn(1, 255)
    }

    fun setYaw(value: Float) {
        yaw = value
    }

    fun start(mode: SweepMode) {
        this.mode = mode
        startedAt = SystemClock.elapsedRealtime()
        phase = 0
        skippedFrames = 0
        tracker.clear()
        onTorchRequested(false)
        onPoints(emptyList())
    }

    fun stop() {
        mode = null
        startedAt = 0L
        offFrame?.release()
        offFrame = null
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
            val data = readLuma(image)
            latestFrame.set(data)
            gray = Mat(data.height, data.width, CvType.CV_8UC1)
            gray.put(0, 0, data.pixels)
            if (activeMode == SweepMode.IR) {
                detect(gray, image, SweepMode.IR)
            } else {
                analyzeGlintFrame(gray, image)
            }
            if (mode == activeMode && SystemClock.elapsedRealtime() - startedAt >= 10_000L) {
                stop()
                onSweepCompleted(activeMode)
            }
        } catch (error: Exception) {
            onError("Camera sweep failed: ${error.message ?: "image analysis error"}")
        } finally {
            gray?.release()
            image.close()
        }
    }

    private fun analyzeGlintFrame(gray: Mat, image: ImageProxy) {
        when (phase) {
            0 -> {
                offFrame?.release()
                offFrame = gray.clone()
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
                    if (area in 3..400 && aspect in 0.6..1.6) {
                        val x = centroids.get(index, 0)[0].toFloat() / source.cols()
                        val y = centroids.get(index, 1)[0].toFloat() / source.rows()
                        if (activeMode != SweepMode.IR || hasWhiteOrPurpleTint(image, x, y)) {
                            add(x to y)
                        }
                    }
                }
            }
            onPoints(tracker.observe(candidates, yaw))
        } finally {
            binary.release()
            opened.release()
            kernel.release()
            labels.release()
            stats.release()
            centroids.release()
        }
    }

    private fun hasWhiteOrPurpleTint(image: ImageProxy, x: Float, y: Float): Boolean {
        if (image.planes.size < 3) return true
        val u = sampleChroma(image.planes[1], x, y)
        val v = sampleChroma(image.planes[2], x, y)
        val white = abs(u - 128) < 28 && abs(v - 128) < 28
        val purple = u > 145 && v > 145
        return white || purple
    }

    private fun sampleChroma(plane: ImageProxy.PlaneProxy, x: Float, y: Float): Int {
        val row = (y * (plane.buffer.limit() / plane.rowStride)).toInt()
        val column = (x * (plane.rowStride / plane.pixelStride)).toInt()
        val index = row * plane.rowStride + column * plane.pixelStride
        return (plane.buffer.get(index).toInt() and 0xff).coerceIn(0, 255)
    }

    fun saveLatestFrame(context: Context): String? {
        val frame = latestFrame.get() ?: return null
        val bitmap = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(frame.width * frame.height) { index ->
            val value = frame.pixels[index].toInt() and 0xff
            (0xff shl 24) or (value shl 16) or (value shl 8) or value
        }
        bitmap.setPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        val file = File(context.filesDir, "glint-${System.currentTimeMillis()}.png")
        return try {
            val saved = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!saved) error("PNG encoder rejected the image")
            file.absolutePath
        } catch (error: Exception) {
            onError("Could not save sweep photo: ${error.message ?: "storage error"}")
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun readLuma(image: ImageProxy): FrameData {
        val plane = image.planes.first()
        val buffer = plane.buffer.duplicate()
        val base = buffer.position()
        val pixels = ByteArray(image.width * image.height)
        for (row in 0 until image.height) {
            for (column in 0 until image.width) {
                pixels[row * image.width + column] =
                    buffer.get(base + row * plane.rowStride + column * plane.pixelStride)
            }
        }
        return FrameData(image.width, image.height, pixels)
    }

    private data class FrameData(val width: Int, val height: Int, val pixels: ByteArray)
}

