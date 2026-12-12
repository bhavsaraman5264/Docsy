package app.kholo.reader

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.kholo.reader.core.ANY_MIME
import app.kholo.reader.core.file.CreateDocumentAny
import app.kholo.reader.core.file.UNKNOWN_MIME
import app.kholo.reader.core.file.writeTo
import app.kholo.reader.core.shareUri
import app.kholo.reader.core.startSafely
import app.kholo.reader.core.toast
import app.kholo.reader.open.IntentParser
import app.kholo.reader.settings.LanguageStore
import app.kholo.reader.tools.ToolKind
import app.kholo.reader.tools.ToolsActivity
import app.kholo.reader.ui.adaptive.preferHighRefreshRate
import app.kholo.reader.ui.theme.AppTheme
import app.kholo.reader.viewer.ViewerHost
import app.kholo.reader.viewer.ViewerRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Open with" aur Share ka seedha darwaza: koi splash ya Home beech me nahi. */
class ViewerActivity : ComponentActivity() {
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::reopen)
    }

    /** Khuli file. Save dialog se lautne par (phone ghuma ho to bhi) yahi copy hoti hai. */
    private var source: Uri? = null

    private val saver = registerForActivityResult(CreateDocumentAny()) { target ->
        val from = source
        if (target != null && from != null) saveCopy(from, target)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = IntentParser.parse(intent)
        if (request == null) {
            finish()
            return
        }
        source = request.uri
        enableEdgeToEdge()
        preferHighRefreshRate()
        val container = (application as KholoApp).container
        container.warmPdfEngine()
        val host = ViewerHost(
            onBack = ::finish,
            onSave = { name -> askWhereToSave(request.uri, name) },
            onShare = { shareUri(request.uri) },
            onOpenElsewhere = { openElsewhere(request.uri) },
            onPickAgain = { picker.launch(OPEN_TYPES) },
            onRepair = { repair(request.uri) },
            onReport = ::report,
        )
        setContent {
            AppTheme(container.settings) {
                ViewerRoute(uri = request.uri, container = container, host = host)
            }
        }
    }

    /** WhatsApp ki file uske folder me chhupi rehti hai. User jahan chahe wahan apni copy rakh le. */
    private fun askWhereToSave(uri: Uri, name: String?) {
        try {
            val title = name?.takeIf(String::isNotBlank) ?: getString(R.string.app_name)
            saver.launch(title to (contentResolver.getType(uri) ?: UNKNOWN_MIME))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.error_no_app)
        }
    }

    /** Badi file main thread par likhne se app atak jati hai. */
    private fun saveCopy(from: Uri, target: Uri) {
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                contentResolver.writeTo(target) { contentResolver.openInputStream(from) }
            }
            toast(message)
        }
    }

    /** Doosri app ki di hui padhne ki permission Repair tool tak bhi jati hai. */
    private fun repair(uri: Uri) {
        val tool = ToolsActivity.intent(this, ToolKind.Repair)
            .setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startSafely(tool)
        finish()
    }

    /** Nayi chuni file ki permission hamesha ke liye rakhte hain, aur Recent ki wahi entry naya link le leti hai. */
    private fun reopen(uri: Uri) {
        (application as KholoApp).container.uriReader.keepAccess(uri)
        startActivity(Intent(Intent.ACTION_VIEW, uri, this, ViewerActivity::class.java))
        finish()
    }

    private fun openElsewhere(uri: Uri) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, contentResolver.getType(uri) ?: ANY_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, null).putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(this, ViewerActivity::class.java)),
        )
        startSafely(chooser)
    }

    private fun report(category: String) {
        startActivity(MainActivity.reportIntent(this, category))
    }
}
