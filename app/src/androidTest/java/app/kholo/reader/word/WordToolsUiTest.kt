package app.kholo.reader.word

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.R
import app.kholo.reader.ViewerActivity
import app.kholo.reader.open.INTERNAL_VIEWER
import app.kholo.reader.tools.ToolKind
import app.kholo.reader.tools.ToolsActivity
import app.kholo.reader.tools.ToolsViewModel
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val WAIT_MS = 60_000L
private const val TAG = "WordToolsUi"
private const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

/** Word ke saare tool asli screen par: file do, button dabao, sahi sandesh aaye. Galat file par galti, crash nahi. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class WordToolsUiTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app: Context get() = instrumentation.targetContext
    private val dir: File get() = File(app.cacheDir, "open/ui-word").apply { mkdirs() }
    private val shots: File get() = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun text(id: Int): String = app.getString(id)

    private fun shot(name: String) {
        rule.waitForIdle()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(shots, "word-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shared(file: File): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)

    private fun fixture(name: String, saveAs: String = name): Uri {
        val target = File(dir, saveAs)
        instrumentation.context.assets.open(name).use { input -> target.outputStream().use { input.copyTo(it) } }
        return shared(target)
    }

    private fun awaitText(value: String) = rule.waitUntilAtLeastOneExists(hasText(value), WAIT_MS)

    private fun tap(value: String) = rule.onNode(hasText(value) and hasClickAction()).performClick()

    private fun type(label: Int, value: String) =
        rule.onNode(hasSetTextAction() and hasText(text(label))).performTextInput(value)

    private fun exists(value: String) = rule.onAllNodes(hasText(value)).fetchSemanticsNodes().isNotEmpty()

    private fun tool(kind: ToolKind, uri: Uri, block: (ActivityScenario<ToolsActivity>) -> Unit) {
        ActivityScenario.launch<ToolsActivity>(ToolsActivity.intent(app, kind).setData(uri)).use(block)
    }

    @Test
    fun compressWordFinishes() {
        tool(ToolKind.CompressWord, fixture("word-3000.docx")) {
            awaitText(text(R.string.compress_word_note))
            tap(text(R.string.tool_compress_word))
            awaitText(text(R.string.tool_done))
            shot("compress")
        }
    }

    @Test
    fun oldDocInWordToolSaysUseWordToPdf() {
        tool(ToolKind.CompressWord, fixture("old.doc")) {
            awaitText(text(R.string.compress_word_note))
            tap(text(R.string.tool_compress_word))
            awaitText(text(R.string.error_needs_docx))
            shot("old-doc")
        }
    }

    @Test
    fun mergeWordNeedsTwoThenJoins() {
        tool(ToolKind.MergeWord, fixture("rich.docx")) { scenario ->
            awaitText(text(R.string.merge_word_need_two))
            shot("merge-one")
            val second = fixture("word-3000.docx")
            scenario.onActivity { ViewModelProvider(it)[ToolsViewModel::class.java].addInputs(listOf(second)) }
            awaitText(text(R.string.merge_word_note))
            tap(text(R.string.tool_merge_word))
            awaitText(text(R.string.tool_done))
            shot("merge-done")
        }
    }

    @Test
    fun wordToJpgMakesPages() {
        tool(ToolKind.WordToImages, fixture("rich.docx")) {
            awaitText(text(R.string.tool_word_to_jpg))
            tap(text(R.string.tool_word_to_jpg))
            awaitText(text(R.string.tool_done))
            shot("jpg")
        }
    }

    @Test
    fun findAndReplaceCountsChanges() {
        tool(ToolKind.ReplaceWord, fixture("rich.docx")) {
            awaitText(text(R.string.replace_note))
            type(R.string.replace_find, "Indore")
            type(R.string.replace_with, "Bhopal")
            tap(text(R.string.tool_replace_word))
            awaitText(app.getString(R.string.replace_done, 1))
            shot("replace")
        }
    }

    @Test
    fun findWithNoMatchSaysSo() {
        tool(ToolKind.ReplaceWord, fixture("rich.docx")) {
            awaitText(text(R.string.replace_note))
            type(R.string.replace_find, "Mumbai")
            tap(text(R.string.tool_replace_word))
            awaitText(text(R.string.replace_none))
        }
    }

    @Test
    fun unlockWordWrongThenRightPassword() {
        tool(ToolKind.UnlockWord, fixture("agile.docx")) {
            awaitText(text(R.string.password_label))
            type(R.string.password_label, "galat")
            tap(text(R.string.tool_unlock_word))
            awaitText(text(R.string.error_wrong_password))
            shot("unlock-wrong")
        }
        tool(ToolKind.UnlockWord, fixture("agile.docx", "agile-2.docx")) {
            awaitText(text(R.string.password_label))
            type(R.string.password_label, "kholo123")
            tap(text(R.string.tool_unlock_word))
            awaitText(text(R.string.tool_done))
            shot("unlock-done")
        }
    }

    @Test
    fun unlockOnFileWithoutPasswordSaysSo() {
        tool(ToolKind.UnlockWord, fixture("rich.docx")) {
            awaitText(text(R.string.password_label))
            type(R.string.password_label, "anything")
            tap(text(R.string.tool_unlock_word))
            awaitText(text(R.string.word_no_password))
        }
    }

    @Test
    fun cleanWordRemovesAuthor() {
        tool(ToolKind.CleanWord, fixture("rich.docx")) {
            awaitText(text(R.string.clean_word_note))
            tap(text(R.string.tool_clean_word))
            awaitText(text(R.string.word_clean_done))
            shot("clean")
        }
    }

    @Test
    fun photoBecomesEditableWord() {
        val bitmap = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f }
        listOf("Notice to all residents.", "The water supply will be off on Sunday.")
            .forEachIndexed { index, line -> Canvas(bitmap).drawText(line, 100f, 200f + index * 120, paint) }
        val photo = File(dir, "notice.jpg")
        photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        tool(ToolKind.ScanToWord, shared(photo)) {
            awaitText(text(R.string.scan_word_note))
            tap(text(R.string.tool_make_word))
            awaitText(text(R.string.scan_word_check))
            shot("scan-to-word")
        }
    }

    @Test
    fun wordCountShowsInViewerMenu() {
        val intent = Intent(Intent.ACTION_VIEW)
            .setComponent(ComponentName(app, INTERNAL_VIEWER))
            .setDataAndType(fixture("rich.docx"), DOCX_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ActivityScenario.launch<ViewerActivity>(intent).use {
            rule.waitUntilAtLeastOneExists(hasContentDescription(text(R.string.action_more)), WAIT_MS)
            awaitText("Project report")
            rule.onNode(hasContentDescription(text(R.string.action_more)) and hasClickAction()).performClick()
            awaitText(text(R.string.word_count))
            tap(text(R.string.word_count))
            awaitText(text(R.string.word_count_words))
            shot("count")
            Log.i(TAG, "count dialog pages shown=${exists(text(R.string.word_count_pages))}")
            assertTrue(exists(text(R.string.word_count_pages)))
        }
    }
}
