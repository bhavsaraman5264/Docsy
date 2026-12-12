package app.kholo.reader.tools

/*
 * Smart naam: scan ya photo ka text padh kar file ka naam, jaise "Aadhaar card" ya "Electricity bill Nov 2026".
 * Sirf kism aur mahina naam me jaata hai. Aadhaar, PAN, khaata number jaisa kuch bhi naam me kabhi nahi: file ka naam
 * WhatsApp, Drive aur recent list me sabko dikhta hai.
 */

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private const val FIRST_YEAR = 2000
private const val LAST_YEAR = 2099

/** 12/11/2026, 12-11-2026, 12.11.2026 */
private val NUMERIC_DATE = Regex("""\b\d{1,2}[/.-](\d{1,2})[/.-](\d{4})\b""")

/** Nov 2026, November 2026, 12 Nov 2026, Nov-26 nahi (saal adhoora). */
private val WORD_DATE = Regex("""\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\s,.-]+(\d{4})\b""")

/** PAN number ka dhaancha: card par ho to PAN card hai. */
private val PAN_NUMBER = Regex("""\b[A-Z]{5}\d{4}[A-Z]\b""")

/** Kism, uske pehchaan ke shabd, aur naam me mahina lagana hai ya nahi. Upar wale pehle jaanche jaate hain. */
private class DocKind(val name: String, val dated: Boolean, val words: List<String>)

private val KINDS = listOf(
    // Sirf card par chhapne wale shabd. Form me "Aadhaar number" likha ho to woh Aadhaar card nahi hai.
    DocKind("Aadhaar card", dated = false, listOf("unique identification authority", "मेरा आधार", "आम आदमी का अधिकार")),
    DocKind("PAN card", dated = false, listOf("permanent account number card", "स्थायी लेखा संख्या")),
    DocKind("Voter ID", dated = false, listOf("election commission of india", "निर्वाचन आयोग", "elector's photo")),
    DocKind("Driving licence", dated = false, listOf("driving licence", "driving license")),
    DocKind("Passport", dated = false, listOf("passport no", "पासपोर्ट सं")),
    DocKind("Marksheet", dated = false, listOf("marksheet", "mark sheet", "statement of marks", "अंकपत्र", "अंक पत्र")),
    DocKind("Electricity bill", dated = true, listOf("electricity", "बिजली", "units consumed", "kwh")),
    DocKind("Salary slip", dated = true, listOf("salary slip", "pay slip", "payslip")),
    DocKind("Bank statement", dated = true, listOf("statement of account", "account statement")),
    DocKind("Invoice", dated = true, listOf("tax invoice", "invoice", "बीजक")),
    DocKind("Receipt", dated = true, listOf("receipt", "रसीद")),
    DocKind("Bill", dated = true, listOf("bill", "बिल")),
    DocKind("Certificate", dated = false, listOf("certificate", "प्रमाण पत्र", "प्रमाणपत्र")),
)

/** Text se file ka naam, ya null jab kism pakki na ho: tab purana naam hi rehta hai. */
internal fun docName(text: String): String? {
    val lower = text.lowercase()
    val kind = KINDS.firstOrNull { kind -> kind.words.any(lower::contains) }
        ?: if (PAN_NUMBER.containsMatchIn(text)) KINDS[1] else return null
    val month = if (kind.dated) monthYear(lower) else null
    return if (month == null) kind.name else "${kind.name} $month"
}

/** Text me pehli sahi tareekh ka mahina aur saal, jaise "Nov 2026". */
internal fun monthYear(lower: String): String? {
    val numeric = NUMERIC_DATE.findAll(lower).firstNotNullOfOrNull { match ->
        val month = match.groupValues[1].toInt()
        val year = match.groupValues[2].toInt()
        if (month in 1..MONTHS.size && year in FIRST_YEAR..LAST_YEAR) "${MONTHS[month - 1]} $year" else null
    }
    val word = WORD_DATE.findAll(lower).firstNotNullOfOrNull { match ->
        val year = match.groupValues[2].toInt()
        val month = MONTHS.indexOfFirst { it.lowercase() == match.groupValues[1] }
        if (month >= 0 && year in FIRST_YEAR..LAST_YEAR) "${MONTHS[month]} $year" else null
    }
    return numeric ?: word
}
