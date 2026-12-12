package app.kholo.reader.tools

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.kholo.reader.R

/** Ek paragraph se lamba dhoondhna Word me waise bhi nahi hota. */
private const val MAX_FIND_CHARS = 200

/** Word ke tools ke option. Kaam [WordRunners] me hai, yahan sirf screen. */
@Composable
internal fun WordToolOptions(viewModel: ToolsViewModel, state: ToolUiState, more: SideAction?) {
    val run = viewModel::run
    when (viewModel.kind) {
        ToolKind.ScanToWord -> ToolPanel(R.string.tool_make_word, { run(ScanToWordRunner) }, more) {
            OptionNote(R.string.scan_word_note)
        }
        ToolKind.CompressWord -> ToolPanel(R.string.tool_compress_word, { run(CompressWordRunner) }) {
            OptionNote(R.string.compress_word_note)
        }
        ToolKind.MergeWord -> ToolPanel(
            R.string.tool_merge_word,
            { run(MergeWordRunner) },
            more,
            enabled = state.inputs.size >= 2,
        ) {
            OptionNote(if (state.inputs.size < 2) R.string.merge_word_need_two else R.string.merge_word_note)
        }
        ToolKind.WordToImages -> ToolPanel(R.string.tool_word_to_jpg, { run(WordToImagesRunner) })
        ToolKind.ReplaceWord -> ReplaceOptions(viewModel)
        ToolKind.CleanWord -> ToolPanel(R.string.tool_clean_word, { run(CleanWordRunner) }) {
            OptionNote(R.string.clean_word_note)
        }
        else -> Unit
    }
}

@Composable
private fun ReplaceOptions(viewModel: ToolsViewModel) {
    var find by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf("") }
    val start = { viewModel.run(ReplaceWordRunner(find, replace)) }
    ToolPanel(R.string.tool_replace_word, start, enabled = find.isNotEmpty()) {
        OutlinedTextField(
            value = find,
            onValueChange = { find = it.take(MAX_FIND_CHARS) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.replace_find)) },
            singleLine = true,
        )
        OutlinedTextField(
            value = replace,
            onValueChange = { replace = it.take(MAX_FIND_CHARS) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.replace_with)) },
            singleLine = true,
        )
        OptionNote(R.string.replace_note)
    }
}
