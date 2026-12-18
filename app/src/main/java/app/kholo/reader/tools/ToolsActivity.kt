package app.kholo.reader.tools

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.kholo.reader.KholoApp
import app.kholo.reader.R
import app.kholo.reader.core.file.CreateDocumentAny
import app.kholo.reader.core.file.writeTo
import app.kholo.reader.core.lock.LockedAppTheme
import app.kholo.reader.core.startSafely
import app.kholo.reader.core.toast
import app.kholo.reader.open.IntentParser
import app.kholo.reader.scan.SmartScanner
import app.kholo.reader.settings.LanguageStore
import app.kholo.reader.ui.adaptive.preferHighRefreshRate
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val EXTRA_TOOL = "tool"

/**
 * Har tool isi Activity me chalta hai. Camera ki permission nahi lagti: photo Google ka scanner ya system ki camera
 * app leti hai.
 */
class ToolsActivity : ComponentActivity() {
    private val authority: String get() = "$packageName.files"

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferHighRefreshRate()
        val kind = ToolKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_TOOL) } ?: ToolKind.Merge
        val container = (application as KholoApp).container
        setContent {
            LockedAppTheme(container) {
                val viewModel: ToolsViewModel = viewModel(
                    factory = viewModelFactory { initializer { ToolsViewModel(kind, container) } },
                )
                // Camera app aksar phone ghuma deti hai. Activity dobara bane to bhi photo ka pata rahe.
                var scanUri by rememberSaveable { mutableStateOf<Uri?>(null) }
                val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { viewModel.addInputs(listOf(it)) }
                }
                val pickMany = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenMultipleDocuments(),
                ) { viewModel.addInputs(it) }
                val pickPhoto = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia(),
                ) { uri ->
                    when {
                        uri == null -> Unit
                        kind == ToolKind.QrScan -> viewModel.readQrPhoto(uri)
                        else -> viewModel.addInputs(listOf(uri))
                    }
                }
                val pickPhotos = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS),
                ) { viewModel.addInputs(it) }
                val pickCardSides = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickMultipleVisualMedia(ID_CARD_SIDES),
                ) { viewModel.addInputs(it) }
                val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
                    val uri = scanUri
                    if (taken && uri != null) viewModel.addInputs(listOf(uri))
                }
                val scanner = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult(),
                ) { result -> viewModel.addInputs(SmartScanner.pages(result.data)) }
                val takePhoto: () -> Unit = {
                    val uri = FileProvider.getUriForFile(this, authority, viewModel.newScanFile())
                    scanUri = uri
                    try {
                        camera.launch(uri)
                    } catch (_: ActivityNotFoundException) {
                        toast(R.string.error_no_app)
                    }
                }
                // Scanner na mile to Scan me camera, aur ID card me gallery: card ki photo aksar pehle se hoti hai.
                val withoutScanner: () -> Unit = {
                    if (kind == ToolKind.IdCard) {
                        pickCardSides.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } else {
                        takePhoto()
                    }
                }
                val saver = rememberLauncherForActivityResult(CreateDocumentAny()) { uri ->
                    // ViewModel se, kyunki file picker ke beech phone ghume to Activity nayi hoti hai.
                    val result = viewModel.state.value.result
                    if (uri != null && result != null) save(result.file, uri)
                }
                val folderSaver = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree(),
                ) { tree ->
                    val result = viewModel.state.value.result
                    if (tree != null && result != null) saveAll(result, tree)
                }
                val pick: () -> Unit = {
                    when (kind) {
                        ToolKind.Photos, ToolKind.ImageTools -> pickPhotos.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                        ToolKind.Scan, ToolKind.IdCard, ToolKind.ScanToWord -> SmartScanner(this).start(
                            pageLimit = kind.maxInputs - viewModel.state.value.inputs.size,
                            onReady = { scanner.launch(IntentSenderRequest.Builder(it).build()) },
                            onUnavailable = withoutScanner,
                        )
                        ToolKind.ShrinkPhoto -> pickPhoto.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                        ToolKind.QrScan -> startQrScanner(
                            activity = this,
                            onCode = { viewModel.foundQr(listOf(it)) },
                            onUnavailable = { viewModel.qr.status.value = QrStatus.NotReady },
                        )
                        else -> (if (kind.joinsFiles) pickMany else pickOne).launch(kind.input.mimes)
                    }
                }
                LaunchedEffect(Unit) {
                    if (savedInstanceState == null) {
                        val given = intent.data
                        when {
                            given == null -> pick()
                            // QR tool ko photo di gayi: seedha usme code padho.
                            kind == ToolKind.QrScan -> viewModel.readQrPhoto(given)
                            else -> viewModel.addInputs(listOf(given))
                        }
                    }
                }
                ToolScreen(
                    viewModel = viewModel,
                    actions = ToolActions(
                        onBack = ::finish,
                        onPick = pick,
                        onSave = { result ->
                            if (result.files.size > 1) {
                                folderSaver.launch(null)
                            } else {
                                saver.launch(result.name to result.mime)
                            }
                        },
                        onShare = ::share,
                        onOpen = ::open,
                        onPickPhoto = {
                            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    ),
                )
            }
        }
    }

    /** Badi file main thread par likhne se app atak jati hai. */
    private fun save(file: File, target: Uri) {
        lifecycleScope.launch { toast(withContext(Dispatchers.IO) { write(file, target) }) }
    }

    /** Kai files ke liye user folder chunta hai. Isme storage permission nahi lagti. */
    private fun saveAll(result: ToolResult, tree: Uri) {
        lifecycleScope.launch { toast(withContext(Dispatchers.IO) { writeAll(result, tree) }) }
    }

    private fun writeAll(result: ToolResult, tree: Uri): Int = try {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        result.files.map { file ->
            val target = DocumentsContract.createDocument(contentResolver, parent, result.mime, file.name)
            if (target == null) R.string.error_file_gone else write(file, target)
        }.firstOrNull { it != R.string.tool_saved } ?: R.string.tool_saved
    } catch (_: IOException) {
        R.string.error_no_space
    } catch (_: SecurityException) {
        R.string.error_file_gone
    } catch (_: IllegalArgumentException) {
        R.string.error_file_gone
    }

    private fun write(file: File, target: Uri): Int = contentResolver.writeTo(target) { file.inputStream() }

    private fun share(result: ToolResult) {
        val uris = result.files.map { FileProvider.getUriForFile(this, authority, it) }
        val send = if (uris.size > 1) {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType(result.mime)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                .also { intent ->
                    // Permission ClipData ke saare URIs par lagti hai, sirf pehle par nahi.
                    val clip = ClipData.newRawUri(null, uris.first())
                    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                    intent.clipData = clip
                }
        } else {
            Intent(Intent.ACTION_SEND).setType(result.mime).putExtra(Intent.EXTRA_STREAM, uris.first())
        }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startSafely(Intent.createChooser(send, null))
    }

    private fun open(result: ToolResult) {
        val uri = FileProvider.getUriForFile(this, authority, result.file)
        startSafely(IntentParser.internalView(this, uri))
    }

    companion object {
        fun intent(context: Context, kind: ToolKind): Intent =
            Intent(context, ToolsActivity::class.java).putExtra(EXTRA_TOOL, kind.name)
    }
}
