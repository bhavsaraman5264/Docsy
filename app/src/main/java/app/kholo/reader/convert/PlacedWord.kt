package app.kholo.reader.convert

/** PDF ya photo ka ek shabd, points me. [top] upar se neeche badhta hai. */
data class PlacedWord(val text: String, val left: Float, val right: Float, val top: Float, val bottom: Float) {
    val height: Float get() = bottom - top
    val middle: Float get() = (top + bottom) / 2
}

/** Ek line ke do shabdon ke beech itni jagah (line ki unchai ke hisse me) ho to woh alag cell hain. */
private const val CELL_GAP = 0.9f

/** Page ki itni chaudai se lamba cell heading ya paragraph hai, column nahi. */
private const val WIDE_CELL = 0.45f

/** Do column ke beech kam se kam itni khaali jagah (points), warna woh ek hi column hai. */
private const val COLUMN_SLACK = 1.5f

private class Cell(val text: String, val left: Float, val right: Float) {
    val center: Float get() = (left + right) / 2
}

/**
 * Page ke shabdon se table: pehle ek unchai wale shabd ek line, phir line me badi khaali jagah par naya cell. Column
 * woh hisse hain jahan kai lines ke cells ek doosre ke upar aate hain. Bank statement jaise table ke liye kaafi hai;
 * bina table wala page bhi har line ek row ban kar aata hai, kuch chhootta nahi.
 */
fun guessTable(words: List<PlacedWord>, pageWidth: Float): List<List<String>> {
    val lines = toLines(words).map(::toCells)
    val spans = columnSpans(lines, pageWidth)
    if (spans.isEmpty()) return lines.map { line -> listOf(line.joinToString(" ") { it.text }) }
    return lines.map { line ->
        val row = Array(spans.size) { "" }
        line.forEach { cell ->
            val column = columnOf(cell, spans)
            row[column] = if (row[column].isEmpty()) cell.text else row[column] + " " + cell.text
        }
        row.toList()
    }
}

/** Jinke beech ki unchai aapas me aadhi se zyada milti hai, woh ek line. */
private fun toLines(words: List<PlacedWord>): List<List<PlacedWord>> {
    val lines = ArrayList<MutableList<PlacedWord>>()
    var top = 0f
    var bottom = 0f
    words.filter { it.text.isNotBlank() }.sortedBy { it.middle }.forEach { word ->
        val line = lines.lastOrNull()
        if (line != null && word.middle in top..bottom) {
            line += word
            top = minOf(top, word.top)
            bottom = maxOf(bottom, word.bottom)
        } else {
            lines += mutableListOf(word)
            top = word.top
            bottom = word.bottom
        }
    }
    return lines.map { line -> line.sortedBy { it.left } }
}

private fun toCells(line: List<PlacedWord>): List<Cell> {
    val height = line.maxOf { it.height }.coerceAtLeast(1f)
    val cells = ArrayList<Cell>()
    var text = StringBuilder(line.first().text)
    var left = line.first().left
    var right = line.first().right
    line.drop(1).forEach { word ->
        if (word.left - right > height * CELL_GAP) {
            cells += Cell(text.toString(), left, right)
            text = StringBuilder(word.text)
            left = word.left
        } else {
            text.append(' ').append(word.text)
        }
        right = maxOf(right, word.right)
    }
    cells += Cell(text.toString(), left, right)
    return cells
}

/** Kai cell wali lines ke cells ko x par phaila kar, jo hisse ek doosre ko chhoote hain woh ek column. */
private fun columnSpans(lines: List<List<Cell>>, pageWidth: Float): List<ClosedFloatingPointRange<Float>> {
    val wide = pageWidth * WIDE_CELL
    val parts = lines.filter { it.size > 1 }
        .flatten()
        .filter { it.right - it.left < wide }
        .map { it.left..it.right }
        .sortedBy { it.start }
    val spans = ArrayList<ClosedFloatingPointRange<Float>>()
    parts.forEach { part ->
        val last = spans.lastOrNull()
        if (last != null && part.start <= last.endInclusive + COLUMN_SLACK) {
            spans[spans.lastIndex] = last.start..maxOf(last.endInclusive, part.endInclusive)
        } else {
            spans += part
        }
    }
    return spans
}

/** Cell ka beech jis column me pade, nahi to sabse paas wala. */
private fun columnOf(cell: Cell, spans: List<ClosedFloatingPointRange<Float>>): Int {
    val inside = spans.indexOfFirst { cell.center in it }
    if (inside >= 0) return inside
    return spans.indices.minBy { index ->
        val span = spans[index]
        minOf(kotlin.math.abs(cell.center - span.start), kotlin.math.abs(cell.center - span.endInclusive))
    }
}
