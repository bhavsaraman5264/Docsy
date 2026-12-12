package app.kholo.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.core.file.writeTo
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.speech.PageTextSource
import app.kholo.reader.speech.ReadAloud
import app.kholo.reader.speech.ReadAloudProblem
import app.kholo.reader.speech.ReadAloudState
import app.kholo.reader.summary.DocSummarizer
import app.kholo.reader.summary.SummaryState
import app.kholo.reader.summary.summarizeDocument
import app.kholo.reader.tools.PdfTools
import app.kholo.reader.tools.addWatermark
import app.kholo.reader.tools.docName
import app.kholo.reader.tools.removeWatermarks
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "NewFeatures"
private const val SPEAK_WAIT_MS = 45_000L

/**
 * Naye features asli phone par: PDFBox se watermark hatana aur repair, Save ka likhna, OCR se naam,
 * phone ki TTS awaaz se Read Aloud, aur on-device AI ka check. Nateeje logcat me `NewFeatures`.
 */
@RunWith(AndroidJUnit4::class)
class NewFeaturesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val dir = File(context.cacheDir, "open/new-features").apply { mkdirs() }
    private lateinit var tools: PdfTools

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        tools = PdfTools(context, File(context.cacheDir, "new-features-scratch"))
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun out(name: String) = File(dir, name)

    private fun textPdf(name: String, pages: Int = 3, words: String = "Rent agreement page"): File {
        val file = out(name)
        PDDocument().use { doc ->
            repeat(pages) { index ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use {
                    it.beginText()
                    it.setFont(PDType1Font.HELVETICA, 14f)
                    it.newLineAtOffset(72f, 700f)
                    it.showText("$words ${index + 1}")
                    it.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    private fun pages(file: File): Int = PDDocument.load(file).use { it.numberOfPages }

    /** Android ka apna PDF engine (pdfium): yahi batata hai ki file sach me khulegi ya nahi. */
    private fun androidPages(file: File): Int =
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { it.pageCount }
        }

    /** Page ke beech ke grey pixel: watermark tasveer hai, isliye wahi ginte hain jo user ko dikhta hai. */
    private fun greyInMiddle(file: File): Int =
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { pdf ->
                pdf.openPage(0).use { page ->
                    val width = 400
                    val height = width * page.height / page.width
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    var grey = 0
                    for (y in height * 3 / 10 until height * 7 / 10) {
                        for (x in width * 3 / 10 until width * 7 / 10) {
                            if (Color.red(bitmap.getPixel(x, y)) < 245) grey++
                        }
                    }
                    bitmap.recycle()
                    grey
                }
            }
        }

    private fun watermarked(name: String, mark: String = "CONFIDENTIAL"): File {
        val file = out(name)
        tools.edit(textPdf("plain-$name"), file) { it.addWatermark(mark) { _, _ -> } }
        return file
    }

    // ---------- Watermark ----------

    @Test
    fun ourWatermarkIsRemovedFromEveryPageAndTextStays() {
        val marked = watermarked("marked.pdf")
        val before = greyInMiddle(marked)
        assertTrue("watermark not visible: $before", before > 100)
        val clean = out("clean.pdf")
        var changed = 0
        tools.edit(marked, clean) { changed = it.removeWatermarks { _, _ -> } }
        assertEquals(3, changed)
        assertEquals(0, greyInMiddle(clean))
        assertTrue(text(clean).contains("Rent agreement page 3"))
        assertEquals(3, androidPages(clean))
    }

    @Test
    fun removingTwiceOrFromPlainFileFindsNothing() {
        val clean = out("clean.pdf")
        tools.edit(watermarked("marked.pdf"), clean) { it.removeWatermarks { _, _ -> } }
        var again = -1
        tools.edit(clean, out("again.pdf")) { again = it.removeWatermarks { _, _ -> } }
        assertEquals(0, again)
        var plain = -1
        tools.edit(textPdf("plain.pdf"), out("plain-out.pdf")) { plain = it.removeWatermarks { _, _ -> } }
        assertEquals(0, plain)
        assertTrue(text(out("plain-out.pdf")).contains("Rent agreement page 1"))
    }

    @Test
    fun watermarkWithSymbolsIsAlsoRemoved() {
        val marked = watermarked("symbols.pdf", "COPY #1 (Draft) 50%")
        val clean = out("clean.pdf")
        var changed = 0
        tools.edit(marked, clean) { changed = it.removeWatermarks { _, _ -> } }
        assertEquals(3, changed)
        assertEquals(0, greyInMiddle(clean))
    }

    @Test
    fun ownerLockedFileWithWatermarkCanBeCleaned() {
        val marked = watermarked("marked.pdf")
        val locked = out("locked.pdf")
        PDDocument.load(marked).use { doc ->
            val policy = StandardProtectionPolicy("owner-secret", "", AccessPermission())
            doc.protect(policy.apply { encryptionKeyLength = 128 })
            doc.save(locked)
        }
        val clean = out("clean.pdf")
        var changed = 0
        tools.edit(locked, clean) { changed = it.removeWatermarks { _, _ -> } }
        assertEquals(3, changed)
        assertEquals(0, greyInMiddle(clean))
        assertTrue(text(clean).contains("Rent agreement page 1"))
    }

    // ---------- Repair ----------

    /** Header ke baad kachra: xref ke saare pate galat ho jaate hain, jaise adhoore download me. */
    private fun shiftedXref(name: String): File {
        val good = textPdf("good-$name", pages = 5).readBytes()
        val header = String(good, Charsets.ISO_8859_1).indexOf('\n') + 1
        val junk = "%%junk%%\n".repeat(40).toByteArray(Charsets.ISO_8859_1)
        return out(name).apply { writeBytes(good.copyOfRange(0, header) + junk + good.copyOfRange(header, good.size)) }
    }

    @Test
    fun repairFixesBrokenXrefAndAllPagesComeBack() {
        val fixed = out("fixed.pdf")
        tools.edit(shiftedXref("broken.pdf"), fixed) { assertTrue(it.numberOfPages > 0) }
        assertEquals(5, pages(fixed))
        assertEquals(5, androidPages(fixed))
        assertTrue(text(fixed).contains("Rent agreement page 5"))
    }

    @Test
    fun repairOfFileWithoutEndKeepsWhatIsThere() {
        val good = textPdf("good.pdf", pages = 6).readBytes()
        val cut = out("cut.pdf").apply { writeBytes(good.copyOfRange(0, good.size - 200)) }
        val fixed = out("fixed.pdf")
        val result = runCatching { tools.edit(cut, fixed) { require(it.numberOfPages > 0) } }
        Log.i(TAG, "cut file repair ok=${result.isSuccess} pages=${if (result.isSuccess) androidPages(fixed) else 0}")
        if (result.isSuccess) assertTrue(androidPages(fixed) > 0)
    }

    @Test
    fun repairOfGarbageOrEmptyFileFailsCleanly() {
        val garbage = out("garbage.pdf").apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }
        val empty = out("empty.pdf").apply { writeBytes(ByteArray(0)) }
        val pdfHeaderOnly = out("header.pdf").apply { writeText("%PDF-1.7\n%%EOF\n") }
        for (file in listOf(garbage, empty, pdfHeaderOnly)) {
            val result = runCatching { tools.edit(file, out("x.pdf")) { if (it.numberOfPages <= 0) error("no pages") } }
            assertTrue("${file.name} should fail", result.isFailure)
            val error = result.exceptionOrNull()
            assertFalse("${file.name} crashed with $error", error is Error)
        }
    }

    // ---------- Save a copy ----------

    private fun shared(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    @Test
    fun saveOverABiggerFileLeavesNoOldBytes() {
        val target = out("target.pdf").apply { writeBytes(ByteArray(50_000) { 7 }) }
        val data = textPdf("source.pdf").readBytes()
        val result = context.contentResolver.writeTo(shared(target)) { ByteArrayInputStream(data) }
        assertEquals(R.string.tool_saved, result)
        assertTrue(target.readBytes().contentEquals(data))
    }

    @Test
    fun saveWhenSourceIsGoneRemovesTheEmptyFile() {
        val target = out("gone.pdf").apply { writeBytes(ByteArray(0)) }
        assertEquals(R.string.error_file_gone, context.contentResolver.writeTo(shared(target)) { null })
        assertFalse(target.exists())
    }

    @Test
    fun saveThatBreaksHalfWayRemovesThePartFile() {
        val target = out("half.pdf").apply { writeBytes(ByteArray(0)) }
        val breaking = object : InputStream() {
            var sent = 0
            override fun read(): Int = if (sent++ < 100_000) 1 else throw IOException("source closed")
        }
        assertEquals(R.string.error_no_space, context.contentResolver.writeTo(shared(target)) { breaking })
        assertFalse(target.exists())
    }

    // ---------- Smart naming (asli OCR) ----------

    private fun card(vararg lines: String): Bitmap {
        val bitmap = Bitmap.createBitmap(1280, 200 + lines.size * 90, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 52f
            typeface = Typeface.DEFAULT_BOLD
        }
        val canvas = Canvas(bitmap)
        lines.forEachIndexed { index, line -> canvas.drawText(line, 60f, 140f + index * 90, paint) }
        return bitmap
    }

    private fun nameOf(bitmap: Bitmap): String? = PageOcr(context).use { ocr ->
        val text = ocr.read(bitmap)
        Log.i(TAG, "ocr letters=${text?.count(Char::isLetter)}")
        text?.let(::docName)
    }

    @Test
    fun aadhaarCardPhotoGetsANameWithoutTheNumber() {
        val name = nameOf(card("Unique Identification Authority of India", "1234 5678 9012", "मेरा आधार, मेरी पहचान"))
        assertEquals("Aadhaar card", name)
    }

    @Test
    fun electricityBillGetsMonthInName() {
        val name = nameOf(card("ELECTRICITY BILL", "Bill date: 05/11/2026", "Units consumed 230"))
        assertEquals("Electricity bill Nov 2026", name)
    }

    @Test
    fun blankOrRandomPhotoKeepsOldName() {
        assertNull(nameOf(card()))
        assertNull(nameOf(card("Happy birthday Riya", "See you at 7")))
    }

    // ---------- Read Aloud (asli TTS) ----------

    private fun <T> onMain(block: () -> T): T {
        var value: T? = null
        instrumentation.runOnMainSync { value = block() }
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    private fun awaitState(player: ReadAloud, what: String, test: (ReadAloudState) -> Boolean): ReadAloudState =
        runBlocking {
            try {
                withTimeout(SPEAK_WAIT_MS) { player.state.first(test) }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                throw AssertionError("$what never came, last=${player.state.value}")
            }
        }

    @Test
    fun englishPagesAreReadToTheEnd() {
        val player = onMain { ReadAloud(context) }
        val pages = PageTextSource { page -> if (page == 0) "Page one. Short test." else "Page two is the end." }
        onMain { player.start(this, pages, 0, 2) }
        awaitState(player, "speaking") { it is ReadAloudState.Active && it.playing && !it.loading }
        awaitState(player, "second page") { it is ReadAloudState.Active && it.page == 1 }
        assertEquals(ReadAloudState.Idle, awaitState(player, "end") { it == ReadAloudState.Idle })
    }

    @Test
    fun pauseResumeSpeedAndStopWork() {
        val player = onMain { ReadAloud(context) }
        val long = "This sentence is long enough to keep the voice busy for a while. ".repeat(6)
        onMain { player.start(this, { long }, 0, 1) }
        awaitState(player, "speaking") { it is ReadAloudState.Active && it.playing && !it.loading }
        onMain { player.pause() }
        assertEquals(false, (player.state.value as ReadAloudState.Active).playing)
        onMain { player.resume() }
        awaitState(player, "resumed") { it is ReadAloudState.Active && it.playing }
        repeat(5) { onMain { player.nextSpeed() } } // Poora chakkar: wapas 1x.
        assertEquals(1f, player.speed.value)
        onMain { player.stop() }
        assertEquals(ReadAloudState.Idle, player.state.value)
    }

    @Test
    fun hindiIsReadOrClearlyAsksForTheVoice() {
        val player = onMain { ReadAloud(context) }
        onMain { player.start(this, { "यह एक छोटा परीक्षण है।" }, 0, 1) }
        val state = awaitState(player, "hindi") {
            (it is ReadAloudState.Active && it.playing && !it.loading) || it is ReadAloudState.Failed
        }
        Log.i(TAG, "hindi voice result=$state")
        if (state is ReadAloudState.Failed) assertEquals(ReadAloudProblem.NoHindiVoice, state.problem)
        onMain { player.stop() }
    }

    @Test
    fun fileWithNoTextSaysSo() {
        val player = onMain { ReadAloud(context) }
        onMain { player.start(this, { "   " }, 0, 3) }
        assertEquals(
            ReadAloudState.Failed(ReadAloudProblem.NoText),
            awaitState(player, "no text") { it is ReadAloudState.Failed },
        )
        onMain { player.start(this, { "x" }, 0, 0) } // Shunya page wali file.
        assertTrue(awaitState(player, "zero pages") { it !is ReadAloudState.Active } is ReadAloudState.Failed)
    }

    @Test
    fun brokenPageStopsQuietlyWithoutCrash() {
        val player = onMain { ReadAloud(context) }
        onMain { player.start(this, { error("engine died") }, 0, 2) }
        assertEquals(ReadAloudState.Idle, awaitState(player, "stopped") { it !is ReadAloudState.Active })
    }

    @Test
    fun stopWhileStillLoadingAndStartAgain() {
        val player = onMain { ReadAloud(context) }
        val slow = PageTextSource {
            kotlinx.coroutines.delay(3_000)
            "Slow page."
        }
        onMain { player.start(this, slow, 0, 1) }
        onMain { player.stop() }
        assertEquals(ReadAloudState.Idle, player.state.value)
        onMain { player.start(this, { "Again." }, 0, 1) }
        awaitState(player, "again") { it is ReadAloudState.Active && it.playing && !it.loading }
        onMain { player.stop() }
    }

    // ---------- On-device AI summary ----------

    @Test
    fun aiCheckAnswersQuicklyAndUnsupportedPhoneGetsAClearMessage() = runBlocking {
        val summarizer = DocSummarizer(context)
        val available = withTimeout(20_000) { summarizer.available() }
        Log.i(TAG, "on-device summary available=$available model=${android.os.Build.MODEL}")
        val english = "The tenant will pay the monthly rent before the fifth day of every month. ".repeat(10)
        val result = withTimeout(120_000) {
            summarizeDocument({ english }, 1, summarizer::summarize) {}
        }
        Log.i(TAG, "summary result=${result.javaClass.simpleName}")
        if (!available) {
            assertEquals(SummaryState.Failed(R.string.summary_failed), result)
        } else {
            assertTrue(result is SummaryState.Done)
        }
    }
}
