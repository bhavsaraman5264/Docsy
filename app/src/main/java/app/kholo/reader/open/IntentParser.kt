package app.kholo.reader.open

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** Manifest ka band (exported=false) alias. Sirf Docvue khud is raaste se viewer khol sakta hai. */
internal const val INTERNAL_VIEWER = "app.kholo.reader.InternalViewer"

object IntentParser {
    /**
     * VIEW me URI `data` me aata hai, SEND me `EXTRA_STREAM` me. Bahar ki app se sirf doosri app ka `content://`
     * link chalta hai: `file://` aur Docvue ka apna link (uski private files) sirf andar ke raaste se.
     */
    fun parse(intent: Intent?, context: Context): OpenRequest? {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return null
        val internal = intent?.component?.className == INTERNAL_VIEWER
        val allowed = isAllowedSource(uri.scheme, uri.authority, ownAuthority(context), internal)
        return if (allowed) OpenRequest(uri) else null
    }

    /** Docvue ke andar se viewer kholne ka intent. Apni files sirf isi se khulti hain. */
    fun internalView(context: Context, uri: Uri): Intent =
        Intent(Intent.ACTION_VIEW, uri).setComponent(ComponentName(context, INTERNAL_VIEWER))

    private fun ownAuthority(context: Context) = "${context.packageName}.files"
}

/**
 * Kaun sa link khul sakta hai. Andar se sab (apni files, scan ka `file://`), bahar se sirf doosri app ka
 * `content://`.
 */
internal fun isAllowedSource(scheme: String?, authority: String?, ownAuthority: String, internal: Boolean): Boolean =
    when {
        internal -> scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE
        scheme != ContentResolver.SCHEME_CONTENT -> false
        else -> authority != ownAuthority
    }
