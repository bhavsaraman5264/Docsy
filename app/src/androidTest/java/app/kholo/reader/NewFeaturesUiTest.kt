package app.kholo.reader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.open.INTERNAL_VIEWER
import app.kholo.reader.settings.SettingsRepository
import app.kholo.reader.speech.ReadAloudService
import app.kholo.reader.speech.ReadAloudState
import app.kholo.reader.tools.PdfTools
import app.kholo.reader.tools.ToolKind
import app.kholo.reader.tools.ToolsActivity
import app.kholo.reader.tools.addWatermark
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val WAIT_MS = 60_000L
private const val KILL_SETTLE_MS = 2_000L
private const val TAG = "NewFeaturesUi"

/**
 * Naye features asli screen par: Read Aloud ka pehli baar ka sawaal aur bar, menu me Save copy, kharab PDF par
 * Repair button, aur Remove watermark / Repair tool. User ki Read Aloud wali setting test ke baad wapas.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class NewFeaturesUiTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app: Context get() = instrumentation.targetContext
    private val dir: File get() = File(app.cacheDir, "open").apply { mkdirs() }
    private val shots: File get() = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private val container get() = (app.applicationContext as KholoApp).container
    private val backgroundKey = booleanPreferencesKey("read_aloud_background")
    private var savedChoice: Boolean? = null

    @Suppress("UNCHECKED_CAST")
    private val settingsStore: DataStore<Preferences>
        get() = SettingsRepository::class.java.getDeclaredField("store").apply { isAccessible = true }
            .get(container.settings) as DataStore<Preferences>

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(app)
        savedChoice = runBlocking { container.settings.readAloudBackground.first() }
    }

    @After
    fun tearDown() {
        runBlocking {
            settingsStore.edit { prefs ->
                savedChoice?.let { prefs[backgroundKey] = it } ?: prefs.remove(backgroundKey)
            }
        }
        instrumentation.runOnMainSync { container.readAloud.stop() }
        File(dir, "ui-new").deleteRecursively()
    }

    private fun text(id: Int): String = app.getString(id)

    private fun shot(name: String) {
        rule.waitForIdle()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(shots, "new-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun file(name: String) = File(dir, "ui-new/$name").apply { parentFile?.mkdirs() }

    private fun shared(file: File): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)

    private fun fixture(name: String): Uri {
        val target = file(name)
        instrumentation.context.assets.open(name).use { input -> target.outputStream().use { input.copyTo(it) } }
        return shared(target)
    }

    private fun textPdf(name: String, pages: Int = 2): File {
        val target = file(name)
        PDDocument().use { doc ->
            repeat(pages) { index ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use {
                    it.beginText()
                    it.setFont(PDType1Font.HELVETICA, 18f)
                    it.newLineAtOffset(72f, 700f)
                    it.showText("This is page ${index + 1} of the test.")
                    it.endText()
                }
            }
            doc.save(target)
        }
        return target
    }

    private fun awaitText(value: String) = rule.waitUntilAtLeastOneExists(hasText(value), WAIT_MS)

    private fun awaitIcon(label: String) = rule.waitUntilAtLeastOneExists(hasContentDescription(label), WAIT_MS)

    private fun tap(value: String) = rule.onNode(hasText(value) and hasClickAction()).performClick()

    private fun tapIcon(label: String) = rule.onNode(hasContentDescription(label) and hasClickAction()).performClick()

    private fun exists(value: String) = rule.onAllNodes(hasText(value)).fetchSemanticsNodes().isNotEmpty()

    private fun viewer(uri: Uri, block: () -> Unit) = viewerScenario(uri) { block() }

    private fun viewerScenario(uri: Uri, block: (ActivityScenario<ViewerActivity>) -> Unit) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setComponent(ComponentName(app, INTERNAL_VIEWER))
            .setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ActivityScenario.launch<ViewerActivity>(intent).use(block)
    }

    private fun reading(): ReadAloudState.Active? = container.readAloud.state.value as? ReadAloudState.Active

    @Suppress("DEPRECATION") // Apni app ki services dekhne ke liye abhi bhi chalta hai.
    private fun serviceRunning(): Boolean =
        app.getSystemService(android.app.ActivityManager::class.java).getRunningServices(50)
            .any { it.service.className == ReadAloudService::class.java.name }

    private fun clearChoice() = runBlocking { settingsStore.edit { it.remove(backgroundKey) } }

    private fun chooseAppOpenOnly() = runBlocking { container.settings.setReadAloudBackground(false) }

    // ---------- Read Aloud ----------

    @Test
    fun firstListenAsksOnceThenPlaysPausesAndStops() {
        clearChoice()
        viewer(shared(textPdf("listen.pdf"))) {
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_ask))
            shot("listen-choice")
            tap(text(R.string.read_aloud_app_open))
            awaitText(text(R.string.read_aloud_playing))
            shot("listen-playing")
            tapIcon(text(R.string.read_aloud_pause))
            awaitText(text(R.string.read_aloud_paused))
            tapIcon(text(R.string.read_aloud_play))
            awaitText(text(R.string.read_aloud_playing))
            tapIcon(text(R.string.read_aloud_stop))
            rule.waitUntilDoesNotExist(hasText(text(R.string.read_aloud_playing)), WAIT_MS)
            // Doosri baar sawaal nahi, seedha padhna.
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_playing))
            assertTrue(!exists(text(R.string.read_aloud_ask)))
            tapIcon(text(R.string.read_aloud_stop))
        }
    }

    private fun shell(command: String): String =
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).let { fd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText().trim() }
        }

    private fun enginePid() = shell("pidof ${app.packageName}:androidx.pdf.service.PdfDocumentServiceImpl")

    /** Kam RAM wala phone band PDF ka engine maar deta hai. Agli PDF tab bhi khulni chahiye, atakni nahi. */
    @Test
    fun nextPdfOpensAfterThePhoneKillsThePdfEngine() {
        viewer(shared(textPdf("first.pdf"))) { awaitIcon(text(R.string.read_aloud)) }
        val before = enginePid()
        shell("am kill-all")
        Thread.sleep(KILL_SETTLE_MS)
        assertTrue("engine was not killed", before.isEmpty() || enginePid() != before)
        viewer(shared(textPdf("second.pdf"))) { awaitIcon(text(R.string.read_aloud)) }
    }

    @Test
    fun cancelOnFirstQuestionPlaysNothing() {
        clearChoice()
        viewer(shared(textPdf("cancel.pdf"))) {
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_ask))
            tap(text(R.string.action_cancel))
            rule.waitForIdle()
            assertTrue(!exists(text(R.string.read_aloud_playing)))
            assertTrue(!exists(text(R.string.read_aloud_loading)))
        }
    }

    /** Asli scan jaisa: likha hua text sirf photo me, PDF me koi text nahi. Isse OCR se padhna padega. */
    private fun photoOfText(): Uri {
        val bitmap = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f }
        val canvas = android.graphics.Canvas(bitmap)
        listOf(
            "Notice to all residents.",
            "The water supply will be off on Sunday",
            "from ten in the morning to two in the afternoon.",
            "Please store enough water a day before.",
        ).forEachIndexed { index, line -> canvas.drawText(line, 100f, 200f + index * 80, paint) }
        val bytes = java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            .toByteArray()
        val target = file("photo-scan.pdf")
        val tools = PdfTools(app, File(app.cacheDir, "ui-scratch"))
        tools.photosToPdf(listOf { java.io.ByteArrayInputStream(bytes) }, target)
        return shared(target)
    }

    @Test
    fun scannedPdfIsReadWithOcr() {
        chooseAppOpenOnly()
        viewer(photoOfText()) {
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            rule.waitUntilAtLeastOneExists(
                hasText(text(R.string.read_aloud_playing)) or hasText(text(R.string.read_aloud_no_text)),
                WAIT_MS,
            )
            shot("listen-scan")
            assertTrue(exists(text(R.string.read_aloud_playing)))
            tapIcon(text(R.string.read_aloud_stop))
        }
    }

    /** Sirf lakeeron wala page: padhne ko kuch nahi, to saaf sandesh, atakna nahi. */
    @Test
    fun pageWithOnlyLinesSaysNoText() {
        chooseAppOpenOnly()
        viewer(fixture("scan-like.pdf")) {
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_no_text))
            tapIcon(text(R.string.action_close))
            rule.waitUntilDoesNotExist(hasText(text(R.string.read_aloud_no_text)), WAIT_MS)
        }
    }

    @Test
    fun appOpenOnlyPausesWhenAppGoesAway() {
        chooseAppOpenOnly()
        viewerScenario(shared(textPdf("away.pdf", pages = 6))) { scenario ->
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_playing))
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            Thread.sleep(1_000)
            Log.i(TAG, "app-open-only after leaving=${reading()} service=${serviceRunning()}")
            assertTrue(reading()?.playing == false)
            assertTrue(!serviceRunning())
        }
    }

    @Test
    fun backgroundModeKeepsReadingWithNotification() {
        runBlocking { container.settings.setReadAloudBackground(true) }
        viewerScenario(shared(textPdf("background.pdf", pages = 6))) { scenario ->
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_playing))
            Thread.sleep(1_000)
            assertTrue("notification service not running", serviceRunning())
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            Thread.sleep(2_000)
            Log.i(TAG, "background after leaving=${reading()} service=${serviceRunning()}")
            assertTrue(reading()?.playing == true)
            instrumentation.runOnMainSync { container.readAloud.stop() }
            Thread.sleep(1_000)
            assertTrue("service left behind after stop", !serviceRunning())
        }
    }

    @Test
    fun closingTheFileStopsReading() {
        chooseAppOpenOnly()
        viewer(shared(textPdf("close.pdf", pages = 4))) {
            awaitIcon(text(R.string.read_aloud))
            tapIcon(text(R.string.read_aloud))
            awaitText(text(R.string.read_aloud_playing))
        }
        rule.waitForIdle()
        Thread.sleep(1_000)
        assertTrue(container.readAloud.state.value !is ReadAloudState.Active)
    }

    // ---------- Menu: Save copy, Summary ----------

    @Test
    fun menuHasSaveCopyAndSummaryOnlyWhenPhoneSupportsIt() {
        viewer(shared(textPdf("menu.pdf"))) {
            awaitIcon(text(R.string.action_more))
            Thread.sleep(3_000) // AI check ko samay.
            tapIcon(text(R.string.action_more))
            awaitText(text(R.string.action_save_copy))
            shot("menu")
            val summary = exists(text(R.string.summary))
            val supported = runBlocking { container.summarizer.available() }
            Log.i(TAG, "menu summary shown=$summary phone supports=$supported")
            assertTrue(summary == supported)
        }
    }

    // ---------- Kharab PDF ----------

    @Test
    fun brokenPdfOffersRepairAndOpensTheTool() {
        val broken = file("broken.pdf").apply { writeText("%PDF-1.7\n" + "garbage ".repeat(500)) }
        val monitor = instrumentation.addMonitor(ToolsActivity::class.java.name, null, false)
        viewer(shared(broken)) {
            awaitText(text(R.string.tool_repair))
            shot("broken-open")
            tap(text(R.string.tool_repair))
            val tools = instrumentation.waitForMonitorWithTimeout(monitor, WAIT_MS)
            assertNotNull("Repair tool did not open", tools)
            shot("broken-repair-tool")
            tools?.finish()
        }
        instrumentation.removeMonitor(monitor)
    }

    // ---------- Tools ----------

    private fun tool(kind: ToolKind, uri: Uri, block: () -> Unit) {
        ActivityScenario.launch<ToolsActivity>(ToolsActivity.intent(app, kind).setData(uri)).use { block() }
    }

    @Test
    fun removeWatermarkToolCleansOurWatermark() {
        val marked = file("marked.pdf")
        PdfTools(app, File(app.cacheDir, "ui-scratch")).edit(textPdf("plain.pdf"), marked) {
            it.addWatermark("CONFIDENTIAL") { _, _ -> }
        }
        tool(ToolKind.RemoveWatermark, shared(marked)) {
            awaitText(text(R.string.unmark_note))
            tap(text(R.string.tool_remove_watermark))
            awaitText(text(R.string.tool_done))
            shot("unmark-done")
            assertTrue(!exists(text(R.string.unmark_none_found)))
        }
    }

    @Test
    fun removeWatermarkOnPlainFileSaysNoneFound() {
        tool(ToolKind.RemoveWatermark, shared(textPdf("plain2.pdf"))) {
            awaitText(text(R.string.unmark_note))
            tap(text(R.string.tool_remove_watermark))
            awaitText(text(R.string.unmark_none_found))
            shot("unmark-none")
        }
    }

    @Test
    fun repairToolFixesShiftedXref() {
        val good = textPdf("good.pdf", pages = 3).readBytes()
        val header = String(good, Charsets.ISO_8859_1).indexOf('\n') + 1
        val junk = "%%junk%%\n".repeat(40).toByteArray(Charsets.ISO_8859_1)
        val broken = file("shifted.pdf").apply {
            writeBytes(good.copyOfRange(0, header) + junk + good.copyOfRange(header, good.size))
        }
        tool(ToolKind.Repair, shared(broken)) {
            awaitText(text(R.string.repair_note))
            tap(text(R.string.tool_repair))
            awaitText(text(R.string.tool_done))
            shot("repair-done")
        }
    }

    @Test
    fun repairToolOnGarbageShowsAnErrorNotACrash() {
        val garbage = file("garbage.pdf").apply { writeText("%PDF-1.7\n" + "garbage ".repeat(500)) }
        tool(ToolKind.Repair, shared(garbage)) {
            awaitText(text(R.string.repair_note))
            tap(text(R.string.tool_repair))
            rule.waitUntilAtLeastOneExists(
                hasText(text(R.string.error_corrupt)) or hasText(text(R.string.tool_done)),
                WAIT_MS,
            )
            shot("repair-garbage")
            Log.i(TAG, "garbage repair corrupt=${exists(text(R.string.error_corrupt))}")
            assertTrue(exists(text(R.string.error_corrupt)))
        }
    }
}
