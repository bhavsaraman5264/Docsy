package app.kholo.reader.report

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import app.kholo.reader.BuildConfig
import app.kholo.reader.core.log.RingBufferTree
import app.kholo.reader.pdf.PdfCapabilities

private const val BYTES_IN_MB = 1024L * 1024L

/**
 * What the user is sending. Only a bug carries the event log and the crash, because only a bug needs them.
 * [code] is what the server gets; it must match `KINDS` in the server's `src/report.js`.
 */
enum class FeedbackKind(val subject: String, val code: String) {
    Suggestion("Docvue new tool idea", "idea"),
    Feedback("Docvue opinion", "feedback"),
    Bug("Docvue problem", "bug"),
}

/** Sirf safe jaankari: file ka naam, URI, password aur document ka text yahan kabhi nahi aata. */
class BugReportBuilder(context: Context, private val logBuffer: RingBufferTree) {
    private val appContext = context.applicationContext

    fun build(kind: FeedbackKind, area: String, note: String, crash: String?): String = buildString {
        appendLine(if (kind == FeedbackKind.Bug) "${kind.subject}: $area" else kind.subject)
        if (note.isNotBlank()) appendLine(note.trim())
        appendLine()
        appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}")
        if (kind == FeedbackKind.Bug) appendBugFacts(crash)
    }

    private fun StringBuilder.appendBugFacts(crash: String?) {
        appendLine("RAM: ${totalRamMb()} MB")
        appendLine("Free storage: ${Environment.getDataDirectory().usableSpace / BYTES_IN_MB} MB")
        appendLine("Full PDF features: ${PdfCapabilities.current().fullFeatures}")
        appendLine()
        appendLine("Events:")
        logBuffer.snapshot().forEach { appendLine("${it.timeMillis} ${it.level} ${it.tag} ${it.message}") }
        if (crash != null) {
            appendLine()
            appendLine("Crash:")
            append(crash)
        }
    }

    private fun totalRamMb(): Long {
        val manager = appContext.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.totalMem / BYTES_IN_MB
    }
}
