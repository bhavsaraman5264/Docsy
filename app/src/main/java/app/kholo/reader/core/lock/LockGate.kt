package app.kholo.reader.core.lock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.R
import app.kholo.reader.core.AppContainer
import app.kholo.reader.ui.theme.AppTheme
import app.kholo.reader.ui.theme.Spacing

private val LOCK_ICON = 48.dp

/**
 * Lock chalu aur band ho to [content] ke upar parda, aur phone ka fingerprint ya PIN. Content hataya nahi jata, sirf
 * dhaka jata hai: warna file picker ya scanner se der se laute to chuni file kho jati, aur PDF ka padha hua page bhi.
 */
@Composable
fun LockGate(lock: AppLock, content: @Composable () -> Unit) {
    val locked by lock.locked.collectAsStateWithLifecycle()
    val enabled by lock.enabled.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // Recent apps ki chhoti tasveer me bhi document na dikhe.
    LaunchedEffect(enabled) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity?.setRecentsScreenshotEnabled(!enabled)
    }
    Box {
        // Band hone par screen reader bhi neeche ka document na padhe.
        Box(if (locked) Modifier.clearAndSetSemantics {} else Modifier) { content() }
        if (locked) Locked(activity, lock)
    }
}

@Composable
private fun Locked(activity: Activity?, lock: AppLock) {
    val keyguard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) lock.unlock()
    }
    val ask = { askToUnlock(activity, lock, keyguard) }
    LaunchedEffect(Unit) { ask() }
    LockCover(ask)
}

@Composable
private fun LockCover(onUnlock: () -> Unit) {
    Column(
        // Parde ke peeche ka content chhua na ja sake.
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) { detectTapGestures {} },
        verticalArrangement = Arrangement.spacedBy(Spacing.l, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            modifier = Modifier.size(LOCK_ICON),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(stringResource(R.string.lock_locked), style = MaterialTheme.typography.titleMedium)
        Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) }
    }
}

/** Android 10 se fingerprint ya PIN ek hi parde me. Android 9 me phone ki PIN wali screen. */
private fun askToUnlock(activity: Activity?, lock: AppLock, keyguard: ActivityResultLauncher<Intent>) {
    activity ?: return
    // Phone ka screen lock hata diya to app me band na reh jaye.
    if (!lock.canLock) return lock.unlock()
    val title = activity.getString(R.string.lock_title)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val builder = BiometricPrompt.Builder(activity).setTitle(title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        builder.build().authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = lock.unlock()
            },
        )
    } else {
        val keyguardManager = activity.getSystemService(KeyguardManager::class.java)

        @Suppress("DEPRECATION")
        val confirm = keyguardManager?.createConfirmDeviceCredentialIntent(title, null)
        if (confirm != null) keyguard.launch(confirm) else lock.unlock()
    }
}

/** App ka theme aur lock ek saath: har screen (Home, viewer, tool) isi se shuru hoti hai. */
@Composable
fun LockedAppTheme(container: AppContainer, content: @Composable () -> Unit) {
    AppTheme(container.settings) { LockGate(container.appLock, content) }
}
