package com.rangam.fahrtenbuch.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.rangam.fahrtenbuch.core.IntegrityReport
import com.rangam.fahrtenbuch.core.Period
import com.rangam.fahrtenbuch.core.PeriodTotals
import com.rangam.fahrtenbuch.core.Reports
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

enum class ExportFormat(val extension: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    PDF("pdf", "application/pdf"),
}

data class ExportResult(
    val file: File,
    val format: ExportFormat,
    val period: Period,
    val tripCount: Int,
    val integrity: IntegrityReport,
    /** Where the copy in the phone's Downloads folder is, if one was saved. */
    val downloadsPath: String?,
) {
    val fileName: String get() = file.name
}

/**
 * Writes a month or a year of the logbook as CSV (for payroll and spreadsheets) or PDF (to hand
 * to the tax office). Files go to the app's exports folder, which the share sheet reads through
 * the FileProvider, and optionally to Downloads/Fahrtenbuch so the user can find them.
 */
@Singleton
class LogbookExporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: LogbookRepository,
    ) {
        suspend fun export(
            period: Period,
            format: ExportFormat,
            copyToDownloads: Boolean,
        ): ExportResult {
            val trips = repository.currentTrips()
            val integrity = repository.verify()
            val zone = ZoneId.systemDefault()
            return withContext(Dispatchers.IO) {
                val file = File(context.filesDir, "exports").apply { mkdirs() }.resolve("fahrtenbuch-${period.label}.${format.extension}")
                when (format) {
                    ExportFormat.CSV -> file.writeText(Reports.toCsv(trips, period, integrity, zone))
                    ExportFormat.PDF -> writePdf(file, Reports.rows(trips, period, zone), period, Reports.periodTotals(trips, period), integrity)
                }
                val downloads =
                    if (copyToDownloads && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) copyToDownloads(file, format) else null
                ExportResult(file, format, period, trips.count { it.content.date in period }, integrity, downloads)
            }
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun copyToDownloads(
            file: File,
            format: ExportFormat,
        ): String? {
            val folder = Environment.DIRECTORY_DOWNLOADS + "/Fahrtenbuch"
            val values =
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return "$folder/${file.name}"
        }

        /** A4 landscape table, repeated header on each page, totals and checksum at the end. */
        private fun writePdf(
            file: File,
            rows: List<List<String>>,
            period: Period,
            totals: PeriodTotals,
            integrity: IntegrityReport,
        ) {
            // Columns of Reports.rows to print, with their share of the line width.
            val columns =
                listOf(
                    0 to 0.07f, 1 to 0.045f, 2 to 0.045f, 3 to 0.06f, 4 to 0.06f, 6 to 0.05f, 5 to 0.055f,
                    7 to 0.11f, 8 to 0.12f, 9 to 0.11f, 10 to 0.1f, 11 to 0.065f, 12 to 0.08f,
                )
            val width = 842f
            val height = 595f
            val margin = 32f
            val lineWidth = width - 2 * margin
            val rowHeight = 13f
            val text = Paint().apply { textSize = 7f; isAntiAlias = true }
            val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
            val title = Paint(bold).apply { textSize = 14f }
            val line = Paint().apply { strokeWidth = 0.5f; color = 0xFFBBBBBB.toInt() }
            val created = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

            val doc = PdfDocument()
            var pageNumber = 0
            var index = 0
            do {
                pageNumber++
                val page = doc.startPage(PdfDocument.PageInfo.Builder(width.toInt(), height.toInt(), pageNumber).create())
                val c = page.canvas
                var y = margin + 10f
                c.drawText("Fahrtenbuch ${period.label}", margin, y, title)
                c.drawText("Erstellt am $created · Seite $pageNumber", width - margin - 150f, y, text)
                y += 20f
                fun drawRow(values: List<String>, paint: Paint) {
                    var x = margin
                    for ((col, share) in columns) {
                        val w = share * lineWidth
                        val v = values.getOrElse(col) { "" }
                        val n = paint.breakText(v, true, w - 4f, null)
                        c.drawText(if (n < v.length) v.take(maxOf(0, n - 1)) + "…" else v, x, y, paint)
                        x += w
                    }
                    c.drawLine(margin, y + 4f, width - margin, y + 4f, line)
                    y += rowHeight
                }
                drawRow(Reports.CSV_HEADER, bold)
                while (index < rows.size && y < height - margin - 40f) drawRow(rows[index++], text)
                if (index >= rows.size) {
                    y += 8f
                    c.drawText(Reports.totalsLine(totals), margin, y, bold)
                    y += rowHeight
                    c.drawText(Reports.integrityLine(integrity), margin, y, text)
                }
                doc.finishPage(page)
            } while (index < rows.size)
            file.outputStream().use { doc.writeTo(it) }
            doc.close()
        }
    }
