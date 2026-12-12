package app.kholo.reader.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    @Test
    fun `pdf lines join into sentences and broken words heal`() {
        val parts = speechParts("This is the infor-\nmation you\nasked for. Thank you.")
        assertEquals(listOf(SpeechPart("This is the information you asked for. Thank you.", hindi = false)), parts)
    }

    @Test
    fun `hindi and english go to their own voice`() {
        val parts = speechParts("आपका बिल तैयार है। Please pay by Monday. धन्यवाद।")
        assertEquals(listOf(true, false, true), parts.map { it.hindi })
        assertEquals("Please pay by Monday.", parts[1].text)
    }

    @Test
    fun `numbers alone keep the language before them`() {
        val parts = speechParts("कुल राशि।\n\n1250.00\n\nअंतिम तारीख।")
        assertEquals(1, parts.size)
        assertTrue(parts.single().hindi)
    }

    @Test
    fun `nothing to say gives no parts`() {
        assertTrue(speechParts("  \n -- \n . ").isEmpty())
    }

    @Test
    fun `long text never goes over the limit and words stay whole`() {
        val text = (1..300).joinToString(" ") { "word$it" }
        val parts = speechParts(text, maxChars = 50)
        assertTrue(parts.all { it.text.length <= 50 })
        assertEquals(text, parts.joinToString(" ") { it.text })
    }

    @Test
    fun `mostly hindi text is spotted for the summary check`() {
        assertTrue(isMostlyHindi("यह एक हिंदी दस्तावेज़ है जिसमें PDF शब्द भी है"))
        assertFalse(isMostlyHindi("This is an English report with one शब्द"))
    }
}
