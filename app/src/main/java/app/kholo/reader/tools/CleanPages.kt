package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.filter.FilterFactory
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/** Scan aam taur par 150–300 DPI ke hote hain. 200 par akshar saaf rehte hain aur page ~15 MB RAM leta hai. */
internal const val CLEAN_DPI = 200

/** Render ek samay ek hi page, par saaf karna aur JPEG saath chalte hain. Kam RAM wale phone ke liye do hi. */
internal const val CLEAN_WORKERS = 2

private const val CLEAN_QUALITY = 80

/** Review screen ki tasveer: page saaf dikhe, par 60 page bhi kuch hi MB me. */
private const val PREVIEW_SIDE = 900
private const val PREVIEW_QUALITY = 75

/** Page pankti-pankti badalta hai, taaki poore page ki doosri copy RAM me na bane. */
private const val STRIP_ROWS = 64

/** B&W ki seema Otsu se aati hai, par bahut halka ya bahut gehra page bhi theek rahe. */
private const val INK_MIN = 110
private const val INK_MAX = 200
private const val PIXELS_PER_BYTE = 8
private const val TOP_BIT = 0x80
private const val CCITT_G4 = -1
private const val CORNER_COUNT = 4

/** Poora page, page ke hisse me: kone jaise [SheetCut.corners] rakhta hai. */
private val WHOLE_PAGE = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

/** A4 ki chaudai, jaise photos se bani PDF me: kata kaagaz apni shakal me, print ke laayak chaudai par. */
private const val SHEET_WIDTH = 595.28f

/**
 * Ek kaagaz kaise kata: [corners] render hue page ke hisse me (0 se 1; x0, y0 ... x3, y3: upar-baayan se ghadi ki
 * disha me), null ka matlab poora page. [turn] seedha karne ke liye ghadi ki disha me degree.
 */
internal class SheetCut(val corners: FloatArray?, val turn: Int) {
    val changesShape: Boolean get() = corners != null || turn % FULL_TURN != 0
}

/** Saaf page ki file aur naap. [bilevel] me file CCITT G4 hai, warna JPEG. */
internal class PageOutput(val file: File, val width: Int, val height: Int, val bilevel: Boolean)

/** Page ke baare me jo review aur PDF ko chahiye: khaali hai, gandagi mili. */
internal class PageFacts(val blank: Boolean, val found: Boolean)

/**
 * Review ka ek page. [output] null ho to kuch badla hi nahi, aur PDF me asli page jaata hai. [keepOriginal] user ka
 * "pehle jaisa rakho".
 */
internal class DraftPage(
    val source: Int,
    val cut: SheetCut,
    val output: PageOutput?,
    val preview: File,
    val facts: PageFacts,
    val keepOriginal: Boolean = false,
) {
    fun kept(keep: Boolean) = DraftPage(source, cut, output, preview, facts, keep)
}

/** Review ke liye saare page, jis choice se bane. */
/** [readerNotReady]: page padhne ka model nahi mila, rukh sirf andaaze se lage. Review me warning dikhti hai. */
internal class CleanDraft(val choice: CleanChoice, val pages: List<DraftPage>, val readerNotReady: Boolean = false)

/**
 * Smart Page ke kadam: render hue page me kaagaz dhoondhna ([cuts]), aur har kaagaz ko kaat, seedha ghuma kar saaf
 * karna ([page]). [newFile] temp file deta hai jo screen band hone par mit jati hai. [reader] page padh kar rukh
 * pakka karta hai; null ho to andaaza.
 */
