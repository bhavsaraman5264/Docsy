package app.kholo.reader.word

import androidx.compose.ui.text.AnnotatedString
import app.kholo.reader.core.file.SafeZip
import app.kholo.reader.docx.DocBlock
import app.kholo.reader.docx.DocCell
import app.kholo.reader.docx.ParsedDocument
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PKG = "http://schemas.openxmlformats.org/package/2006/relationships"

class WordToolsTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun docx(name: String, parts: Map<String, String>, binary: Map<String, ByteArray> = emptyMap()): File {
        val file = temp.newFile(name)
        ZipOutputStream(file.outputStream()).use { zip ->
            parts.forEach { (path, text) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            binary.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun types(extra: String = "") =
        """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>$extra</Types>"""

    private fun document(body: String, namespaces: String = "") =
        """<?xml version="1.0"?><w:document xmlns:w="$W" xmlns:r="$R"$namespaces><w:body>$body""" +
            """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:body></w:document>"""

    private fun rels(vararg items: String) = """<Relationships xmlns="$PKG">${items.joinToString("")}</Relationships>"""

    private fun text(file: File, part: String) = SafeZip(file).use { it.text(part) }

    // ---------- Merge ----------

    private fun first() = docx(
        "first.docx",
        mapOf(
            CONTENT_TYPES to types("""<Default Extension="png" ContentType="image/png"/>"""),
            DOCUMENT_XML to document(
                """<w:p><w:r><w:t>First file</w:t></w:r></w:p>""" +
                    """<w:p><w:r><w:drawing><wp:docPr id="1"/><a:blip r:embed="rId5"/></w:drawing></w:r></w:p>""",
                """ xmlns:wp="wp" xmlns:a="a"""",
            ),
            DOCUMENT_RELS to rels("""<Relationship Id="rId5" Type="$R/image" Target="media/image1.png"/>"""),
            "word/media/image1.png" to "FIRST-PNG",
            "word/styles.xml" to """<w:styles xmlns:w="$W">""" +
                """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"/></w:styles>""",
        ),
    )

    private fun second() = docx(
        "second.docx",
        mapOf(
            CONTENT_TYPES to types(
                """<Default Extension="jpeg" ContentType="image/jpeg"/>""" +
                    """<Override PartName="/word/charts/chart1.xml" ContentType="chart+xml"/>""",
            ),
            DOCUMENT_XML to document(
                """<w:p w14:paraId="1A2B"><w:pPr><w:pStyle w:val="Fancy"/>""" +
                    """<w:numPr><w:numId w:val="1"/></w:numPr></w:pPr>""" +
                    """<w:bookmarkStart w:id="0" w:name="_GoBack"/><w:r><w:t>Second file</w:t></w:r>""" +
                    """<w:r><w:footnoteReference w:id="2"/></w:r></w:p>""" +
                    """<w:p><w:r><w:drawing><wp:docPr id="1"/><a:blip r:embed="rId5"/></w:drawing></w:r></w:p>""" +
                    """<w:p><w:r><c:chart r:id="rId6"/></w:r></w:p>""" +
                    """<w:hyperlink r:id="rId7"><w:r><w:t>site</w:t></w:r></w:hyperlink>""",
                """ xmlns:wp="wp" xmlns:a="a" xmlns:c="c" xmlns:w14="w14" mc:Ignorable="w14"""",
            ),
            DOCUMENT_RELS to rels(
                """<Relationship Id="rId5" Type="$R/image" Target="media/image1.jpeg"/>""",
                """<Relationship Id="rId6" Type="$R/chart" Target="charts/chart1.xml"/>""",
                """<Relationship Id="rId7" Type="$R/hyperlink" Target="https://example.com" TargetMode="External"/>""",
                """<Relationship Id="rId9" Type="$R/footnotes" Target="footnotes.xml"/>""",
            ),
            "word/media/image1.jpeg" to "SECOND-JPEG",
            "word/charts/chart1.xml" to "<c:chartSpace/>",
            "word/charts/_rels/chart1.xml.rels" to rels(
                """<Relationship Id="rId1" Type="$R/package" Target="../embeddings/data.xlsx"/>""",
            ),
            "word/embeddings/data.xlsx" to "XLSX",
            "word/footnotes.xml" to "<w:footnotes/>",
            "word/styles.xml" to """<w:styles xmlns:w="$W">""" +
                """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"/>""" +
                """<w:style w:type="paragraph" w:styleId="Fancy"><w:name w:val="Fancy"/></w:style></w:styles>""",
            "word/numbering.xml" to """<w:numbering xmlns:w="$W">""" +
                """<w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"/>""" +
                """</w:abstractNum><w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>""",
        ),
    )

    @Test
    fun mergeKeepsBothTextsWithPageBreakAndOneFinalSection() {
        val out = temp.newFile("merged.docx")
        mergeDocx(listOf(first(), second()), out) { _, _ -> }
        val xml = text(out, DOCUMENT_XML)!!
        assertTrue(xml.indexOf("First file") < xml.indexOf("Second file"))
        assertTrue(xml.contains("""<w:br w:type="page"/>"""))
        assertEquals(1, Regex("<w:sectPr").findAll(xml).count())
        assertTrue(xml.trimEnd().endsWith("</w:document>"))
    }

    @Test
    fun mergeCopiesPicturesChartsAndLinksUnderNewNames() {
        val out = temp.newFile("merged.docx")
        mergeDocx(listOf(first(), second()), out) { _, _ -> }
        val zip = SafeZip(out)
        zip.use {
            assertEquals("FIRST-PNG", it.text("word/media/image1.png"))
            assertEquals("SECOND-JPEG", it.text("word/m2/media/image1.jpeg"))
            assertEquals("XLSX", it.text("word/m2/embeddings/data.xlsx"))
            assertNotNull(it.text("word/m2/charts/_rels/chart1.xml.rels"))
            // Footnote ka hissa nahi aata, kyunki uska zikr hata diya.
            assertFalse(it.exists("word/m2/footnotes.xml"))
            val rels = it.text(DOCUMENT_RELS)!!
            assertTrue(rels.contains("""Target="m2/media/image1.jpeg""""))
            assertTrue(rels.contains("""Target="m2/charts/chart1.xml""""))
            assertTrue(rels.contains("""Target="https://example.com" TargetMode="External""""))
            val types = it.text(CONTENT_TYPES)!!
            assertTrue(types.contains("""Extension="jpeg""""))
            assertTrue(types.contains("""PartName="/word/m2/charts/chart1.xml""""))
        }
    }

    @Test
    fun mergeRenumbersIdsAndDropsThingsThatWouldClash() {
        val out = temp.newFile("merged.docx")
        mergeDocx(listOf(first(), second()), out) { _, _ -> }
        val xml = text(out, DOCUMENT_XML)!!
        // Pehli file ka rId5 wahi, doosri ka naya.
        assertEquals(1, Regex("""r:embed="rId5"""").findAll(xml).count())
        assertTrue(xml.contains("""r:embed="rIdM2x0""""))
        assertTrue(xml.contains("""<wp:docPr id="20001""""))
        assertFalse(xml.contains("footnoteReference"))
        assertFalse(xml.contains("bookmarkStart"))
        assertFalse(xml.contains("w14:paraId"))
        assertTrue(xml.contains("""<w:numId w:val="20001"/>"""))
        // Doosri file ke namespace pehli ke root me.
        assertTrue(xml.contains("""xmlns:c="c""""))
        assertTrue(xml.contains("""mc:Ignorable="w14""""))
    }

    @Test
    fun mergeBringsMissingStylesAndListsButNoSecondDefault() {
        val out = temp.newFile("merged.docx")
        mergeDocx(listOf(first(), second()), out) { _, _ -> }
        val styles = text(out, "word/styles.xml")!!
        assertTrue(styles.contains("""w:styleId="Fancy""""))
        assertEquals(1, Regex("""w:default="1"""").findAll(styles).count())
        val numbering = text(out, "word/numbering.xml")!!
        assertTrue(numbering.contains("""w:abstractNumId="20000""""))
        assertTrue(numbering.contains("""<w:num w:numId="20001">"""))
        assertTrue(numbering.indexOf("<w:abstractNum ") < numbering.indexOf("<w:num "))
        val rels = text(out, DOCUMENT_RELS)!!
        assertTrue(rels.contains("""Target="numbering.xml""""))
        assertTrue(text(out, CONTENT_TYPES)!!.contains("""PartName="/word/numbering.xml""""))
    }

    @Test
    fun mergeOntoFileWithoutRelsCreatesThem() {
        val bare = docx(
            "bare.docx",
            mapOf(CONTENT_TYPES to types(), DOCUMENT_XML to document("""<w:p><w:r><w:t>Bare</w:t></w:r></w:p>""")),
        )
        val out = temp.newFile("merged.docx")
        mergeDocx(listOf(bare, second()), out) { _, _ -> }
        val rels = checkNotNull(text(out, DOCUMENT_RELS))
        assertTrue(rels.contains("""Target="m2/media/image1.jpeg""""))
        assertTrue(rels.contains("""Target="numbering.xml""""))
    }

    @Test
    fun paragraphSectionInsideBodyIsNotTakenAsTheLastOne() {
        val xml = document("""<w:p><w:pPr><w:sectPr><w:type w:val="nextPage"/></w:sectPr></w:pPr></w:p><w:p/>""")
        val parts = splitBody(xml)
        assertTrue(parts.content.contains("nextPage"))
        assertTrue(parts.tail.startsWith("<w:sectPr><w:pgSz"))
    }

    @Test
    fun relativePathsResolve() {
        assertEquals("word/embeddings/a.xlsx", resolvePart("word/charts", "../embeddings/a.xlsx"))
        assertEquals("word/media/a.png", resolvePart("word", "media/a.png"))
        assertEquals("word/media/a.png", resolvePart("word/charts", "/word/media/a.png"))
    }

    // ---------- Clean ----------

    @Test
    fun cleanRemovesPeopleButKeepsText() {
        val file = docx(
            "private.docx",
            mapOf(
                CONTENT_TYPES to types("""<Override PartName="/docProps/custom.xml" ContentType="custom"/>"""),
                ROOT_RELS to rels(
                    """<Relationship Id="rId3" Type="x/custom-properties" Target="docProps/custom.xml"/>""",
                ),
                DOCUMENT_XML to document(
                    """<w:ins w:id="1" w:author="Ravi Verma" w:date="2026-01-01"><w:r><w:t>Hello</w:t></w:r></w:ins>""",
                ),
                "docProps/core.xml" to "<cp:coreProperties><dc:creator>Ravi Verma</dc:creator>" +
                    "<cp:lastModifiedBy>Ravi</cp:lastModifiedBy><cp:revision>14</cp:revision>" +
                    "<cp:lastPrinted>2026-01-01</cp:lastPrinted><dc:title>Rent</dc:title></cp:coreProperties>",
                "docProps/app.xml" to "<Properties><Company>Acme Pvt Ltd</Company><TotalTime>300</TotalTime>" +
                    "<Template>C:\\Users\\Ravi\\Custom.dotm</Template></Properties>",
                "docProps/custom.xml" to "<Properties><property name=\"Employee\">Ravi</property></Properties>",
                "word/comments.xml" to
                    """<w:comments><w:comment w:id="0" w:author="Ravi" w:initials="AB"/></w:comments>""",
                "word/people.xml" to """<w15:people><w15:person w15:author="Ravi"><w15:presenceInfo """ +
                    """w15:providerId="AD" w15:userId="S::ravi@example.com::1"/></w15:person></w15:people>""",
                "word/_rels/settings.xml.rels" to rels(
                    """<Relationship Id="rId1" Type="x/attachedTemplate" """ +
                        """Target="file:///C:\Users\Ravi\Normal.dotm" """ +
                        """TargetMode="External"/>""",
                ),
            ),
        )
        val out = temp.newFile("clean.docx")
        cleanDocx(file, out)
        SafeZip(out).use { zip ->
            val everything = zip.names().joinToString("") { zip.text(it).orEmpty() }
            assertFalse(everything.contains("Ravi"))
            assertFalse(everything.contains("Acme"))
            assertFalse(everything.contains("example.com"))
            assertFalse(zip.exists("docProps/custom.xml"))
            assertFalse(zip.text(ROOT_RELS)!!.contains("custom.xml"))
            assertFalse(zip.text(CONTENT_TYPES)!!.contains("custom.xml"))
            assertTrue(zip.text(DOCUMENT_XML)!!.contains("<w:t>Hello</w:t>"))
            assertTrue(zip.text("docProps/core.xml")!!.contains("<dc:title>Rent</dc:title>"))
            assertTrue(zip.text("word/_rels/settings.xml.rels")!!.contains("""Target="Normal.dotm""""))
        }
    }

    // ---------- Replace, poori file ----------

    @Test
    fun replaceWorksInBodyHeaderAndFooter() {
        val file = docx(
            "letter.docx",
            mapOf(
                CONTENT_TYPES to types(),
                DOCUMENT_XML to document("""<w:p><w:r><w:t>Dear Ram</w:t></w:r></w:p>"""),
                "word/header1.xml" to """<w:hdr><w:p><w:r><w:t>Ram &amp; Co</w:t></w:r></w:p></w:hdr>""",
                "word/comments.xml" to """<w:comments><w:p><w:r><w:t>Ram</w:t></w:r></w:p></w:comments>""",
            ),
        )
        val out = temp.newFile("out.docx")
        assertEquals(2, replaceInDocx(file, out, "Ram", "Shyam"))
        assertTrue(text(out, "word/header1.xml")!!.contains("Shyam &amp; Co"))
        // Comments nahi chhoote.
        assertTrue(text(out, "word/comments.xml")!!.contains(">Ram<"))
    }

    @Test(expected = NotDocx::class)
    fun oldDocIsRejectedWithClearError() {
        val doc = temp.newFile("old.doc").apply { writeBytes(ByteArray(600) { 1 }) }
        replaceInDocx(doc, temp.newFile("x.docx"), "a", "b")
    }

    // ---------- Word count ----------

    @Test
    fun wordCountCountsParagraphsTablesAndHindi() {
        val document = ParsedDocument(
            listOf(
                DocBlock.Paragraph(AnnotatedString("Hello  world, this is   Docvue.")),
                DocBlock.Paragraph(AnnotatedString("   ")),
                DocBlock.Paragraph(AnnotatedString("नमस्ते दुनिया")),
                DocBlock.Table(
                    listOf(
                        listOf(
                            DocCell("Name", AnnotatedString("Name"), null),
                            DocCell("Ram Kumar", AnnotatedString("Ram Kumar"), null),
                        ),
                    ),
                ),
                DocBlock.Image("word/media/a.png"),
            ),
        )
        val stats = wordStats(document)
        assertEquals(10, stats.words)
        assertEquals(4, stats.paragraphs)
        val text = "Hello  world, this is   Docvue." + "नमस्ते दुनिया" + "Name" + "Ram Kumar"
        assertEquals(text.length, stats.characters)
        assertEquals(text.count { !it.isWhitespace() }, stats.charactersNoSpaces)
    }
}
