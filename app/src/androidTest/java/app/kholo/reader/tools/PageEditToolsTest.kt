package app.kholo.reader.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.R
import app.kholo.reader.core.ocr.PageOcr
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Sign, text, kaala dabba aur form: bani PDF dobara khol kar jaanchte hain. */
class PageEditToolsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val dir = File(context.cacheDir, "page-edit-test")
    private lateinit var tools: PdfTools

    @Before
    fun setUp() {
        dir.mkdirs()
        PDFBoxResourceLoader.init(context)
        tools = PdfTools(context, dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun asset(name: String): File {
        val out = File(dir, name)
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun render(file: File, index: Int, dpi: Int): Bitmap =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(index).use { page ->
                Bitmap.createBitmap(page.width * dpi / 72, page.height * dpi / 72, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                    page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }

    private fun run(runner: ToolRunner, source: File): ToolOutput {
        var made = 0
        val files = object : ToolFiles {
            override fun newFile(extension: String) = File(dir, "out${made++}$extension")

            override fun copy(input: ToolInput, extension: String) = throw UnsupportedOperationException()

            override fun track(file: File) = Unit
        }
        val job = ToolJob(
            ToolUiState(),
            "test",
            tools,
            context.contentResolver,
            source,
            files,
            { page, dpi -> render(source, page, dpi) },
        ) { PageOcr(context) }
        return runner.run(job) { _, _ -> }
    }

    private fun pageText(file: File, page: Int): String = PDDocument.load(file).use { doc ->
        PDFTextStripper().apply {
            startPage = page
            endPage = page
        }.getText(doc)
    }

    private fun pages(file: File) = PDDocument.load(file).use { it.numberOfPages }

    @Test
    fun textAndWhiteBoxGoOnTopAndThePageTextStays() {
        val source = asset("simple.pdf")
        val hindi = MarkLook.Picture(textPicture("नमस्ते", Color.BLACK), seeThrough = true)
        val marks = listOf(
            PageMark(0, 0, MarkBox(0.1f, 0.1f, 0.3f, 0.05f), hindi),
            PageMark(1, 0, MarkBox(0.5f, 0.5f, 0.2f, 0.05f), MarkLook.White),
        )
        val out = run(MarksRunner(marks, "edited"), source).files.single()
        assertEquals(pages(source), pages(out))
        assertEquals(pageText(source, 1), pageText(out, 1))
        PDDocument.load(out).use { doc -> assertTrue(doc.getPage(0).resources.xObjectNames.any()) }
    }

    @Test
    fun blackBoxTurnsOnlyThatPageIntoAPicture() {
        val source = asset("simple.pdf")
        val marks = listOf(PageMark(0, 0, MarkBox(0f, 0f, 1f, 0.3f), MarkLook.Black))
        val out = run(MarksRunner(marks, "hidden"), source).files.single()
        assertEquals(pages(source), pages(out))
        assertTrue(pageText(source, 1).isNotBlank())
        assertTrue(pageText(out, 1).isBlank())
        if (pages(source) > 1) assertEquals(pageText(source, 2), pageText(out, 2))
    }

    private fun formPdf(): File {
        val file = File(dir, "form.pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val form = PDAcroForm(doc)
            doc.documentCatalog.acroForm = form
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 12 Tf 0 g"
            val field = PDTextField(form)
            field.partialName = "fullname"
            field.alternateFieldName = "Full name"
            val widget = field.widgets.single()
            widget.rectangle = PDRectangle(50f, 700f, 300f, 24f)
            widget.page = page
            page.annotations.add(widget)
            form.fields.add(field)
            doc.save(file)
        }
        return file
    }

    @Test
    fun formAnswersAreWrittenAndFlattenRemovesTheBoxes() {
        val source = formPdf()
        val field = tools.read(source) { it.formFields() }.single()
        assertEquals("Full name", field.label)
        assertEquals(FieldType.Text, field.type)
        val output = run(FillFormRunner(mapOf(field.name to "Test Name"), flatten = true), source)
        assertNull(output.note)
        val out = output.files.single()
        assertTrue(pageText(out, 1).contains("Test Name"))
        PDDocument.load(out).use { doc -> assertTrue(doc.documentCatalog.acroForm?.fields.isNullOrEmpty()) }
    }

    @Test
    fun hindiAnswerIsKeptButNotFlattened() {
        val source = formPdf()
        val output = run(FillFormRunner(mapOf("fullname" to "परीक्षा"), flatten = true), source)
        assertEquals(R.string.form_not_flat, output.note)
        PDDocument.load(output.files.single()).use { doc ->
            val form = doc.documentCatalog.acroForm
            assertEquals("परीक्षा", form.getField("fullname").valueAsString)
            assertTrue(form.needAppearances)
        }
    }

    @Test
    fun flattenWithoutAFormSaysSoAndKeepsThePages() {
        val source = asset("simple.pdf")
        val output = run(FlattenRunner, source)
        assertEquals(R.string.flatten_none, output.note)
        assertEquals(pages(source), pages(output.files.single()))
        assertFalse(pageText(output.files.single(), 1).isBlank())
    }
}
