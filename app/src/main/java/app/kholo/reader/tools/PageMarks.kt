package app.kholo.reader.tools

import android.graphics.Bitmap
import app.kholo.reader.core.ocr.OcrWord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val MIN_SIDE = 0.02f
private const val PICTURE_WIDTH = 0.4f
private const val PICTURE_MAX_HEIGHT = 0.3f
private const val COVER_WIDTH = 0.35f
private const val COVER_HEIGHT = 0.05f
private const val A4_SHAPE = 210f / 297f
private const val COVER_PAD = 0.2f
private const val AADHAAR_GROUP = 4
private const val AADHAAR_GROUPS = 3
private const val AADHAAR_DIGITS = AADHAAR_GROUP * AADHAAR_GROUPS

/** Aadhaar ke 12 me se pehle 8 ank chhupte hain, aakhri 4 dikhte hain: UIDAI ka "masked Aadhaar" bhi aisa hi hai. */
private const val AADHAAR_HIDDEN_PART = 2f / AADHAAR_GROUPS

/**
 * Page par jagah, dikhne wale page ki chaudai aur unchai ke hisse (0..1) me, upar-baayen kone se. Hisse me rakhne se
 * editor ki chhoti tasveer aur PDF ke asli page, dono par ek hi jagah aati hai.
 */
internal data class MarkBox(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun moved(dx: Float, dy: Float): MarkBox =
        copy(x = (x + dx).coerceIn(0f, 1f - w), y = (y + dy).coerceIn(0f, 1f - h))

    /** [keepShape] ho to chaudai ke saath unchai bhi badhti hai, taaki sign ya photo khinche nahi. */
    fun resized(dw: Float, dh: Float, keepShape: Boolean): MarkBox {
        val width = (w + dw).coerceIn(MIN_SIDE, 1f - x)
        if (!keepShape) return copy(w = width, h = (h + dh).coerceIn(MIN_SIDE, 1f - y))
        val scale = minOf(width / w, (1f - y) / h)
        return copy(w = w * scale, h = h * scale)
    }
}

internal sealed interface MarkLook {
    /** Text, photo aur sign, sab tasveer hain. [seeThrough] wali (text, sign) PNG ki tarah judti hai, photo JPG. */
    class Picture(val bitmap: Bitmap, val seeThrough: Boolean) : MarkLook

    /** Purana likha dhakne ke liye safed dabba. Neeche ka text PDF me rehta hai, sirf dikhta nahi. */
    data object White : MarkLook

    /** Kaala dabba: us page ki tasveer banti hai, taaki neeche ka text sach me mit jaye. */
    data object Black : MarkLook
}

/** Text ki ek line page ki unchai ka itna hissa: A4 par lagbhag 14 point. */
internal const val TEXT_LINE_HEIGHT = 0.03f

/** Aadhaar dhoondhte waqt padhne wala model phone par abhi aaya nahi. */
internal const val READER_NOT_READY = -1

internal data class PageMark(val id: Long, val page: Int, val box: MarkBox, val look: MarkLook)

/** Pehle 8 ank ka hissa: ek shabd me poora number ho ya teen alag gutthon me. */
internal fun aadhaarBoxes(lines: List<List<OcrWord>>): List<MarkBox> = lines.flatMap { words ->
    val boxes = mutableListOf<MarkBox>()
    var index = 0
    while (index < words.size) {
        val group = words.subList(index, minOf(words.size, index + AADHAAR_GROUPS))
        when {
            words[index].text.isDigits(AADHAAR_DIGITS) -> {
                val box = words[index].box()
                boxes += box.copy(w = box.w * AADHAAR_HIDDEN_PART)
                index++
            }
            group.size == AADHAAR_GROUPS && group.all { it.text.isDigits(AADHAAR_GROUP) } -> {
                boxes += group[0].box().joined(group[1].box())
                index += AADHAAR_GROUPS
            }
            else -> index++
        }
    }
    boxes
}.map { it.grown() }

private fun OcrWord.box() = MarkBox(left, top, width, height)

