package app.kholo.reader.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSearchTest {
    @Test
    fun mostUsedComesFirstAndTiesKeepTheDefaultOrder() {
        val pdf = groupTools(ToolGroup.Pdf)
        val ordered = groupTools(ToolGroup.Pdf, mapOf(ToolKind.Repair to 5, ToolKind.Lock to 2, ToolKind.Split to 2))
        assertEquals(listOf(ToolKind.Repair, ToolKind.Split, ToolKind.Lock), ordered.take(3))
        assertEquals(pdf.filterNot { it in ordered.take(3) }, ordered.drop(3))
    }

    @Test
    fun noUsesKeepsTheDefaultOrder() {
        val pdf = ToolKind.entries.filter { it.group == ToolGroup.Pdf }
        assertEquals(pdf, groupTools(ToolGroup.Pdf, emptyMap()))
    }

    @Test
    fun everyWordMustMatchAndCaseDoesNotMatter() {
        assertTrue(matchesTool("PDF  word", "pdf to word"))
        assertFalse(matchesTool("pdf excel", "pdf to word"))
        assertTrue(matchesTool("   ", "anything"))
    }

    @Test
    fun hinglishWordsFindTheirTools() {
        assertTrue(matchesTool("chhota", ToolKind.Compress.keywords()))
        assertTrue(matchesTool("jodo", ToolKind.Merge.keywords()))
        assertTrue(matchesTool("aadhaar", ToolKind.IdCard.keywords()))
        assertTrue(matchesTool("pdf to word", ToolKind.PdfToWord.keywords()))
    }
}
