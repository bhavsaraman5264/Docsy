package app.kholo.reader.speech

/** Ek baar me TTS ko itna text. Chhota hissa matlab Pause, Resume aur speed badalna turant. */
internal const val PART_CHARS = 400

private const val DEVANAGARI_FIRST = 'ऀ'
private const val DEVANAGARI_LAST = 'ॿ'

/** Vaakya yahan khatam: English ke chinh, Hindi ka purn viram, ya khaali line (heading, list). */
private val SENTENCE_END = Regex("(?<=[.?!।॥])\\s+|\\n\\s*\\n")

/** Line ke aakhir me shabd toota ho ("infor-\nmation"). */
private val BROKEN_WORD = Regex("-\\n(?=\\p{Ll})")
private val SPACES = Regex("\\s+")

/** Ek bolne laayak hissa, apni bhasha ke saath: Hindi aur English alag awaaz me bolte hain. */
data class SpeechPart(val text: String, val hindi: Boolean)

/**
 * PDF ka text bolne laayak banata hai. PDF me har line alag aati hai, isliye pehle tooti lines judti hain, phir
 * vaakya bante hain, aur ek bhasha ke vaakya [maxChars] tak ek hisse me.
 */
fun speechParts(text: String, maxChars: Int = PART_CHARS): List<SpeechPart> {
    val parts = mutableListOf<SpeechPart>()
    var hindi = false
    val current = StringBuilder()
    fun flush() {
        if (current.isNotEmpty()) parts += SpeechPart(current.toString(), hindi)
        current.clear()
    }
    for (sentence in sentences(text)) {
        val sentenceHindi = hindiOrNull(sentence) ?: hindi
        if (sentenceHindi != hindi || current.length + sentence.length + 1 > maxChars) flush()
        hindi = sentenceHindi
        for (piece in sentence.pieces(maxChars)) {
            if (current.length + piece.length + 1 > maxChars) flush()
            if (current.isNotEmpty()) current.append(' ')
            current.append(piece)
        }
    }
    flush()
    return parts
}

/** Poora text zyadatar Hindi me hai? Summary sirf English ki banti hai, isliye pehle yahi dekhte hain. */
fun isMostlyHindi(text: String): Boolean = hindiOrNull(text) == true

private fun sentences(text: String): List<String> = text.replace("\r", "")
    .replace(BROKEN_WORD, "")
    .split(SENTENCE_END)
    .map { it.replace(SPACES, " ").trim() }
    .filter { sentence -> sentence.any(Char::isLetterOrDigit) }

/** Sirf ank ya chinh ho to bhasha pata nahi: tab pichhle vaakya ki bhasha chalti hai. */
private fun hindiOrNull(text: String): Boolean? {
    var devanagari = 0
    var latin = 0
    for (char in text) {
        when {
            char in DEVANAGARI_FIRST..DEVANAGARI_LAST -> devanagari++
            char in 'a'..'z' || char in 'A'..'Z' -> latin++
        }
    }
    return if (devanagari == 0 && latin == 0) null else devanagari > latin
}

/** Bahut lamba vaakya (table, bina viram ka paragraph) shabdon par kat-ta hai, shabd beech se nahi. */
private fun String.pieces(maxChars: Int): List<String> {
    if (length <= maxChars) return listOf(this)
    val pieces = mutableListOf<String>()
    var rest = this
    while (rest.length > maxChars) {
        val cut = rest.lastIndexOf(' ', maxChars).takeIf { it > 0 } ?: maxChars
        pieces += rest.substring(0, cut).trim()
        rest = rest.substring(cut).trim()
    }
    if (rest.isNotEmpty()) pieces += rest
    return pieces
}
