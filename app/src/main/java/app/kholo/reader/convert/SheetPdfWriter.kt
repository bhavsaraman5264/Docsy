package app.kholo.reader.convert

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import app.kholo.reader.table.TableSource
import app.kholo.reader.table.xlsx.XlsxCell
import app.kholo.reader.tools.PdfHasNoPages
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** A4 aadha ghuma hua (landscape): Excel ki chaudi table isme zyada aati hai. */
private const val PAGE_WIDTH = 842
private const val PAGE_HEIGHT = 595
private const val MARGIN = 28f
private const val FONT_PT = 9f
private const val MIN_FONT_PT = 6.5f
private const val CELL_PAD = 3f
private const val ROW_SCALE = 1.7f
private const val TITLE_PT = 10f
private const val MIN_COLUMN = 18f
private const val MAX_COLUMN = 220f
private const val SAMPLE_ROWS = 300
private const val READ_ROWS = 256
private const val GRID_COLOR = 0xFFBDC1C6.toInt()
private const val HEAD_FILL = 0xFFF1F3F4.toInt()
private const val GRID_LINE = 0.5f

/** Bahut lambi sheet se hazaron page ki PDF na bane. Isse aage ki rows chhoot jati hain, aur user ko batate hain. */
internal const val MAX_SHEET_ROWS = 5_000

private val NUMBER = Regex("^[-+(]?[₹$€£]?[\\d,]*\\.?\\d+%?\\)?$")

/** [cut] true jab kisi sheet ki rows [MAX_SHEET_ROWS] se zyada thin. */
class SheetPdfResult(val pages: Int, val cut: Boolean)

/**
 * Excel ya CSV ki har sheet ko table wali PDF banata hai. Column ki chaudai pehli rows ke text se, aur table page se
 * chaudi ho to pehle font chhota, phir bhi na aaye to columns ke hisse alag pages par (har hisse me saari rows).
 * Hindi text Android ka canvas khud jodta hai, isliye sahi dikhta hai.
 */
