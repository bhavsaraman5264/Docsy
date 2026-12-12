package app.kholo.reader.word

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import app.kholo.reader.R
import app.kholo.reader.docx.PageItem
import app.kholo.reader.docx.Paginator
import app.kholo.reader.docx.ParsedDocument
import app.kholo.reader.ui.theme.Spacing
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Word jaisa "Word count": shabd, akshar, paragraph aur lagbhag pages. Ginti background me, screen nahi atakti. */
@Composable
fun WordCountDialog(document: ParsedDocument, onClose: () -> Unit) {
    val stats = remember(document) { wordStats(document) }
    val pages by produceState<Int?>(null, document) {
        value = withContext(Dispatchers.Default) { Paginator.paginate(document).count(List<PageItem>::isNotEmpty) }
    }
    val number = remember { NumberFormat.getIntegerInstance() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.word_count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CountRow(R.string.word_count_words, number.format(stats.words))
                CountRow(R.string.word_count_characters, number.format(stats.characters))
                CountRow(R.string.word_count_no_spaces, number.format(stats.charactersNoSpaces))
                CountRow(R.string.word_count_paragraphs, number.format(stats.paragraphs))
                CountRow(R.string.word_count_pages, pages?.let(number::format) ?: "…")
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun CountRow(label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}
