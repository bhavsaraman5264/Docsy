package app.kholo.reader.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import app.kholo.reader.R

/** Jab doosri app ko file ka type pata na ho. */
internal const val ANY_MIME = "*/*"

/**
 * Doosri app (ya apni hi screen) kholna. App na mile, ya doosri app ki di hui file ki permission ja chuki ho, to
 * app girti nahi: chhota sa message aata hai.
 */
fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        toast(R.string.error_no_app)
    } catch (_: SecurityException) {
        toast(R.string.error_file_gone)
    }
}

/** Ek file aage bhejna: WhatsApp, Gmail, jo user chune. */
fun Context.shareUri(uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(contentResolver.getType(uri) ?: ANY_MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startSafely(Intent.createChooser(send, null))
}

fun Context.toast(@StringRes message: Int) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
