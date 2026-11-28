package app.kholo.reader.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Padhne ke liye page itna bada: akshar saaf, kaam tez. */
private const val READ_SIDE = 1280

/** Ek rukh doosre se itna zyada padha jaye, aur kam se kam itne akshar, tabhi pakka. */
private const val READ_GAIN = 1.5f
private const val MIN_LETTERS = 20
private const val READ_SECONDS = 10L

/**
 * Page ka rukh text padh kar tay karta hai: Google ka ML Kit (Hindi + English) phone par hi chalta hai, model Play
 * Services rakhti hai. Do rukh me page padha jata hai; jisme zyada akshar padhe jayein, wahi seedha. Model na mile
 * ya kuch atke to null, aur andaaza ([pageTurn]) chalta hai.
 */
internal class TextTurn(private val context: Context) : AutoCloseable {
    /** Pehli baar zaroorat padne par banta hai; kabhi na bana ho to band karne ko kuch nahi. */
    private var client: TextRecognizer? = null

    /** Model maanga gaya par Play Services ne abhi download nahi kiya (phone offline tha). Review me chhoti warning. */
    @Volatile
    var notReady = false
        private set

    private fun reader(): TextRecognizer = synchronized(this) {
        client ?: run {
            MlKitContext.initializeIfNeeded(context)
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()).also { client = it }
        }
    }

    /** [first] aur [second] (ghadi ki disha me degree) me se jis rukh me page padha jaye, ya null. */
    fun better(page: Bitmap, first: Int, second: Int): Int? = try {
        val one = letters(page, first)
        val two = letters(page, second)
        when {
            one >= MIN_LETTERS && one >= two * READ_GAIN -> first
            two >= MIN_LETTERS && two >= one * READ_GAIN -> second
            else -> null
        }
    } catch (error: ExecutionException) {
        if (error.cause.isNotDownloaded()) notReady = true
        null
    } catch (_: TimeoutException) {
        null
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        null
    } catch (error: MlKitException) {
        if (error.isNotDownloaded()) notReady = true
        null
    } catch (_: IllegalStateException) {
        null
    }

    private fun letters(page: Bitmap, turn: Int): Int {
        val scale = minOf(1f, READ_SIDE.toFloat() / maxOf(page.width, page.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(turn.toFloat())
        }
        val turned = Bitmap.createBitmap(page, 0, 0, page.width, page.height, matrix, true)
        try {
            val text = Tasks.await(reader().process(InputImage.fromBitmap(turned, 0)), READ_SECONDS, TimeUnit.SECONDS)
            return text.text.count(Char::isLetterOrDigit)
        } finally {
            if (turned !== page) turned.recycle()
        }
    }

    override fun close() {
        synchronized(this) { client?.close() }
    }
}

/** ML Kit ka "model abhi download ho raha hai" wala error. */
private fun Throwable?.isNotDownloaded(): Boolean = this is MlKitException && errorCode == MlKitException.UNAVAILABLE