internal class CleanPages(
    private val choice: CleanChoice,
    private val newFile: (String) -> File,
    private val reader: TextTurn?,
) {
    /** Page me alag-alag kaagaz (kram se) aur har ek ka rukh. Kaatne ko kuch na ho to poora page. */
    fun cuts(rendered: Bitmap): List<SheetCut> {
        val (pixels, width, height) = smallPixels(rendered)
        val sheets = if (CleanFix.Crop in choice) findPapers(pixels, width, height) else emptyList()
        val corners: List<FloatArray?> = sheets.map { found ->
            FloatArray(found.size) { found[it] / if (it % 2 == 0) width else height }
        }.ifEmpty { listOf(null) }
        return corners.map { SheetCut(it, if (CleanFix.Straighten in choice) turnOf(rendered, it) else 0) }
    }

    /** Ek kaagaz kaat kar, ghuma kar, saaf karke draft page. [rendered] ko yeh nahi mitata. */
    fun page(rendered: Bitmap, source: Int, cut: SheetCut): DraftPage {
        val sheet = cutAndTurn(rendered, cut, maxSide = 0)
        try {
            val plan = planOf(sheet)
            val preview = newFile(".jpg")
            val result = cleaned(sheet, plan, cut.changesShape)
            val output = if (result == null) {
                preview(sheet, preview)
                null
            } else {
                val (bytes, page) = result
                preview(page, preview)
                val file = newFile(if (choice.blackWhite) ".g4" else ".jpg").apply { writeBytes(bytes) }
                PageOutput(file, page.width, page.height, choice.blackWhite).also { if (page !== sheet) page.recycle() }
            }
            return DraftPage(source, cut, output, preview, PageFacts(plan.blank, plan.found && output != null))
        } finally {
            if (sheet !== rendered) sheet.recycle()
        }
    }

    /** Kata kaagaz kis taraf seedha hoga: andaaze se disha, aur ML Kit se kaun sa sira upar. */
    private fun turnOf(rendered: Bitmap, corners: FloatArray?): Int {
        val sheet = cutAndTurn(rendered, SheetCut(corners, 0), maxSide = PLAN_SIDE * 2)
        try {
            val (pixels, width, height) = smallPixels(sheet)
            val guess = pageTurn(pixels, width, height)
            val sideways = guess.sideways ?: return 0
            val (first, second) = if (sideways) QUARTER to THREE_QUARTERS else 0 to HALF_TURN
            return reader?.better(sheet, first, second) ?: if (sideways) guess.turn else 0
        } finally {
            if (sheet !== rendered) sheet.recycle()
        }
    }

    /** Saaf page ki file aur aakhri tasveer, ya null agar kuch badla hi nahi. */
    private fun cleaned(bitmap: Bitmap, plan: CleanPlan, shaped: Boolean): Pair<ByteArray, Bitmap>? {
        val dots = CleanFix.Dots in choice
        // Kaatna, roshni, gandagi ya tedhapan ho to page pakka badlega. Sirf daane hon to dekhna padega.
        val sure = shaped || choice.light || plan.found || plan.tilt != 0f
        if (!sure && !dots) return null
        val painter = PlanPainter(plan, bitmap.width, bitmap.height)
        val dark = if (dots) ByteArray(bitmap.width * bitmap.height) else null
        paint(bitmap, painter, dark)
        val specks = if (dark != null) clearSpecks(bitmap, painter, dark) else 0
        return if (sure || specks > 0) finish(bitmap, plan, painter) else null
    }

    /** Badle page ko tez karke, tedhapan seedha karke file aur aakhri tasveer. */
    private fun finish(bitmap: Bitmap, plan: CleanPlan, painter: PlanPainter): Pair<ByteArray, Bitmap> {
        sharpenPage(bitmap, plan)
        val page = if (plan.tilt != 0f) bitmap.straightened(plan.tilt, plan.paper) else bitmap
        val bytes = if (choice.blackWhite) {
            bilevel(page, otsu(painter.histogram).coerceIn(INK_MIN, INK_MAX))
        } else {
            ByteArrayOutputStream().also { page.compress(Bitmap.CompressFormat.JPEG, CLEAN_QUALITY, it) }.toByteArray()
        }
        return bytes to page
    }

    private fun planOf(bitmap: Bitmap): CleanPlan {
        val (pixels, width, height) = smallPixels(bitmap)
        return planPage(pixels, width, height, choice)
    }

    private fun paint(bitmap: Bitmap, painter: PlanPainter, dark: ByteArray?) {
        val width = bitmap.width
        val rows = IntArray(width * STRIP_ROWS)
        var top = 0
        while (top < bitmap.height) {
            val count = minOf(STRIP_ROWS, bitmap.height - top)
            bitmap.getPixels(rows, 0, width, 0, top, width, count)
            for (row in 0 until count) painter.paint(rows, row * width, top + row, dark)
            bitmap.setPixels(rows, 0, width, 0, top, width, count)
            top += count
        }
    }

    private fun sharpenPage(bitmap: Bitmap, plan: CleanPlan) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        sharpen(pixels, bitmap.width, bitmap.height, plan)
        bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }

    /** Akele daane kaagaz ke rang ke ho jaate hain. Kitne mite, woh lautata hai. */
    private fun clearSpecks(bitmap: Bitmap, painter: PlanPainter, dark: ByteArray): Int {
        val width = bitmap.width
        val marks = speckles(dark, width, bitmap.height)
        var count = 0
        for (at in marks.indices) {
            if (marks[at].toInt() == 0) continue
            bitmap.setPixel(at % width, at / width, painter.paperAt(at % width, at / width))
            count++
        }
        return count
    }
}

