package app.kholo.reader.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.R
import app.kholo.reader.convert.EMU_PER_INCH
import app.kholo.reader.convert.MAX_SHEET_ROWS
import app.kholo.reader.convert.PptxWriter
import app.kholo.reader.convert.writeXlsx
import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.docx.DocBlock
import app.kholo.reader.docx.PptxParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Excel, PowerPoint, page size, compare, photo aur kitab scan: bani file dobara khol kar jaanchte hain. */
class MoreToolsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val dir = File(context.cacheDir, "more-tools-test")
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

    private fun render(file: File, index: Int, dpi: Int): Bitmap =
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(index).use { page ->
                Bitmap.createBitmap(page.width * dpi / 72, page.height * dpi / 72, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                    page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }

    private fun run(runner: ToolRunner, source: File?, inputs: List<File> = emptyList(), pages: Int = 0): ToolOutput {
        var made = 0
        val files = object : ToolFiles {
            override fun newFile(extension: String) = File(dir, "out${made++}$extension")

            override fun copy(input: ToolInput, extension: String) = newFile(extension).also { out ->
                context.contentResolver.openInputStream(input.uri)!!.use { s -> out.outputStream().use(s::copyTo) }
            }

            override fun track(file: File) = Unit
        }
        val state = ToolUiState(
            inputs = inputs.map { ToolInput(Uri.fromFile(it), it.name, it.length()) },
            pageCount = pages,
        )
        val job = ToolJob(state, "test", tools, context.contentResolver, source, files, { page, dpi ->
            render(source!!, page, dpi)
        }) { PageOcr(context) }
        return runner.run(job) { _, _ -> }
    }

    /** Bani PDF ka pehla page `files/shots` me, aankh se jaanchne ke liye. */
    private fun shot(file: File, name: String) {
        val shots = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
        val page = render(file, 0, 110)
        File(shots, "$name.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    private fun pages(file: File): Int = PDDocument.load(file).use { it.numberOfPages }

    /** Har line apni jagah par: [rows] ke cells [columns] x par. */
    private fun tablePdf(name: String, rows: List<List<String>>, columns: List<Float>): File {
        val out = File(dir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                rows.forEachIndexed { r, row ->
                    row.forEachIndexed { c, cell ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 10f)
                        stream.newLineAtOffset(columns[c], 780f - r * 18f)
                        stream.showText(cell)
                        stream.endText()
                    }
                }
            }
            doc.save(out)
        }
        return out
    }

    private fun linesPdf(name: String, lines: List<String>, size: PDRectangle = PDRectangle.A4): File =
        File(dir, name).also { out ->
            PDDocument().use { doc ->
                val page = PDPage(size)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    lines.forEachIndexed { i, line ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 12f)
                        stream.newLineAtOffset(200f, size.height / 2 - i * 16f)
                        stream.showText(line)
                        stream.endText()
                    }
                }
                doc.save(out)
            }
        }

    @Test
    fun csvBecomesATablePdfWithItsHeader() {
        val csv = File(dir, "bills.csv").apply { writeText("Item,Amount\nचाय,20\nBread,\"1,200\"\n") }
        val out = run(ExcelToPdfRunner, csv).files.single()
        shot(out, "sheet-csv")
        val found = text(out)
        assertTrue(found, found.contains("Item") && found.contains("Bread") && found.contains("1,200"))
    }

    @Test
    fun wideSheetSplitsColumnsAcrossPages() {
        val xlsx = File(dir, "wide.xlsx")
        val header = List(30) { "Column title $it" }
        writeXlsx(xlsx, listOf(header) + List(40) { r -> List(30) { c -> "R${r}C$c value" } })
        val out = run(ExcelToPdfRunner, xlsx).files.single()
        shot(out, "sheet-wide")
        assertTrue(pages(out) >= 2)
        val found = text(out)
        assertTrue(found.contains("R39C0 value") && found.contains("R39C29 value"))
    }

    @Test
    fun xlsxBecomesAPdfAndALongSheetIsCut() {
        val xlsx = File(dir, "big.xlsx")
        writeXlsx(xlsx, listOf(listOf("Name", "Score")) + List(MAX_SHEET_ROWS + 50) { listOf("Row$it", "$it") })
        val output = run(ExcelToPdfRunner, xlsx)
        shot(output.files.single(), "sheet-xlsx")
        assertEquals(R.string.sheet_rows_cut, output.note)
        val found = text(output.files.single())
        assertTrue(found.contains("Row10"))
        assertTrue("rows after the cut are not drawn", !found.contains("Row${MAX_SHEET_ROWS + 10}"))
    }

    @Test
    fun pdfTableComesOutInSeparateExcelColumns() {
        val pdf = tablePdf(
            "statement.pdf",
            listOf(
                listOf("Date", "Details", "Amount"),
                listOf("01-04-2026", "Opening", "1200"),
                listOf("02-04-2026", "Rent", "500"),
            ),
            listOf(40f, 160f, 420f),
        )
        val output = run(PdfToExcelRunner, pdf, pages = 1)
        assertEquals(R.string.excel_check_note, output.note)
        val sheet = ZipFile(output.files.single()).use { zip ->
            zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).reader().readText()
        }
        assertTrue(sheet, sheet.contains("""<c r="C2"><v>1200</v></c>"""))
        assertTrue(sheet, sheet.contains(">Rent<"))
    }

    @Test
    fun pdfBecomesOneSlidePerPageAndPowerPointBecomesPdf() {
        val pdf = File(dir, "two.pdf")
        PDDocument().use { doc ->
            repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(pdf)
        }
        val pptx = run(PdfToPptRunner, pdf, pages = 2).files.single()
        val blocks = SafeZip(pptx).use { PptxParser(it).parse().blocks }
        val slides = blocks.count { it is DocBlock.SlideHeader }
        assertEquals(2, slides)
        // Wahi PPTX wapas PDF: har slide ek page.
        val back = run(WordToPdfRunner, pptx).files.single()
        shot(back, "ppt-back")
        assertEquals(2, pages(back))
    }

    @Test
    fun pptxWithPicturesTurnsIntoPdfPages() {
        val pptx = File(dir, "pics.pptx")
        val jpeg = java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
                .compress(Bitmap.CompressFormat.JPEG, 80, it)
        }.toByteArray()
        PptxWriter(pptx, EMU_PER_INCH * 10, EMU_PER_INCH * 5625 / 1000).use { writer ->
            repeat(3) { writer.addPicture(jpeg, 160, 90) }
            writer.finish()
        }
        assertEquals(3, pages(run(WordToPdfRunner, pptx).files.single()))
    }

    @Test
    fun letterPageIsPutOnA4AndKeepsItsText() {
        val pdf = linesPdf("letter.pdf", listOf("Hello A4"), PDRectangle.LETTER)
        val out = run(PageSizeRunner(PageFit.A4), pdf, pages = 1).files.single()
        shot(out, "letter-on-a4")
        PDDocument.load(out).use { doc ->
            val box = doc.getPage(0).mediaBox
            assertEquals(PDRectangle.A4.width, box.width, 0.5f)
            assertEquals(PDRectangle.A4.height, box.height, 0.5f)
        }
        assertTrue(text(out).contains("Hello A4"))
    }

    @Test
    fun trimCutsTheEmptyWhiteEdges() {
        val pdf = linesPdf("small.pdf", listOf("middle"))
        val out = run(PageSizeRunner(PageFit.Trim), pdf, pages = 1).files.single()
        PDDocument.load(out).use { doc ->
            val crop = doc.getPage(0).cropBox
            assertTrue("width ${crop.width}", crop.width < PDRectangle.A4.width / 2)
            assertTrue("height ${crop.height}", crop.height < PDRectangle.A4.height / 2)
        }
        assertTrue(text(out).contains("middle"))
    }

    @Test
    fun compareFindsTheChangedLine() {
        val old = linesPdf("old.pdf", listOf("Rent 5000", "Name Asha"))
        val new = linesPdf("new.pdf", listOf("Rent 6000", "Name Asha"))
        val labels = CompareLabels("%d removed", "%d added", "same", "no text", "page %1\$d / %2\$d", "more")
        val output = run(CompareRunner(labels), null, inputs = listOf(old, new))
        assertEquals(R.string.compare_found, output.note)
        assertEquals(2, output.noteCount)
        shot(output.files.single(), "compare-report")
        val report = text(output.files.single())
        assertTrue(report, report.contains("Rent 5000") && report.contains("Rent 6000"))
        val same = run(CompareRunner(labels), null, inputs = listOf(old, old))
        assertEquals(R.string.compare_same, same.note)
    }

    @Test
    fun photoIsCutSquareShrunkAndSavedAsPng() {
        val photo = File(dir, "wide.jpg")
        photo.outputStream().use {
            Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val out = run(ImageToolsRunner(ImageFormat.Png, ImageShape.Square, 50), null, inputs = listOf(photo))
        val made = BitmapFactory.decodeFile(out.files.single().path)
        assertEquals(100, made.width)
        assertEquals(100, made.height)
        val header = out.files.single().readBytes().take(4)
        assertEquals(listOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), header)
        assertNull(out.note)
    }

    @Test
    fun bookModeSplitsAWidePhotoIntoTwoPages() {
        val wide = File(dir, "book.jpg")
        wide.outputStream().use {
            Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val tall = File(dir, "page.jpg")
        tall.outputStream().use {
            Bitmap.createBitmap(500, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val book = run(PhotosRunner("", book = true), null, inputs = listOf(wide, tall)).files.single()
        assertEquals(3, pages(book))
        val plain = run(PhotosRunner(""), null, inputs = listOf(wide, tall)).files.single()
        assertEquals(2, pages(plain))
    }
}
