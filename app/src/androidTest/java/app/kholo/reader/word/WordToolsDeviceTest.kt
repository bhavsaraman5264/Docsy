package app.kholo.reader.word

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kholo.reader.convert.DocumentLoader
import app.kholo.reader.convert.DocumentPdfWriter
import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.core.ocr.PageOcr
import app.kholo.reader.docx.DocBlock
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "WordTools"

/**
 * Word tools ke woh hisse jo Android par hi chalte hain: Bitmap se photo chhoti, OCR se text, aur bani hui file
 * hamare hi Word reader aur Word to PDF se khulti hai ya nahi. Nateeje `files/word-out` me, laptop par jaanch ke liye.
 */
@RunWith(AndroidJUnit4::class)
class WordToolsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val dir = File(context.cacheDir, "word-device").apply { mkdirs() }
    private val keep = File(context.getExternalFilesDir(null), "word-out").apply { mkdirs() }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun newFile(suffix: String) = File.createTempFile("word", suffix, dir)

    private fun asset(name: String): File = File(dir, name).apply {
        instrumentation.context.assets.open(name).use { input -> outputStream().use { input.copyTo(it) } }
    }

    private fun photo(width: Int, height: Int, alpha: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val random = Random(7)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        // Asli photo jaisi: rangon ke dabbe aur shor, taaki JPEG aasani se chhoti na ho.
        for (i in 0 until 3_000) {
            val opacity = if (alpha) random.nextInt(80, 255) else 255
            paint.color = Color.argb(opacity, random.nextInt(256), random.nextInt(256), random.nextInt(256))
            val x = random.nextInt(width).toFloat()
            val y = random.nextInt(height).toFloat()
            canvas.drawRect(x, y, x + random.nextInt(10, 120), y + random.nextInt(10, 120), paint)
        }
        val format = if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        return ByteArrayOutputStream().also { bitmap.compress(format, 95, it) }.toByteArray().also { bitmap.recycle() }
    }

    private fun picturesDocx(): File {
        val file = File(dir, "pictures.docx")
        val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        val r = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val main = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"
        val relsType = "application/vnd.openxmlformats-package.relationships+xml"
        val parts = mapOf(
            CONTENT_TYPES to """<?xml version="1.0"?><Types xmlns="$pkg/content-types">""" +
                """<Default Extension="rels" ContentType="$relsType"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Default Extension="jpg" ContentType="image/jpeg"/>""" +
                """<Default Extension="png" ContentType="image/png"/>""" +
                """<Override PartName="/word/document.xml" ContentType="$main"/></Types>""",
            ROOT_RELS to """<?xml version="1.0"?><Relationships xmlns="$pkg/relationships">""" +
                """<Relationship Id="rId1" Type="$r/officeDocument" Target="word/document.xml"/></Relationships>""",
            DOCUMENT_XML to """<?xml version="1.0"?><w:document xmlns:w="$w" xmlns:r="$r"><w:body>""" +
                """<w:p><w:r><w:t>Photo report</w:t></w:r></w:p>${picture("rId5")}${picture("rId6")}""" +
                """<w:sectPr/></w:body></w:document>""",
            DOCUMENT_RELS to """<?xml version="1.0"?><Relationships xmlns="$pkg/relationships">""" +
                """<Relationship Id="rId5" Type="$r/image" Target="media/image1.jpg"/>""" +
                """<Relationship Id="rId6" Type="$r/image" Target="media/image2.png"/></Relationships>""",
        ).mapValues { it.value.toByteArray() } + mapOf(
            "word/media/image1.jpg" to photo(3200, 2400, alpha = false),
            "word/media/image2.png" to photo(2600, 2600, alpha = true),
        )
        ZipOutputStream(file.outputStream()).use { zip ->
            parts.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    /** Word ki asli tasveer jaisa paragraph: `a:blip` se relationship [id] ki photo. */
    private fun picture(id: String): String {
        val drawing = "http://schemas.openxmlformats.org/drawingml/2006"
        return """<w:p><w:r><w:drawing><wp:inline xmlns:wp="$drawing/wordprocessingDrawing">""" +
            """<wp:extent cx="3048000" cy="2286000"/><wp:docPr id="1" name="Picture"/>""" +
            """<a:graphic xmlns:a="$drawing/main"><a:graphicData uri="$drawing/picture">""" +
            """<pic:pic xmlns:pic="$drawing/picture"><pic:blipFill><a:blip r:embed="$id"/></pic:blipFill>""" +
            """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
    }

    private fun opensInOurReader(file: File): String = DocumentLoader(::newFile).load(file).use { loaded ->
        val pdf = newFile(".pdf")
        DocumentPdfWriter(loaded.images) { _, _ -> }.write(loaded.parsed, pdf)
        assertTrue("no pdf made", pdf.length() > 0)
        loaded.parsed.blocks.filterIsInstance<DocBlock.Paragraph>().joinToString(" ") { it.text.text }
    }

    @Test
    fun compressShrinksPhotosAndKeepsTypesAndText() {
        val source = picturesDocx()
        val out = File(keep, "compressed.docx")
        compressDocx(source, out) { _, _ -> }
        Log.i(TAG, "compress ${source.length()} -> ${out.length()}")
        assertTrue("${out.length()} !< ${source.length()}", out.length() < source.length() * 0.6)
        SafeZip(out).use { zip ->
            val jpg = zip.bytes("word/media/image1.jpg")!!
            val png = zip.bytes("word/media/image2.png")!!
            val jpgSize = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpg, 0, jpg.size, jpgSize)
            assertEquals(1600, maxOf(jpgSize.outWidth, jpgSize.outHeight))
            // PNG ki pehchan (paardarshita) bachi.
            assertEquals(0x89.toByte(), png[0])
        }
        assertTrue(opensInOurReader(out).contains("Photo report"))
    }

    @Test
    fun compressOfFileWithoutPhotosStaysUsable() {
        val out = File(keep, "compressed-plain.docx")
        compressDocx(asset("word-3000.docx"), out) { _, _ -> }
        assertTrue(opensInOurReader(out).contains("Paragraph 3000"))
    }

    @Test
    fun mergedFileOpensWithEveryPartInOrder() {
        val out = File(keep, "merged.docx")
        mergeDocx(listOf(asset("rich.docx"), picturesDocx(), asset("word-3000.docx")), out) { _, _ -> }
        val text = opensInOurReader(out)
        val first = text.indexOf("Project report")
        val second = text.indexOf("Photo report")
        val third = text.indexOf("Paragraph 1:")
        Log.i(TAG, "merged size=${out.length()} order=$first,$second,$third")
        assertTrue(first in 0 until second && second < third)
        assertTrue(text.contains("Paragraph 3000"))
        // Doosri file ki photos uske apne folder me, taaki pehli file ki photo se naam na takraye.
        SafeZip(out).use { zip ->
            assertNotNull(zip.bytes("word/m2/media/image1.jpg"))
            assertNotNull(zip.bytes("word/m2/media/image2.png"))
        }
    }

    @Test
    fun cleanedAndReplacedFilesOpen() {
        val clean = File(keep, "clean.docx")
        cleanDocx(asset("rich.docx"), clean)
        assertTrue(opensInOurReader(clean).contains("Project report"))
        val replaced = File(keep, "replaced.docx")
        assertEquals(1, replaceInDocx(asset("rich.docx"), replaced, "Indore", "Bhopal"))
        assertTrue(opensInOurReader(replaced).contains("After the table"))
        SafeZip(replaced).use { zip ->
            val xml = zip.text(DOCUMENT_XML)!!
            assertTrue(xml.contains("Bhopal") && !xml.contains("Indore"))
        }
    }

    @Test
    fun unlockedFileOpensInOurReader() {
        val unlocked = checkNotNull(unlockDocx(asset("agile.docx"), "kholo123", ::newFile))
        unlocked.copyTo(File(keep, "unlocked.docx"), overwrite = true)
        assertTrue(opensInOurReader(unlocked).contains("Agile encrypted Word body"))
    }

    @Test
    fun photoOfPrintedPageBecomesParagraphs() {
        val bitmap = Bitmap.createBitmap(1654, 2339, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 40f
            color = Color.BLACK
        }
        val canvas = Canvas(bitmap)
        canvas.drawText("Application for leave", 150f, 250f, paint)
        canvas.drawText("Respected Sir, I request leave for two days", 150f, 420f, paint)
        canvas.drawText("because of a family function at home.", 150f, 470f, paint)
        canvas.drawText("Thank you.", 150f, 640f, paint)
        val paragraphs = PageOcr(context).use { it.paragraphs(bitmap, 2000) }.orEmpty()
        bitmap.recycle()
        Log.i(TAG, "ocr paragraphs=${paragraphs.size} ${paragraphs.map { it.length }}")
        assertTrue(paragraphs.size >= 3)
        val all = paragraphs.joinToString(" ")
        assertTrue(all, all.contains("Application for leave"))
        assertTrue(all, all.contains("Sir, I request") && all.contains("family function"))
    }
}
