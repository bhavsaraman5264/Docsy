package app.kholo.reader.settings

import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.BuildConfig
import app.kholo.reader.R
import app.kholo.reader.core.lock.AppLock
import app.kholo.reader.core.toast
import app.kholo.reader.core.usage.UsageCounter
import app.kholo.reader.ui.components.AppTopBar
import app.kholo.reader.ui.components.CodeOzMark
import app.kholo.reader.ui.theme.Spacing
import kotlinx.coroutines.launch

private val ROW_HEIGHT = 56.dp

@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    usage: UsageCounter,
    lock: AppLock,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val theme by settings.theme.collectAsStateWithLifecycle(initialValue = ThemeMode.Light)
    val sharing by usage.sharing.collectAsStateWithLifecycle(initialValue = true)
    val readInBackground by settings.readAloudBackground.collectAsStateWithLifecycle(initialValue = null)
    val locked by lock.enabled.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = LocalActivity.current
    var language by remember { mutableStateOf(LanguageStore.current(context)) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.action_settings), onBack = onBack) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            DropdownRow(
                title = stringResource(R.string.settings_theme),
                options = ThemeMode.entries,
                selected = theme,
                label = { stringResource(themeLabel(it)) },
                onSelect = { scope.launch { settings.setTheme(it) } },
            )
            DropdownRow(
                title = stringResource(R.string.settings_language),
                options = AppLanguage.entries,
                selected = language,
                label = { stringResource(languageLabel(it)) },
                onSelect = { choice ->
                    language = choice
                    activity?.let { LanguageStore.set(it, choice) }
                },
            )
            SwitchRow(
                title = stringResource(R.string.read_aloud_background),
                detail = stringResource(R.string.read_aloud_background_detail),
                checked = readInBackground == true,
                onChange = { scope.launch { settings.setReadAloudBackground(it) } },
            )
            SwitchRow(
                title = stringResource(R.string.lock_setting),
                detail = stringResource(R.string.lock_setting_detail),
                checked = locked,
                onChange = { on ->
                    // Phone par screen lock na ho to chalu karne par user app se bahar atak jata.
                    if (on && !lock.canLock) context.toast(R.string.lock_needs_screen_lock) else lock.setEnabled(on)
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = stringResource(R.string.feedback_section),
                modifier = Modifier
                    .padding(horizontal = Spacing.screenPadding)
                    .padding(top = Spacing.l),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            LinkRow(R.drawable.ic_lightbulb, R.string.feedback_suggest) { onFeedback("suggest") }
            LinkRow(R.drawable.ic_feedback, R.string.feedback_general) { onFeedback("feedback") }
            LinkRow(R.drawable.ic_bug, R.string.feedback_bug) { onFeedback("other") }
            SwitchRow(
                title = stringResource(R.string.usage_share),
                detail = stringResource(R.string.usage_share_detail),
                checked = sharing,
                onChange = { scope.launch { usage.setSharing(it) } },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AboutMaker()
        }
    }
}

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> R.string.same_as_phone
    ThemeMode.Light -> R.string.theme_light
    ThemeMode.Dark -> R.string.theme_dark
}

private fun languageLabel(language: AppLanguage): Int = when (language) {
    AppLanguage.System -> R.string.same_as_phone
    AppLanguage.English -> R.string.language_english
    AppLanguage.Hindi -> R.string.language_hindi
}

/** Ek line: icon aur naam. Tap par agli screen khulti hai. */
@Composable
private fun LinkRow(@DrawableRes icon: Int, @StringRes title: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Naam, neeche chhota matlab, right me on/off. Poori line tap hoti hai. */
@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = Spacing.screenPadding, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Ek line: left me naam, right me chuni hui value. Tap par wahin chhoti list khulti hai. */
@Composable
private fun <T> DropdownRow(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .clickable(role = Role.DropdownList) { open = true }
            .padding(horizontal = Spacing.screenPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label(selected),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                shape = MaterialTheme.shapes.medium,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                options.forEach { option ->
                    val chosen = option == selected
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label(option),
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            open = false
                            if (!chosen) onSelect(option)
                        },
                    )
                }
            }
        }
    }
}

/** Banane wale ki pehchan: Code-oz ka nishan, naam, college aur app ka version. */
@Composable
private fun AboutMaker() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenPadding, vertical = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        CodeOzMark(ink = MaterialTheme.colorScheme.onSurface)
        Text(
            text = stringResource(R.string.about_made_by),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.about_college),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
