package app.kholo.reader.recents

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.kholo.reader.tools.cleanNamePart

/**
 * Recent ki asli file ka rename aur delete, Android ke document system se. Sirf picker se chuni files me chalta hai
 * jinka provider ise maanta hai. WhatsApp jaise share link me nahi, tab menu me yeh dikhte hi nahi.
 */
class FileActions(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    data class Can(val rename: Boolean, val delete: Boolean)

    /** Provider se poochta hai. Disk ka kaam hai: main thread par mat bulao. */
    fun can(uri: Uri): Can {
        val flags = if (DocumentsContract.isDocumentUri(appContext, uri)) flagsOf(uri) else 0
        return Can(flags and Document.FLAG_SUPPORTS_RENAME != 0, flags and Document.FLAG_SUPPORTS_DELETE != 0)
    }

    private fun flagsOf(uri: Uri): Int = try {
        resolver.query(uri, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { row ->
            if (row.moveToFirst()) row.getInt(0) else 0
        } ?: 0
    } catch (_: RuntimeException) {
        0
    }

    /**
     * Naya link, ya null jab provider ne mana kiya. Downloads jaise provider me ID nahi badalti: tab Android null
     * deta hai par naam badal chuka hota hai, isliye wahi purana link. Asli galti exception se aati hai.
     */
    fun rename(uri: Uri, newName: String): Uri? = try {
        DocumentsContract.renameDocument(resolver, uri, newName) ?: uri
    } catch (_: Exception) {
        null
    }

    fun delete(uri: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (_: Exception) {
        false
    }
}

/** Naya naam: user ka likha hissa saaf karke, purani extension ke saath, taaki file usi app se khulti rahe. */
internal fun renamedFileName(oldName: String, typed: String): String? {
    val extension = oldName.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= MAX_EXTENSION }
    val base = cleanNamePart(typed.trim().removeSuffix(".$extension")).takeIf { it.isNotBlank() } ?: return null
    return if (extension == null) base else "$base.$extension"
}

private const val MAX_EXTENSION = 5
