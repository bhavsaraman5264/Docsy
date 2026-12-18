package app.kholo.reader.tools

import app.kholo.reader.core.ocr.OcrWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageMarksTest {
    private fun word(text: String, left: Float) = OcrWord(text, left, 0.5f, 0.1f, 0.02f)

    @Test
    fun `a box dragged past the edge stays on the page`() {
        val box = MarkBox(0.8f, 0.9f, 0.3f, 0.05f).moved(0.5f, 0.5f)
        assertEquals(0.7f, box.x, 0.0001f)
        assertEquals(0.95f, box.y, 0.0001f)
        assertEquals(MarkBox(0f, 0f, 0.3f, 0.05f), MarkBox(0.1f, 0.1f, 0.3f, 0.05f).moved(-1f, -1f))
    }

    @Test
    fun `a sign keeps its shape when resized and never grows off the page`() {
        val sign = MarkBox(0.5f, 0.5f, 0.2f, 0.1f)
        val bigger = sign.resized(0.1f, 0f, keepShape = true)
        assertEquals(0.3f, bigger.w, 0.0001f)
        assertEquals(0.15f, bigger.h, 0.0001f)
        val huge = sign.resized(5f, 0f, keepShape = true)
        assertTrue(huge.x + huge.w <= 1.0001f && huge.y + huge.h <= 1.0001f)
        assertEquals(2f, huge.w / huge.h, 0.001f)
    }

    @Test
    fun `a cover box resizes freely but not below a minimum`() {
        val cover = MarkBox(0.1f, 0.1f, 0.3f, 0.05f).resized(-1f, 0.1f, keepShape = false)
        assertEquals(0.02f, cover.w, 0.0001f)
        assertEquals(0.15f, cover.h, 0.0001f)
    }

    @Test
    fun `aadhaar in three groups hides the first eight digits only`() {
        val line = listOf(word("Aadhaar", 0.05f), word("1234", 0.2f), word("5678", 0.35f), word("9012", 0.5f))
        val box = aadhaarBoxes(listOf(line)).single()
        // Pehla guttha 0.2 se, doosra 0.45 par khatam. Teesra (0.5 se) dikhta rehta hai.
        assertTrue(box.x < 0.2f && box.x + box.w > 0.45f)
        assertTrue(box.x + box.w < 0.5f)
    }

    @Test
    fun `aadhaar as one word hides two thirds of it`() {
        val box = aadhaarBoxes(listOf(listOf(word("123456789012", 0.3f)))).single()
        assertTrue(box.x < 0.3f)
        assertTrue(box.x + box.w in 0.36f..0.375f)
    }

    @Test
    fun `phone numbers, pin codes and short groups are not aadhaar`() {
        val lines = listOf(
            listOf(word("98765", 0.1f), word("43210", 0.3f)),
            listOf(word("1234", 0.1f), word("5678", 0.3f)),
            listOf(word("Pin", 0.1f), word("110001", 0.3f)),
        )
        assertEquals(emptyList<MarkBox>(), aadhaarBoxes(lines))
    }

    @Test
    fun `a form saves only the answers that changed`() {
        val draft = FormDraft()
        draft.load(
            listOf(
                FormField("name", "Name", FieldType.Text, "Test Name"),
                FormField("agree", "Agree", FieldType.Check, ""),
            ),
        )
        draft.set("name", "Test Name")
        draft.set("agree", CHECKED)
        assertEquals(mapOf("agree" to CHECKED), draft.edits())
    }

    @Test
    fun `removing the selected mark clears the selection and a new file clears all`() {
        val marks = PageMarks()
        marks.addCover(MarkLook.Black)
        val id = marks.selected.value!!
        marks.addCover(MarkLook.White)
        marks.select(id)
        marks.remove(id)
        assertEquals(null, marks.selected.value)
        assertEquals(1, marks.marks.value.size)
        marks.clear()
        assertTrue(marks.marks.value.isEmpty())
    }
}
