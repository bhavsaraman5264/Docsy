package app.kholo.reader.word

import app.kholo.reader.core.file.SafeZip
import java.io.File

/*
 * Share karne se pehle file se banane wale ki pehchan hatana: lekhak, aakhri badlav karne wala, company, comments aur
 * tracked changes par likhe naam, Microsoft account ki ID, aur template ka path (usme Windows user ka naam hota hai).
 * Document ka text aur dikhawat nahi badalti.
 */

private const val CORE_XML = "docProps/core.xml"
private const val APP_XML = "docProps/app.xml"
private const val CUSTOM_XML = "docProps/custom.xml"
private const val SETTINGS_RELS = "word/_rels/settings.xml.rels"
private const val ANONYMOUS = "Author"

private val PEOPLE_ELEMENTS = Regex("""<(dc:creator|cp:lastModifiedBy)>[^<]*</\1>""")
private val LAST_PRINTED = Regex("""<cp:lastPrinted>[^<]*</cp:lastPrinted>""")
private val REVISION = Regex("""<cp:revision>[^<]*</cp:revision>""")
private val APP_PEOPLE = Regex("""<(Company|Manager|HyperlinkBase)>[^<]*</\1>""")
private val EDIT_TIME = Regex("""<TotalTime>[^<]*</TotalTime>""")
private val TEMPLATE = Regex("""<Template>[^<]*</Template>""")

/** Comments, tracked changes aur `people.xml` par naam aur account. */
private val NAME_ATTRIBUTES = Regex("""\b(w:author|w15:author|w15:userId|w15:providerId|w:initials)="[^"]*"""")

/** Template ka asli path, jaise `file:///C:\Users\<naam>\...\Normal.dotm`. */
private val TEMPLATE_TARGET = Regex(
    """(Type="[^"]*/attachedTemplate"[^>]*Target=")[^"]*(")""" +
        """|(Target=")[^"]*("[^>]*Type="[^"]*/attachedTemplate")""",
)

private val CUSTOM_RELATION = Regex("""<Relationship\b[^>]*Target="/?docProps/custom\.xml"[^>]*/>""")
private val CUSTOM_OVERRIDE = Regex("""<Override\b[^>]*PartName="/docProps/custom\.xml"[^>]*/>""")

/** `docProps/core.xml`: lekhak aur aakhri badlav wala khaali, print ki tareekh nahi, revision 1. */
fun cleanCoreProperties(xml: String): String = xml
    .replace(PEOPLE_ELEMENTS) { "<${it.groupValues[1]}></${it.groupValues[1]}>" }
    .replace(LAST_PRINTED, "")
    .replace(REVISION, "<cp:revision>1</cp:revision>")

/** `docProps/app.xml`: company, manager khaali, edit ka samay 0, template ka naam aam. */
fun cleanAppProperties(xml: String): String = xml
    .replace(APP_PEOPLE) { "<${it.groupValues[1]}></${it.groupValues[1]}>" }
    .replace(EDIT_TIME, "<TotalTime>0</TotalTime>")
    .replace(TEMPLATE, "<Template>Normal.dotm</Template>")

/** Word ke XML me naam wale attribute: naam "Author", initials "A", account ki ID hata kar. */
fun cleanNames(xml: String): String = xml.replace(NAME_ATTRIBUTES) { match ->
    val value = when (match.groupValues[1]) {
        "w:initials" -> "A"
        "w15:providerId" -> "None"
        else -> ANONYMOUS
    }
    """${match.groupValues[1]}="$value""""
}

/** Settings ke rels me template ka path sirf naam reh jata hai. */
fun cleanTemplatePath(xml: String): String = xml.replace(TEMPLATE_TARGET) { match ->
    // Dono roop me se jo mila, uske do hisse (path se pehle aur baad) hi bharay hote hain.
    val (before, after) = match.groupValues.drop(1).filter(String::isNotEmpty)
    "${before}Normal.dotm$after"
}

/** Nayi .docx jisme pehchan wali baatein nahi. Custom properties ki file poori hatti hai. */
internal fun cleanDocx(source: File, out: File) {
    requireDocx(source)
    rewriteDocx(source, out) { name, zip -> cleanPart(name, zip) }
}

private fun cleanPart(name: String, zip: SafeZip): PartChange {
    if (name == CUSTOM_XML) return PartChange.Drop
    val clean = cleanerFor(name)
    val xml = clean?.let { zip.text(name) }.orEmpty()
    val cleaned = clean?.invoke(xml) ?: xml
    return if (cleaned == xml) PartChange.Keep else PartChange.Replace(cleaned.utf8())
}

/** Kis hisse ko kaise saaf karna hai; jisme kuch nahi badalna uske liye null. */
private fun cleanerFor(name: String): ((String) -> String)? = when {
    name == CORE_XML -> ::cleanCoreProperties
    name == APP_XML -> ::cleanAppProperties
    name == SETTINGS_RELS -> ::cleanTemplatePath
    name == ROOT_RELS -> { xml -> xml.replace(CUSTOM_RELATION, "") }
    name == CONTENT_TYPES -> { xml -> xml.replace(CUSTOM_OVERRIDE, "") }
    name.startsWith("word/") && name.endsWith(".xml") -> ::cleanNames
    else -> null
}
