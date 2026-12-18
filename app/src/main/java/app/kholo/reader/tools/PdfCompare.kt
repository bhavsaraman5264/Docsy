package app.kholo.reader.tools

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.kholo.reader.R
import app.kholo.reader.convert.DocumentPdfWriter
import app.kholo.reader.docx.DocBlock
import app.kholo.reader.docx.ParsedDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.IOException

/** LCS ki table isse badi ho (~10 MB) to page-page milate hain. */
private const val MAX_TABLE_CELLS = 2_500_000L

/** Report me isse zyada badli lines nahi, warna report hi kitab ban jaye. */
private const val MAX_REPORT_LINES = 3_000
private val REMOVED_COLOR = Color(0xFFC62828)
private val ADDED_COLOR = Color(0xFF2E7D32)
private val SPACES = Regex("\\s+")
private const val TITLE_HEADING = 2
private const val HUNK_HEADING = 4

internal enum class Change { Same, Removed, Added }

/** Farq ka ek kadam. [a] pehli file ki line, [b] doosri ki; jo file me line nahi, wahan -1. */
internal data class Step(val change: Change, val a: Int, val b: Int)

/** Ek line aur woh kis file ke kis page par hai (1 se). */
internal class PageLine(val text: String, val page: Int)

/** Report ke shabd screen ki bhasha me. Runner ke paas Context nahi hota, isliye screen deti hai. */
internal class CompareLabels(
    val removed: String,
    val added: String,
    val same: String,
    val noText: String,
    val pages: String,
    val more: String,
)

/**
 * Do line-list ka farq kram se. Dono ki shuru aur aakhir ki ek jaisi lines alag karke beech ka hissa LCS se. Beech
 * bahut bada ho to null.
 */
internal fun diffLines(a: List<String>, b: List<String>): List<Step>? {
    var head = 0
    while (head < a.size && head < b.size && a[head] == b[head]) head++
    var tail = 0
    while (tail < a.size - head && tail < b.size - head && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
    val n = a.size - head - tail
    val m = b.size - head - tail
    if (n.toLong() * m > MAX_TABLE_CELLS) return null
    // lcs[i][j]: a ke i aur b ke j se aage ki sabse lambi common lines.
    val width = m + 1
    val lcs = IntArray((n + 1) * width)
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            lcs[i * width + j] = if (a[head + i] == b[head + j]) {
                lcs[(i + 1) * width + j + 1] + 1
            } else {
                maxOf(lcs[(i + 1) * width + j], lcs[i * width + j + 1])
            }
        }
    }
    val steps = ArrayList<Step>(a.size + b.size)
    for (k in 0 until head) steps += Step(Change.Same, k, k)
    var i = 0
    var j = 0
    while (i < n || j < m) {
        val same = i < n && j < m && a[head + i] == b[head + j]
        // Barabari par pehle purani line (hatai gayi), phir nayi: report me "−" upar, "+" neeche.
        val add = !same && j < m && (i == n || lcs[i * width + j + 1] > lcs[(i + 1) * width + j])
        steps += when {
            same -> Step(Change.Same, head + i++, head + j++)
            add -> Step(Change.Added, -1, head + j++)
            else -> Step(Change.Removed, head + i++, -1)
        }
    }
    for (k in 0 until tail) steps += Step(Change.Same, a.size - tail + k, b.size - tail + k)
    return steps
}

/**
 * Do PDF ka text line-line milata hai aur ek report PDF banata hai: hatai gayi line laal (−), nayi hari (+), page
 * number ke saath. Scan wali PDF me text hota hi nahi, tab user ko saaf batate hain.
 */
