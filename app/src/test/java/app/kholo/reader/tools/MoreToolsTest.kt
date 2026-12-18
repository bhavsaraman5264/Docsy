package app.kholo.reader.tools

import app.kholo.reader.convert.isNamedHeader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreToolsTest {
    private fun changes(a: List<String>, b: List<String>) = diffLines(a, b)!!.map { it.change }

    @Test
    fun `same text has no changes`() {
        assertEquals(List(3) { Change.Same }, changes(listOf("a", "b", "c"), listOf("a", "b", "c")))
    }

    @Test
    fun `a changed line is one removed and one added`() {
        val steps = diffLines(listOf("a", "rent 5000", "c"), listOf("a", "rent 6000", "c"))!!
        val expected = listOf(Change.Same, Change.Added, Change.Removed, Change.Same).sorted()
        assertEquals(expected, steps.map { it.change }.sorted())
        val removed = steps.single { it.change == Change.Removed }
        val added = steps.single { it.change == Change.Added }
        assertEquals(1, removed.a)
        assertEquals(-1, removed.b)
        assertEquals(1, added.b)
        assertEquals(-1, added.a)
    }

    @Test
    fun `inserted and deleted lines are found in the middle`() {
        assertEquals(
            listOf(Change.Same, Change.Added, Change.Same, Change.Removed, Change.Same),
            changes(listOf("a", "b", "x", "c"), listOf("a", "new", "b", "c")),
        )
    }

    @Test
    fun `empty files compare cleanly`() {
        assertTrue(changes(emptyList(), emptyList()).isEmpty())
        assertEquals(listOf(Change.Added), changes(emptyList(), listOf("a")))
        assertEquals(listOf(Change.Removed), changes(listOf("a"), emptyList()))
    }

    @Test
    fun `too big a middle part gives up instead of eating memory`() {
        val a = List(2_000) { "a$it" }
        val b = List(2_000) { "b$it" }
        assertNull(diffLines(a, b))
    }

    @Test
    fun `center cut keeps the middle at the asked shape`() {
        assertArrayEquals(intArrayOf(50, 0, 100, 100), centerCut(200, 100, 1f))
        assertArrayEquals(intArrayOf(0, 50, 100, 100), centerCut(100, 200, 1f))
        assertArrayEquals(intArrayOf(0, 0, 200, 100), centerCut(200, 100, 2f))
    }

    @Test
    fun `screen box maps to pdf points for every rotation`() {
        val box = MarkBox(0.1f, 0.2f, 0.5f, 0.5f)
        // Page 100 x 200 points, kona (0, 0).
        assertArrayEquals(floatArrayOf(10f, 60f, 60f, 160f), displayToPage(box, 0f, 0f, 100f, 200f, 0), 0.01f)
        assertArrayEquals(floatArrayOf(20f, 20f, 70f, 120f), displayToPage(box, 0f, 0f, 100f, 200f, 90), 0.01f)
        assertArrayEquals(floatArrayOf(40f, 40f, 90f, 140f), displayToPage(box, 0f, 0f, 100f, 200f, 180), 0.01f)
        assertArrayEquals(floatArrayOf(30f, 80f, 80f, 180f), displayToPage(box, 0f, 0f, 100f, 200f, 270), 0.01f)
        // Page ka kona (0, 0) par na ho to bhi.
        assertArrayEquals(floatArrayOf(15f, 65f, 65f, 165f), displayToPage(box, 5f, 5f, 100f, 200f, 0), 0.01f)
    }

    @Test
    fun `only real header names are printed`() {
        assertTrue(isNamedHeader(listOf("Date", "Amount")))
        assertFalse(isNamedHeader(listOf("A", "B", "C")))
        assertFalse(isNamedHeader(listOf("Column 1", "Column 2")))
        assertFalse(isNamedHeader(emptyList()))
    }

    @Test
    fun `new tools sit in the right place`() {
        assertEquals(ToolInputType.Sheet, ToolKind.ExcelToPdf.input)
        assertEquals(ToolInputType.Slides, ToolKind.PptToPdf.input)
        assertEquals(2, ToolKind.Compare.maxInputs)
        assertTrue(ToolKind.Compare.joinsFiles)
        assertTrue(ToolKind.ImageTools.multipleInputs)
        assertTrue(ToolKind.PdfToExcel.countsPagesFirst)
        assertFalse(ToolKind.QrScan.countsPagesFirst)
        assertEquals("PDF" to "XLS", ToolKind.PdfToExcel.flow)
    }

    @Test
    fun `qr opens only safe kinds of links`() {
        assertTrue(isOpenable("https://example.com"))
        assertTrue(isOpenable("upi://pay?pa=shop@bank&am=10"))
        assertTrue(isOpenable("TEL:100"))
        assertFalse(isOpenable("hello world"))
        assertFalse(isOpenable("javascript:alert(1)"))
        assertFalse(isOpenable("WIFI:S:home;T:WPA;P:secret;;"))
    }
}
