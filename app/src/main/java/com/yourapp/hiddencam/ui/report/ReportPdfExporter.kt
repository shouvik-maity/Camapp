package com.yourapp.hiddencam.ui.report

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.yourapp.hiddencam.fusion.CoverageState
import com.yourapp.hiddencam.fusion.ReportData
import java.io.File

object ReportPdfExporter {
    fun share(context: Context, report: ReportData) {
        val directory = File(context.cacheDir, "reports")
        check(directory.exists() || directory.mkdirs()) { "Could not create PDF cache directory" }
        val file = File(directory, "room-scan-${report.timestamp}.pdf")
        writeReport(report, file)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share room-scan report"))
    }

    private fun writeReport(report: ReportData, file: File) {
        val document = PdfDocument()
        try {
            val writer = PageWriter(document)
            writer.heading("HiddenCamDetector room-scan report")
            writer.line("Risk: ${report.level} (${report.score}/100)")
            writer.line("Started: ${java.text.DateFormat.getDateTimeInstance().format(report.startedAt)}")
            writer.line("Generated: ${java.text.DateFormat.getDateTimeInstance().format(report.timestamp)}")
            writer.heading("Coverage")
            val modules = listOf(
                Triple("Wi-Fi", report.coverage.wifi, "wifi"),
                Triple("Bluetooth LE", report.coverage.ble, "ble"),
                Triple("Local network", report.coverage.lan, "lan"),
                Triple("Glint sweep", report.coverage.glint, "glint"),
                Triple("IR sweep", report.coverage.ir, "ir"),
                Triple("Manual checklist", report.coverage.checklist, "checklist"),
            )
            modules.forEach { (name, state, key) ->
                val status = when (state) {
                    CoverageState.DONE -> "Checked"
                    CoverageState.PARTIAL -> "Partially checked: ${report.notes[key] ?: "incomplete"}"
                    CoverageState.NOT_RUN -> "Not checked"
                }
                writer.line("$name — $status")
            }
            writer.heading("Findings")
            if (report.findings.isEmpty()) writer.line("No findings recorded.")
            report.findings.forEach { finding ->
                writer.subheading("${finding.type}: ${finding.title}")
                writer.paragraph(finding.detail)
                writer.line(if (finding.knownBaseline) "Known (baseline), weight 0" else "Weight: ${finding.weight}")
                finding.photoPath?.let(writer::photo)
            }
            writer.heading("Permanent limitations")
            writer.paragraph("Cellular cameras; offline SD-card cameras without IR LEDs; wired cameras on other network segments.")
            writer.heading("Disclaimer")
            writer.paragraph("This on-device scan estimates risk only. It cannot prove a camera is present or guarantee that a room is safe.")
            writer.heading("What to do")
            writer.paragraph("Do not touch a suspected device. Photograph it in place, record its location and time, and contact the property owner or local authorities.")
            writer.finish()
            file.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
    }

    private class PageWriter(private val document: PdfDocument) {
        private var pageNumber = 0
        private var page = newPage()
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 12f
        }
        private val boldPaint = Paint(bodyPaint).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD }

        fun heading(text: String) {
            ensureSpace(28f)
            page.canvas.drawText(text, 36f, y, boldPaint.apply { textSize = 17f })
            y += 25f
        }

        fun subheading(text: String) {
            ensureSpace(20f)
            page.canvas.drawText(text.take(90), 36f, y, boldPaint.apply { textSize = 13f })
            y += 18f
        }

        fun line(text: String) {
            ensureSpace(18f)
            page.canvas.drawText(text.take(110), 36f, y, bodyPaint.apply { textSize = 11f })
            y += 15f
        }

        fun paragraph(text: String) {
            val paint = bodyPaint.apply { textSize = 11f }
            var line = ""
            text.split(Regex("\\s+")).forEach { word ->
                val next = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(next) > 520f) {
                    line(line)
                    line = word
                } else line = next
            }
            if (line.isNotEmpty()) line(line)
        }

        fun photo(path: String) {
            val bitmap = BitmapFactory.decodeFile(path)
            if (bitmap == null) {
                line("Flag photo unavailable.")
                return
            }
            ensureSpace(145f)
            val scale = minOf(300f / bitmap.width, 120f / bitmap.height)
            val width = bitmap.width * scale
            val height = bitmap.height * scale
            page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(36f, y, 36f + width, y + height), bodyPaint)
            y += height + 12f
            bitmap.recycle()
        }

        fun finish() {
            document.finishPage(page)
        }

        private var y = 44f

        private fun ensureSpace(height: Float) {
            if (y + height > PAGE_HEIGHT - 36f) {
                document.finishPage(page)
                page = newPage()
                y = 44f
            }
        }

        private fun newPage(): PdfDocument.Page {
            pageNumber++
            return document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        }

        private companion object {
            const val PAGE_WIDTH = 595
            const val PAGE_HEIGHT = 842
        }
    }
}
