package app.kholo.reader.word

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordReplaceTest {
    private fun paragraph(vararg runs: String) =
        "<w:p>" + runs.joinToString("") { "<w:r><w:rPr><w:b/></w:rPr><w:t>$it</w:t></w:r>" } + "</w:p>"

    /** Paragraph ka dikhne wala text, jaisa Word dikhayega. */
    private fun visible(xml: String) = Regex("""<w:t[^>]*>([^<]*)</w:t>""").findAll(xml).joinToString("") {
        it.groupValues[1]
    }

    @Test
    fun wordInOneRunIsReplaced() {
        val result = replaceInWordXml(paragraph("Dear Ram, thanks"), "Ram", "Shyam")
        assertEquals(1, result.count)
        assertEquals("Dear Shyam, thanks", visible(result.xml))
    }

    @Test
    fun wordSplitAcrossRunsIsFoundAndFormattingStays() {
        val result = replaceInWordXml(paragraph("Dear R", "a", "m, thanks"), "Ram", "Shyam")
        assertEquals(1, result.count)
        assertEquals("Dear Shyam, thanks", visible(result.xml))
        // Teeno run aur unka bold bacha.
        assertEquals(3, Regex("<w:b/>").findAll(result.xml).count())
    }

    @Test
    fun everyPlaceIsReplacedIncludingHindi() {
        val xml = paragraph("राम आया, राम गया") + paragraph("फिर राम")
        val result = replaceInWordXml(xml, "राम", "श्याम")
        assertEquals(3, result.count)
        assertEquals("श्याम आया, श्याम गयाफिर श्याम", visible(result.xml))
    }

    @Test
    fun wordsInDifferentParagraphsOrCellsAreNotJoined() {
        val xml = paragraph("Ra") + paragraph("m")
        assertEquals(0, replaceInWordXml(xml, "Ram", "X").count)
        val cells = "<w:tc><w:p><w:r><w:t>Ra</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>m</w:t></w:r></w:p></w:tc>"
        assertEquals(0, replaceInWordXml(cells, "Ram", "X").count)
    }

    @Test
    fun specialCharactersAreEscapedBothWays() {
        val result = replaceInWordXml(paragraph("Tom &amp; Jerry"), "Tom & Jerry", "A < B")
        assertEquals(1, result.count)
        assertTrue(result.xml.contains("A &lt; B"))
    }

    @Test
    fun emptyReplaceDeletesAndSpacesArePreserved() {
        val result = replaceInWordXml(paragraph("Hello big world"), "big ", "")
        assertEquals("Hello world", visible(result.xml))
        assertTrue(result.xml.contains("""xml:space="preserve""""))
    }

    @Test
    fun replacementContainingTheWordDoesNotLoopForever() {
        val result = replaceInWordXml(paragraph("a b a"), "a", "aa")
        assertEquals(2, result.count)
        assertEquals("aa b aa", visible(result.xml))
    }

    @Test
    fun caseMustMatchAndNoMatchLeavesXmlUntouched() {
        val xml = paragraph("Ram")
        val result = replaceInWordXml(xml, "ram", "X")
        assertEquals(0, result.count)
        assertEquals(xml, result.xml)
    }

    @Test
    fun tagsThatLookLikeTextAreNotTouched() {
        val xml = "<w:p><w:r><w:tab/><w:t>tab</w:t></w:r><w:tbl/></w:p>"
        val result = replaceInWordXml(xml, "tab", "X")
        assertEquals(1, result.count)
        assertTrue(result.xml.contains("<w:tab/>"))
        assertFalse(result.xml.contains("<w:X"))
    }
}
