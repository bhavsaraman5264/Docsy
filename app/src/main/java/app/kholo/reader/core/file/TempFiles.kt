package app.kholo.reader.core.file

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import app.kholo.reader.core.AppError
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private const val DIR = "open"
private const val SPACE_MARGIN = 2L
internal const val COPY_BUFFER = 64 * 1024

/** Kholi ja sakne wali file ki had. Kabhi na khatam hone wali stream (nakli app, `/dev/zero`) phone na bhar de. */
internal const val MAX_OPEN_BYTES = 2L shl 30
private const val SPACE_CHECK_EVERY = 64L shl 20
private const val MIN_FREE_BYTES = 128L shl 20

/** Sirf kholi hui file ke liye private cache. Viewer band hote hi delete, aur app start par safai. */
class TempFiles(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.cacheDir, DIR)

    fun newFile(suffix: String): File {
        dir.mkdirs()
        return File.createTempFile("doc", suffix, dir)
    }

    /** ZipFile aur seek ke liye asli file chahiye. */
    fun copy(uri: Uri, suffix: String, knownSize: Long?): File {
        checkSpace(knownSize)
        val file = newFile(suffix)
        val copied = try {
            appContext.contentResolver.openInputStream(uri)?.use { source ->
                file.outputStream().use { source.copyCapped(it, MAX_OPEN_BYTES, ::ensureFree) }
            }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        if (copied == null) {
            file.delete()
            throw FileNotFoundException()
        }
        return file
    }

    /** Copy ke beech: size pata na ho to bhi phone poora bharne se pehle ruk jaye. */
    private fun ensureFree() {
        val free = dir.parentFile?.usableSpace ?: return
        if (free < MIN_FREE_BYTES) throw OutOfSpace()
    }

    private fun checkSpace(knownSize: Long?) {
        val free = dir.parentFile?.usableSpace ?: return
        if (knownSize != null && free < knownSize * SPACE_MARGIN) throw OutOfSpace()
    }

    /**
     * Scanner jaise kuch kaam photo app ke cache me `file://` se dete hain. Sirf wahi mitate hain; user ki apni
     * file (content://) ya cache ke bahar ki file ko kabhi haath nahi lagate.
     */
    fun deleteOwnCache(uri: Uri) {
        val path = uri.path ?: return
        if (uri.scheme != ContentResolver.SCHEME_FILE) return
        try {
            val file = File(path).canonicalFile
            val cache = appContext.cacheDir.canonicalFile
            if (file.path.startsWith(cache.path + File.separator)) file.delete()
        } catch (_: IOException) {
            // Cache me hai, app agli baar khulne par bhi saaf hota hai.
        }
    }

    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    class OutOfSpace : IOException()
}

/**
 * [out] me copy, par [max] bytes se zyada par [SafeZip.TooBig]. Har [SPACE_CHECK_EVERY] par [onChunk], jahan jagah
 * jaanchi jati hai. Kitne bytes gaye, woh lautata hai.
 */
internal fun InputStream.copyCapped(out: OutputStream, max: Long, onChunk: () -> Unit = {}): Long {
    val buffer = ByteArray(COPY_BUFFER)
    var total = 0L
    var nextCheck = SPACE_CHECK_EVERY
    while (true) {
        val read = read(buffer)
        if (read < 0) return total
        total += read
        if (total > max) throw SafeZip.TooBig()
        out.write(buffer, 0, read)
        if (total >= nextCheck) {
            onChunk()
            nextCheck += SPACE_CHECK_EVERY
        }
    }
}

/** Zyada se zyada [max] bytes. `readNBytes` Android 13 se pehle nahi hai. */
fun InputStream.readUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(COPY_BUFFER)
    var left = max
    while (left > 0) {
        val read = read(buffer, 0, minOf(buffer.size, left))
        if (read < 0) break
        out.write(buffer, 0, read)
        left -= read
    }
    return out.toByteArray()
}

/** File read ke aam failures ko user ke message me badalta hai. */
fun Throwable.toAppError(): AppError = when (this) {
    is TempFiles.OutOfSpace -> AppError.NoSpace
    is SafeZip.TooBig -> AppError.TooLarge
    is app.kholo.reader.office.UnsupportedOffice -> AppError.Unsupported
    is app.kholo.reader.word.NotDocx -> AppError.NeedsDocx
    is app.kholo.reader.word.WrongWordPassword -> AppError.WrongPassword
    is app.kholo.reader.word.OldWordPassword -> AppError.OfficePassword
    is SecurityException -> AppError.NeedsAccess
    is java.io.FileNotFoundException -> if (isDiskFull()) AppError.NoSpace else AppError.FileGone
    is IOException -> if (isDiskFull()) AppError.NoSpace else AppError.Corrupt
    else -> AppError.Corrupt
}

/** Android disk bhar jane ka alag exception nahi deta, sirf message me ENOSPC aata hai. */
private fun Throwable.isDiskFull(): Boolean = message.orEmpty().contains("ENOSPC")
