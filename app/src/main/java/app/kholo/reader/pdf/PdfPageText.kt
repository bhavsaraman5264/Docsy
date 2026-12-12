package app.kholo.reader.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Size
import androidx.core.graphics.createBitmap
import androidx.pdf.PdfDocument
import app.kholo.reader.core.ocr.OCR_SIDE
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.speech.PageTextSource
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Isse kam akshar ho to page scan maana jata hai (sirf page number ya mohar). */
private const val MIN_TEXT_LETTERS = 12

/**
 * PDF ke page ka text. Pehle PDF ka apna text; scan wale page par woh hota hi nahi, tab page ki tasveer ka OCR.
 * Read Aloud aur Summary dono yahi use karte hain.
 */
class PdfPageText(
    private val document: PdfDocument,
    context: Context,
    private val io: CoroutineDispatcher,
) : PageTextSource, AutoCloseable {
    private val ocr = PageOcr(context)

    override suspend fun text(page: Int): String {
        val own = ownText(page)
        if (own.count(Char::isLetter) >= MIN_TEXT_LETTERS) return own
        return scannedText(page) ?: own
    }

    @Suppress("TooGenericExceptionCaught") // Purana PDF engine ya band hua process kuch bhi phenk sakta hai.
    private suspend fun ownText(page: Int): String = try {
        document.getPageContent(page)?.textContents?.joinToString("\n") { it.text }.orEmpty()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: RuntimeException) {
        ""
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun scannedText(page: Int): String? = try {
        val info = document.getPageInfo(page)
        val scale = OCR_SIDE.toFloat() / maxOf(info.width, info.height, 1)
        val size = Size((info.width * scale).toInt().coerceAtLeast(1), (info.height * scale).toInt().coerceAtLeast(1))
        val rendered = document.getPageBitmapSource(page).use { it.getBitmap(size) }
        val paper = onWhite(rendered)
        try {
            withContext(io) { ocr.read(paper) }
        } finally {
            paper.recycle()
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: RuntimeException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** Engine ki tasveer ka khaali hissa paardarshi hota hai. OCR use kaala samajhta hai, isliye safed kaagaz par. */
    private fun onWhite(page: Bitmap): Bitmap {
        val paper = createBitmap(page.width, page.height).apply { eraseColor(Color.WHITE) }
        Canvas(paper).drawBitmap(page, 0f, 0f, null)
        page.recycle()
        return paper
    }

    override fun close() = ocr.close()
}
