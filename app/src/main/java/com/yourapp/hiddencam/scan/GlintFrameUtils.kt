package com.yourapp.hiddencam.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.camera.core.ImageProxy
import java.io.File

internal data class LumaFrame(val width: Int, val height: Int, val pixels: ByteArray)

internal fun readLumaFrame(image: ImageProxy): LumaFrame {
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
    return LumaFrame(image.width, image.height, pixels)
}

fun saveGlintFlagPhoto(context: Context, preview: Bitmap, point: GlintPoint): String? {
    val bitmap = preview.copy(Bitmap.Config.ARGB_8888, true) ?: return null
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.CYAN
        style = Paint.Style.STROKE
        strokeWidth = (bitmap.width * 0.008f).coerceAtLeast(3f)
    }
    Canvas(bitmap).drawCircle(
        point.x * bitmap.width,
        point.y * bitmap.height,
        (bitmap.width * 0.035f).coerceAtLeast(14f),
        paint,
    )
    val directory = File(context.filesDir, "flags")
    val file = File(directory, "flag-${System.currentTimeMillis()}.png")
    return try {
        check(directory.exists() || directory.mkdirs()) { "Could not create flags directory" }
        val saved = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!saved) error("PNG encoder rejected the image")
        file.absolutePath
    } catch (_: Exception) {
        null
    } finally {
        bitmap.recycle()
    }
}