/** Page ki chhoti copy ke pixel aur naap, analysis ke liye. */
private fun smallPixels(bitmap: Bitmap): Triple<IntArray, Int, Int> {
    val scale = PLAN_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
    val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    val small = bitmap.scale(width, height)
    val pixels = IntArray(width * height)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    if (small !== bitmap) small.recycle()
    return Triple(pixels, width, height)
}

/**
 * Kaagaz ko render se seedha kaat kar ghumaya hua naya bitmap; kuch na badle to wahi [rendered]. [maxSide] 0 se
 * bada ho to itne lambe kinare tak chhota.
 */
internal fun cutAndTurn(rendered: Bitmap, cut: SheetCut, maxSide: Int): Bitmap {
    if (!cut.changesShape && (maxSide <= 0 || maxOf(rendered.width, rendered.height) <= maxSide)) return rendered
    val full = cut.corners ?: WHOLE_PAGE
    val corners = FloatArray(full.size) { full[it] * if (it % 2 == 0) rendered.width else rendered.height }
    val (fullWidth, fullHeight) = paperSize(corners)
    val shrink = if (maxSide > 0) minOf(1f, maxSide.toFloat() / maxOf(fullWidth, fullHeight)) else 1f
    val w = (fullWidth * shrink).roundToInt().coerceAtLeast(1).toFloat()
    val h = (fullHeight * shrink).roundToInt().coerceAtLeast(1).toFloat()
    val quarter = cut.turn % HALF_TURN != 0
    val out = createBitmap((if (quarter) h else w).toInt(), (if (quarter) w else h).toInt())
    val matrix = Matrix().apply {
        setPolyToPoly(corners, 0, floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, CORNER_COUNT)
        postRotate(cut.turn.toFloat())
        when ((cut.turn % FULL_TURN + FULL_TURN) % FULL_TURN) {
            QUARTER -> postTranslate(h, 0f)
            HALF_TURN -> postTranslate(w, h)
            THREE_QUARTERS -> postTranslate(0f, w)
        }
    }
    Canvas(out).apply {
        drawColor(Color.WHITE)
        drawBitmap(rendered, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return out
}

/** Review ke liye chhoti JPEG. */
private fun preview(page: Bitmap, file: File) {
    val scale = minOf(1f, PREVIEW_SIDE.toFloat() / maxOf(page.width, page.height))
    val small = if (scale < 1f) {
        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
        page.scale(width, (page.height * scale).roundToInt().coerceAtLeast(1))
    } else {
        page
    }
    file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, PREVIEW_QUALITY, it) }
    if (small !== page) small.recycle()
}

