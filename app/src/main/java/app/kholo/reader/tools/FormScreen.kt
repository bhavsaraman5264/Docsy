package app.kholo.reader.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.R
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing

/** Form ke har dabbe ke liye ek jagah: text likhne ka, tick ka, ya chun-ne ka. */
@Composable
internal fun FormFieldList(viewModel: ToolsViewModel, modifier: Modifier) {
    val form = viewModel.form
    val fields by form.fields.collectAsStateWithLifecycle()
    val values by form.values.collectAsStateWithLifecycle()
    val list = fields.orEmpty()
    if (list.isEmpty()) {
        Box(modifier.padding(Spacing.screenPadding)) { if (fields != null) OptionNote(R.string.form_none) }
        return
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(Spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        items(list, key = FormField::name) { field ->
            val value = values[field.name] ?: field.value
            val onChange = { new: String -> form.set(field.name, new) }
            when (field.type) {
                FieldType.Text -> OutlinedTextField(
                    value = value,
                    onValueChange = { onChange(if (field.maxLength > 0) it.take(field.maxLength) else it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(field.label) },
                    singleLine = !field.multiline,
                )
                FieldType.Check -> CheckRow(field.label, value.isNotEmpty()) { onChange(if (it) CHECKED else "") }
                FieldType.Choice -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(field.label, style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(field.options, value, { it }, onChange)
                }
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = Spacing.s))
    }
}

@Composable
internal fun FormOptions(viewModel: ToolsViewModel, onPick: () -> Unit) {
    val fields by viewModel.form.fields.collectAsStateWithLifecycle()
    var flatten by rememberSaveable { mutableStateOf(false) }
    ToolPanel(
        label = R.string.action_save,
        onRun = { viewModel.run(FillFormRunner(viewModel.form.edits(), flatten)) },
        side = SideAction(R.string.action_change, onPick),
        enabled = !fields.isNullOrEmpty(),
    ) {
        if (!fields.isNullOrEmpty()) {
            Row(
                Modifier.fillMaxWidth().toggleable(flatten, role = Role.Switch) { flatten = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.form_flatten), Modifier.weight(1f))
                Switch(checked = flatten, onCheckedChange = null)
            }
        }
    }
}
