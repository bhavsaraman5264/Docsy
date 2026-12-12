package app.kholo.reader.word

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater

/** Document me photo isse badi dikhti hi nahi: A4 par poori chaudai ~150 DPI. */
private const val MAX_SIDE = 1600
private const val JPEG_QUALITY = 72

/** Itni chhoti tasveer ko chhedna bekaar: bachat nahi, sirf dhundlapan. */
private const val SMALL_IMAGE_BYTES = 30 * 1024

private val JPEG_PART = Regex("""word/media/[^/]+\.(jpe?g)""", RegexOption.IGNORE_CASE)
private val PNG_PART = Regex("""word/media/[^/]+\.png""", RegexOption.IGNORE_CASE)

/**
 * Word file chhoti: andar ki photos [MAX_SIDE] tak chhoti aur JPEG dobara kam quality par, baaki sab ZIP ki sabse
 * tight packing me. Text, tables aur formatting wahi. Tasveer ka naam aur type nahi badalta, isliye Word ka koi
 * link nahi tootta. Koi tasveer chhoti na ho to asli wali rehti hai.
 */
internal fun compressDocx(source: File, out: File, progress: (done: Int, total: Int) -> Unit) {
    requireDocx(source)
    var done = 0
    var total = 0
    rewriteDocx(source, out, Deflater.BEST_COMPRESSION) { name, zip ->
        if (total == 0) total = zip.names().count(::isImage).coerceAtLeast(1)
        if (!isImage(name)) return@rewriteDocx PartChange.Keep
        val original = zip.bytes(name) ?: return@rewriteDocx PartChange.Keep
        progress(++done, total)
        smallerImage(original, jpeg = JPEG_PART.matches(name))?.let { PartChange.Replace(it) } ?: PartChange.Keep
    }
}

private fun isImage(name: String) = JPEG_PART.matches(name) || PNG_PART.matches(name)

/** Chhoti bani to naye bytes, warna null. PNG PNG hi rehta hai (paardarshita bachi rahe), bas chhota hota hai. */
internal fun smallerImage(original: ByteArray, jpeg: Boolean): ByteArray? {
    val decoded = decodeToShrink(original, jpeg) ?: return null
    val fitted = fit(decoded)
    try {
        val bytes = ByteArrayOutputStream(original.size / 2).also { stream ->
            val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
            fitted.compress(format, JPEG_QUALITY, stream)
        }.toByteArray()
        return bytes.takeIf { it.size < original.size }
    } finally {
        fitted.recycle()
        if (fitted !== decoded) decoded.recycle()
    }
}

/** Chhota karne layak tasveer ho to use MAX_SIDE ke aas-paas padhna (poori badi tasveer memory me nahi). */
private fun decodeToShrink(original: ByteArray, jpeg: Boolean): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (original.size >= SMALL_IMAGE_BYTES) BitmapFactory.decodeByteArray(original, 0, original.size, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    // Chhoti file, ya CMYK JPEG jaisi tasveer jo Android nahi padh pata: waisa hi chhodna.
    if (longest <= 0 || (!jpeg && longest <= MAX_SIDE)) return null
    var sample = 1
    while (longest / (sample * 2) >= MAX_SIDE) sample *= 2
    return try {
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(original, 0, original.size, options)
    } catch (_: OutOfMemoryError) {
        null
    }
}

private fun fit(bitmap: Bitmap): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= MAX_SIDE) return bitmap
    val ratio = MAX_SIDE.toFloat() / longest
    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    return bitmap.scale(width, (bitmap.height * ratio).toInt().coerceAtLeast(1))
}
