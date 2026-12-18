package app.kholo.reader.convert

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val XML_HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
private const val TYPES_NS = "http://schemas.openxmlformats.org/package/2006/content-types"
private const val PACKAGE_RELS = "http://schemas.openxmlformats.org/package/2006/relationships"
private const val OFFICE_RELS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
private const val SLIDE_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
private const val OPENXML = "application/vnd.openxmlformats-officedocument"
private const val RELS_TYPE = "application/vnd.openxmlformats-package.relationships+xml"

/** Excel 15 ank se lamba number bigaad deta hai (account number), aur 0 se shuru wala number 0 kha jata hai. */
private const val MAX_NUMBER_DIGITS = 15
private val PLAIN_NUMBER = Regex("^-?(\\d{1,3}(,\\d{2,3})+|\\d+)(\\.\\d+)?$")
private const val MIN_COLUMN_CHARS = 6
private const val MAX_COLUMN_CHARS = 60
private const val COLUMN_EXTRA = 2
private const val LETTERS = 26

/** Pehli slide ki id; PowerPoint 256 se shuru karta hai. Master aur layout ki id 2^31 se upar honi chahiye. */
private const val FIRST_SLIDE_ID = 256
private const val MASTER_ID = 2_147_483_648L
private const val LAYOUT_ID = 2_147_483_649L

/** PowerPoint ki slide 1 se 56 inch ke beech hi ho sakti hai. EMU = inch ka 914400 hissa. */
const val EMU_PER_INCH = 914_400L
private const val MIN_SLIDE_EMU = EMU_PER_INCH
private const val MAX_SLIDE_EMU = 56 * EMU_PER_INCH

/** Text ko Excel ka number banana hai ya nahi, aur banana hai to kaun sa. */
internal fun excelNumber(text: String): String? {
    val value = text.trim()
    val plain = value.replace(",", "")
    val whole = plain.removePrefix("-").substringBefore('.')
    val safe = PLAIN_NUMBER.matches(value) &&
        plain.count(Char::isDigit) <= MAX_NUMBER_DIGITS &&
        !(whole.length > 1 && whole.startsWith('0'))
    return if (safe) plain else null
}

