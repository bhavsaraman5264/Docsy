package app.kholo.reader.report

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.IOException

private const val PREFS = "exit_reasons"
private const val KEY_SEEN = "seen_until"
private const val MAX_EXITS = 8
private const val MAX_TRACE_LINES = 60
private const val KB_IN_MB = 1024

/**
 * Android 11+ yaad rakhta hai ki pichhli baar app kaise band hui. Java crash [CrashRecorder] khud pakad leta hai.
 * Yeh woh pakadta hai jo app khud nahi pakad sakti:
 * - atak jana (ANR), main thread ki us pal ki lines ke saath,
 * - native crash (PDF engine ya ML Kit ke andar),
 * - screen par khule hue memory ki kami se band hona.
 *
 * Inhe usi "pichhli baar app band hui" report me rakhta hai, taaki Home par wahi dialog aaye aur user ek tap me bheje.
 * Peeche (background) me memory ke liye band hona normal hai, woh report nahi hota.
 */
class ExitReasons(context: Context, private val recorder: CrashRecorder) {
    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    /** IO thread par. Home khulne par ek baar. */
    fun collect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager = appContext.getSystemService(ActivityManager::class.java) ?: return
        val mainProcess = appContext.applicationInfo.processName
        val exits = try {
            manager.getHistoricalProcessExitReasons(appContext.packageName, 0, MAX_EXITS)
                .filter { it.processName == mainProcess }
        } catch (_: RuntimeException) {
            return
        }
        val seen = prefs.getLong(KEY_SEEN, -1L)
        val newest = exits.maxOfOrNull { it.timestamp } ?: return
        if (newest > seen) prefs.edit().putLong(KEY_SEEN, newest).apply()
        // Pehli baar: is version se pehle ki purani history nahi bhejte.
        if (seen < 0) return
        // Java crash pehle se report ke liye rakha hai; woh zyada saaf hai.
        if (recorder.pending() != null) return
        val worth = exits.filter { it.timestamp > seen }.firstOrNull(::isWorthReporting) ?: return
        recorder.save(describe(worth))
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun isWorthReporting(exit: ApplicationExitInfo): Boolean = when (exit.reason) {
        ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH_NATIVE -> true
        ApplicationExitInfo.REASON_LOW_MEMORY ->
            exit.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        else -> false
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(exit: ApplicationExitInfo): String = buildString {
        val time = ReportFormat.time(exit.timestamp)
        when (exit.reason) {
            ApplicationExitInfo.REASON_ANR -> appendLine("Stopped responding (ANR) $time")
            ApplicationExitInfo.REASON_CRASH_NATIVE -> appendLine("Native crash $time")
            else -> appendLine("Closed by Android, phone out of memory, while on screen $time")
        }
        exit.description?.takeIf { it.isNotBlank() }?.let { appendLine("Android said: $it") }
        appendLine("App memory at the end: ${exit.pss / KB_IN_MB} MB PSS, ${exit.rss / KB_IN_MB} MB RSS")
        if (exit.reason == ApplicationExitInfo.REASON_ANR) {
            appendLine("Main thread when it got stuck:")
            appendLine(mainThread(exit) ?: "(Android kept no trace)")
        }
    }

    /** ANR trace me sirf "main" thread ka hissa. Baaki threads lambe hain aur kaam ke nahi. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun mainThread(exit: ApplicationExitInfo): String? = try {
        exit.traceInputStream?.bufferedReader()?.useLines { lines ->
            lines.dropWhile { !it.startsWith("\"main\"") }
                .takeWhile { it.isNotBlank() }
                .take(MAX_TRACE_LINES)
                .toList()
        }?.takeIf { it.isNotEmpty() }?.joinToString("\n")
    } catch (_: IOException) {
        null
    }
}
