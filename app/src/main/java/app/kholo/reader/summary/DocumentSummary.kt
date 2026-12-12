package app.kholo.reader.summary

import androidx.annotation.StringRes
import app.kholo.reader.R
import app.kholo.reader.core.log.AppLog
import app.kholo.reader.core.log.LogTag
import app.kholo.reader.speech.PageTextSource
import app.kholo.reader.speech.isMostlyHindi
import kotlin.coroutines.cancellation.CancellationException

/** Phone ka AI lagbhag itna hi text ek saath leta hai. Aage ka waise bhi kaat diya jata. */
const val SUMMARY_CHARS = 12_000

/** Scan wale pages ka OCR dheema hai, isliye shuru ke itne hi pages padhe jate hain. */
const val SUMMARY_PAGES = 20

/** Isse kam akshar par saar banane layak kuch hai hi nahi. */
private const val MIN_SUMMARY_LETTERS = 200

sealed interface SummaryState {
    /** [downloading]: phone pehli baar AI model la raha hai, thoda zyada samay lagega. */
    data class Working(val downloading: Boolean = false) : SummaryState

    data class Done(val text: String) : SummaryState

    data class Failed(@StringRes val message: Int) : SummaryState
}

/** Saar banane wala. Asli me [DocSummarizer], test me nakli. */
typealias Summarize = suspend (text: String, onDownloading: () -> Unit) -> String

/**
 * Shuru ke pages ka text jod kar saar. Hindi aur bina text wali file par AI ko bhejte hi nahi, seedha saaf sandesh.
 * Koi bhi galti [SummaryState.Failed] ban jati hai; document ka text log me nahi jata.
 */
@Suppress("TooGenericExceptionCaught") // Google Play services ka AI kuch bhi phenk sakta hai.
suspend fun summarizeDocument(
    pages: PageTextSource,
    pageCount: Int,
    summarize: Summarize,
    onDownloading: () -> Unit,
): SummaryState {
    val text = firstPagesText(pages, pageCount)
    return when {
        text.count(Char::isLetter) < MIN_SUMMARY_LETTERS -> SummaryState.Failed(R.string.summary_no_text)
        isMostlyHindi(text) -> SummaryState.Failed(R.string.summary_english_only)
        else -> try {
            val summary = summarize(text, onDownloading).trim()
            if (summary.isEmpty()) SummaryState.Failed(R.string.summary_failed) else SummaryState.Done(summary)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            AppLog.w(LogTag.PDF) { "summary failed ${e.javaClass.simpleName}" }
            SummaryState.Failed(R.string.summary_failed)
        }
    }
}

/** Pages ek ek karke, jab tak [SUMMARY_CHARS] na bhar jaye ya [SUMMARY_PAGES] na ho jayen. */
internal suspend fun firstPagesText(pages: PageTextSource, pageCount: Int): String = buildString {
    for (page in 0 until minOf(pageCount, SUMMARY_PAGES)) {
        if (length >= SUMMARY_CHARS) break
        val text = pages.text(page).trim()
        if (text.isNotEmpty()) append(text).append("\n\n")
    }
}.take(SUMMARY_CHARS).trim()
