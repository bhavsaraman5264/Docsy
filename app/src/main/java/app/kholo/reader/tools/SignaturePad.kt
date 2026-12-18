package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.createBitmap
import app.kholo.reader.R
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing
import java.io.File
import kotlin.math.ceil

private val PAD_HEIGHT = 200.dp
private val INK_WIDTH = 3.dp
private const val PNG_QUALITY = 100

/**
 * Aakhri bana sign app ki apni jagah par, taaki agli baar dobara na banana pade. App ka backup band hai, isliye
 * yeh phone se bahar nahi jata.
 */
internal class SignatureStore(private val file: File) {
    fun load(): Bitmap? = if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    fun save(bitmap: Bitmap) {
        val part = File(file.path + ".part")
        part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        if (!part.renameTo(file)) part.delete()
    }
}

/** Pichla sign ho to wahi dikhta hai, warna seedhe banane ka pad. */
@Composable
internal fun SignatureDialog(viewModel: ToolsViewModel, onDismiss: () -> Unit) {
    val saved by produceState<Bitmap?>(null) { value = viewModel.savedSignature() }
    var drawNew by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(Spacing.screenPadding), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(stringResource(R.string.sign_title), style = MaterialTheme.typography.titleLarge)
                val old = saved
                if (old != null && !drawNew) {
                    SavedSignature(old, onDrawNew = { drawNew = true }, onCancel = onDismiss) {
                        viewModel.useSignature(old, save = false)
                        onDismiss()
                    }
                } else {
                    SignaturePad(onCancel = onDismiss) {
                        viewModel.useSignature(it, save = true)
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSignature(bitmap: Bitmap, onDrawNew: () -> Unit, onCancel: () -> Unit, onUse: () -> Unit) {
    val picture = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        picture,
        null,
        Modifier.fillMaxWidth().height(PAD_HEIGHT).background(Color.White, MaterialTheme.shapes.medium),
        contentScale = ContentScale.Fit,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        TextButton(onClick = onDrawNew) { Text(stringResource(R.string.sign_new)) }
        Button(onClick = onUse) { Text(stringResource(R.string.sign_use)) }
    }
}

@Composable
private fun SignaturePad(onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf(emptyList<Offset>()) }
    var ink by remember { mutableStateOf(Ink.Blue) }
    val width = with(LocalDensity.current) { INK_WIDTH.toPx() }
    val shape = MaterialTheme.shapes.medium
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(PAD_HEIGHT)
            .background(Color.White, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { current = listOf(it) },
                    onDragEnd = {
                        strokes += current
                        current = emptyList()
                    },
                    onDragCancel = { current = emptyList() },
                ) { change, _ ->
                    change.consume()
                    current = current + change.position
                }
            },
    ) {
        val style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        (strokes + listOf(current)).forEach { drawPath(it.toPath(), ink.color, style = style) }
    }
    ChoiceChips(Ink.entries, ink, { stringResource(it.label) }, { ink = it })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End)) {
        TextButton(onClick = strokes::clear) { Text(stringResource(R.string.sign_clear)) }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        Button(
            onClick = { onDone(signatureBitmap(strokes, ink.color.toArgb(), width)) },
            enabled = strokes.isNotEmpty(),
        ) { Text(stringResource(R.string.sign_use)) }
    }
}

private fun List<Offset>.toPath() = Path().apply {
    firstOrNull()?.let { moveTo(it.x, it.y) }
    drop(1).forEach { lineTo(it.x, it.y) }
}

/** Sirf sign jitni tasveer, khaali kinare kate hue aur peechhe paardarshi, taaki page ka text dikhe. */
private fun signatureBitmap(strokes: List<List<Offset>>, color: Int, width: Float): Bitmap {
    val points = strokes.flatten()
    val left = points.minOf { it.x } - width
    val top = points.minOf { it.y } - width
    val bitmapWidth = ceil(points.maxOf { it.x } + width - left).toInt().coerceAtLeast(1)
    val bitmapHeight = ceil(points.maxOf { it.y } + width - top).toInt().coerceAtLeast(1)
    val bitmap = createBitmap(bitmapWidth, bitmapHeight)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val canvas = android.graphics.Canvas(bitmap)
    strokes.forEach { stroke ->
        val path = android.graphics.Path()
        stroke.forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.x - left, point.y - top) else path.lineTo(point.x - left, point.y - top)
        }
        canvas.drawPath(path, paint)
    }
    return bitmap
}
