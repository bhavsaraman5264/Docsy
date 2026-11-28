package app.kholo.reader.report

import app.kholo.reader.core.net.PostResult
import app.kholo.reader.core.net.resultOf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Report sirf tay chabiyon me jaye, aur net na ho to kho na jaye. */
class ReportSenderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sent = mutableListOf<String>()

    @After
    fun stop() = scope.cancel()

    private fun sender(vararg answers: PostResult): ReportSender {
        val queue = ArrayDeque(answers.toList())
        return ReportSender(File(folder.root, "outbox"), "https://x.workers.dev/report", scope) { _, json ->
            sent += json
            queue.removeFirstOrNull() ?: PostResult.Done
        }
    }

    @Test
    fun payloadCarriesOnlyFixedKeys() {
        val json = JSONObject(ReportSender.payload(FeedbackKind.Bug, "Docvue bug report: zoom\n\"quote\""))

        // Na user ka email, na koi ID: sirf kis tarah ka, version aur wahi report jo screen par dikhi.
        assertEquals(setOf("k", "v", "b"), json.keys().asSequence().toSet())
        assertEquals("bug", json.getString("k"))
        assertEquals("Docvue bug report: zoom\n\"quote\"", json.getString("b"))
    }

    @Test
    fun longReportIsCut() {
        val json = JSONObject(ReportSender.payload(FeedbackKind.Bug, "x".repeat(MAX_REPORT_CHARS + 50)))
        assertEquals(MAX_REPORT_CHARS, json.getString("b").length)
    }

    @Test
    fun kindCodesMatchServer() {
        // Server ke src/report.js ki KINDS list.
        assertEquals(listOf("idea", "feedback", "bug"), FeedbackKind.entries.map { it.code })
    }

    @Test
    fun sentReportLeavesNothingBehind() {
        val sender = sender(PostResult.Done)

        assertEquals(SendOutcome.Sent, sender.send(FeedbackKind.Bug, "report"))
        assertTrue(sender.pending().isEmpty())
    }

    @Test
    fun offlineReportWaitsAndGoesLater() {
        val sender = sender(PostResult.Retry, PostResult.Retry, PostResult.Done)

        assertEquals(SendOutcome.Saved, sender.send(FeedbackKind.Bug, "report"))
        assertEquals(1, sender.pending().size)
        assertFalse(sender.flush())
        assertEquals(1, sender.pending().size)
        assertTrue(sender.flush())
        assertTrue(sender.pending().isEmpty())
        assertEquals(sent.first(), sent.last())
    }

    @Test
    fun refusedReportIsNotKept() {
        val sender = sender(PostResult.Rejected)

        // Server ne mana kiya to dobara bhejne se bhi nahi jayegi: user ko "nahi gayi" dikhta hai, outbox khali.
        assertEquals(SendOutcome.Failed, sender.send(FeedbackKind.Bug, "report"))
        assertTrue(sender.pending().isEmpty())
    }

    @Test
    fun outboxKeepsOnlyNewestFive() {
        val sender = sender(*Array(7) { PostResult.Retry })
        repeat(7) {
            sender.send(FeedbackKind.Bug, "report $it")
            Thread.sleep(2)
        }
        val left = sender.pending().map { JSONObject(it.readText()).getString("b") }
        assertEquals((2..6).map { "report $it" }, left)
    }

    @Test
    fun noServerMeansNothingIsSentLater() {
        val sender = ReportSender(File(folder.root, "outbox"), "", scope) { _, _ -> PostResult.Done }
        assertFalse(sender.enabled)
    }

    @Test
    fun serverAnswers() {
        assertEquals(PostResult.Done, resultOf(204))
        assertEquals(PostResult.Rejected, resultOf(400))
        assertEquals(PostResult.Rejected, resultOf(413))
        assertEquals(PostResult.Retry, resultOf(429))
        assertEquals(PostResult.Retry, resultOf(502))
        assertEquals(PostResult.Retry, resultOf(503))
    }
}
