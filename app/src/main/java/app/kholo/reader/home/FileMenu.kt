package app.kholo.reader.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import app.kholo.reader.R
import app.kholo.reader.core.toast
import app.kholo.reader.recents.FileActions
import app.kholo.reader.recents.RecentFile
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing

@Composable
internal fun SortRow(sort: FileSort, onSort: (FileSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(onClick = { open = true }) {
                Text(stringResource(R.string.sort_by, stringResource(sort.label)))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                FileSort.entries.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(stringResource(choice.label)) },
                        onClick = {
                            open = false
                            onSort(choice)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Recent row ka "aur" menu: share, rename, delete, Recent se hatao. Rename aur delete sirf tab dikhte hain jab
 * file ka provider unhe maanta hai (menu khulte hi poochha jata hai).
 */
@Composable
internal fun RecentFileMenu(file: RecentFile, onShare: (RecentFile) -> Unit, viewModel: HomeViewModel) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var can by remember(file.uri) { mutableStateOf<FileActions.Can?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open && can == null) can = viewModel.canChange(file) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(R.string.action_share) {
                open = false
                onShare(file)
            }
            if (can?.rename == true) {
                MenuItem(R.string.action_rename) {
                    open = false
                    renaming = true
                }
            }
            if (can?.delete == true) {
                MenuItem(R.string.action_delete) {
                    open = false
                    deleting = true
                }
            }
            MenuItem(R.string.action_move_folder) {
                open = false
                moving = true
            }
            MenuItem(R.string.action_remove_recent) {
                open = false
                viewModel.remove(file)
            }
        }
    }
    if (renaming) {
        RenameDialog(file.name, onDismiss = { renaming = false }) { typed ->
            renaming = false
            viewModel.rename(file, typed) { ok -> if (!ok) context.toast(R.string.rename_failed) }
        }
    }
    if (moving) {
        FolderDialog(file.folder, viewModel.state.value.folders, onDismiss = { moving = false }) { folder ->
            moving = false
            viewModel.moveToFolder(file, folder)
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_detail, file.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete(file) { ok ->
                        context.toast(if (ok) R.string.delete_done else R.string.delete_failed)
                    }
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun MenuItem(@StringRes label: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick)
}

/** Purane folder chip se chuno ya naya naam likho. "Koi folder nahi" se file folder se bahar. */
@Composable
private fun FolderDialog(current: String, folders: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var typed by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_move_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                val none = stringResource(R.string.folder_none)
                ChoiceChips(listOf("") + folders, typed.trim(), { it.ifEmpty { none } }, { typed = it })
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.folder_new)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onMove(typed) }) { Text(stringResource(R.string.folder_move)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Recent ke upar folder chips: "Sabhi" aur har folder. Koi folder na ho to kuch nahi dikhta. */
@Composable
internal fun FolderChips(folders: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    val all = stringResource(R.string.folder_all)
    ChoiceChips(
        options = listOf<String?>(null) + folders,
        selected = selected,
        label = { it ?: all },
        onSelect = onSelect,
        modifier = Modifier.padding(horizontal = Spacing.screenPadding),
    )
}

@Composable
private fun RenameDialog(name: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var typed by remember { mutableStateOf(name.substringBeforeLast('.')) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_rename)) },
        text = {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        },
        confirmButton = {
            TextButton(onClick = { onRename(typed) }, enabled = typed.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
