package app.kholo.reader.core.file

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import app.kholo.reader.R
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** Jab type pata na ho. "Har type" wale MIME par Save dialog kuch phones me khulta hi nahi. */
internal const val UNKNOWN_MIME = "application/octet-stream"

/** System ka Save dialog: user jagah aur naam chunta hai, isme storage permission nahi lagti. Input: naam aur type. */
internal class CreateDocumentAny : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.second)
            .putExtra(Intent.EXTRA_TITLE, input.first)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

/**
 * User ki chuni jagah par [source] ka data likhta hai. IO thread se bulana: badi file main thread ko atka deti hai.
 * Nateeja Toast ka message hai, galti bhi. Purani file chuni ho to poori badalti hai ("wt"; sirf "w" me kuch phones
 * peeche purane bytes chhod dete hain aur file kharab ho jati hai). Na likh paye to adhoori ya khaali file hata di
 * jati hai.
 */
@StringRes
internal fun ContentResolver.writeTo(target: Uri, source: () -> InputStream?): Int {
    val result = try {
        val copied = source()?.use { input ->
            openOutputStream(target, "wt")?.use { output -> input.copyTo(output, COPY_BUFFER) }
        }
        if (copied == null) R.string.error_file_gone else R.string.tool_saved
    } catch (_: FileNotFoundException) {
        R.string.error_file_gone
    } catch (_: IOException) {
        R.string.error_no_space
    } catch (_: SecurityException) {
        R.string.error_file_gone
    } catch (_: IllegalArgumentException) {
        R.string.error_file_gone
    }
    if (result != R.string.tool_saved) deleteQuietly(target)
    return result
}

/**
 * Save dialog ki banayi file hatana. Woh document hoti hai; doosre provider (jaise FileProvider) document wala tarika
 * chupchaap andekha karte hain, isliye dono tarike. Na hate to bhi koi baat nahi, user khud hata sakta hai.
 */
private fun ContentResolver.deleteQuietly(target: Uri) {
    if (target.scheme == ContentResolver.SCHEME_FILE) {
        target.path?.let { File(it).delete() }
        return
    }
    runCatching { DocumentsContract.deleteDocument(this, target) }
    runCatching { delete(target, null, null) }
}
