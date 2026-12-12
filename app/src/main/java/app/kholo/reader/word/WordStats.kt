package app.kholo.reader.word

import app.kholo.reader.docx.DocBlock
import app.kholo.reader.docx.ParsedDocument

/** Word ke "Word count" jaisa hisaab. Pages alag se aate hain, kyunki unke liye page banana padta hai. */
data class WordStats(
    val words: Int,
    val characters: Int,
    val charactersNoSpaces: Int,
    val paragraphs: Int,
)

/**
 * Body ka text: paragraph aur table ke khane. Header, footer aur tasveerein nahi, jaise Word karta hai.
 * Shabd khaali jagah se alag hote hain, isliye Hindi aur English dono sahi gine jaate hain.
 */
fun wordStats(document: ParsedDocument): WordStats {
    var words = 0
    var characters = 0
    var spaces = 0
    var paragraphs = 0
    fun add(text: String) {
        if (text.isBlank()) return
        paragraphs++
        words += countWords(text)
        val length = text.codePointCount(0, text.length)
        characters += length
        spaces += text.count(Char::isWhitespace)
    }
    for (block in document.blocks) {
        when (block) {
            is DocBlock.Paragraph -> add(block.text.text)
            is DocBlock.Table -> block.rows.forEach { row -> row.forEach { cell -> add(cell.text) } }
            else -> Unit
        }
    }
    return WordStats(words, characters, characters - spaces, paragraphs)
}

private fun countWords(text: String): Int {
    var count = 0
    var inWord = false
    for (char in text) {
        if (char.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            count++
        }
    }
    return count
}
