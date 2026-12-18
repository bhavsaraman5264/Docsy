package app.kholo.reader.tools

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.core.graphics.scale
import app.kholo.reader.R
import java.io.File
import java.io.IOException

/** Badi photo bhi itni hi padhi jati hai: 3000 px ki photo ~36 MB RAM leti hai, isse upar phone atakta hai. */
private const val MAX_EDIT_SIDE = 3000
private const val EDIT_QUALITY = 90
private const val PERCENT = 100
private const val PORTRAIT = 3f / 4f
private const val LANDSCAPE = 4f / 3f
private const val WIDE = 16f / 9f

enum class ImageFormat(val label: String, val mime: String, val extension: String) {
    Jpg("JPG", JPEG_MIME, ".jpg"),
    Png("PNG", PNG_MIME, ".png"),
}

/** Photo ka naya aakar. [ratio] chaudai/unchai; null matlab jaisa hai waisa. Kaatna beech se hota hai. */
enum class ImageShape(@param:StringRes val label: Int, val ratio: Float?) {
    Original(R.string.image_shape_original, null),
    Square(R.string.image_shape_square, 1f),
    Portrait(R.string.image_shape_portrait, PORTRAIT),
    Landscape(R.string.image_shape_landscape, LANDSCAPE),
    Wide(R.string.image_shape_wide, WIDE),
}

/** Size percent me: 100 matlab utni hi. */
internal val IMAGE_SIZES = listOf(100, 75, 50, 25)

/**
 * Photo ko JPG ya PNG banata hai, chaahe to beech se kaat kar (square, 3:4...) aur chhota karke. Kai photo ek saath:
 * har photo apni file, naam asli naam se.
 */
internal class ImageToolsRunner(
    private val format: ImageFormat,
    private val shape: ImageShape,
    private val percent: Int,
) : ToolRunner {
    override val suffix = "edited"
    override val mime = format.mime
    override val extension = format.extension

    override fun run(job: ToolJob, progress: ToolProgress): ToolOutput {
        val inputs = job.inputs
        val files = ArrayList<File>()
        inputs.forEachIndexed { index, input ->
            progress(index, inputs.size)
            val photo = loadPhoto(job.opener(input), MAX_EDIT_SIDE) ?: throw IOException("unreadable photo")
            val edited = edit(photo)
            val file = job.newFile(extension)
            try {
                val output = if (format == ImageFormat.Jpg) edited.flattened() else edited
                file.outputStream().use { output.compress(compressFormat(), EDIT_QUALITY, it) }
                if (output !== edited) output.recycle()
            } finally {
                if (edited !== photo) edited.recycle()
                photo.recycle()
            }
            files += if (inputs.size > 1) {
                job.named(file, "${safeFileBase(input.name)}-${index + 1}$extension")
            } else {
                file
            }
        }
        progress(inputs.size, inputs.size)
        return if (files.size == 1) ToolOutput(files.first()) else ToolOutput(files, name = "${job.baseName}-images")
    }

    private fun compressFormat() =
        if (format == ImageFormat.Png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG

    /** Pehle kaato, phir chhota karo: kaatne ke baad kam pixel bachte hain. */
    private fun edit(photo: Bitmap): Bitmap {
        val cut = shape.ratio?.let { centerCut(photo.width, photo.height, it) }
        val cropped = if (cut == null || (cut[2] == photo.width && cut[3] == photo.height)) {
            photo
        } else {
            Bitmap.createBitmap(photo, cut[0], cut[1], cut[2], cut[3])
        }
        if (percent >= PERCENT) return cropped
        val width = (cropped.width * percent / PERCENT).coerceAtLeast(1)
        val height = (cropped.height * percent / PERCENT).coerceAtLeast(1)
        val small = cropped.scale(width, height)
        if (cropped !== photo && cropped !== small) cropped.recycle()
        return small
    }
}

/** Beech ka sabse bada hissa jiska chaudai/unchai [ratio] ho: `[left, top, width, height]`. */
internal fun centerCut(width: Int, height: Int, ratio: Float): IntArray {
    val wantWidth = (height * ratio).toInt()
    return if (wantWidth <= width) {
        val cut = wantWidth.coerceAtLeast(1)
        intArrayOf((width - cut) / 2, 0, cut, height)
    } else {
        val cut = (width / ratio).toInt().coerceIn(1, height)
        intArrayOf(0, (height - cut) / 2, width, cut)
    }
}
