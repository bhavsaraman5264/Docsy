package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.IOException
import kotlin.math.ceil

private const val TEXT_PX = 96f
private const val TEXT_PAD = 0.15f
private const val MAX_TEXT_PX = 4096f
private const val PHOTO_QUALITY = 0.9f

/** Kaale dabbe wala page itne DPI ki tasveer banta hai: padhne laayak, par file bahut badi nahi. */
private const val BURN_DPI = 150
private const val BURN_QUALITY = 0.85f

/**
 * Editor ke nishaan asli PDF par: text, photo aur sign tasveer ki tarah, safed dabba bhara hua chaukor. Jis page par
 * kaala dabba hai woh poora tasveer banta hai, taaki chhupa number copy ya search se bhi na mile.
 */
internal class MarksRunner(private val marks: List<PageMark>, override val suffix: String) : ToolRunner {
    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val out = job.newFile()
        val byPage = marks.groupBy(PageMark::page)
        job.pdf.edit(job.source(), out) { doc ->
            // Ek hi sign do page par lage to PDF me ek hi baar judta hai.
            val images = HashMap<Bitmap, PDImageXObject>()
            byPage.entries.forEachIndexed { done, (index, list) ->
                progress(done, byPage.size)
                val covers = list.filter { it.look == MarkLook.Black }
                val page = if (covers.isEmpty()) doc.getPage(index) else doc.burnCovers(index, covers, job)
                doc.drawOn(page) { stream, visible ->
                    list.forEach { mark ->
                        stream.draw(mark, visible) { images.getOrPut(it.bitmap) { doc.image(it) } }
                    }
                }
            }
        }
        return ToolOutput(out)
    }
}

private fun PDPageContentStream.draw(mark: PageMark, page: VisiblePage, image: (MarkLook.Picture) -> PDImageXObject) {
    val box = mark.box
    val x = box.x * page.width
    val y = (1f - box.y - box.h) * page.height
    val width = box.w * page.width
    val height = box.h * page.height
    when (val look = mark.look) {
        is MarkLook.Picture -> drawImage(image(look), x, y, width, height)
        MarkLook.White -> {
            setNonStrokingColor(1f, 1f, 1f)
            addRect(x, y, width, height)
            fill()
        }
        // Page ki tasveer me pehle hi lag chuka hai.
        MarkLook.Black -> Unit
    }
}

private fun PDDocument.image(look: MarkLook.Picture): PDImageXObject = if (look.seeThrough) {
    LosslessFactory.createFromImage(this, look.bitmap)
} else {
    JPEGFactory.createFromImage(this, look.bitmap, PHOTO_QUALITY)
}

/** Page ki jagah uski tasveer, kaale dabbon ke saath. Is page ke link aur form ke dabbe bhi chale jaate hain. */
private fun PDDocument.burnCovers(index: Int, covers: List<PageMark>, job: ToolJob): PDPage {
    val old = getPage(index)
    val visible = VisiblePage(old)
    val bitmap = job.pageImage(index, BURN_DPI) ?: throw IOException("page not drawn")
    val image = try {
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { color = Color.BLACK }
        covers.forEach {
            val box = it.box
            val w = bitmap.width
            val h = bitmap.height
            canvas.drawRect(box.x * w, box.y * h, (box.x + box.w) * w, (box.y + box.h) * h, paint)
        }
        JPEGFactory.createFromImage(this, bitmap, BURN_QUALITY)
    } finally {
        bitmap.recycle()
    }
    val page = PDPage(PDRectangle(visible.width, visible.height))
    PDPageContentStream(this, page).use { it.drawImage(image, 0f, 0f, visible.width, visible.height) }
    pages.insertBefore(page, old)
    pages.remove(old)
    return page
}

/** Text ki tasveer. Android khud likhta hai, isliye Hindi ke sanyukt akshar bhi sahi aate hain. */
internal fun textPicture(text: String, color: Int): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        typeface = Typeface.DEFAULT
        textSize = TEXT_PX
    }
    val lines = text.lines()
    val widest = lines.maxOf(paint::measureText)
    if (widest > MAX_TEXT_PX) paint.textSize *= MAX_TEXT_PX / widest
    val metrics = paint.fontMetrics
    val lineHeight = metrics.descent - metrics.ascent
    val pad = paint.textSize * TEXT_PAD
    val width = ceil(lines.maxOf(paint::measureText) + pad * 2).toInt().coerceAtLeast(1)
    val height = ceil(lineHeight * lines.size + pad * 2).toInt().coerceIn(1, MAX_TEXT_PX.toInt())
    val bitmap = createBitmap(width, height)
    val canvas = Canvas(bitmap)
    lines.forEachIndexed { row, line -> canvas.drawText(line, pad, pad + row * lineHeight - metrics.ascent, paint) }
    return bitmap
}
