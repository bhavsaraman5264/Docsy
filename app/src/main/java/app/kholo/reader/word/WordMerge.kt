package app.kholo.reader.word

import app.kholo.reader.core.file.SafeZip
import java.io.File
import java.io.IOException

/*
 * Kai .docx ko ek me jodna, Word ka hi tareeka: pehli file aadhaar hai (uske page, header, footer, styles), baaki ka
 * body uske neeche naye page se judta hai. Har judne wali file ki tasveerein, links, charts, bullet list aur styles
 * saath aate hain, naye naam se, taaki kuch takraye nahi. Uske header, footer, footnote aur comments nahi aate:
 * unki jagah pehli file ki hai.
 */

private const val OFFICE_RELS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val NUMBERING_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"
private const val NUMBERING_XML = "word/numbering.xml"
private const val STYLES_XML = "word/styles.xml"
private const val EMPTY_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
    """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"></Relationships>"""
private const val PAGE_BREAK = """<w:p><w:r><w:br w:type="page"/></w:r></w:p>"""

/** Har judne wali file ke number aur ID is gune se aage khisakte hain, taaki pehli file se na takrayen. */
private const val ID_STEP = 10_000

private val BODY_OPEN = Regex("""<w:body(\s[^>]*)?>""")
private val ROOT_TAG = Regex("""<w:(document|styles|numbering)\b[^>]*>""")
private val NAMESPACE = Regex("""\sxmlns:([\w.-]+)="([^"]*)"""")
private val IGNORABLE = Regex("""\smc:Ignorable="([^"]*)"""")
private val RELATION = Regex("""<Relationship\b[^>]*/>""")
private val ATTRIBUTE = Regex("""([\w:]+)="([^"]*)"""")
private val RELATION_ID = Regex("""\b(r:[A-Za-z]+|o:relid)="([^"]*)"""")
private val DRAWING_ID = Regex("""(<wp:docPr\b[^>]*?\bid=")(\d+)"""")
private val NUM_ID = Regex("""(<w:numId w:val=")(\d+)"""")

/** Judne wali file ke woh hisse jinki jagah pehli file me hai, ya jinke ID takra sakte hain. */
private val DROPPED_TAGS = Regex(
    """<w:(headerReference|footerReference|footnoteReference|endnoteReference|commentReference|""" +
        """commentRangeStart|commentRangeEnd|bookmarkStart|bookmarkEnd)\b[^>]*/>""",
)
private val PARAGRAPH_IDS = Regex("""\sw14:(paraId|textId)="[^"]*"""")

private val ABSTRACT_NUM = Regex("""<w:abstractNum\b.*?</w:abstractNum>""", RegexOption.DOT_MATCHES_ALL)
private val NUM = Regex("""<w:num\b.*?</w:num>""", RegexOption.DOT_MATCHES_ALL)
private val ABSTRACT_ID_ATTR = Regex("""(w:abstractNumId=")(\d+)"""")
private val ABSTRACT_ID_REF = Regex("""(<w:abstractNumId w:val=")(\d+)"""")
private val NUM_ID_ATTR = Regex("""(w:numId=")(\d+)"""")
private val STYLE = Regex("""<w:style\b[^>]*>.*?</w:style>""", RegexOption.DOT_MATCHES_ALL)
private val STYLE_ID = Regex("""w:styleId="([^"]*)"""")
private val DEFAULT_STYLE = Regex("""\sw:default="(1|true|on)"""")
private val OVERRIDE = Regex("""<Override\b[^>]*/>""")
private val DEFAULT = Regex("""<Default\b[^>]*/>""")

/** Body ke teen hisse: shuru se `<w:body>` tak, andar ka saamaan, aur aakhri page setting (`sectPr`) se ant tak. */
internal class BodyParts(val head: String, val content: String, val tail: String)

internal fun splitBody(xml: String): BodyParts {
    val open = BODY_OPEN.find(xml) ?: throw IOException("no body")
    val end = xml.lastIndexOf("</w:body>")
    if (end < open.range.last) throw IOException("no body end")
    val start = open.range.last + 1
    val section = xml.lastIndexOf("<w:sectPr", end)
    // Paragraph ke andar wala sectPr beech ka section hai; body ka apna sectPr aakhri hota hai,
    // uske baad koi </w:p> nahi.
    val bodySection = section >= start && xml.indexOf("</w:p>", section).let { it < 0 || it > end }
    val cut = if (bodySection) section else end
    return BodyParts(xml.substring(0, start), xml.substring(start, cut), xml.substring(cut))
}

/** Judne wale body se woh sab jiski jagah pehli file me hai, aur drawing/list ke number aage khisake hue. */
internal fun prepareBody(content: String, index: Int, ids: Map<String, String>): String = content
    .replace(DROPPED_TAGS, "")
    .replace(PARAGRAPH_IDS, "")
    .replace(DRAWING_ID) { "${it.groupValues[1]}${it.groupValues[2].toLong() + index * ID_STEP}\"" }
    .shiftNumIds(index)
    .replace(RELATION_ID) { match ->
        ids[match.groupValues[2]]?.let { """${match.groupValues[1]}="$it"""" } ?: match.value
    }

/** List ka number 0 matlab "list nahi"; use nahi chhedte. */
private fun String.shiftNumIds(index: Int): String = replace(NUM_ID) { match ->
    val id = match.groupValues[2].toInt()
    if (id == 0) match.value else "${match.groupValues[1]}${id + index * ID_STEP}\""
}

/** Doosri file ke root ke namespace aur `mc:Ignorable` pehli file ke root me jodna, taaki naye tag samjhe jayen. */
internal fun mergeNamespaces(base: String, other: String): String {
    val baseRoot = ROOT_TAG.find(base)
    val otherRoot = ROOT_TAG.find(other)?.value
    if (baseRoot == null || otherRoot == null) return base
    var root = baseRoot.value
    val known = NAMESPACE.findAll(root).map { it.groupValues[1] }.toSet()
    val missing = NAMESPACE.findAll(otherRoot).filter { it.groupValues[1] !in known }
        .joinToString("") { """ xmlns:${it.groupValues[1]}="${it.groupValues[2]}"""" }
    val otherIgnorable = IGNORABLE.find(otherRoot)?.groupValues?.get(1)?.split(' ').orEmpty().filter(String::isNotBlank)
    val baseIgnorable = IGNORABLE.find(root)?.groupValues?.get(1)?.split(' ').orEmpty().filter(String::isNotBlank)
    val ignorable = (baseIgnorable + otherIgnorable).distinct()
    root = root.replace(IGNORABLE, "")
    val close = if (root.endsWith("/>")) "/>" else ">"
    root = root.removeSuffix(close) + missing +
        (if (ignorable.isEmpty()) "" else """ mc:Ignorable="${ignorable.joinToString(" ")}"""") + close
    return base.replaceRange(baseRoot.range, root)
}

internal class Relation(val id: String, val type: String, val target: String, val external: Boolean)

internal fun relations(xml: String?): List<Relation> = RELATION.findAll(xml.orEmpty()).map { tag ->
    val attrs = ATTRIBUTE.findAll(tag.value).associate { it.groupValues[1] to it.groupValues[2] }
    Relation(
        id = attrs["Id"].orEmpty(),
        type = attrs["Type"].orEmpty(),
        target = attrs["Target"].orEmpty(),
        external = attrs["TargetMode"] == "External",
    )
}.filter { it.id.isNotEmpty() }.toList()

/** `word/charts` aur `../media/a.png` jaise raaste ko ZIP ke poore naam me. */
internal fun resolvePart(folder: String, target: String): String {
    val parts = ArrayDeque<String>()
    val path = if (target.startsWith("/")) target.drop(1) else "$folder/$target"
    for (piece in path.split('/')) {
        when (piece) {
            "", "." -> Unit
            ".." -> parts.removeLastOrNull()
            else -> parts.addLast(piece)
        }
    }
    return parts.joinToString("/")
}

/** Content types: kis file ka kya type hai. */
private class ContentTypes(xml: String) {
    val overrides: Map<String, String> = OVERRIDE.findAll(xml).mapNotNull { tag ->
        val attrs = ATTRIBUTE.findAll(tag.value).associate { it.groupValues[1] to it.groupValues[2] }
        val part = attrs["PartName"] ?: return@mapNotNull null
        attrs["ContentType"]?.let { part to it }
    }.toMap()
    val defaults: Map<String, String> = DEFAULT.findAll(xml).mapNotNull { tag ->
        val attrs = ATTRIBUTE.findAll(tag.value).associate { it.groupValues[1] to it.groupValues[2] }
        val extension = attrs["Extension"]?.lowercase() ?: return@mapNotNull null
        attrs["ContentType"]?.let { extension to it }
    }.toMap()
}

/** Pehli file me judne wali har cheez yahan jama hoti hai, aakhir me ek baar likhne ke liye. */
private class MergeSink(baseTypes: String) {
    val parts = LinkedHashMap<String, ByteArray>()
    val relations = StringBuilder()
    val overrides = LinkedHashMap<String, String>()
    val defaults = LinkedHashMap<String, String>()
    val known = ContentTypes(baseTypes)
}

/**
 * Ek judne wali file ke hisse naye naam se: `word/media/a.png` -> `word/m2/media/a.png`. Har hissa ka apna rels bhi
 * saath, aur uske andar ke raaste wahi rehte hain kyunki poora dhaancha ek hi folder me khisakta hai.
 */
private class PartCopier(private val zip: SafeZip, private val index: Int, private val sink: MergeSink) {
    private val types = ContentTypes(zip.text(CONTENT_TYPES).orEmpty())
    private val copied = HashMap<String, String?>()

    /** `word/` ke bahar wala hissa (bahut kam) `word/mN/root/` me, taaki uske andar ke raaste bhi saath chalein. */
    fun newName(part: String): String =
        if (part.startsWith("word/")) "word/m$index/" + part.removePrefix("word/") else "word/m$index/root/$part"

    /** Copy hua to naya naam, warna null (file gayab). */
    fun copy(part: String): String? = copied.getOrPut(part) { copyNow(part) }

    private fun copyNow(part: String): String? {
        val renamed = newName(part)
        val bytes = zip.bytes(part) ?: return null
        copied[part] = renamed
        sink.parts[renamed] = bytes
        noteType(part, renamed)
        val folder = part.substringBeforeLast('/', "")
        val relsName = (if (folder.isEmpty()) "" else "$folder/") + "_rels/${part.substringAfterLast('/')}.rels"
        zip.text(relsName)?.let { rels ->
            relations(rels).filter { !it.external }.forEach { copy(resolvePart(folder, it.target)) }
            sink.parts[newName(relsName)] = shiftAbsoluteTargets(rels).utf8()
        }
        return renamed
    }

    /** `/word/media/a.png` jaisa poora raasta naye folder me. Aadha raasta (`../media`) waise hi sahi hai. */
    private fun shiftAbsoluteTargets(rels: String): String = rels.replace("Target=\"/word/", "Target=\"/word/m$index/")

    private fun noteType(part: String, renamed: String) {
        types.overrides["/$part"]?.let { sink.overrides["/$renamed"] = it }
        val extension = part.substringAfterLast('.', "").lowercase()
        if (extension.isNotEmpty() && extension !in sink.known.defaults) {
            types.defaults[extension]?.let { sink.defaults.putIfAbsent(extension, it) }
        }
    }
}

/**
 * [sources] ko jod kar [out]. Sab .docx hone chahiye. Pehli file ka header, footer, page size aur styles rehte hain.
 * [progress] har file ke baad.
 */
internal fun mergeDocx(sources: List<File>, out: File, progress: (done: Int, total: Int) -> Unit) {
    require(sources.size >= 2) { "need two files" }
    sources.forEach(::requireDocx)
    val base = sources.first()
    val (document, baseRels, baseTypes) = SafeZip(base).use { zip ->
        Triple(
            zip.need(DOCUMENT_XML),
            zip.text(DOCUMENT_RELS),
            zip.need(CONTENT_TYPES),
        )
    }
    var baseStyles = SafeZip(base).use { it.text(STYLES_XML) }
    var baseNumbering = SafeZip(base).use { it.text(NUMBERING_XML) }
    val numberingWasThere = baseNumbering != null
    val sink = MergeSink(baseTypes)
    val baseBody = splitBody(document)
    var head = baseBody.head
    val body = StringBuilder(baseBody.content)
    sources.drop(1).forEachIndexed { position, source ->
        val index = position + 2
        progress(position, sources.size)
        SafeZip(source).use { zip ->
            val xml = zip.need(DOCUMENT_XML)
            val content = splitBody(xml).content
            // Sirf jo body me bachega uske rels: hate hue header/footnote ke hisse saath nahi aate.
            val ids = copyRelations(zip, index, content.replace(DROPPED_TAGS, ""), sink)
            body.append(PAGE_BREAK).append(prepareBody(content, index, ids))
            head = mergeNamespaces(head, xml)
            zip.text(STYLES_XML)?.let { other -> baseStyles = baseStyles?.let { mergeStyles(it, other, index) } }
            zip.text(NUMBERING_XML)?.let { other -> baseNumbering = mergeNumbering(baseNumbering, other, index) }
        }
    }
    val newDocument = head + body + baseBody.tail
    // Kuch apps rels file nahi banati; tab hum nayi banate hain.
    var rels = baseRels ?: EMPTY_RELS
    if (!numberingWasThere && baseNumbering != null) {
        sink.relations.append(
            """<Relationship Id="rIdMergeNumbering" Type="$OFFICE_RELS/numbering" Target="numbering.xml"/>""",
        )
        sink.overrides["/$NUMBERING_XML"] = NUMBERING_TYPE
    }
    rels = rels.replace("</Relationships>", "${sink.relations}</Relationships>")
    val types = baseTypes.replace("</Types>", typeEntries(sink) + "</Types>")
    val extra = LinkedHashMap(sink.parts)
    if (!numberingWasThere) baseNumbering?.let { extra[NUMBERING_XML] = it.utf8() }
    if (baseRels == null) extra[DOCUMENT_RELS] = rels.utf8()
    rewriteDocx(base, out, extra = extra) { name, _ ->
        when (name) {
            DOCUMENT_XML -> PartChange.Replace(newDocument.utf8())
            DOCUMENT_RELS -> PartChange.Replace(rels.utf8())
            CONTENT_TYPES -> PartChange.Replace(types.utf8())
            STYLES_XML -> baseStyles?.let { PartChange.Replace(it.utf8()) } ?: PartChange.Keep
            NUMBERING_XML -> baseNumbering?.let { PartChange.Replace(it.utf8()) } ?: PartChange.Keep
            else -> PartChange.Keep
        }
    }
    progress(sources.size, sources.size)
}

/** Body me jin rels ka zikr hai, sirf unhe pehli file me jodna. Purana ID -> naya ID. */
private fun copyRelations(zip: SafeZip, index: Int, content: String, sink: MergeSink): Map<String, String> {
    val used = RELATION_ID.findAll(content).map { it.groupValues[2] }.toSet()
    val copier = PartCopier(zip, index, sink)
    val ids = HashMap<String, String>()
    relations(zip.text(DOCUMENT_RELS)).filter { it.id in used }.forEachIndexed { number, relation ->
        val newId = "rIdM${index}x$number"
        val target = if (relation.external) {
            relation.target
        } else {
            val copied = copier.copy(resolvePart("word", relation.target)) ?: return@forEachIndexed
            copied.removePrefix("word/")
        }
        val mode = if (relation.external) """ TargetMode="External"""" else ""
        sink.relations.append("""<Relationship Id="$newId" Type="${relation.type}" Target="$target"$mode/>""")
        ids[relation.id] = newId
    }
    return ids
}

/** Doosri file ki woh styles jo pehli me nahi hain. Default wali nahi banti, warna do "Normal" ho jate. */
internal fun mergeStyles(base: String, other: String, index: Int): String {
    val known = STYLE.findAll(base).mapNotNull { STYLE_ID.find(it.value)?.groupValues?.get(1) }.toSet()
    val missing = STYLE.findAll(other).map { it.value }
        .filter { style -> STYLE_ID.find(style)?.groupValues?.get(1)?.let { it !in known } == true }
        .joinToString("") { it.replace(DEFAULT_STYLE, "").shiftNumIds(index) }
    if (missing.isEmpty()) return base
    return mergeNamespaces(base, other).replace("</w:styles>", "$missing</w:styles>")
}

/** Bullet aur number wali list ki pehchan naye number se, taaki pehli file ki list se na milen. */
internal fun mergeNumbering(base: String?, other: String, index: Int): String? {
    val shift = index * ID_STEP
    val abstracts = ABSTRACT_NUM.findAll(other).joinToString("") { block ->
        block.value.replace(ABSTRACT_ID_ATTR) { "${it.groupValues[1]}${it.groupValues[2].toInt() + shift}\"" }
    }
    val nums = NUM.findAll(other).joinToString("") { block ->
        block.value
            .replace(NUM_ID_ATTR) { "${it.groupValues[1]}${it.groupValues[2].toInt() + shift}\"" }
            .replace(ABSTRACT_ID_REF) { "${it.groupValues[1]}${it.groupValues[2].toInt() + shift}\"" }
    }
    val start = base ?: ROOT_TAG.find(other)?.value?.let { root ->
        other.substring(0, other.indexOf(root)) + root + "</w:numbering>"
    }
    if (start == null || (abstracts.isEmpty() && nums.isEmpty())) return base
    val merged = mergeNamespaces(start, other)
    // Schema ka kram: pehle saare abstractNum, phir num.
    val firstNum = NUM.find(merged)?.range?.first
    val tailMark = merged.indexOf("<w:numIdMacAtCleanup").takeIf { it >= 0 } ?: merged.lastIndexOf("</w:numbering>")
    val withNums = StringBuilder(merged).insert(tailMark, nums)
    withNums.insert(firstNum ?: tailMark, abstracts)
    return withNums.toString()
}

private fun SafeZip.need(name: String): String = text(name) ?: throw IOException("missing $name")

private fun typeEntries(sink: MergeSink): String = buildString {
    sink.defaults.forEach { (extension, type) -> append("""<Default Extension="$extension" ContentType="$type"/>""") }
    sink.overrides.forEach { (part, type) -> append("""<Override PartName="$part" ContentType="$type"/>""") }
}
