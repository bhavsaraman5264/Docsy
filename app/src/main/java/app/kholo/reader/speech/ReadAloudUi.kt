package app.kholo.reader.speech

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.R
import app.kholo.reader.core.startSafely
import app.kholo.reader.settings.SettingsRepository
import app.kholo.reader.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * "Suno" button ka poora kaam. Pehli baar user se poochta hai ki lock screen par bhi chalana hai ya sirf app khuli
 * ho tab, phir wahi yaad rehta hai (Settings me badal sakte hain). "Sirf app khuli ho tab" me app se bahar jaate hi
 * padhna rukta hai. Lautaya gaya kaam button par lagao.
 */
@Composable
fun rememberListen(player: ReadAloud, settings: SettingsRepository, onStart: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val background by settings.readAloudBackground.collectAsStateWithLifecycle(initialValue = null)
    var asking by remember { mutableStateOf(false) }
    // Jawab kuch bhi ho, padhna chalta hai. Ijazat na ho to bas notification nahi dikhta.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val begin = { inBackground: Boolean ->
        onStart()
        if (inBackground) ReadAloudService.start(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (background != true) player.pause()
    }
    if (asking) {
        ListenChoice(
            onChoose = { inBackground ->
                asking = false
                scope.launch { settings.setReadAloudBackground(inBackground) }
                if (inBackground && needsNotificationPermission(context)) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                begin(inBackground)
            },
            onDismiss = { asking = false },
        )
    }
    return {
        val chosen = background
        if (chosen == null) asking = true else begin(chosen)
    }
}

private fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

/** Do bade, saaf vikalp. Kuch bhi chuno, Settings me baad me badal sakte ho. */
@Composable
private fun ListenChoice(onChoose: (Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.read_aloud_ask)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                ChoiceCard(R.string.read_aloud_app_open, R.string.read_aloud_app_open_detail) { onChoose(false) }
                ChoiceCard(R.string.read_aloud_background, R.string.read_aloud_background_detail) { onChoose(true) }
                Text(
                    text = stringResource(R.string.read_aloud_change_later),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ChoiceCard(title: Int, detail: Int, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Neeche ki chhoti patti: chalao/roko, kaun sa page, raftaar aur band. Galti ho to uska saaf message aur rasta. */
@Composable
fun ReadAloudBar(player: ReadAloud, modifier: Modifier = Modifier) {
    val state by player.state.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val shown = state
    if (shown == ReadAloudState.Idle) return
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.l),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = Spacing.xs,
    ) {
        Row(Modifier.padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            when (shown) {
                is ReadAloudState.Active -> Playing(shown, speed, player)
                is ReadAloudState.Failed -> Problem(shown.problem, player)
                ReadAloudState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun RowScope.Playing(state: ReadAloudState.Active, speed: Float, player: ReadAloud) {
    IconButton(onClick = player::toggle) {
        Icon(
            painterResource(if (state.playing) R.drawable.ic_pause else R.drawable.ic_play),
            stringResource(if (state.playing) R.string.read_aloud_pause else R.string.read_aloud_play),
        )
    }
    Column(Modifier.weight(1f)) {
        Text(
            text = stringResource(
                when {
                    state.loading -> R.string.read_aloud_loading
                    state.playing -> R.string.read_aloud_playing
                    else -> R.string.read_aloud_paused
                },
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = stringResource(R.string.page_indicator, state.page + 1, state.pageCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    TextButton(onClick = player::nextSpeed) { Text(speedLabel(speed)) }
    IconButton(onClick = player::stop) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.read_aloud_stop))
    }
}

@Composable
private fun RowScope.Problem(problem: ReadAloudProblem, player: ReadAloud) {
    val context = LocalContext.current
    Text(
        text = stringResource(
            when (problem) {
                ReadAloudProblem.NoEngine -> R.string.read_aloud_no_engine
                ReadAloudProblem.NoHindiVoice -> R.string.read_aloud_no_hindi
                ReadAloudProblem.NoText -> R.string.read_aloud_no_text
            },
        ),
        modifier = Modifier.weight(1f).padding(start = Spacing.m, top = Spacing.s, bottom = Spacing.s),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (problem != ReadAloudProblem.NoText) {
        TextButton(onClick = { context.startSafely(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }) {
            Text(stringResource(R.string.read_aloud_get_voice))
        }
    }
    IconButton(onClick = player::dismiss) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close))
    }
}

/** 1×, 1.25×, 0.75×. */
private fun speedLabel(speed: Float): String = if (speed % 1f == 0f) "${speed.toInt()}×" else "$speed×"