/** OCR ka dabba akshar se chipka hota hai. Thoda bada, taaki ank ka koi kinara bahar na dikhe. */
private fun MarkBox.grown(): MarkBox {
    val pad = h * COVER_PAD
    val left = (x - pad).coerceAtLeast(0f)
    val top = (y - pad).coerceAtLeast(0f)
    return MarkBox(left, top, (x + w + pad).coerceAtMost(1f) - left, (y + h + pad).coerceAtMost(1f) - top)
}

private fun String.isDigits(count: Int) = length == count && all(Char::isDigit)

private fun MarkBox.joined(other: MarkBox): MarkBox {
    val left = minOf(x, other.x)
    val top = minOf(y, other.y)
    return MarkBox(left, top, maxOf(x + w, other.x + other.w) - left, maxOf(y + h, other.y + other.h) - top)
}

/**
 * Editor ke sab nishaan aur abhi khula page. ViewModel me rehta hai taaki page ka editor aur neeche ke button, dono
 * ek hi list dekhen, aur screen ghumne par kuch na mite.
 */
internal class PageMarks {
    private val _marks = MutableStateFlow<List<PageMark>>(emptyList())
    val marks: StateFlow<List<PageMark>> = _marks.asStateFlow()
    private val _selected = MutableStateFlow<Long?>(null)
    val selected: StateFlow<Long?> = _selected.asStateFlow()
    private val _page = MutableStateFlow(0)
    val page: StateFlow<Int> = _page.asStateFlow()

    /** Khule page ki chaudai / unchai. Editor page dikhate hi rakhta hai, taaki nayi tasveer na khinche. */
    @Volatile var pageShape = A4_SHAPE

    /** Aadhaar dhoondhne ke baad kitne mile. Null: abhi dhoondha nahi. [READER_NOT_READY]: padh nahi paye. */
    private val _found = MutableStateFlow<Int?>(null)
    val found: StateFlow<Int?> = _found.asStateFlow()
    private var nextId = 0L

    fun showPage(page: Int) {
        _page.value = page
        _selected.value = null
    }

    /** Naya nishaan page ke beech me aata hai. [height] diya ho (text ke liye) to utni unchai, warna tay chaudai. */
    fun addPicture(bitmap: Bitmap, seeThrough: Boolean, height: Float? = null) {
        // Page ke hisson me unchai / chaudai, taaki tasveer na khinche.
        val shape = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * pageShape
        var width = minOf(height?.div(shape) ?: PICTURE_WIDTH, 1f)
        if (width * shape > PICTURE_MAX_HEIGHT) width = PICTURE_MAX_HEIGHT / shape
        add(_page.value, centered(width, width * shape), MarkLook.Picture(bitmap, seeThrough))
    }

    fun addCover(look: MarkLook) = add(_page.value, centered(COVER_WIDTH, COVER_HEIGHT), look)

    fun add(page: Int, box: MarkBox, look: MarkLook) {
        val id = nextId++
        _marks.update { it + PageMark(id, page, box, look) }
        _selected.value = id
    }

    fun select(id: Long?) {
        _selected.value = id
    }

    fun move(id: Long, dx: Float, dy: Float) = change(id) { it.copy(box = it.box.moved(dx, dy)) }

    fun resize(id: Long, dw: Float, dh: Float) =
        change(id) { it.copy(box = it.box.resized(dw, dh, keepShape = it.look is MarkLook.Picture)) }

    fun remove(id: Long) {
        _marks.update { list -> list.filterNot { it.id == id } }
        if (_selected.value == id) _selected.value = null
    }

    fun foundAadhaar(count: Int) {
        _found.value = count
    }

    /** Nayi file chuni: purane page ke nishaan nayi file par nahi lagne chahiye. */
    fun clear() {
        _marks.value = emptyList()
        _selected.value = null
        _page.value = 0
        _found.value = null
    }

    private fun change(id: Long, block: (PageMark) -> PageMark) =
        _marks.update { list -> list.map { if (it.id == id) block(it) else it } }

    private fun centered(width: Float, height: Float) = MarkBox((1f - width) / 2, (1f - height) / 2, width, height)
}
