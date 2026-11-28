package app.kholo.reader.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.kholo.reader.R
import app.kholo.reader.ui.components.ChoiceChips
import app.kholo.reader.ui.theme.Spacing
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TILE_MIN = 140.dp
private val HANDLE = 14.dp
private val HANDLE_TOUCH = 44.dp
private val EDGE_LINE = 3.dp
private const val TILE_SIDE = 420
private const val WHOLE_PAGE_SIDE = 1600
private const val PAGE_RATIO = 0.75f
private val FIT = ContentScale.Fit
private val FULL_PAGE = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

private enum class EditView(val label: Int) {
    After(R.string.clean_after),
    Before(R.string.clean_before),
    Edges(R.string.clean_edges_mode),
}

/**
 * Saaf karne ke baad har page: ek nazar me sab, aur galat lage to page par tap karke theek karo. PDF tabhi banti
 * hai jab user "PDF banao" dabaye.
 */
@Composable
internal fun CleanReview(viewModel: ToolsViewModel, draft: CleanDraft) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Spacing.screenPadding, vertical = Spacing.s)) {
            Text(stringResource(R.string.clean_review_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.clean_review_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (draft.readerNotReady) {
                Text(
                    text = stringResource(R.string.clean_reader_not_ready),
                    modifier = Modifier.padding(top = Spacing.xs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(TILE_MIN),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(Spacing.screenPadding),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            itemsIndexed(draft.pages, key = { index, page -> "$index-${page.preview.name}" }) { index, page ->
                PageTile(viewModel, page, index) { editing = index }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(Spacing.screenPadding),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            SideButton(R.string.action_cancel, Modifier.weight(1f), viewModel::discardDraft)
            WideButton(R.string.tool_make_pdf, Modifier.weight(1f), onClick = viewModel::saveDraft)
        }
    }
    val open = editing?.let { draft.pages.getOrNull(it) }
    if (open != null) PageEditor(viewModel, open, editing!!) { editing = null }
}

@Composable
private fun PageTile(viewModel: ToolsViewModel, page: DraftPage, index: Int, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        val picture = rememberPicture(viewModel, page, before = page.keepOriginal, side = TILE_SIDE)
        Box(Modifier.fillMaxWidth().aspectRatio(PAGE_RATIO), contentAlignment = Alignment.Center) {
            if (picture != null) {
                Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                CircularProgressIndicator()
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.clean_page, index + 1),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            if (page.keepOriginal) {
                Text(
                    stringResource(R.string.clean_kept),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Saaf page ki review tasveer, ya [before] par asli page. Bina screen roke IO thread par khulti hai. */
@Composable
private fun rememberPicture(viewModel: ToolsViewModel, page: DraftPage, before: Boolean, side: Int): Bitmap? {
    val picture by produceState<Bitmap?>(null, page.preview, before) {
        value = if (before) viewModel.sourcePage(page.source) else decodeSmall(page.preview, side)
    }
    return picture
}

private suspend fun decodeSmall(file: File, side: Int): Bitmap? = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Ek page bade me: saaf ya asli dekho, kone kheencho, ghumao, ya pehle jaisa rakho. */
@Composable
private fun PageEditor(viewModel: ToolsViewModel, page: DraftPage, index: Int, onClose: () -> Unit) {
    var view by rememberSaveable { mutableStateOf(EditView.After) }
    var corners by remember(page) { mutableStateOf(page.cut.corners ?: FULL_PAGE) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().padding(Spacing.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.clean_page, index + 1),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_close))
                    }
                }
                ChoiceChips(EditView.entries, view, { stringResource(it.label) }, onSelect = { view = it })
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val before = view != EditView.After || page.keepOriginal
                    val picture = rememberPicture(viewModel, page, before = before, side = WHOLE_PAGE_SIDE)
                    when {
                        picture == null -> CircularProgressIndicator()
                        view == EditView.Edges -> CornerEditor(picture, corners) { corners = it }
                        else -> Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = FIT)
                    }
                }
                if (view == EditView.Edges) {
                    OptionNote(R.string.clean_edges_help)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        SideButton(R.string.clean_whole_page, Modifier.weight(1f)) { corners = FULL_PAGE }
                        WideButton(R.string.clean_apply, Modifier.weight(1f)) {
                            val whole = corners.contentEquals(FULL_PAGE)
                            viewModel.recut(index, SheetCut(if (whole) null else corners, page.cut.turn))
                            onClose()
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        SideButton(R.string.clean_turn, Modifier.weight(1f)) {
                            viewModel.turnPage(index)
                            onClose()
                        }
                        val keep = page.keepOriginal
                        val keepLabel = if (keep) R.string.clean_use_cleaned else R.string.clean_keep_original
                        SideButton(keepLabel, Modifier.weight(1f)) { viewModel.keepOriginal(index, !keep) }
                    }
                }
            }
        }
    }
}

/**
 * Asli page par chaar kone: ungli se kheench kar kaagaz ke konon par rakho. Kone page ke hisse me (0 se 1) rehte
 * hain, isliye tasveer chhoti-badi ho to bhi sahi.
 */
@Composable
private fun CornerEditor(page: Bitmap, corners: FloatArray, onChange: (FloatArray) -> Unit) {
    val touch = with(LocalDensity.current) { HANDLE_TOUCH.toPx() }
    val color = MaterialTheme.colorScheme.primary
    var active by remember { mutableIntStateOf(-1) }
    // Drag ke beech hamesha sabse naye kone padhne ke liye.
    val latest by rememberUpdatedState(corners)
    Box(Modifier.aspectRatio(page.width.toFloat() / page.height)) {
        Image(page.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        active = (0 until CORNER_POINTS).minByOrNull { k ->
                            val dx = latest[k * 2] * size.width - start.x
                            val dy = latest[k * 2 + 1] * size.height - start.y
                            dx * dx + dy * dy
                        }?.takeIf { k ->
                            val dx = latest[k * 2] * size.width - start.x
                            val dy = latest[k * 2 + 1] * size.height - start.y
                            dx * dx + dy * dy <= touch * touch * 4
                        } ?: -1
                    },
                    onDragEnd = { active = -1 },
                    onDrag = { change, drag ->
                        val k = active
                        if (k >= 0) {
                            change.consume()
                            val moved = latest.copyOf()
                            moved[k * 2] = (moved[k * 2] + drag.x / size.width).coerceIn(0f, 1f)
                            moved[k * 2 + 1] = (moved[k * 2 + 1] + drag.y / size.height).coerceIn(0f, 1f)
                            onChange(moved)
                        }
                    },
                )
            },
        ) {
            val points = (0 until CORNER_POINTS).map {
                Offset(corners[it * 2] * size.width, corners[it * 2 + 1] * size.height)
            }
            val outline = Path().apply {
                moveTo(points[0].x, points[0].y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(outline, color, style = Stroke(EDGE_LINE.toPx()))
            points.forEach {
                drawCircle(Color.White, HANDLE.toPx(), it)
                drawCircle(color, HANDLE.toPx(), it, style = Stroke(EDGE_LINE.toPx()))
            }
        }
    }
}

private const val CORNER_POINTS = 4
