package app.kholo.reader.core.usage

import android.content.Context
import app.kholo.reader.BuildConfig
import app.kholo.reader.core.net.PostResult
import app.kholo.reader.core.net.postJson
import app.kholo.reader.settings.LanguageStore
import app.kholo.reader.tools.ToolKind
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pehli screen aur PDF engine ko pehle jagah mile. */
private const val START_DELAY_MS = 4_000L
private const val MAX_VERSION_CHARS = 20

/**
 * Din ki ek report. Server tak sirf yahi jata hai:
 * `{"d":"2026-11-28","v":"0.1.0","l":"hi","m":true,"w":true,"t":{"Compress":3,"Merge":1}}`.
 * Na koi ID, na file ka naam, na phone ka model. `m` aur `w` = is mahine / is hafte ki pehli report, taaki server
 * bina ID ke mahine aur hafte ke users gin sake.
 */
data class UsageReport(
    val day: String,
    val version: String,
    val language: String,
    val firstThisMonth: Boolean,
    val firstThisWeek: Boolean,
    val tools: Map<ToolKind, Int>,
) {
    /** Har value pehle se tay format ki hai, isliye JSON library ki zaroorat nahi. */
    fun toJson(): String {
        val safeVersion = version.filter { it.isLetterOrDigit() || it == '.' || it == '-' }.take(MAX_VERSION_CHARS)
        val safeLanguage = if (language == "hi") "hi" else "en"
        val counts = tools.entries
            .filter { it.value > 0 }
            .joinToString(",") { "\"${it.key.name}\":${it.value.coerceAtMost(MAX_TOOL_COUNT)}" }
        return "{\"d\":\"$day\",\"v\":\"$safeVersion\",\"l\":\"$safeLanguage\"," +
            "\"m\":$firstThisMonth,\"w\":$firstThisWeek,\"t\":{$counts}}"
    }
}

/**
 * Din me ek baar, app khulne ke kuch second baad, background me ek chhoti report (~150 bytes).
 * Net na ho ya server na mile to ginti phone me rehti hai aur agli baar jati hai.
 * [endpoint] = `BuildConfig.SERVER_URL`. Khali ho (debug build, ya server abhi bana nahi) to kuch nahi jata.
 */
class UsagePing(
    private val context: Context,
    private val counter: UsageCounter,
    private val endpoint: String,
    private val scope: CoroutineScope,
) {
    private val busy = AtomicBoolean(false)

    @Volatile
    private var doneDay: String? = null

    /** Har screen khulne par. Aaj ka kaam ho chuka ho to turant laut jata hai. */
    fun onAppShown() {
        if (!endpoint.startsWith("https://") || doneDay == LocalDate.now().toString()) return
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                delay(START_DELAY_MS)
                val today = LocalDate.now()
                val report = counter.reportFor(today, BuildConfig.VERSION_NAME, appLanguage())
                if (report == null) {
                    doneDay = today.toString()
                } else if (post(report.toJson())) {
                    counter.markSent(report)
                    doneDay = report.day
                }
            } finally {
                busy.set(false)
            }
        }
    }

    private fun appLanguage(): String {
        val chosen = LanguageStore.current(context).tag.ifEmpty { Locale.getDefault().language }
        return if (chosen == "hi") "hi" else "en"
    }

    private fun post(body: String): Boolean = postJson(endpoint, body) == PostResult.Done
}
