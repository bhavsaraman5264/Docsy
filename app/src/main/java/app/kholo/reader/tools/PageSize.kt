package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.Color
import androidx.annotation.StringRes
import app.kholo.reader.R
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.util.Matrix

/** Kinare dhoondhne ke liye page itna saaf kaafi hai, aur jaldi banta hai. */
private const val TRIM_DPI = 50

/** Isse gehra pixel likha hua maana jata hai. Scan ka halka dhabba safed hi rahe. */
private const val INK_LEVEL = 225

/** Kate hue kinare ke baad itni jagah chhodte hain, taaki akshar kinare se na chipkein. */
private const val TRIM_PAD = 0.02f
private const val LETTER_WIDTH = 612f
private const val LETTER_HEIGHT = 792f
private const val RIGHT = 2
private const val TOP = 3

enum class PageFit(@param:StringRes val label: Int, val suffix: String) {
    A4(R.string.page_fit_a4, "a4"),
    Letter(R.string.page_fit_letter, "letter"),
    Trim(R.string.page_fit_trim, "cropped"),
}

/**
 * Har page A4 ya Letter par: asli page uske beech me, aakar bigade bina chhota ya bada. Trim me page ke khaali safed
 * kinare kat jate hain. Asli page ka kuch nahi mitta, sirf dikhne ka hissa ([PDPage.setCropBox]) badalta hai.
 */
internal class PageSizeRunner(private val fit: PageFit) : ToolRunner {
    override val suffix = fit.suffix

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val pages = job.state.pageCount
        // Page dekhna PdfRenderer ka kaam hai, isliye kinare PDF kholne se pehle hi naap lete hain.
        val trims = if (fit == PageFit.Trim) {
            List(pages) { page ->
                progress(page, pages * 2)
                job.pageImage(page, TRIM_DPI)?.let { bitmap ->
                    try {
                        inkBox(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } else {
            emptyList()
        }
        val out = job.newFile()
        var changed = 0
        val done = if (fit == PageFit.Trim) pages else 0
        job.pdf.edit(job.source(), out) { doc ->
            doc.pages.forEachIndexed { index, page ->
                progress(done + index, done + pages)
                val fixed = if (fit == PageFit.Trim) trim(page, trims.getOrNull(index)) else resize(doc, page)
                if (fixed) changed++
            }
        }
        return ToolOutput(out, if (changed == 0) R.string.page_fit_nothing else null)
    }

    private fun trim(page: PDPage, ink: MarkBox?): Boolean {
        if (ink == null) return false
        val crop = page.cropBox
        val edges = displayToPage(ink, crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height, page.rotation)
        page.cropBox = PDRectangle(edges.left, edges.bottom, edges.right - edges.left, edges.top - edges.bottom)
        return true
    }

    /** Page ko naye kaagaz ke beech rakhne wala ek transform, aur link ya form ke dabbe bhi saath khiskte hain. */
    private fun resize(doc: PDDocument, page: PDPage): Boolean {
        val crop = page.cropBox
        val (width, height) = paper(crop.width > crop.height)
        val scale = minOf(width / crop.width, height / crop.height)
        val dx = (width - crop.width * scale) / 2 - crop.lowerLeftX * scale
        val dy = (height - crop.height * scale) / 2 - crop.lowerLeftY * scale
        val already = floatArrayOf(crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height)
        if (already.contentEquals(floatArrayOf(0f, 0f, width, height))) return false
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, false).use {
            it.saveGraphicsState()
            it.transform(Matrix(scale, 0f, 0f, scale, dx, dy))
        }
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, false).use { it.restoreGraphicsState() }
        page.annotations.forEach { note ->
            val box = note.rectangle ?: return@forEach
            note.rectangle = PDRectangle(
                box.lowerLeftX * scale + dx,
                box.lowerLeftY * scale + dy,
                box.width * scale,
                box.height * scale,
            )
        }
        val paper = PDRectangle(width, height)
        page.mediaBox = paper
        page.cropBox = paper
        page.bleedBox = paper
        page.trimBox = paper
        page.artBox = paper
        return true
    }

    private fun paper(wide: Boolean): Pair<Float, Float> {
        val (short, long) = if (fit == PageFit.Letter) {
            LETTER_WIDTH to LETTER_HEIGHT
        } else {
            PDRectangle.A4.width to PDRectangle.A4.height
        }
        return if (wide) long to short else short to long
    }
}

/** Page ki tasveer me likhe hisse ka dabba, fraction me, thodi jagah chhod kar. Khaali page par null. */
internal fun inkBox(bitmap: Bitmap): MarkBox? {
    val width = bitmap.width
    val height = bitmap.height
    val row = IntArray(width)
    var left = width
    var right = -1
    var top = -1
    var bottom = -1
    for (y in 0 until height) {
        bitmap.getPixels(row, 0, width, 0, y, width, 1)
        var first = -1
        var last = -1
        for (x in 0 until width) {
            val pixel = row[x]
            val dark = Color.red(pixel) < INK_LEVEL || Color.green(pixel) < INK_LEVEL || Color.blue(pixel) < INK_LEVEL
            if (dark) {
                if (first < 0) first = x
                last = x
            }
        }
        if (first >= 0) {
            if (top < 0) top = y
            bottom = y
            left = minOf(left, first)
            right = maxOf(right, last)
        }
    }
    if (top < 0) return null
    val x0 = (left.toFloat() / width - TRIM_PAD).coerceAtLeast(0f)
    val y0 = (top.toFloat() / height - TRIM_PAD).coerceAtLeast(0f)
    val x1 = ((right + 1f) / width + TRIM_PAD).coerceAtMost(1f)
    val y1 = ((bottom + 1f) / height + TRIM_PAD).coerceAtMost(1f)
    return MarkBox(x0, y0, x1 - x0, y1 - y0)
}

private val FloatArray.left get() = this[0]
private val FloatArray.bottom get() = this[1]
private val FloatArray.right get() = this[RIGHT]
private val FloatArray.top get() = this[TOP]

/**
 * Screen par dikhe page (upar-baayen se fraction, ghumav ke baad) ka dabba PDF ke points me: `[llx, lly, urx, ury]`.
 * PDF ka page [rotation] degree ghadi ki disha me ghum kar dikhta hai, isliye kone ulte-palte hote hain.
 */
internal fun displayToPage(box: MarkBox, x: Float, y: Float, width: Float, height: Float, rotation: Int): FloatArray {
    val corners = listOf(box.x to box.y, (box.x + box.w) to (box.y + box.h)).map { (fx, fy) ->
        when (((rotation % FULL_TURN) + FULL_TURN) % FULL_TURN) {
            QUARTER_TURN -> (x + fy * width) to (y + fx * height)
            HALF_TURN -> (x + width - fx * width) to (y + fy * height)
            FULL_TURN - QUARTER_TURN -> (x + width - fy * width) to (y + height - fx * height)
            else -> (x + fx * width) to (y + height - fy * height)
        }
    }
    val xs = corners.map { it.first }
    val ys = corners.map { it.second }
    return floatArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
}
