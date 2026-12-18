package app.kholo.reader.tools

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kholo.reader.R
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing

private val HANDLE = 28.dp
private val SELECTED_BORDER = 2.dp
private const val MAX_TEXT_LINES = 4
private const val INK_BLACK = 0xFF111111
private const val INK_BLUE = 0xFF1A3D9E

/** Text aur sign ki syahi. Neela pen India me sign ke liye aam hai. */
internal enum class Ink(val label: Int, val color: Color) {
    Black(R.string.ink_black, Color(INK_BLACK)),
    Blue(R.string.ink_blue, Color(INK_BLUE)),
}

/**
 * Ek page bada dikhta hai aur uske upar nishaan. Nishaan ungli se khiskta hai, chune hue ka kona kheench kar
 * chhota-bada hota hai. Page ke khaali hisse par tap karne se chunav hat jata hai.
 */
@Composable
internal fun PageEditor(viewModel: ToolsViewModel, state: ToolUiState, modifier: Modifier) {
    val marks = viewModel.marks
    val page by marks.page.collectAsStateWithLifecycle()
    val all by marks.marks.collectAsStateWithLifecycle()
    val selected by marks.selected.collectAsStateWithLifecycle()
    val bitmap by produceState<Bitmap?>(null, page, state.inputs) { value = viewModel.sourcePage(page) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state.pageCount > 1) PageSwitcher(page, state.pageCount, marks::showPage)
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.screenPadding, vertical = Spacing.s),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image == null) {
                CircularProgressIndicator()
                return@BoxWithConstraints
            }
            val shape = image.width.toFloat() / image.height.coerceAtLeast(1)
            SideEffect { marks.pageShape = shape }
            val width = minOf(maxWidth, maxHeight * shape)
            val height = width / shape
            val picture = remember(image) { image.asImageBitmap() }
            Box(Modifier.size(width, height).pointerInput(Unit) { detectTapGestures { marks.select(null) } }) {
                Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                all.filter { it.page == page }.forEach { mark ->
                    key(mark.id) { MarkView(mark, mark.id == selected, width, height, marks) }
                }
            }
        }
    }
}

@Composable
private fun PageSwitcher(page: Int, count: Int, onShow: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShow(page - 1) }, enabled = page > 0) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_previous))
        }
        Text(stringResource(R.string.place_page, page + 1, count), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { onShow(page + 1) }, enabled = page < count - 1) {
            Icon(painterResource(R.drawable.ic_arrow_forward), stringResource(R.string.action_next))
        }
    }
}

@Composable
private fun MarkView(mark: PageMark, selected: Boolean, pageWidth: Dp, pageHeight: Dp, marks: PageMarks) {
    val box = mark.box
    val density = LocalDensity.current
    val widthPx = with(density) { pageWidth.toPx() }
    val heightPx = with(density) { pageHeight.toPx() }
    val border = if (selected) {
        Modifier.border(SELECTED_BORDER, MaterialTheme.colorScheme.primary)
    } else {
        Modifier
    }
    Box(
        Modifier
            .offset(pageWidth * box.x, pageHeight * box.y)
            .size(pageWidth * box.w, pageHeight * box.h)
            .pointerInput(mark.id, widthPx, heightPx) {
                detectDragGestures(onDragStart = { marks.select(mark.id) }) { change, drag ->
                    change.consume()
                    marks.move(mark.id, drag.x / widthPx, drag.y / heightPx)
                }
            }
            .pointerInput(mark.id) { detectTapGestures { marks.select(mark.id) } }
            .then(border),
    ) { MarkLookView(mark.look) }
    if (selected) {
        // Kona kheench kar size. Haath ki ungli ke liye bada gol, nishaan ke kone par.
        Box(
            Modifier
                .offset(pageWidth * (box.x + box.w) - HANDLE / 2, pageHeight * (box.y + box.h) - HANDLE / 2)
                .size(HANDLE)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .border(SELECTED_BORDER, Color.White, CircleShape)
                .pointerInput(mark.id, widthPx, heightPx) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        marks.resize(mark.id, drag.x / widthPx, drag.y / heightPx)
                    }
                },
        )
    }
}

@Composable
private fun MarkLookView(look: MarkLook) {
    when (look) {
        is MarkLook.Picture -> {
            val picture = remember(look.bitmap) { look.bitmap.asImageBitmap() }
            Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
        MarkLook.White -> Box(Modifier.fillMaxSize().background(Color.White).border(1.dp, Color.LightGray))
        MarkLook.Black -> Box(Modifier.fillMaxSize().background(Color.Black))
    }
}

/** Neeche ke button: kya lagana hai, chuna hua hatana, aur Save. Har tool apne kaam ke button dikhata hai. */
@Composable
internal fun MarkOptions(viewModel: ToolsViewModel, onPick: () -> Unit) {
    val marks = viewModel.marks
    val all by marks.marks.collectAsStateWithLifecycle()
    val selected by marks.selected.collectAsStateWithLifecycle()
    val found by marks.found.collectAsStateWithLifecycle()
    var typing by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(viewModel::addPhotoMark) }
    val kind = viewModel.kind
    val suffix = when (kind) {
        ToolKind.Sign -> "signed"
        ToolKind.HideDetails -> "hidden"
        else -> "edited"
    }
    ToolPanel(
        label = R.string.action_save,
        onRun = { viewModel.run(MarksRunner(all, suffix)) },
        side = SideAction(R.string.action_change, onPick),
        enabled = all.isNotEmpty(),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            when (kind) {
                ToolKind.Sign -> AddButton(R.string.place_sign) { signing = true }
                ToolKind.EditPdf -> {
                    AddButton(R.string.place_text) { typing = true }
                    AddButton(R.string.place_photo) { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    AddButton(R.string.place_white) { marks.addCover(MarkLook.White) }
                }
                else -> {
                    AddButton(R.string.place_black) { marks.addCover(MarkLook.Black) }
                    AddButton(R.string.place_find_aadhaar, viewModel::findAadhaar)
                }
            }
            selected?.let { id -> AddButton(R.string.action_remove) { marks.remove(id) } }
        }
        OptionNote(R.string.place_hint)
        if (all.any { it.look == MarkLook.White }) OptionNote(R.string.place_white_note)
        if (kind == ToolKind.HideDetails) {
            when (val count = found) {
                null -> OptionNote(R.string.place_hide_note)
                READER_NOT_READY -> OptionNote(R.string.word_reader_not_ready)
                0 -> OptionNote(R.string.place_not_found)
                else -> OptionNote(stringResource(R.string.place_found, count))
            }
        }
    }
    if (typing) {
        TextMarkDialog(onDismiss = { typing = false }) { text, ink ->
            marks.addPicture(textPicture(text, ink), seeThrough = true, TEXT_LINE_HEIGHT * text.lines().size)
        }
    }
    if (signing) SignatureDialog(viewModel, onDismiss = { signing = false })
}

@Composable
private fun AddButton(label: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text(stringResource(label)) }
}

@Composable
private fun TextMarkDialog(onDismiss: () -> Unit, onAdd: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var ink by remember { mutableStateOf(Ink.Black) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.place_text)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.place_text_label)) },
                    maxLines = MAX_TEXT_LINES,
                )
                ChoiceChips(Ink.entries, ink, { stringResource(it.label) }, { ink = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onAdd(text.trim(), ink.color.toArgb())
                    onDismiss()
                },
                enabled = text.isNotBlank(),
            ) { Text(stringResource(R.string.place_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
