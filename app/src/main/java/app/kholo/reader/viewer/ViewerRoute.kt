package app.kholo.reader.viewer

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.kholo.reader.core.AppContainer
import app.kholo.reader.core.AppError
import app.kholo.reader.docx.DocxScreen
import app.kholo.reader.open.DocumentType
import app.kholo.reader.pdf.PdfScreen
import app.kholo.reader.table.GridScreen
import app.kholo.reader.text.TextScreen
import app.kholo.reader.ui.theme.LocalReaderBackground
import app.kholo.reader.unlock.UnlockScreen

@Composable
fun ViewerRoute(uri: Uri, container: AppContainer, host: ViewerHost) {
    val viewModel: ViewerViewModel = viewModel(
        factory = viewModelFactory { initializer { ViewerViewModel(uri, container) } },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (val current = state) {
        ViewerUiState.Loading -> Box(
            Modifier.fillMaxSize().background(LocalReaderBackground.current),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }

        is ViewerUiState.NeedsPassword -> UnlockScreen(
            name = current.name,
            failedAttempt = current.failedAttempt,
            detailsFailed = current.detailsFailed,
            onPassword = viewModel::submitPassword,
            onDetails = viewModel::unlockWith,
            onBack = host.onBack,
        )

        is ViewerUiState.Failed -> OpenFailed(host, current.error, current.name, current.canRepair)

        is ViewerUiState.Other -> {
            val actions = host.actionsFor(current.name, REPORT_OPEN) { error ->
                OpenFailed(host, error, current.name)
            }
            when (current.type) {
                DocumentType.Csv, DocumentType.Xlsx, DocumentType.Xls ->
                    GridScreen(
                        uri = current.uri,
                        type = current.type,
                        name = current.name,
                        size = current.size,
                        container = container,
                        actions = actions,
                        content = current.content,
                    )
                DocumentType.Docx, DocumentType.Pptx, DocumentType.Doc, DocumentType.Ppt ->
                    DocxScreen(
                        uri = current.uri,
                        type = current.type,
                        name = current.name,
                        size = current.size,
                        container = container,
                        actions = actions,
                        content = current.content,
                    )
                else -> TextScreen(current.uri, current.name, container, actions)
            }
        }

        is ViewerUiState.Ready -> PdfScreen(
            doc = current.doc,
            container = container,
            actions = host.actionsFor(current.doc.name, REPORT_ZOOM) { error ->
                OpenFailed(host, error, current.doc.name)
            },
        )
    }
}

/** Report me category: PDF me zyada shikayat zoom ki hoti hai, baaki me kholne ki. */
private const val REPORT_OPEN = "open"
private const val REPORT_ZOOM = "zoom"

private fun ViewerHost.actionsFor(name: String?, reportCategory: String, failed: @Composable (AppError) -> Unit) =
    ReaderActions(
        onBack = onBack,
        onSave = { onSave(name) },
        onShare = onShare,
        onOpenElsewhere = onOpenElsewhere,
        onReport = { onReport(reportCategory) },
        failed = failed,
    )

@Composable
private fun OpenFailed(host: ViewerHost, error: AppError, name: String?, canRepair: Boolean = false) = OpenFailedScreen(
    error = error,
    name = name,
    onBack = host.onBack,
    onOpenElsewhere = host.onOpenElsewhere,
    onPickAgain = host.onPickAgain,
    onReport = { host.onReport(REPORT_OPEN) },
    onRepair = host.onRepair.takeIf { canRepair },
)
