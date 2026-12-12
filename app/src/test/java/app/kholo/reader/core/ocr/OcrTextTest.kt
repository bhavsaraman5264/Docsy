package app.kholo.reader.core.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextTest {
    @Test
    fun dandaInEnglishLineBecomesI() {
        assertEquals("Respected Sir, I request leave", fixEnglishI("Respected Sir, । request leave"))
    }

    @Test
    fun hindiLineKeepsItsDanda() {
        val hindi = "मैं घर जा रहा हूँ।"
        assertEquals(hindi, fixEnglishI(hindi))
    }

    @Test
    fun lineWithoutDandaIsUntouched() {
        assertEquals("Thank you.", fixEnglishI("Thank you."))
    }
}
