package app.kholo.reader.tools

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.R
import app.kholo.reader.core.startSafely
import app.kholo.reader.core.toast
import app.kholo.reader.ui.theme.Spacing
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Inhi links ko "Kholo" milta hai: website, UPI se payment, phone, email, map, SMS. Baaki sirf copy. */
private val OPENABLE = setOf("http", "https", "upi", "tel", "mailto", "geo", "sms", "smsto")
private const val MAX_CODES = 20

internal enum class QrStatus { Idle, NotFound, NotReady }

/** Is screen par scan hue code, naya sabse upar. Ek hi code dobara scan ho to upar aata hai, do baar nahi. */
internal class QrCodes {
    private val _codes = MutableStateFlow<List<String>>(emptyList())
    val codes: StateFlow<List<String>> = _codes.asStateFlow()
    val status = MutableStateFlow(QrStatus.Idle)

    fun add(found: List<String>) {
        val fresh = found.filter { it.isNotBlank() }
        status.value = if (fresh.isEmpty()) QrStatus.NotFound else QrStatus.Idle
        _codes.update { old -> (fresh + old).distinct().take(MAX_CODES) }
    }
}

internal fun isOpenable(text: String): Boolean = text.trim().substringBefore(':', "").lowercase() in OPENABLE

/**
 * Google ka QR scanner: camera Play Services kholta hai, isliye camera ki permission nahi lagti. Na ho (kuch Huawei,
 * custom ROM) to [onUnavailable], aur user photo se QR padh sakta hai.
 */
internal fun startQrScanner(activity: Activity, onCode: (String) -> Unit, onUnavailable: () -> Unit) {
    val playServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity)
    if (playServices != ConnectionResult.SUCCESS) {
        onUnavailable()
        return
    }
    MlKitContext.initializeIfNeeded(activity.applicationContext)
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
        .enableAutoZoom()
        .build()
    // Pehli baar Play Services scanner download karta hai (manifest me maanga hai). Tab tak photo wala rasta.
    GmsBarcodeScanning.getClient(activity, options).startScan()
        .addOnSuccessListener(activity) { code -> code.rawValue?.let(onCode) }
        .addOnFailureListener(activity) { onUnavailable() }
}

/**
 * Photo me jitne QR ya barcode hain, sabka text. Null jab padhne wala abhi phone par nahi (pehli baar download hota
 * hai). Yeh IO thread par chalta hai.
 */
internal fun readCodes(context: Context, uri: Uri): List<String>? {
    MlKitContext.initializeIfNeeded(context.applicationContext)
    val image = InputImage.fromFilePath(context, uri)
    val client = BarcodeScanning.getClient()
    return try {
        Tasks.await(client.process(image)).mapNotNull { it.rawValue }
    } catch (_: ExecutionException) {
        null
    } finally {
        client.close()
    }
}

/** QR tool ki screen: scan ke button, aur neeche har mila code copy, kholne aur bhejne ke saath. */
@Composable
internal fun QrPanel(codes: QrCodes, onScan: () -> Unit, onPhoto: () -> Unit, modifier: Modifier) {
    val found by codes.codes.collectAsStateWithLifecycle()
    val status by codes.status.collectAsStateWithLifecycle()
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = Spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                SideButton(R.string.qr_from_photo, Modifier.weight(1f), onPhoto)
                WideButton(R.string.qr_scan, Modifier.weight(1f), onClick = onScan)
            }
            when (status) {
                QrStatus.NotFound -> OptionNote(R.string.qr_not_found)
                QrStatus.NotReady -> OptionNote(R.string.qr_not_ready)
                QrStatus.Idle -> if (found.isEmpty()) OptionNote(R.string.qr_hint)
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(Spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(found, key = { it }) { QrCard(it) }
        }
    }
}

@Composable
private fun QrCard(text: String) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceBright, MaterialTheme.shapes.medium)
            .padding(Spacing.m),
    ) {
        SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
        Row {
            TextButton(onClick = { copy(context, text) }) { Text(stringResource(R.string.qr_copy)) }
            if (isOpenable(text)) {
                TextButton(onClick = { context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(text.trim()))) }) {
                    Text(stringResource(R.string.action_open))
                }
            }
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType(TEXT_MIME).putExtra(Intent.EXTRA_TEXT, text)
                context.startSafely(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.action_share)) }
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("QR", text))
    // Android 13 se system khud "copied" dikhata hai.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) context.toast(R.string.qr_copied)
}