/** Ek sheet wali XLSX. Text aur number alag, aur column ki chaudai lambe text ke hisaab se. */
internal fun writeXlsx(out: File, rows: List<List<String>>) {
    ZipOutputStream(BufferedOutputStream(out.outputStream())).use { zip ->
        zip.entry(
            "[Content_Types].xml",
            """$XML_HEAD<Types xmlns="$TYPES_NS"><Default Extension="rels" ContentType="$RELS_TYPE"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Override PartName="/xl/workbook.xml" ContentType="$OPENXML.spreadsheetml.sheet.main+xml"/>""" +
                """<Override PartName="/xl/worksheets/sheet1.xml" """ +
                """ContentType="$OPENXML.spreadsheetml.worksheet+xml"/>""" +
                """<Override PartName="/xl/styles.xml" ContentType="$OPENXML.spreadsheetml.styles+xml"/></Types>""",
        )
        zip.entry("_rels/.rels", rels("rId1" to ("officeDocument" to "xl/workbook.xml")))
        zip.entry(
            "xl/workbook.xml",
            """$XML_HEAD<workbook xmlns="$SHEET_NS" xmlns:r="$OFFICE_RELS"><sheets>""" +
                """<sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        )
        zip.entry(
            "xl/_rels/workbook.xml.rels",
            rels("rId1" to ("worksheet" to "worksheets/sheet1.xml"), "rId2" to ("styles" to "styles.xml")),
        )
        zip.entry(
            "xl/styles.xml",
            """$XML_HEAD<styleSheet xmlns="$SHEET_NS"><fonts count="1"><font><sz val="11"/><name val="Calibri"/>""" +
                """</font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill>""" +
                """<patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/>""" +
                """<top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" """ +
                """fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="1"><xf numFmtId="0" """ +
                """fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs></styleSheet>""",
        )
        zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
        val writer = zip.bufferedWriter(Charsets.UTF_8)
        writer.write("""$XML_HEAD<worksheet xmlns="$SHEET_NS">""")
        val widths = IntArray(rows.maxOfOrNull { it.size } ?: 0)
        rows.forEach { row -> row.forEachIndexed { i, text -> widths[i] = maxOf(widths[i], text.length) } }
        if (widths.isNotEmpty()) {
            writer.write("<cols>")
            widths.forEachIndexed { i, chars ->
                val width = (chars + COLUMN_EXTRA).coerceIn(MIN_COLUMN_CHARS, MAX_COLUMN_CHARS)
                writer.write("""<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>""")
            }
            writer.write("</cols>")
        }
        writer.write("<sheetData>")
        rows.forEachIndexed { r, row ->
            writer.write("""<row r="${r + 1}">""")
            row.forEachIndexed { c, text ->
                if (text.isNotEmpty()) {
                    val ref = "${columnLetters(c)}${r + 1}"
                    val number = excelNumber(text)
                    if (number != null) {
                        writer.write("""<c r="$ref"><v>$number</v></c>""")
                    } else {
                        writer.write("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">""")
                        writer.write(xmlText(text))
                        writer.write("</t></is></c>")
                    }
                }
            }
            writer.write("</row>")
        }
        writer.write("</sheetData></worksheet>")
        writer.flush()
        zip.closeEntry()
    }
}

/** 0 se A, 25 se Z, 26 se AA. */
internal fun columnLetters(index: Int): String {
    var value = index + 1
    val name = StringBuilder()
    while (value > 0) {
        value--
        name.insert(0, 'A' + value % LETTERS)
        value /= LETTERS
    }
    return name.toString()
}

private fun ZipOutputStream.entry(name: String, text: String) {
    putNextEntry(ZipEntry(name))
    write(text.toByteArray(Charsets.UTF_8))
    closeEntry()
}

private fun rels(vararg items: Pair<String, Pair<String, String>>): String =
    "$XML_HEAD<Relationships xmlns=\"$PACKAGE_RELS\">" +
        items.joinToString("") { (id, target) ->
            """<Relationship Id="$id" Type="$OFFICE_RELS/${target.first}" Target="${target.second}"/>"""
        } + "</Relationships>"

/**
 * Har slide par ek tasveer wali PPTX. Tasveerein aate hi ZIP me likhi jati hain, taaki 100 page ki PDF bhi memory me
 * na aaye. Master, layout aur theme utne hi jitne PowerPoint ko khulne ke liye chahiye. Kaam ke baad [finish].
 */
internal class PptxWriter(out: File, slideWidth: Long, slideHeight: Long) : Closeable {
    private val zip = ZipOutputStream(BufferedOutputStream(out.outputStream()))
    private val width = slideWidth.coerceIn(MIN_SLIDE_EMU, MAX_SLIDE_EMU)
    private val height = slideHeight.coerceIn(MIN_SLIDE_EMU, MAX_SLIDE_EMU)
    private var slides = 0

    /** Tasveer slide ke beech, apna aakar rakhte hue jitni badi aa sake. */
    fun addPicture(jpeg: ByteArray, pixelWidth: Int, pixelHeight: Int) {
        val number = ++slides
        zip.putNextEntry(ZipEntry("ppt/media/image$number.jpeg"))
        zip.write(jpeg)
        zip.closeEntry()
        val scale = minOf(
            width.toDouble() / pixelWidth.coerceAtLeast(1),
            height.toDouble() / pixelHeight.coerceAtLeast(1),
        )
        val cx = (pixelWidth * scale).toLong()
        val cy = (pixelHeight * scale).toLong()
        zip.entry(
            "ppt/slides/slide$number.xml",
            """$XML_HEAD<p:sld xmlns:a="$DRAWING_NS" xmlns:r="$OFFICE_RELS" xmlns:p="$SLIDE_NS"><p:cSld>""" +
                """<p:spTree>$EMPTY_GROUP<p:pic><p:nvPicPr><p:cNvPr id="2" name="Page $number"/><p:cNvPicPr>""" +
                """<a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill>""" +
                """<a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm>""" +
                """<a:off x="${(width - cx) / 2}" y="${(height - cy) / 2}"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>""" +
                """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld>""" +
                """<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>""",
        )
        zip.entry(
            "ppt/slides/_rels/slide$number.xml.rels",
            rels(
                "rId1" to ("slideLayout" to "../slideLayouts/slideLayout1.xml"),
                "rId2" to ("image" to "../media/image$number.jpeg"),
            ),
        )
    }

    fun finish() {
        val slideIds = (1..slides).joinToString("") {
            """<p:sldId id="${FIRST_SLIDE_ID + it - 1}" r:id="rId${it + 2}"/>"""
        }
        zip.entry(
            "ppt/presentation.xml",
            """$XML_HEAD<p:presentation xmlns:a="$DRAWING_NS" xmlns:r="$OFFICE_RELS" xmlns:p="$SLIDE_NS">""" +
                """<p:sldMasterIdLst><p:sldMasterId id="$MASTER_ID" r:id="rId1"/></p:sldMasterIdLst>""" +
                """<p:sldIdLst>$slideIds</p:sldIdLst><p:sldSz cx="$width" cy="$height"/>""" +
                """<p:notesSz cx="6858000" cy="9144000"/></p:presentation>""",
        )
        val slideRels = (1..slides).map { "rId${it + 2}" to ("slide" to "slides/slide$it.xml") }
        zip.entry(
            "ppt/_rels/presentation.xml.rels",
            rels(
                "rId1" to ("slideMaster" to "slideMasters/slideMaster1.xml"),
                "rId2" to ("theme" to "theme/theme1.xml"),
                *slideRels.toTypedArray(),
            ),
        )
        zip.entry(
            "ppt/slideMasters/slideMaster1.xml",
            """$XML_HEAD<p:sldMaster xmlns:a="$DRAWING_NS" xmlns:r="$OFFICE_RELS" xmlns:p="$SLIDE_NS">""" +
                """<p:cSld><p:spTree>$EMPTY_GROUP</p:spTree></p:cSld><p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" """ +
                """tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" """ +
                """accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/><p:sldLayoutIdLst>""" +
                """<p:sldLayoutId id="$LAYOUT_ID" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>""",
        )
        zip.entry(
            "ppt/slideMasters/_rels/slideMaster1.xml.rels",
            rels(
                "rId1" to ("slideLayout" to "../slideLayouts/slideLayout1.xml"),
                "rId2" to ("theme" to "../theme/theme1.xml"),
            ),
        )
        zip.entry(
            "ppt/slideLayouts/slideLayout1.xml",
            """$XML_HEAD<p:sldLayout xmlns:a="$DRAWING_NS" xmlns:r="$OFFICE_RELS" xmlns:p="$SLIDE_NS" """ +
                """type="blank" preserve="1"><p:cSld name="Blank"><p:spTree>$EMPTY_GROUP</p:spTree></p:cSld>""" +
                """<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>""",
        )
        zip.entry(
            "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
            rels("rId1" to ("slideMaster" to "../slideMasters/slideMaster1.xml")),
        )
        zip.entry("ppt/theme/theme1.xml", THEME)
        zip.entry("_rels/.rels", rels("rId1" to ("officeDocument" to "ppt/presentation.xml")))
        val slideTypes = (1..slides).joinToString("") {
            """<Override PartName="/ppt/slides/slide$it.xml" ContentType="$OPENXML.presentationml.slide+xml"/>"""
        }
        zip.entry(
            "[Content_Types].xml",
            """$XML_HEAD<Types xmlns="$TYPES_NS"><Default Extension="rels" ContentType="$RELS_TYPE"/>""" +
                """<Default Extension="xml" ContentType="application/xml"/>""" +
                """<Default Extension="jpeg" ContentType="image/jpeg"/>""" +
                """<Override PartName="/ppt/presentation.xml" """ +
                """ContentType="$OPENXML.presentationml.presentation.main+xml"/>""" +
                """<Override PartName="/ppt/slideMasters/slideMaster1.xml" """ +
                """ContentType="$OPENXML.presentationml.slideMaster+xml"/>""" +
                """<Override PartName="/ppt/slideLayouts/slideLayout1.xml" """ +
                """ContentType="$OPENXML.presentationml.slideLayout+xml"/>""" +
                """<Override PartName="/ppt/theme/theme1.xml" ContentType="$OPENXML.theme+xml"/>""" +
                "$slideTypes</Types>",
        )
        zip.finish()
    }

    override fun close() = zip.close()

    private companion object {
        const val EMPTY_GROUP = """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/>""" +
            """<a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>"""

        private const val FILL = """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>"""
        private const val LINE = """<a:ln w="6350">$FILL</a:ln>"""
        private const val EFFECT = "<a:effectStyle><a:effectLst/></a:effectStyle>"

        /** PowerPoint bina theme ke file nahi kholta. Yeh Office ka saada theme hai, sirf zaroori hisse. */
        val THEME = """$XML_HEAD<a:theme xmlns:a="$DRAWING_NS" name="Office"><a:themeElements>""" +
            """<a:clrScheme name="Office"><a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>""" +
            """<a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>""" +
            listOf(
                "dk2" to "44546A", "lt2" to "E7E6E6", "accent1" to "4472C4", "accent2" to "ED7D31",
                "accent3" to "A5A5A5", "accent4" to "FFC000", "accent5" to "5B9BD5", "accent6" to "70AD47",
                "hlink" to "0563C1", "folHlink" to "954F72",
            ).joinToString("") { (name, rgb) -> """<a:$name><a:srgbClr val="$rgb"/></a:$name>""" } +
            """</a:clrScheme><a:fontScheme name="Office"><a:majorFont><a:latin typeface="Calibri Light"/>""" +
            """<a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/>""" +
            """<a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme><a:fmtScheme name="Office">""" +
            "<a:fillStyleLst>${FILL.repeat(3)}</a:fillStyleLst><a:lnStyleLst>${LINE.repeat(3)}</a:lnStyleLst>" +
            "<a:effectStyleLst>${EFFECT.repeat(3)}</a:effectStyleLst>" +
            "<a:bgFillStyleLst>${FILL.repeat(3)}</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
    }
}
