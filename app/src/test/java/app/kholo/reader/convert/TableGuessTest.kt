package app.kholo.reader.convert

import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableGuessTest {
    /** [left] se shuru hone wala shabd, har akshar 5 point chauda, line ki unchai 10. */
    private fun word(text: String, left: Float, top: Float) =
        PlacedWord(text, left, left + text.length * 5f, top, top + 10f)

    /** Amount daayen se juda (right aligned), jaise bank statement me. */
    private fun amount(text: String, right: Float, top: Float) =
        PlacedWord(text, right - text.length * 5f, right, top, top + 10f)

    @Test
    fun `bank statement lines become date, detail and amount columns`() {
        val words = listOf(
            word("Date", 20f, 10f), word("Details", 120f, 10f), amount("Amount", 500f, 10f),
            word("01-04-2026", 20f, 30f), word("UPI", 120f, 30f), word("grocery", 140f, 30f),
            amount("1,250.00", 500f, 30f),
            word("02-04-2026", 20f, 50f), word("Salary", 120f, 50f), amount("45,000.00", 500f, 50f),
        )
        val rows = guessTable(words, 600f)
        assertEquals(listOf("Date", "Details", "Amount"), rows[0])
        assertEquals(listOf("01-04-2026", "UPI grocery", "1,250.00"), rows[1])
        assertEquals(listOf("02-04-2026", "Salary", "45,000.00"), rows[2])
    }

    @Test
    fun `a wide heading line stays one cell and does not merge the columns`() {
        val words = listOf(
            word("Statement", 20f, 0f),
            word("of", 70f, 0f),
            word("account", 85f, 0f),
            word("A", 20f, 30f),
            word("B", 300f, 30f),
            word("C", 20f, 50f),
            word("D", 300f, 50f),
        )
        val rows = guessTable(words, 600f)
        assertEquals("Statement of account", rows[0][0])
        assertEquals(listOf("A", "B"), rows[1])
    }

    @Test
    fun `page without words gives no rows`() {
        assertTrue(guessTable(emptyList(), 600f).isEmpty())
    }

    @Test
    fun `text with no table comes out one line per row`() {
        val rows = guessTable(listOf(word("Hello", 20f, 0f), word("world", 50f, 0f), word("Next", 20f, 20f)), 600f)
        assertEquals(listOf(listOf("Hello world"), listOf("Next")), rows)
    }

    @Test
    fun `only safe numbers become excel numbers`() {
        assertEquals("1250.50", excelNumber("1,250.50"))
        assertEquals("125000", excelNumber("1,25,000"))
        assertEquals("-42", excelNumber("-42"))
        assertEquals("0", excelNumber("0"))
        // Account number aur 0 se shuru hone wale number text hi rehte hain.
        assertNull(excelNumber("1234567890123456"))
        assertNull(excelNumber("007"))
        assertNull(excelNumber("12-04-2026"))
        assertNull(excelNumber("UPI"))
    }

    @Test
    fun `column letters go past Z`() {
        assertEquals("A", columnLetters(0))
        assertEquals("Z", columnLetters(25))
        assertEquals("AA", columnLetters(26))
        assertEquals("AZ", columnLetters(51))
    }

    @Test
    fun `xlsx has the parts excel needs and keeps text and numbers apart`() {
        val out = File.createTempFile("sheet", ".xlsx")
        try {
            writeXlsx(out, listOf(listOf("Name", "Amount"), listOf("Tea & <cake>", "1,200"), listOf("", "007")))
            ZipFile(out).use { zip ->
                listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml").forEach {
                    assertTrue(it, zip.getEntry(it) != null)
                }
                val sheet = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).reader().readText()
                assertTrue(sheet.contains("Tea &amp; &lt;cake&gt;"))
                assertTrue(sheet.contains("""<c r="B2"><v>1200</v></c>"""))
                assertTrue(sheet.contains("""<c r="B3" t="inlineStr"><is><t xml:space="preserve">007</t>"""))
                assertTrue("empty cell skipped", !sheet.contains("""r="A3""""))
            }
        } finally {
            out.delete()
        }
    }

    @Test
    fun `pptx lists every slide with its picture`() {
        val out = File.createTempFile("slides", ".pptx")
        try {
            PptxWriter(out, EMU_PER_INCH * 8, EMU_PER_INCH * 11).use { writer ->
                writer.addPicture(byteArrayOf(1, 2, 3), 800, 1100)
                writer.addPicture(byteArrayOf(4, 5), 1100, 800)
                writer.finish()
            }
            ZipFile(out).use { zip ->
                val presentation = zip.getInputStream(zip.getEntry("ppt/presentation.xml")).reader().readText()
                assertTrue(presentation.contains("""<p:sldId id="256" r:id="rId3"/><p:sldId id="257" r:id="rId4"/>"""))
                listOf(
                    "ppt/slides/slide2.xml",
                    "ppt/media/image2.jpeg",
                    "ppt/theme/theme1.xml",
                    "ppt/slideMasters/slideMaster1.xml",
                    "ppt/slideLayouts/slideLayout1.xml",
                ).forEach { assertTrue(it, zip.getEntry(it) != null) }
                val types = zip.getInputStream(zip.getEntry("[Content_Types].xml")).reader().readText()
                assertTrue(types.contains("/ppt/slides/slide2.xml"))
            }
        } finally {
            out.delete()
        }
    }
}
