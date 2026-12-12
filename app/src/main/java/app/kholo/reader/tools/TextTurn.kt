package app.kholo.reader.tools

import android.content.Context
import android.graphics.Bitmap
import app.kholo.reader.core.ocr.PageOcr

/** Ek rukh doosre se itna zyada padha jaye, aur kam se kam itne akshar, tabhi pakka. */
private const val READ_GAIN = 1.5f
private const val MIN_LETTERS = 20

/**
 * Page ka rukh text padh kar tay karta hai. Do rukh me page padha jata hai; jisme zyada akshar padhe jayein, wahi
 * seedha. Model na mile ya kuch atke to null, aur andaaza ([pageTurn]) chalta hai.
 */
internal class TextTurn(context: Context) : AutoCloseable {
    private val ocr = PageOcr(context)

    /** Model maanga gaya par Play Services ne abhi download nahi kiya (phone offline tha). Review me chhoti warning. */
    val notReady: Boolean get() = ocr.notReady

    /** [first] aur [second] (ghadi ki disha me degree) me se jis rukh me page padha jaye, ya null. */
    fun better(page: Bitmap, first: Int, second: Int): Int? {
        val one = letters(page, first) ?: return null
        val two = letters(page, second) ?: return null
        return when {
            one >= MIN_LETTERS && one >= two * READ_GAIN -> first
            two >= MIN_LETTERS && two >= one * READ_GAIN -> second
            else -> null
        }
    }

    private fun letters(page: Bitmap, turn: Int): Int? = ocr.read(page, turn)?.count(Char::isLetterOrDigit)

    override fun close() = ocr.close()
}
