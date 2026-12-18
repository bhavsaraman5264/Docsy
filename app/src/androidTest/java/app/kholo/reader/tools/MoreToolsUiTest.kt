package app.kholo.reader.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.R
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val WAIT_MS = 60_000L

/** Naye tools asli ToolsActivity par: file do, option chuno, button dabao, nateeja dekho. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MoreToolsUiTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val shots: File get() = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }

    private fun text(id: Int): String = app.getString(id)

    private fun shot(name: String) {
        rule.waitForIdle()
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(shots, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun file(name: String) = File(app.cacheDir, "open/$name").apply { parentFile?.mkdirs() }

    private fun shared(file: File): Uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)

    private fun textPdf(name: String, lines: List<String>): Uri {
        PDFBoxResourceLoader.init(app)
        val out = file(name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                lines.forEachIndexed { i, line ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 11f)
                    stream.newLineAtOffset(150f, 500f - i * 16f)
                    stream.showText(line)
                    stream.endText()
                }
            }
            doc.save(out)
        }
        return shared(out)
    }

    private fun photo(name: String, width: Int, height: Int): Uri {
        val out = file(name)
        out.outputStream().use {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(30, 120, 200)) }
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        return shared(out)
    }

    private fun run(kind: ToolKind, uri: Uri, block: () -> Unit) {
        ActivityScenario.launch<ToolsActivity>(ToolsActivity.intent(app, kind).setData(uri)).use { block() }
    }

    private fun awaitText(value: String) = rule.waitUntilAtLeastOneExists(hasText(value), WAIT_MS)

    private fun tap(value: String) = rule.onNode(hasText(value) and hasClickAction()).performClick()

    private fun finishes(name: String, resultName: String) {
        awaitText(text(R.string.tool_done))
        awaitText(resultName)
        shot("$name-done")
    }

    @Test
    fun excelToPdfMakesAPdfFromCsv() {
        val csv = file("prices.csv").apply { writeText("Item,Price\nTea,20\nBread,45\n") }
        run(ToolKind.ExcelToPdf, shared(csv)) {
            awaitText("prices.csv")
            shot("excel-form")
            tap(text(R.string.tool_make_pdf))
            finishes("excel", "prices.pdf")
        }
    }

    @Test
    fun pdfToExcelMakesASheet() {
        run(ToolKind.PdfToExcel, textPdf("table.pdf", listOf("Date      Amount", "01-04  1200"))) {
            awaitText(text(R.string.excel_check_note))
            tap(text(R.string.tool_pdf_to_excel))
            finishes("pdf-excel", "table.xlsx")
        }
    }

    @Test
    fun pdfToPowerPointMakesSlides() {
        run(ToolKind.PdfToPpt, textPdf("deck.pdf", listOf("Slide one"))) {
            awaitText(text(R.string.ppt_pictures_note))
            tap(text(R.string.tool_pdf_to_ppt))
            finishes("pdf-ppt", "deck.pptx")
        }
    }

    @Test
    fun cropToA4AndTrimBothSave() {
        run(ToolKind.PageSize, textPdf("letter.pdf", listOf("Hello"))) {
            awaitText(text(R.string.page_fit_note))
            shot("page-size-form")
            tap(text(R.string.page_fit_trim))
            awaitText(text(R.string.page_fit_trim_note))
            tap(text(R.string.action_save))
            finishes("page-trim", "letter-cropped.pdf")
        }
    }

    @Test
    fun compareWaitsForTheSecondFile() {
        run(ToolKind.Compare, textPdf("old.pdf", listOf("Rent 5000"))) {
            awaitText(text(R.string.compare_need_two))
            shot("compare-one-file")
            rule.onNode(hasText(text(R.string.tool_compare)) and hasClickAction()).assertIsNotEnabled()
        }
    }

    @Test
    fun photoBecomesASquarePng() {
        run(ToolKind.ImageTools, photo("wide.jpg", 800, 400)) {
            awaitText(text(R.string.image_format))
            tap("PNG")
            tap(text(R.string.image_shape_square))
            tap("50%")
            shot("image-tools-form")
            tap(text(R.string.action_save))
            finishes("image-tools", "wide-edited.png")
        }
    }

    @Test
    fun qrOnAPhotoWithoutACodeSaysSo() {
        run(ToolKind.QrScan, photo("plain.jpg", 600, 600)) {
            // Model download na hua ho (naya emulator) to "taiyar ho raha hai", warna "koi code nahi mila".
            rule.waitUntil(WAIT_MS) {
                listOf(R.string.qr_not_found, R.string.qr_not_ready).any { id ->
                    rule.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty()
                }
            }
            rule.onNode(hasText(text(R.string.qr_from_photo)) and hasClickAction()).assertExists()
            shot("qr-photo")
        }
    }
}
