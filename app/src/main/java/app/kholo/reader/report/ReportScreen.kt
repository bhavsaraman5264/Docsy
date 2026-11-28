package app.kholo.reader.report

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kholo.reader.R
import app.kholo.reader.core.AppContainer
import app.kholo.reader.ui.components.AppTopBar
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a bug happened. "suggest" and "feedback" open the screen on those kinds instead. */
private val AREAS = listOf("zoom", "open", "slow", "crash", "other")
private const val NOTE_LINES = 3

/**
 * One screen for ideas, feedback and bugs. The user sees every word, presses Send, and the report goes straight to
 * the Docvue server, which mails it to support. No email app opens and the user never types an email address.
 */
@Composable
fun ReportScreen(container: AppContainer, category: String, onBack: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(kindOf(category)) }
    var area by rememberSaveable { mutableStateOf(category.takeIf { it in AREAS } ?: "other") }
    var note by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val sender = container.reportSender
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val crash by produceState<String?>(null) {
        value = withContext(container.dispatchers.io) { container.crashRecorder.pending() }
    }
    val bug = kind == FeedbackKind.Bug
    val report = remember(kind, area, note, crash) {
        container.bugReports.build(kind, area, note, crash.takeIf { bug })
    }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.feedback_title), onBack = onBack) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(Spacing.screenPadding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            ChoiceChips(
                options = FeedbackKind.entries,
                selected = kind,
                label = { stringResource(kindLabel(it)) },
                onSelect = { kind = it },
            )
            if (bug) {
                ChoiceChips(
                    options = AREAS,
                    selected = area,
                    label = { stringResource(labelFor(it)) },
                    onSelect = { area = it },
                )
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(noteLabel(kind))) },
                minLines = NOTE_LINES,
            )
            Button(
                onClick = {
                    sending = true
                    scope.launch {
                        val outcome = withContext(container.dispatchers.io) { sender.send(kind, report) }
                        sending = false
                        Toast.makeText(context, doneMessage(outcome), Toast.LENGTH_LONG).show()
                        // Nahi gayi to screen khuli rahe aur crash bhi bacha rahe, taaki user thodi der baad phir bheje.
                        if (outcome != SendOutcome.Failed) {
                            if (bug) container.crashRecorder.clear()
                            onBack()
                        }
                    }
                },
                // A bug report says enough on its own; an idea or feedback needs the user's words.
                enabled = (bug || note.isNotBlank()) && !sending,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            ) { Text(stringResource(if (sending) R.string.report_sending else R.string.feedback_send)) }
            Text(
                text = stringResource(R.string.feedback_hint_direct),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stringResource(R.string.report_preview), style = MaterialTheme.typography.titleSmall)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(report, modifier = Modifier.padding(Spacing.m), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun doneMessage(outcome: SendOutcome): Int = when (outcome) {
    SendOutcome.Sent -> R.string.report_sent
    SendOutcome.Saved -> R.string.report_saved
    SendOutcome.Failed -> R.string.report_failed
}

private fun kindOf(category: String): FeedbackKind = when (category) {
    "suggest" -> FeedbackKind.Suggestion
    "feedback" -> FeedbackKind.Feedback
    else -> FeedbackKind.Bug
}

private fun kindLabel(kind: FeedbackKind): Int = when (kind) {
    FeedbackKind.Suggestion -> R.string.feedback_kind_suggest
    FeedbackKind.Feedback -> R.string.feedback_kind_general
    FeedbackKind.Bug -> R.string.feedback_kind_bug
}

private fun noteLabel(kind: FeedbackKind): Int = when (kind) {
    FeedbackKind.Suggestion -> R.string.feedback_note_suggest
    FeedbackKind.Feedback -> R.string.feedback_note_general
    FeedbackKind.Bug -> R.string.report_note
}

private fun labelFor(category: String): Int = when (category) {
    "zoom" -> R.string.report_zoom
    "open" -> R.string.report_open
    "slow" -> R.string.report_slow
    "crash" -> R.string.report_crash
    else -> R.string.report_other
}
