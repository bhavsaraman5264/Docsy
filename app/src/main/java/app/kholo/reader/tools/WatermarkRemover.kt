package app.kholo.reader.tools

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList

/*
 * Watermark hatana, sirf woh jo PDF khud "watermark" batati hai. PDF ke niyam (ISO 32000) me teen pehchaan hain:
 * - Artifact nishaan jiska Subtype Watermark hai. Acrobat aur hamara apna Watermark tool yahi lagate hain.
 * - Optional content ki layer jiske naam me "watermark" hai.
 * - Watermark annotation.
 * Andaaze se kuch nahi hatate: har page par dohraya logo ya letterhead bhi asli content hota hai. Scan ki photo me
 * chhapa watermark photo ka hissa hai, woh is tarah nahi hatta.
 */

internal val ARTIFACT: COSName = COSName.getPDFName("Artifact")
private val WATERMARK: COSName = COSName.getPDFName("Watermark")
private val PAGINATION: COSName = COSName.getPDFName("Pagination")
private val OPTIONAL_CONTENT: COSName = COSName.getPDFName("OC")
private const val WATERMARK_WORD = "watermark"

/** Watermark ka PDF wala nishaan. Hamara Watermark tool ise lagata hai, isliye woh baad me hat sakta hai. */
internal fun watermarkMark(): PDPropertyList = PDPropertyList.create(
    COSDictionary().apply {
        setItem(COSName.TYPE, PAGINATION)
        setItem(COSName.SUBTYPE, WATERMARK)
    },
)

/** Har page se watermark hatata hai. Kitne page badle, woh lautata hai: 0 matlab kuch mila hi nahi. */
internal fun PDDocument.removeWatermarks(progress: ToolProgress): Int {
    val count = numberOfPages
    var changed = 0
    pages.forEachIndexed { index, page ->
        progress(index, count)
        val annotations = page.annotations
        val kept = annotations.filterNot { it.subtype == WATERMARK.name }
        var touched = kept.size != annotations.size
        if (touched) page.annotations = kept
        if (removeMarkedContent(page)) touched = true
        if (touched) changed++
    }
    return changed
}

/** Page ka content dobara likhta hai, watermark ke hisse ke bina. Kuch na hata ho to page jaisa tha waisa. */
private fun PDDocument.removeMarkedContent(page: PDPage): Boolean {
    if (!page.hasContents()) return false
    val parser = PDFStreamParser(page)
    parser.parse()
    val kept = withoutWatermarks(parser.tokens, page::isWatermark) ?: return false
    val stream = PDStream(this)
    stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(kept) }
    page.setContents(stream)
    return true
}

/** Properties seedhe likhi hoti hain, ya page ke resources me naam se. */
private fun PDPage.isWatermark(tag: COSName?, properties: COSBase?): Boolean {
    val dictionary = when (properties) {
        is COSDictionary -> properties
        is COSName -> resources?.getProperties(properties)?.cosObject
        else -> null
    } ?: return false
    return when (tag) {
        ARTIFACT -> dictionary.getCOSName(COSName.SUBTYPE) == WATERMARK
        OPTIONAL_CONTENT -> dictionary.getString(COSName.NAME).orEmpty().contains(WATERMARK_WORD, ignoreCase = true)
        else -> false
    }
}

/**
 * Content ke tokens me se har `BDC ... EMC` hissa jo [isWatermark] maane, andar ke hisson samet. Null jab kuch
 * nahi mila, ya hatane se page ki `q`/`Q` jodi bigad jati: tab page na chhuna hi surakshit hai.
 */
internal fun withoutWatermarks(
    tokens: List<Any>,
    isWatermark: (tag: COSName?, properties: COSBase?) -> Boolean,
): List<Any>? {
    val kept = ArrayList<Any>(tokens.size)
    // Aakhri operator ke baad ke operands kahan se shuru hue. BDC mile to wahi hatane hain.
    var operandStart = 0
    var depth = 0
    var saves = 0
    var removed = false
    for (token in tokens) {
        if (depth == 0) kept += token
        if (token !is Operator) continue
        when (token.name) {
            "BDC" -> if (depth > 0) {
                depth++
            } else {
                val tag = kept.getOrNull(operandStart) as? COSName
                if (isWatermark(tag, kept.getOrNull(operandStart + 1) as? COSBase)) {
                    kept.subList(operandStart, kept.size).clear()
                    depth = 1
                    removed = true
                }
            }
            "BMC" -> if (depth > 0) depth++
            "EMC" -> if (depth > 0) {
                depth--
                if (depth == 0 && saves != 0) return null
            }
            "q" -> if (depth > 0) saves++
            "Q" -> if (depth > 0) saves--
        }
        operandStart = kept.size
    }
    return kept.takeIf { removed && depth == 0 }
}
