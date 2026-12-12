package app.kholo.reader.tools

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatermarkRemoverTest {
    private fun op(name: String) = Operator.getOperator(name)

    private fun artifact(subtype: String) = COSDictionary().apply {
        setItem(COSName.SUBTYPE, COSName.getPDFName(subtype))
    }

    private val isArtifactWatermark = { tag: COSName?, properties: Any? ->
        tag == ARTIFACT && (properties as? COSDictionary)?.getCOSName(COSName.SUBTYPE)?.name == "Watermark"
    }

    private val text = listOf(COSFloat(1f), COSFloat(2f), op("Td"))

    @Test
    fun `a watermark block goes with everything inside it and the page text stays`() {
        val tokens = text + listOf(
            ARTIFACT, artifact("Watermark"), op("BDC"),
            op("q"), COSName.getPDFName("Im0"), op("Do"),
            COSName.getPDFName("Span"), op("BMC"), op("EMC"),
            op("Q"),
            op("EMC"),
        ) + text
        assertEquals(text + text, withoutWatermarks(tokens, isArtifactWatermark))
    }

    @Test
    fun `a header artifact is real content and nothing changes`() {
        val tokens = listOf(ARTIFACT, artifact("Header"), op("BDC"), op("EMC")) + text
        assertNull(withoutWatermarks(tokens, isArtifactWatermark))
    }

    @Test
    fun `a page whose save and restore would break is left alone`() {
        val tokens = listOf(ARTIFACT, artifact("Watermark"), op("BDC"), op("q"), op("EMC")) + text
        assertNull(withoutWatermarks(tokens, isArtifactWatermark))
    }

    @Test
    fun `an unfinished watermark block is left alone`() {
        val tokens = text + listOf(ARTIFACT, artifact("Watermark"), op("BDC"), op("q"), op("Q"))
        assertNull(withoutWatermarks(tokens, isArtifactWatermark))
    }

    @Test
    fun `our own watermark and a watermark note come off a real page`() {
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.addRect(10f, 10f, 50f, 50f)
                stream.fill()
                stream.beginMarkedContent(ARTIFACT, watermarkMark())
                stream.addRect(100f, 100f, 200f, 50f)
                stream.fill()
                stream.endMarkedContent()
            }
            page.annotations = listOf(
                PDAnnotationText().apply { cosObject.setName(COSName.SUBTYPE, "Watermark") },
                PDAnnotationText(),
            )

            assertEquals(1, doc.removeWatermarks { _, _ -> })

            val parser = PDFStreamParser(page)
            parser.parse()
            val names = parser.tokens.filterIsInstance<Operator>().map { it.name }
            assertEquals(listOf("re", "f"), names)
            assertEquals(1, page.annotations.size)
            assertEquals(0, doc.removeWatermarks { _, _ -> })
        }
    }
}