class SheetPdfWriter(private val progress: (Int, Int) -> Unit) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val bold = TextPaint(paint).apply { typeface = Typeface.DEFAULT_BOLD }
    private val line = Paint().apply {
        color = GRID_COLOR
        strokeWidth = GRID_LINE
    }
    private val fill = Paint().apply { color = HEAD_FILL }

    fun write(source: TableSource, out: File): SheetPdfResult {
        val pdf = PdfDocument()
        try {
            var cut = false
            val names = source.sheets.ifEmpty { listOf("") }
            names.forEachIndexed { index, name ->
                source.selectSheet(index)
                val info = runBlocking { source.info.first { it.finished } }
                if (info.rowCount > MAX_SHEET_ROWS) cut = true
                val heading = info.header.takeIf(::isNamedHeader)
                val rows = minOf(info.rowCount, MAX_SHEET_ROWS)
                if (rows > 0 || heading != null) {
                    Sheet(pdf, source, if (names.size > 1) name else "", heading, rows).draw()
                }
            }
            val pages = pdf.pages.size
            if (pages == 0) throw PdfHasNoPages()
            out.outputStream().use(pdf::writeTo)
            return SheetPdfResult(pages, cut)
        } finally {
            pdf.close()
        }
    }

    private inner class Sheet(
        private val pdf: PdfDocument,
        private val source: TableSource,
        private val title: String,
        private val heading: List<String>?,
        private val rows: Int,
    ) {
        private var widths = FloatArray(0)
        private var font = FONT_PT

        fun draw() {
            measure()
            val bands = bands()
            var done = 0
            val total = bands.size * rows.coerceAtLeast(1)
            bands.forEachIndexed { number, band ->
                var page = newPage(band, number, bands.size)
                var y = page.top
                var start = 0
                while (start < rows) {
                    val chunk = source.rows(start, minOf(READ_ROWS, rows - start))
                    if (chunk.isEmpty()) break
                    for (row in chunk) {
                        if (y + rowHeight() > PAGE_HEIGHT - MARGIN) {
                            pdf.finishPage(page.page)
                            page = newPage(band, number, bands.size)
                            y = page.top
                        }
                        drawRow(page.page.canvas, row.cells, band, y, paint, filled = false)
                        y += rowHeight()
                        progress(++done, total)
                    }
                    start += chunk.size
                }
                pdf.finishPage(page.page)
            }
        }

        private fun rowHeight() = font * ROW_SCALE

        /** Pehli kuch rows ke sabse lambe text se column ki chaudai, had ke andar. */
        private fun measure() {
            val sample = source.rows(0, minOf(SAMPLE_ROWS, rows))
            val columns = maxOf(heading?.size ?: 0, sample.maxOfOrNull { it.cells.size } ?: 0)
            paint.textSize = FONT_PT
            bold.textSize = FONT_PT
            widths = FloatArray(columns) { column ->
                val head = heading?.getOrNull(column)?.let(bold::measureText) ?: 0f
                val body = sample.maxOfOrNull { row ->
                    row.cells.getOrNull(column)?.let(paint::measureText) ?: 0f
                } ?: 0f
                (maxOf(head, body) + 2 * CELL_PAD).coerceIn(MIN_COLUMN, MAX_COLUMN)
            }
            // Khaali aakhri columns (sirf format wale) page na lein.
            val used = widths.indices.lastOrNull { column ->
                heading?.getOrNull(column)?.isNotBlank() == true ||
                    sample.any { it.cells.getOrNull(column)?.isNotBlank() == true }
            } ?: 0
            widths = widths.copyOf(used + 1)
            val room = PAGE_WIDTH - 2 * MARGIN
            val shrink = (room / widths.sum()).coerceIn(MIN_FONT_PT / FONT_PT, 1f)
            font = FONT_PT * shrink
            for (i in widths.indices) widths[i] *= shrink
            paint.textSize = font
            bold.textSize = font
        }

        /** Columns ke hisse jo ek page ki chaudai me aayen. Har hisse me kam se kam ek column. */
        private fun bands(): List<IntRange> {
            val room = PAGE_WIDTH - 2 * MARGIN
            val bands = ArrayList<IntRange>()
            var first = 0
            var used = 0f
            widths.forEachIndexed { column, width ->
                if (used + width > room && column > first) {
                    bands += first until column
                    first = column
                    used = 0f
                }
                used += width
            }
            bands += first until widths.size.coerceAtLeast(1)
            return bands
        }

        private fun newPage(band: IntRange, number: Int, bands: Int): OpenPage {
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pdf.pages.size + 1).create()
            val page = pdf.startPage(info)
            val canvas = page.canvas
            var top = MARGIN
            val label = listOfNotNull(
                title.takeIf { it.isNotEmpty() },
                if (bands > 1) "${XlsxCell.columnName(band.first)}–${XlsxCell.columnName(band.last)}" else null,
            ).joinToString("  ·  ")
            if (label.isNotEmpty() || number > 0) {
                bold.textSize = TITLE_PT
                canvas.drawText(label, MARGIN, top + TITLE_PT, bold)
                bold.textSize = font
                top += TITLE_PT * 2
            }
            heading?.let {
                drawRow(canvas, it, band, top, bold, filled = true)
                top += rowHeight()
            }
            return OpenPage(page, top)
        }

        private fun drawRow(
            canvas: Canvas,
            cells: List<String>,
            band: IntRange,
            y: Float,
            text: TextPaint,
            filled: Boolean,
        ) {
            var x = MARGIN
            val bottom = y + rowHeight()
            val right = MARGIN + band.sumOf { widths.getOrElse(it) { 0f }.toDouble() }.toFloat()
            if (filled) canvas.drawRect(MARGIN, y, right, bottom, fill)
            val baseline = y + (rowHeight() + font) / 2 - font * 0.15f
            for (column in band) {
                val width = widths.getOrElse(column) { MIN_COLUMN }
                val value = cells.getOrNull(column).orEmpty()
                if (value.isNotEmpty()) {
                    val flat = value.replace('\n', ' ')
                    val shown = TextUtils.ellipsize(flat, text, width - 2 * CELL_PAD, TextUtils.TruncateAt.END)
                    val textWidth = text.measureText(shown, 0, shown.length)
                    val left = if (NUMBER.matches(value.trim())) x + width - CELL_PAD - textWidth else x + CELL_PAD
                    canvas.drawText(shown, 0, shown.length, left, baseline, text)
                }
                canvas.drawLine(x, y, x, bottom, line)
                x += width
            }
            canvas.drawLine(x, y, x, bottom, line)
            canvas.drawLine(MARGIN, y, x, y, line)
            canvas.drawLine(MARGIN, bottom, x, bottom, line)
        }
    }

    private class OpenPage(val page: PdfDocument.Page, val top: Float)
}

/** Excel me header A, B, C hota hai aur bina naam wali CSV me "Column 1". Asli naam hon tabhi PDF me upar dikhao. */
internal fun isNamedHeader(header: List<String>): Boolean = header.isNotEmpty() &&
    header != List(header.size, XlsxCell::columnName) &&
    header != List(header.size) { "Column ${it + 1}" }