/** Page ko [tilt] ulta ghuma kar seedhi nayi tasveer. Kone [fill] se bharte hain. */
private fun Bitmap.straightened(tilt: Float, fill: Int): Bitmap {
    val out = createBitmap(width, height)
    out.eraseColor(fill)
    Canvas(out).apply {
        rotate(-tilt, width / 2f, height / 2f)
        drawBitmap(this@straightened, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return out
}

/**
 * Review ke baad PDF: har draft page kram se, ek ke baad ek. "Pehle jaisa" ya na badle page asli page ki copy hain.
 * Khaali page hatana chuna ho to woh nahi jaate, par PDF kabhi khaali nahi banti.
 */
internal fun PdfTools.saveDraft(source: File, draft: CleanDraft, out: File, progress: ToolProgress) {
    rebuild(source, out) { original, result ->
        val pages = draft.pages
        pages.forEachIndexed { index, page ->
            progress(index, pages.size)
            val drop = page.facts.blank && CleanFix.Blank in draft.choice && !page.keepOriginal
            val lastChance = index == pages.lastIndex && result.numberOfPages == 0
            if (!drop || lastChance) addDraftPage(original, result, page)
        }
    }
}

private fun addDraftPage(source: PDDocument, result: PDDocument, page: DraftPage) {
    val original = source.getPage(page.source)
    val output = page.output
    if (output == null || page.keepOriginal) {
        result.importPage(original)
        return
    }
    val visible = VisiblePage(original)
    val box = when {
        page.cut.corners != null -> PDRectangle(SHEET_WIDTH, SHEET_WIDTH * output.height / output.width)
        page.cut.turn % HALF_TURN != 0 -> PDRectangle(visible.height, visible.width)
        else -> PDRectangle(visible.width, visible.height)
    }
    val bytes = output.file.readBytes()
    val picture = if (output.bilevel) {
        bilevelImage(result, bytes, output.width, output.height)
    } else {
        JPEGFactory.createFromByteArray(result, bytes)
    }
    val made = PDPage(box)
    result.addPage(made)
    PDPageContentStream(result, made).use { it.drawImage(picture, 0f, 0f, box.width, box.height) }
}

/**
 * Kaala-safed page CCITT G4 me: fax wala tareeka, jo kaagaz ke page ko JPEG se kai guna chhota rakhta hai.
 * Kaala pixel 1 bit, jaisa PDFBox ka apna CCITTFactory karta hai.
 */
private fun bilevel(bitmap: Bitmap, limit: Int): ByteArray {
    val width = bitmap.width
    val height = bitmap.height
    val rowBytes = (width + PIXELS_PER_BYTE - 1) / PIXELS_PER_BYTE
    val packed = ByteArray(rowBytes * height)
    val row = IntArray(width)
    for (y in 0 until height) {
        bitmap.getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            val pixel = row[x]
            if (luma(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) >= limit) continue
            val at = y * rowBytes + x / PIXELS_PER_BYTE
            packed[at] = (packed[at].toInt() or (TOP_BIT ushr (x % PIXELS_PER_BYTE))).toByte()
        }
    }
    val encoded = ByteArrayOutputStream()
    FilterFactory.INSTANCE.getFilter(COSName.CCITTFAX_DECODE)
        .encode(ByteArrayInputStream(packed), encoded, faxParams(width, height), 0)
    return encoded.toByteArray()
}

private fun faxParams(width: Int, height: Int) = COSDictionary().apply {
    setInt(COSName.COLUMNS, width)
    setInt(COSName.ROWS, height)
}

private fun bilevelImage(doc: PDDocument, encoded: ByteArray, width: Int, height: Int): PDImageXObject {
    val image = PDImageXObject(
        doc,
        ByteArrayInputStream(encoded),
        COSName.CCITTFAX_DECODE,
        width,
        height,
        1,
        PDDeviceGray.INSTANCE,
    )
    val params = faxParams(width, height).apply { setInt(COSName.K, CCITT_G4) }
    image.cosObject.setItem(COSName.DECODE_PARMS, params)
    return image
}
