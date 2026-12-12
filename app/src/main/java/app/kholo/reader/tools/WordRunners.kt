package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import app.kholo.reader.R
import app.kholo.reader.convert.DocumentLoader
import app.kholo.reader.convert.DocumentPdfWriter
import app.kholo.reader.convert.DocxWriter
import app.kholo.reader.convert.PageParagraph
import app.kholo.reader.convert.WordRun
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.word.cleanDocx
import app.kholo.reader.word.compressDocx
import app.kholo.reader.word.mergeDocx
import app.kholo.reader.word.replaceInDocx
import app.kholo.reader.word.unlockDocx
import java.io.File
import java.io.IOException

/** A4, points me. Photo se bani Word file isi page par. */
private const val A4_WIDTH = 595f
private const val A4_HEIGHT = 842f
private const val BODY_TEXT_PT = 11f

/** Poore page ki photo me chhote akshar bhi padhe jayen, isliye aam OCR se bada. */
private const val DOCUMENT_OCR_SIDE = 2000

private const val WORD_IMAGE_DPI = 150
private const val WORD_IMAGE_QUALITY = 88
private const val POINTS_PER_INCH = 72

/** Har photo ka text, padhne ke kram me, ek Word file me. Har photo naye page se. */
internal object ScanToWordRunner : ToolRunner {
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile(extension)
        val photos = job.inputs
        var found = false
        var notReady = false
        job.newOcr().use { ocr ->
            DocxWriter(out, job.newFile(".xml"), A4_WIDTH, A4_HEIGHT).use { writer ->
                photos.forEachIndexed { index, input ->
                    progress(index, photos.size)
                    val paragraphs = readPhoto(job, input, ocr)
                    paragraphs.forEachIndexed { number, text ->
                        writer.paragraph(plain(text), newPage = index > 0 && number == 0)
                    }
                    found = found || paragraphs.isNotEmpty()
                }
                writer.finish()
            }
            notReady = ocr.notReady
        }
        progress(photos.size, photos.size)
        val note = when {
            !found && notReady -> R.string.word_reader_not_ready
            !found -> R.string.scan_word_none
            else -> R.string.scan_word_check
        }
        return ToolOutput(out, note)
    }

    private fun readPhoto(job: ToolJob, input: ToolInput, ocr: PageOcr): List<String> {
        val photo = loadPhoto(job.opener(input), DOCUMENT_OCR_SIDE) ?: throw IOException("unreadable photo")
        try {
            return ocr.paragraphs(photo, DOCUMENT_OCR_SIDE).orEmpty().map(String::trim).filter(String::isNotEmpty)
        } finally {
            photo.recycle()
        }
    }

    private fun plain(text: String) = PageParagraph(listOf(WordRun(text, false, false, BODY_TEXT_PT)), 0, false, 0f)
}

/** Word ke andar ki photos chhoti. Bachat na ho to asli file hi, saaf sandesh ke saath. */
internal object CompressWordRunner : ToolRunner {
    override val suffix = "small"
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val source = job.source()
        val out = job.newFile(extension)
        compressDocx(source, out, progress)
        if (out.length() >= source.length()) {
            source.copyTo(out, overwrite = true)
            return ToolOutput(out, R.string.word_already_small)
        }
        return ToolOutput(out)
    }
}

internal object MergeWordRunner : ToolRunner {
    override val suffix = "merged"
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val inputs = job.inputs
        val files = inputs.mapIndexed { index, input ->
            progress(index, inputs.size * 2)
            job.copy(input, extension)
        }
        val out = job.newFile(extension)
        mergeDocx(files, out) { done, total -> progress(inputs.size + done * inputs.size / total, inputs.size * 2) }
        return ToolOutput(out)
    }
}

/** Har page ki JPG, naam `notes-page-2.jpg`. Pehle Word se PDF (wahi jo Word to PDF banata hai), phir har page. */
internal object WordToImagesRunner : ToolRunner {
    override val mime = JPEG_MIME
    override val extension = ".jpg"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val pdf = job.newFile()
        DocumentLoader(job::newFile).load(job.source()).use { document ->
            DocumentPdfWriter(document.images) { done, total -> progress(done, total * 2) }.write(document.parsed, pdf)
        }
        val files = mutableListOf<File>()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                for (index in 0 until renderer.pageCount) {
                    progress(renderer.pageCount + index, renderer.pageCount * 2)
                    files += renderer.openPage(index).use { page -> savePage(job, page, index) }
                }
            }
        }
        pdf.delete()
        return ToolOutput(files, name = files.singleOrNull()?.name ?: "${job.baseName}-images")
    }

    private fun savePage(job: ToolJob, page: PdfRenderer.Page, index: Int): File {
        val bitmap = createBitmap(
            (page.width * WORD_IMAGE_DPI / POINTS_PER_INCH).coerceAtLeast(1),
            (page.height * WORD_IMAGE_DPI / POINTS_PER_INCH).coerceAtLeast(1),
        )
        try {
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val file = job.newFile(extension)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, WORD_IMAGE_QUALITY, it) }
            return job.named(file, "${job.baseName}-page-${index + 1}.jpg")
        } finally {
            bitmap.recycle()
        }
    }
}

internal class UnlockWordRunner(private val password: String) : ToolRunner {
    override val suffix = "unlocked"
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        progress(0, 1)
        val source = job.source()
        // Khuli hui file bhi job ki temp file hai, isliye Cancel par woh bhi mitti hai.
        unlockDocx(source, password, job::newFile)?.let { return ToolOutput(it) }
        val out = job.newFile(extension)
        source.copyTo(out, overwrite = true)
        return ToolOutput(out, R.string.word_no_password)
    }
}

internal object CleanWordRunner : ToolRunner {
    override val suffix = "clean"
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        progress(0, 1)
        val out = job.newFile(extension)
        cleanDocx(job.source(), out)
        return ToolOutput(out, R.string.word_clean_done)
    }
}

internal class ReplaceWordRunner(private val find: String, private val replace: String) : ToolRunner {
    override val suffix = "edited"
    override val mime = DOCX_MIME
    override val extension = ".docx"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        progress(0, 1)
        val out = job.newFile(extension)
        val count = replaceInDocx(job.source(), out, find, replace)
        return if (count == 0) ToolOutput(out, R.string.replace_none) else ToolOutput(out, R.string.replace_done, count)
    }
}
