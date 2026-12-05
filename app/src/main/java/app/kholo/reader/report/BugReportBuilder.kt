package app.kholo.reader.report

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import app.kholo.reader.BuildConfig
import app.kholo.reader.core.log.RingBufferTree
import app.kholo.reader.pdf.PdfCapabilities
import app.kholo.reader.settings.AppLanguage
import app.kholo.reader.settings.LanguageStore
import java.util.Locale

private const val BYTES_IN_GB = 1024.0 * 1024.0 * 1024.0
private const val PLAY_STORE = "com.android.vending"

/**
 * What the user is sending. Only a bug carries phone memory, the event log and the crash, because only a bug needs
 * them. [code] is what the server gets; it must match `KINDS` in the server's `src/report.js`.
 */
enum class FeedbackKind(val code: String) {
    Suggestion("idea"),
    Feedback("feedback"),
    Bug("bug"),
}

/** The problem the user picked on the report screen, in plain English for the email. */
private val AREA_TITLES = mapOf(
    "zoom" to "Zoom (pages look wrong while zooming)",
    "open" to "A file would not open",
    "slow" to "The app is slow",
    "crash" to "The app closed suddenly",
    "other" to "Something else",
)

/**
 * The short email that reaches support. The first line is the subject (the server adds " · v<version>").
 * Idea and feedback: the message and who sent it, nothing more. A problem adds memory and the last steps in the
 * app; a crash adds the crash instead. Always English. The user never sees this text.
 *
 * Sirf safe jaankari: file ka naam, URI, password aur document ka text yahan kabhi nahi aata.
 */
class BugReportBuilder(context: Context, private val logBuffer: RingBufferTree) {
    private val appContext = context.applicationContext

    fun build(kind: FeedbackKind, area: String, note: String, crash: String?): String = buildString {
        val areaTitle = AREA_TITLES[area] ?: AREA_TITLES.getValue("other")
        appendLine(
            when {
                crash?.startsWith("Stopped responding") == true -> "Docvue hang: the app stopped responding"
                crash?.startsWith("Closed by Android") == true -> "Docvue: Android closed the app (out of memory)"
                crash != null -> "Docvue crash: the app closed suddenly"
                kind == FeedbackKind.Bug -> "Docvue problem: $areaTitle"
                kind == FeedbackKind.Suggestion -> "Docvue new tool idea"
                else -> "Docvue feedback"
            },
        )
        appendLine()
        val message = note.trim()
        appendLine(if (message.isEmpty()) "No message from the user." else "Message: $message")
        appendLine()
        val version = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"
        appendLine("Version $version · ${installSource()} · ${language()}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}${memory(kind)}")
        if (kind == FeedbackKind.Bug && !PdfCapabilities.current().fullFeatures) {
            appendLine("Basic PDF viewer only (this Android version lacks full PDF features)")
        }
        appendLine("Sent ${ReportFormat.time(System.currentTimeMillis())}")
        if (kind != FeedbackKind.Bug) return@buildString

        appendLine()
        if (crash != null) {
            // Crash file me pichhli (band hui) session ke events hain. Abhi ke events crash se jude nahi.
            val mapping = "release-mappings/kholo-${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}.zip"
            appendLine("What happened (names are shrunk; decode with retrace and the mapping.txt in $mapping):")
            append(crash.trimEnd())
            appendLine()
        } else {
            appendLine("Last steps in the app (oldest first):")
            val events = logBuffer.snapshot().takeLast(ReportFormat.MAX_EVENTS)
            if (events.isEmpty()) appendLine("(nothing recorded)")
            events.forEach { appendLine(ReportFormat.eventLine(it)) }
        }
    }

    /** Sirf problem report me: RAM aur khali jagah, ek hi line me. */
    private fun memory(kind: FeedbackKind): String {
        if (kind != FeedbackKind.Bug) return ""
        return " · ${gigabytes(totalRamBytes())} RAM · ${gigabytes(Environment.getDataDirectory().usableSpace)} free"
    }

    private fun installSource(): String {
        val installer = try {
            val manager = appContext.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager.getInstallSourceInfo(appContext.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                manager.getInstallerPackageName(appContext.packageName)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        return when (installer) {
            PLAY_STORE -> "from Play"
            null -> "APK, not from Play"
            else -> "from $installer"
        }
    }

    private fun language(): String = when (LanguageStore.current(appContext)) {
        AppLanguage.English -> "English"
        AppLanguage.Hindi -> "Hindi"
        AppLanguage.System -> Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
    }

    private fun gigabytes(bytes: Long): String = String.format(Locale.ENGLISH, "%.1f GB", bytes / BYTES_IN_GB)

    private fun totalRamBytes(): Long {
        val manager = appContext.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return info.totalMem
    }
}
