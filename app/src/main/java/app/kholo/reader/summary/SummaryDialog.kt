package app.kholo.reader.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kholo.reader.R
import app.kholo.reader.ui.theme.Spacing

private val SPINNER_SIZE = 24.dp

/** Saar ka dialog: banta hua, bana hua (copy ho sake) ya kyun nahi bana. Band karte hi kaam ruk jata hai. */
@Composable
fun SummaryDialog(state: SummaryState, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.summary)) },
        text = {
            when (state) {
                is SummaryState.Working -> Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(SPINNER_SIZE))
                    Text(
                        stringResource(
                            if (state.downloading) R.string.summary_downloading else R.string.summary_working,
                        ),
                    )
                }
                is SummaryState.Done -> Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    SelectionContainer { Text(state.text) }
                    Text(
                        stringResource(R.string.summary_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is SummaryState.Failed -> Text(stringResource(state.message))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
    )
}
