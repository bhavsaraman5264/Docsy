package app.kholo.reader.tools

import android.graphics.Bitmap
import app.kholo.reader.R
import app.kholo.reader.convert.EMU_PER_INCH
import app.kholo.reader.convert.MAX_SHEET_ROWS
import app.kholo.reader.convert.PlacedWord
import app.kholo.reader.convert.PptxWriter
import app.kholo.reader.convert.SheetPdfWriter
import app.kholo.reader.convert.guessTable
import app.kholo.reader.convert.writeXlsx
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.table.TableFiles
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

private const val SLIDE_DPI = 150
private const val SLIDE_QUALITY = 85
private const val SLIDE_WORKERS = 2

/** Scan wale page ka text padhne ke liye page itna saaf. */
private const val TABLE_OCR_DPI = 200
private const val TABLE_OCR_SIDE = 2048

/** OCR ke shabd fraction me aate hain. Table ke hisaab ke liye page ko itna chauda maan lete hain. */
private const val OCR_PAGE_WIDTH = 1000f

/** Excel ya CSV ki har sheet table wali PDF. Bahut lambi sheet ki aage ki rows chhoot jati hain, note ke saath. */
internal object ExcelToPdfRunner : ToolRunner {
    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile()
        // XLSX ki rows background me SQLite me jati hain. Kaam khatam hote hi yeh scope bhi band.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val result = try {
            TableFiles.open(job.source(), job::newFile, scope).use { SheetPdfWriter(progress).write(it, out) }
        } finally {
            scope.cancel()
        }
        return if (result.cut) ToolOutput(out, R.string.sheet_rows_cut, MAX_SHEET_ROWS) else ToolOutput(out)
    }
}

/**
 * PDF ke text ki jagah dekh kar table banata hai, sab pages ek sheet me (bank statement ke kai page ek hi table).
 * Scan wale page ka text OCR se padhte hain.
 */
internal object PdfToExcelRunner : ToolRunner {
    override val mime = XLSX_MIME
    override val extension = ".xlsx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile(extension)
        val pages = job.state.pageCount
        val rows = ArrayList<List<String>>()
        var ocr: PageOcr? = null
        try {
            job.pdf.read(job.source()) { doc ->
                if (doc.isEncrypted && !doc.currentAccessPermission.canExtractContent()) throw PdfRestricted()
                val reader = PageWords()
                for (page in 0 until pages) {
                    progress(page, pages)
                    val (words, width) = reader.words(doc, page)
                    rows += if (words.isNotEmpty()) {
                        guessTable(words, width)
                    } else {
                        guessTable(ocrWords(job, page, ocr ?: job.newOcr().also { ocr = it }), OCR_PAGE_WIDTH)
                    }
                }
            }
        } finally {
            ocr?.close()
        }
        writeXlsx(out, rows)
        val note = when {
            rows.isNotEmpty() -> R.string.excel_check_note
            ocr?.notReady == true -> R.string.word_reader_not_ready
            else -> R.string.text_none_found
        }
        return ToolOutput(out, note)
    }

    private fun ocrWords(job: ToolJob, page: Int, ocr: PageOcr): List<PlacedWord> {
        val bitmap = job.pageImage(page, TABLE_OCR_DPI) ?: return emptyList()
        val tall = OCR_PAGE_WIDTH * bitmap.height / bitmap.width.coerceAtLeast(1)
        val lines = try {
            ocr.words(bitmap, TABLE_OCR_SIDE)
        } finally {
            bitmap.recycle()
        }
        return lines.orEmpty().flatten().map { word ->
            val left = word.left * OCR_PAGE_WIDTH
            val top = word.top * tall
            PlacedWord(word.text, left, left + word.width * OCR_PAGE_WIDTH, top, top + word.height * tall)
        }
    }
}

/** PDFBox se ek page ke shabd aur unki jagah. Khaali jagah (space) par shabd toot-ta hai. */
private class PageWords : PDFTextStripper() {
    private val found = ArrayList<PlacedWord>()

    init {
        sortByPosition = true
    }

    fun words(doc: PDDocument, page: Int): Pair<List<PlacedWord>, Float> {
        found.clear()
        startPage = page + 1
        endPage = page + 1
        getText(doc)
        val box = doc.getPage(page).cropBox
        return found.toList() to box.width
    }

    override fun writeString(text: String, textPositions: List<TextPosition>) {
        var start = 0
        for (index in textPositions.indices) {
            if (textPositions[index].unicode.isBlank()) {
                add(textPositions.subList(start, index))
                start = index + 1
            }
        }
        add(textPositions.subList(start, textPositions.size))
    }

    private fun add(letters: List<TextPosition>) {
        if (letters.isEmpty()) return
        val text = letters.joinToString("") { it.unicode }.trim()
        if (text.isEmpty()) return
        val first = letters.first()
        val last = letters.last()
        val top = letters.minOf { it.yDirAdj - it.heightDir }
        val bottom = letters.maxOf { it.yDirAdj }
        found += PlacedWord(text, first.xDirAdj, last.xDirAdj + last.widthDirAdj, top, bottom)
    }
}

/**
 * Har page ek slide par tasveer ban kar. Slide ka aakar pehle page jaisa. Text badalne layak nahi, yeh user ko note
 * me batate hain.
 */
internal object PdfToPptRunner : ToolRunner {
    override val mime = PPTX_MIME
    override val extension = ".pptx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile(extension)
        val pages = job.state.pageCount
        progress(0, pages)
        val first = job.pageImage(0, SLIDE_DPI / 2) ?: throw IOException("unreadable page")
        val width = EMU_PER_INCH * first.width / (SLIDE_DPI / 2)
        val height = EMU_PER_INCH * first.height / (SLIDE_DPI / 2)
        first.recycle()
        PptxWriter(out, width, height).use { writer ->
            pipeline((0 until pages).toList(), SLIDE_WORKERS, { encodePage(job, it) }) { index, page ->
                writer.addPicture(page.jpeg, page.width, page.height)
                progress(index + 1, pages)
            }
            writer.finish()
        }
        return ToolOutput(out, R.string.ppt_pictures_note)
    }

    private fun encodePage(job: ToolJob, page: Int): EncodedPhoto {
        val bitmap = job.pageImage(page, SLIDE_DPI) ?: throw IOException("unreadable page")
        return try {
            val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, SLIDE_QUALITY, it) }
            EncodedPhoto(jpeg.toByteArray(), bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }
}