internal class CompareRunner(private val labels: CompareLabels) : ToolRunner {
    override val suffix = "compare"

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val inputs = job.inputs.take(2)
        if (inputs.size < 2) throw IOException("need two files")
        progress(0, 2)
        val first = pageLines(job, job.copy(inputs[0], ".pdf"))
        progress(1, 2)
        val second = pageLines(job, job.copy(inputs[1], ".pdf"))
        val steps = diffLines(first.map(PageLine::text), second.map(PageLine::text))
            ?: pageByPage(first, second)
        val changes = steps.count { it.change != Change.Same }
        val blocks = ArrayList<DocBlock>()
        val title = AnnotatedString("${inputs[0].name}  ↔  ${inputs[1].name}")
        blocks += DocBlock.Paragraph(title, heading = TITLE_HEADING)
        val note = when {
            first.isEmpty() && second.isEmpty() -> R.string.compare_no_text.also { blocks += line(labels.noText) }
            changes == 0 -> R.string.compare_same.also { blocks += line(labels.same) }
            else -> R.string.compare_found.also { report(steps, first, second, blocks) }
        }
        val out = job.newFile()
        DocumentPdfWriter(null, progress).write(ParsedDocument(blocks), out)
        return ToolOutput(out, note, changes)
    }

    private fun report(
        steps: List<Step>,
        first: List<PageLine>,
        second: List<PageLine>,
        blocks: MutableList<DocBlock>,
    ) {
        val removed = steps.count { it.change == Change.Removed }
        val added = steps.count { it.change == Change.Added }
        blocks += line("${labels.removed.format(removed)}  ·  ${labels.added.format(added)}")
        var shown = 0
        var pageA = 1
        var pageB = 1
        var inChange = false
        for (step in steps) {
            first.getOrNull(step.a)?.let { pageA = it.page }
            second.getOrNull(step.b)?.let { pageB = it.page }
            if (step.change == Change.Same) {
                inChange = false
                continue
            }
            if (shown >= MAX_REPORT_LINES) {
                blocks += line(labels.more)
                break
            }
            if (!inChange) {
                blocks += DocBlock.Paragraph(AnnotatedString(labels.pages.format(pageA, pageB)), heading = HUNK_HEADING)
                inChange = true
            }
            blocks += changedLine(step, first, second)
            shown++
        }
    }

    private fun changedLine(step: Step, first: List<PageLine>, second: List<PageLine>): DocBlock {
        val removed = step.change == Change.Removed
        val text = if (removed) first[step.a].text else second[step.b].text
        val styled = buildAnnotatedString {
            withStyle(SpanStyle(color = if (removed) REMOVED_COLOR else ADDED_COLOR)) {
                append(if (removed) "−  " else "+  ")
                append(text)
            }
        }
        return DocBlock.Paragraph(styled)
    }

    /** Bahut badi file: page 1 ko page 1 se, 2 ko 2 se. Har page chhota hai, isliye LCS sasta. */
    private fun pageByPage(first: List<PageLine>, second: List<PageLine>): List<Step> {
        val pages = maxOf(first.maxOfOrNull { it.page } ?: 0, second.maxOfOrNull { it.page } ?: 0)
        val steps = ArrayList<Step>()
        var startA = 0
        var startB = 0
        for (page in 1..pages) {
            val a = first.subList(startA, first.size).takeWhile { it.page == page }
            val b = second.subList(startB, second.size).takeWhile { it.page == page }
            val part = diffLines(a.map(PageLine::text), b.map(PageLine::text))
                ?: (a.indices.map { Step(Change.Removed, it, -1) } + b.indices.map { Step(Change.Added, -1, it) })
            part.forEach { steps += Step(it.change, it.a.shifted(startA), it.b.shifted(startB)) }
            startA += a.size
            startB += b.size
        }
        return steps
    }

    private fun Int.shifted(by: Int) = if (this < 0) this else this + by

    private fun line(text: String) = DocBlock.Paragraph(AnnotatedString(text))

    /** Har page ki lines, khaali line aur faltu space ke bina, taaki sirf space ka farq badlaav na lage. */
    private fun pageLines(job: ToolJob, file: File): List<PageLine> = job.pdf.read(file) { doc ->
        if (doc.isEncrypted && !doc.currentAccessPermission.canExtractContent()) throw PdfRestricted()
        val stripper = PDFTextStripper()
        (1..doc.numberOfPages).flatMap { page ->
            stripper.startPage = page
            stripper.endPage = page
            stripper.getText(doc).lineSequence()
                .map { it.replace(SPACES, " ").trim() }
                .filter { it.isNotEmpty() }
                .map { PageLine(it, page) }
                .toList()
        }
    }
}
