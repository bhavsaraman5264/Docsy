package app.kholo.reader.core.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Padhne ke liye page itna bada: akshar saaf, kaam tez. */
const val OCR_SIDE = 1280
private const val READ_SECONDS = 10L

/**
 * Tasveer se text: Google ka ML Kit (Hindi + English), phone par hi. Model Play Services rakhti hai, app me nahi.
 * Scan saaf karna, Read Aloud aur Smart naam teeno yahi use karte hain. Ek page ek baar me: IO thread se bulao.
 */
class PageOcr(private val context: Context) : AutoCloseable {
    /** Pehli baar zaroorat padne par banta hai; kabhi na bana ho to band karne ko kuch nahi. */
    private var client: TextRecognizer? = null

    /** Model maanga gaya par Play Services ne abhi download nahi kiya (phone offline tha). */
    @Volatile
    var notReady = false
        private set

    private fun reader(): TextRecognizer = synchronized(this) {
        client ?: run {
            MlKitContext.initializeIfNeeded(context)
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()).also { client = it }
        }
    }

    /** [page] ko [turn] degree (ghadi ki disha) ghuma kar padhta hai. Model na ho ya kuch atke to null. */
    fun read(page: Bitmap, turn: Int = 0): String? = guarded { recognize(page, turn, OCR_SIDE).text }

    /**
     * Document ke paragraph, padhne ke kram me: har ML Kit block ek paragraph, uski lines ek line me. Word me
     * text banane ke liye. [side] bada ho to chhote akshar bhi padhe jaate hain, par samay zyada.
     */
    fun paragraphs(page: Bitmap, side: Int = OCR_SIDE): List<String>? = guarded {
        recognize(page, 0, side).textBlocks.map { block -> block.lines.joinToString(" ") { fixEnglishI(it.text) } }
    }

    /**
     * Har line ke shabd aur unki jagah, page ke hisse (0..1) me. Aadhaar jaise number dhoondh kar chhupane ke liye.
     * Shabd ka dabba ghumaye gaye page ka nahi, isliye [turn] nahi hai.
     */
    fun words(page: Bitmap, side: Int = OCR_SIDE): List<List<OcrWord>>? = guarded {
        val scale = minOf(1f, side.toFloat() / maxOf(page.width, page.height))
        val width = page.width * scale
        val height = page.height * scale
        recognize(page, 0, side).textBlocks.flatMap { it.lines }.map { line ->
            line.elements.mapNotNull { word ->
                val box = word.boundingBox ?: return@mapNotNull null
                OcrWord(word.text, box.left / width, box.top / height, box.width() / width, box.height() / height)
            }
        }
    }

    private inline fun <T> guarded(work: () -> T): T? = try {
        work()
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

    private fun recognize(page: Bitmap, turn: Int, side: Int): Text {
        val scale = minOf(1f, side.toFloat() / maxOf(page.width, page.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(turn.toFloat())
        }
        val turned = Bitmap.createBitmap(page, 0, 0, page.width, page.height, matrix, true)
        try {
            return Tasks.await(reader().process(InputImage.fromBitmap(turned, 0)), READ_SECONDS, TimeUnit.SECONDS)
        } finally {
            if (turned !== page) turned.recycle()
        }
    }

    override fun close() {
        synchronized(this) { client?.close() }
    }
}

/** OCR ka ek shabd. Jagah page ki chaudai aur unchai ke hisse (0..1) me, upar-baayen kone se. */
data class OcrWord(val text: String, val left: Float, val top: Float, val width: Float, val height: Float)

/** ML Kit ka "model abhi download ho raha hai" wala error. */
private fun Throwable?.isNotDownloaded(): Boolean = this is MlKitException && errorCode == MlKitException.UNAVAILABLE
