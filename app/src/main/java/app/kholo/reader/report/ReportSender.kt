package app.kholo.reader.report

import app.kholo.reader.BuildConfig
import app.kholo.reader.core.net.PostResult
import app.kholo.reader.core.net.postJson
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Pehli screen aur PDF engine ko pehle jagah mile. */
private const val START_DELAY_MS = 5_000L

/** Server isse lambi report nahi leta. Events aur crash milakar aam taur par 15–20 hazaar akshar hote hain. */
internal const val MAX_REPORT_CHARS = 30_000

/** Itni reports se zyada phone me nahi rukti; sabse purani hat jati hai. */
private const val MAX_PENDING = 5

/** Bhejne ke baad kya hua. User ka koi email app kabhi nahi khulta. */
enum class SendOutcome {
    /** Server tak pahunch gayi. */
    Sent,

    /** Abhi nahi gayi (net nahi, ya server ruka hua): phone me rakhi hai, agli baar app khulne par apne aap jayegi. */
    Saved,

    /** Server ne mana kiya ya phone me save bhi nahi hui. User ko "nahi gayi, thodi der baad phir bhejo" dikhta hai. */
    Failed,
}

/**
 * Bug report, idea ya feedback seedha Docvue ke server ko, jo use support ke Gmail par bhej deta hai. User sirf
 * Bhejo dabata hai: na email app, na apna email. App me koi password ya secret nahi, sirf server ka pata.
 * Report wahi hai jo user screen par dekhta hai.
 *
 * [endpoint] khali ho to [enabled] false aur phone me rukhi reports nahi bheji jati.
 */
class ReportSender(
    private val outbox: File,
    private val endpoint: String,
    private val scope: CoroutineScope,
    private val post: (String, String) -> PostResult = ::postJson,
) {
    val enabled: Boolean = endpoint.startsWith("https://")

    private val busy = AtomicBoolean(false)

    @Volatile
    private var mayHavePending = true

    /** IO thread par bulao. Net na ho to report phone me rakh deta hai. */
    fun send(kind: FeedbackKind, report: String): SendOutcome {
        val json = payload(kind, report)
        return when (post(endpoint, json)) {
            PostResult.Done -> SendOutcome.Sent
            PostResult.Rejected -> SendOutcome.Failed
            PostResult.Retry -> if (save(json)) SendOutcome.Saved else SendOutcome.Failed
        }
    }

    /** Har screen khulne par. Bachi reports background me bhejta hai; kuch bacha na ho to turant laut jata hai. */
    fun sendPending() {
        if (!enabled || !mayHavePending || !busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                delay(START_DELAY_MS)
                mayHavePending = !flush()
            } finally {
                busy.set(false)
            }
        }
    }

    /** True jab phone me koi report nahi bachi. Net abhi bhi na ho to baaki agli baar. */
    internal fun flush(): Boolean {
        for (file in pending()) {
            val json = try {
                file.readText()
            } catch (_: IOException) {
                file.delete()
                continue
            }
            when (post(endpoint, json)) {
                PostResult.Done, PostResult.Rejected -> file.delete()
                PostResult.Retry -> return false
            }
        }
        return true
    }

    internal fun pending(): List<File> =
        outbox.listFiles { file -> file.name.endsWith(".json") }?.sortedBy { it.name }.orEmpty()

    private fun save(json: String): Boolean = try {
        outbox.mkdirs()
        pending().dropLast(MAX_PENDING - 1).forEach { it.delete() }
        File(outbox, "r-${System.currentTimeMillis()}.json").writeText(json)
        mayHavePending = true
        true
    } catch (_: IOException) {
        false
    }

    internal companion object {
        /** Sirf teen chabiyan: k = kis tarah ka, v = app version, b = report. */
        fun payload(kind: FeedbackKind, report: String): String = JSONObject()
            .put("k", kind.code)
            .put("v", BuildConfig.VERSION_NAME)
            .put("b", report.take(MAX_REPORT_CHARS))
            .toString()
    }
}
