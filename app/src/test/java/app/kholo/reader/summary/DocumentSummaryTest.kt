package app.kholo.reader.summary

import app.kholo.reader.R
import app.kholo.reader.speech.PageTextSource
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentSummaryTest {
    private val english = "The tenant will pay the monthly rent before the fifth day of every month. ".repeat(10)

    private fun pages(vararg text: String) = PageTextSource { page -> text[page] }

    @Test
    fun englishTextGoesToTheAiAndComesBackTrimmed() = runTest {
        var sent = ""
        val fake: Summarize = { text, _ ->
            sent = text
            "  * Rent is due by the 5th.  "
        }
        val result = summarizeDocument(pages(english), 1, fake) {}
        assertEquals(SummaryState.Done("* Rent is due by the 5th."), result)
        assertEquals(english.trim(), sent)
    }

    @Test
    fun hindiFileIsNotSentToTheAi() = runTest {
        var called = false
        val hindi = "किरायेदार हर महीने की पाँच तारीख से पहले किराया देगा। ".repeat(10)
        val result = summarizeDocument(pages(hindi), 1, { _, _ ->
            called = true
            ""
        }) {}
        assertEquals(SummaryState.Failed(R.string.summary_english_only), result)
        assertFalse(called)
    }

    @Test
    fun almostEmptyFileSaysNoText() = runTest {
        val result = summarizeDocument(pages("Page 1", ""), 2, { _, _ -> "x" }) {}
        assertEquals(SummaryState.Failed(R.string.summary_no_text), result)
    }

    @Test
    fun aiErrorOrEmptyAnswerBecomesFailed() = runTest {
        assertEquals(
            SummaryState.Failed(R.string.summary_failed),
            summarizeDocument(pages(english), 1, { _, _ -> throw IOException("no network") }) {},
        )
        assertEquals(
            SummaryState.Failed(R.string.summary_failed),
            summarizeDocument(pages(english), 1, { _, _ -> "   " }) {},
        )
    }

    @Test
    fun downloadNoticeIsPassedThrough() = runTest {
        var told = false
        summarizeDocument(pages(english), 1, { _, onDownloading ->
            onDownloading()
            "ok"
        }) { told = true }
        assertTrue(told)
    }

    @Test
    fun readsOnlyUntilTheLimit() = runTest {
        var read = 0
        val long = PageTextSource {
            read++
            "word ".repeat(1_000)
        }
        val text = firstPagesText(long, 500)
        assertTrue(text.length <= SUMMARY_CHARS)
        assertEquals(3, read) // Teen page me 12 hazaar akshar poore, baaki pages chhue hi nahi.
    }
}
