package app.kholo.reader.tools

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import app.kholo.reader.R
import app.kholo.reader.ui.components.ChoiceChips

/** Excel, PowerPoint, page size, compare aur photo wale tools. Alag file taaki [ToolOptions] ek nazar me padha jaye. */
@Composable
internal fun MoreToolOptions(viewModel: ToolsViewModel, state: ToolUiState, more: SideAction?) {
    val run = viewModel::run
    when (viewModel.kind) {
        ToolKind.ExcelToPdf -> ToolPanel(R.string.tool_make_pdf, { run(ExcelToPdfRunner) })
        ToolKind.PptToPdf -> ToolPanel(R.string.tool_make_pdf, { run(WordToPdfRunner) })
        ToolKind.PdfToExcel -> ToolPanel(R.string.tool_pdf_to_excel, { run(PdfToExcelRunner) }) {
            OptionNote(R.string.excel_check_note)
        }
        ToolKind.PdfToPpt -> ToolPanel(R.string.tool_pdf_to_ppt, { run(PdfToPptRunner) }) {
            OptionNote(R.string.ppt_pictures_note)
        }
        ToolKind.PageSize -> PageSizeOptions(viewModel)
        ToolKind.Compare -> CompareOptions(viewModel, state, more)
        ToolKind.ImageTools -> ImageToolOptions(viewModel, more)
        ToolKind.Scan -> ScanOptions(viewModel, more)
        else -> Unit
    }
}

@Composable
private fun PageSizeOptions(viewModel: ToolsViewModel) {
    var fit by rememberSaveable { mutableStateOf(PageFit.A4) }
    ToolPanel(R.string.action_save, { viewModel.run(PageSizeRunner(fit)) }) {
        ChoiceChips(PageFit.entries, fit, { stringResource(it.label) }, { fit = it })
        OptionNote(if (fit == PageFit.Trim) R.string.page_fit_trim_note else R.string.page_fit_note)
    }
}

@Composable
private fun CompareOptions(viewModel: ToolsViewModel, state: ToolUiState, more: SideAction?) {
    val labels = CompareLabels(
        removed = stringResource(R.string.compare_removed),
        added = stringResource(R.string.compare_added),
        same = stringResource(R.string.compare_same_line),
        noText = stringResource(R.string.compare_no_text_line),
        pages = stringResource(R.string.compare_pages),
        more = stringResource(R.string.compare_more),
    )
    val ready = state.inputs.size == 2
    ToolPanel(R.string.tool_compare, { viewModel.run(CompareRunner(labels)) }, more, ready) {
        OptionNote(if (ready) R.string.compare_note else R.string.compare_need_two)
    }
}

@Composable
private fun ImageToolOptions(viewModel: ToolsViewModel, more: SideAction?) {
    var format by rememberSaveable { mutableStateOf(ImageFormat.Jpg) }
    var shape by rememberSaveable { mutableStateOf(ImageShape.Original) }
    var size by rememberSaveable { mutableIntStateOf(IMAGE_SIZES.first()) }
    ToolPanel(R.string.action_save, { viewModel.run(ImageToolsRunner(format, shape, size)) }, more) {
        Title(R.string.image_format)
        ChoiceChips(ImageFormat.entries, format, { it.label }, { format = it })
        Title(R.string.image_shape)
        ChoiceChips(ImageShape.entries, shape, { stringResource(it.label) }, { shape = it })
        Title(R.string.image_size)
        ChoiceChips(IMAGE_SIZES, size, { "$it%" }, { size = it })
    }
}

/** Scan me "kitab" switch: khuli kitab ki har photo ke do page. Scanner khud photo leta hai (auto capture). */
@Composable
private fun ScanOptions(viewModel: ToolsViewModel, more: SideAction?) {
    var book by rememberSaveable { mutableStateOf(false) }
    ToolPanel(R.string.tool_make_pdf, { viewModel.run(PhotosRunner("", book)) }, more) {
        Row(
            Modifier.fillMaxWidth().toggleable(book, role = Role.Switch) { book = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.scan_book_mode), Modifier.weight(1f))
            Switch(checked = book, onCheckedChange = null)
        }
        if (book) OptionNote(R.string.scan_book_note)
    }
}

@Composable
private fun Title(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.titleSmall)
