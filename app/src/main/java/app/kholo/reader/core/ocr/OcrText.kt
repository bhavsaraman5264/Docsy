package app.kholo.reader.core.ocr

private const val DANDA = '।'

/** Danda (U+0964) aur double danda (U+0965) chhod kar baaki Devanagari akshar. */
private val DEVANAGARI_LETTER = Regex("[ऀ-ॣ०-ॿ]")

/**
 * Devanagari model English ke akele "I" ko purna viram (danda) padh leta hai: "Sir, । request". Jis line me ek
 * bhi Hindi akshar nahi, wahan danda asal me "I" hai. Hindi wali line waisi hi rehti hai.
 */
internal fun fixEnglishI(line: String): String =
    if (DANDA !in line || DEVANAGARI_LETTER.containsMatchIn(line)) line else line.replace(DANDA, 'I')
