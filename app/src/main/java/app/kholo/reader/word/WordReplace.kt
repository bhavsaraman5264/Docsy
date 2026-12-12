package app.kholo.reader.word

import app.kholo.reader.convert.xmlText
import app.kholo.reader.core.file.SafeZip
import java.io.File

/** Text wale hisse: body, header, footer, footnote. Comments aur purane (deleted) text ko nahi chhoote. */
private val TEXT_PARTS = Regex("""word/(document|header\d*|footer\d*|footnotes|endnotes)\.xml""")

/** `<w:t>` ya `<w:t xml:space="preserve">`, uska text, aur `</w:t>`. `<w:tab/>` jaise khaali tag nahi. */
private val TEXT_RUN = Regex("""<w:t(\s[^>]*)?>([^<]*)</w:t>""")

/** In tags ke paar shabd nahi judte: naya paragraph, tab, line break, table ka khana. */
private val WORD_GAP = Regex("""</w:p>|<w:p[\s>]|<w:tab/>|<w:br[\s/>]|<w:cr/>|</w:tc>""")

class ReplaceResult(val xml: String, val count: Int)

/**
 * Word ka text kai `<w:t>` tukdon me bikhra hota hai: "Ram" likha ho to bhi "R" aur "am" alag ho sakte hain.
 * Isliye ek paragraph ke saare tukde jod kar dhoondhte hain. Naya text pehle tukde me jata hai (uski formatting
 * ke saath), aur baaki tukdon se mila hua hissa hat jata hai. Sirf text badalta hai, XML ka dhaancha wahi rehta hai.
 * [find] bilkul waisa hi milna chahiye (bade-chhote akshar bhi).
 */
fun replaceInWordXml(xml: String, find: String, replace: String): ReplaceResult {
    val matches = if (find.isEmpty()) emptySequence() else TEXT_RUN.findAll(xml)
    val runs = matches.map { TextPiece(it, unescape(it.groupValues[2])) }.toList()
    var count = 0
    groups(xml, runs).forEach { group -> count += replaceInGroup(group, find, replace) }
    if (count == 0) return ReplaceResult(xml, 0)
    val out = StringBuilder(xml.length)
    var at = 0
    for (piece in runs) {
        out.append(xml, at, piece.match.range.first)
        if (piece.changed) {
            out.append("""<w:t xml:space="preserve">""").append(xmlText(piece.text)).append("</w:t>")
        } else {
            out.append(piece.match.value)
        }
        at = piece.match.range.last + 1
    }
    out.append(xml, at, xml.length)
    return ReplaceResult(out.toString(), count)
}

private class TextPiece(val match: MatchResult, var text: String) {
    var changed = false
}

/** Lagatar tukde jinke beech paragraph ya tab ki deewar nahi. */
private fun groups(xml: String, runs: List<TextPiece>): List<List<TextPiece>> {
    val groups = mutableListOf<MutableList<TextPiece>>()
    var previousEnd = -1
    for (piece in runs) {
        val gap = if (previousEnd < 0) "" else xml.substring(previousEnd, piece.match.range.first)
        if (groups.isEmpty() || WORD_GAP.containsMatchIn(gap)) groups += mutableListOf<TextPiece>()
        groups.last() += piece
        previousEnd = piece.match.range.last + 1
    }
    return groups
}

private fun replaceInGroup(group: List<TextPiece>, find: String, replace: String): Int {
    var count = 0
    var searchFrom = 0
    // Har milan ke baad tukdon ki lambai badalti hai, isliye har baar jod dobara banta hai.
    var current = group.joinToString("") { it.text }
    while (true) {
        val start = current.indexOf(find, searchFrom)
        if (start < 0) break
        applyAt(group, start, find.length, replace)
        count++
        current = group.joinToString("") { it.text }
        searchFrom = start + replace.length
    }
    return count
}

/** [start] se [length] akshar hata kar wahan [replace]: pehle tukde me naya text, baaki se bas hatana. */
private fun applyAt(group: List<TextPiece>, start: Int, length: Int, replace: String) {
    var offset = 0
    var remaining = length
    var placed = false
    for (piece in group) {
        val pieceEnd = offset + piece.text.length
        if (remaining > 0 && start < pieceEnd && start + length > offset) {
            val from = maxOf(start, offset) - offset
            val to = minOf(start + length, pieceEnd) - offset
            val insert = if (placed) "" else replace
            piece.text = piece.text.substring(0, from) + insert + piece.text.substring(to)
            piece.changed = true
            placed = true
            remaining -= to - from
        }
        offset = pieceEnd
        if (remaining == 0 && placed) return
    }
}

private fun unescape(text: String): String = if ('&' !in text) {
    text
} else {
    text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&amp;", "&")
}

/** Poori .docx me badlav. Kitni jagah badla, woh lautata hai; 0 par bhi file banti hai (asli jaisi). */
internal fun replaceInDocx(source: File, out: File, find: String, replace: String): Int {
    requireDocx(source)
    var total = 0
    rewriteDocx(source, out) { name, zip -> changePart(name, zip, find, replace) { total += it } }
    return total
}

private fun changePart(name: String, zip: SafeZip, find: String, replace: String, add: (Int) -> Unit): PartChange {
    val xml = if (TEXT_PARTS.matches(name)) zip.text(name) else null
    val result = xml?.let { replaceInWordXml(it, find, replace) }
    if (result == null || result.count == 0) return PartChange.Keep
    add(result.count)
    return PartChange.Replace(result.xml.utf8())
}
