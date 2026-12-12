package app.kholo.reader.summary

import android.content.Context
import app.kholo.reader.core.log.AppLog
import app.kholo.reader.core.log.LogTag
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.Summarizer
import com.google.mlkit.genai.summarization.SummarizerOptions
import java.util.concurrent.ExecutionException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Phone ke andar ka AI (Gemini Nano, AICore) se teen point ka saar. Model app me nahi, Android ka system rakhta hai,
 * isliye app ka size nahi badhta. Sirf naye phones par chalta hai aur abhi sirf English.
 * Document ka text phone se bahar nahi jata.
 */
class DocSummarizer(private val context: Context) {
    private val lock = Mutex()
    private var client: Summarizer? = null
    private var known: Boolean? = null

    /** Is phone par summary ho sakti hai? Ek baar puchh kar yaad. Na pata chale to nahi. */
    suspend fun available(): Boolean = lock.withLock {
        known ?: safely { summarizer().checkFeatureStatus().await() != FeatureStatus.UNAVAILABLE }
            .getOrDefault(false)
            .also { known = it }
    }

    /**
     * Saar banata hai. Model abhi phone par nahi to pehle ek baar download, tab [onDownloading] bataata hai.
     * Fail ho to exception, jise screen "nahi ban paaya" dikhati hai.
     */
    suspend fun summarize(text: String, onDownloading: () -> Unit): String = lock.withLock {
        val engine = summarizer()
        when (engine.checkFeatureStatus().await()) {
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                onDownloading()
                engine.downloadFeature(QuietDownload).await()
            }
            FeatureStatus.UNAVAILABLE -> throw GenAiUnavailable()
        }
        engine.runInference(SummarizationRequest.builder(text).build()).await().summary
    }

    private fun summarizer(): Summarizer = client ?: Summarization.getClient(
        SummarizerOptions.builder(context)
            .setInputType(SummarizerOptions.InputType.ARTICLE)
            .setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
            .setLanguage(SummarizerOptions.Language.ENGLISH)
            .setLongInputAutoTruncationEnabled(true)
            .build(),
    ).also { client = it }

    @Suppress("TooGenericExceptionCaught") // Google Play services ka AI kuch bhi phenk sakta hai.
    private inline fun <T> safely(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Exception) {
        AppLog.w(LogTag.PDF) { "summary check failed ${e.javaClass.simpleName}" }
        Result.failure(e)
    }

    private class GenAiUnavailable : IllegalStateException("on-device AI not available")

    /** Progress screen par spinner hi kaafi hai, isliye callback chup. */
    private object QuietDownload : DownloadCallback {
        override fun onDownloadStarted(bytesToDownload: Long) = Unit
        override fun onDownloadProgress(totalBytesDownloaded: Long) = Unit
        override fun onDownloadCompleted() = Unit
        override fun onDownloadFailed(e: GenAiException) = Unit
    }
}

/** Google ka future coroutine me. Coroutine cancel ho to kaam bhi cancel. Alag library ki zaroorat nahi. */
private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { cont ->
    addListener(
        {
            try {
                cont.resume(get())
            } catch (e: ExecutionException) {
                cont.resumeWithException(e.cause ?: e)
            } catch (e: java.util.concurrent.CancellationException) {
                cont.cancel(e)
            }
        },
        Runnable::run,
    )
    cont.invokeOnCancellation { cancel(true) }
}
