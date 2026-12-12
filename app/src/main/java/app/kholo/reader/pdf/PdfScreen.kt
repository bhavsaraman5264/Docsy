package app.kholo.reader.pdf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.pdf.Highlight
import androidx.pdf.PdfPoint
import androidx.pdf.PdfRect
import app.kholo.reader.R
import app.kholo.reader.core.AppContainer
import app.kholo.reader.speech.ReadAloud
import app.kholo.reader.speech.ReadAloudBar
import app.kholo.reader.speech.ReadAloudState
import app.kholo.reader.speech.rememberListen
import app.kholo.reader.summary.SummaryDialog
import app.kholo.reader.ui.components.AppTopBar
import app.kholo.reader.ui.components.JumpDialog
import app.kholo.reader.ui.components.PageJump
import app.kholo.reader.ui.components.scaledBarHeight
import app.kholo.reader.ui.theme.KholoTheme
import app.kholo.reader.ui.theme.LocalBarColors
import app.kholo.reader.ui.theme.LocalReaderBackground
import app.kholo.reader.ui.theme.ReaderBackgroundDark
import app.kholo.reader.ui.theme.Spacing
import app.kholo.reader.viewer.OpenDocument
import app.kholo.reader.viewer.ReaderActions
import app.kholo.reader.viewer.ReaderMenu

private val TOP_BAR_HEIGHT = 56.dp
private const val HIGHLIGHT_COLOR = 0x80FFEB3B.toInt()
private const val CURRENT_HIGHLIGHT_COLOR = 0x80FF9800.toInt()

@Composable
fun PdfScreen(doc: OpenDocument, container: AppContainer, actions: ReaderActions) {
    val viewModel: PdfViewModel = viewModel(
        factory = viewModelFactory {
            initializer { PdfViewModel(doc.document, doc.uri, doc.reading, container) }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val canSummarize by viewModel.canSummarize.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fullFeatures = remember { PdfCapabilities.current().fullFeatures }
    val host = remember {
        PdfViewHost(context, viewModel::toggleControls).also { layout ->
            layout.setNight(doc.reading.night)
            layout.setPageRotation(doc.reading.rotation)
        }
    }
    val zoom = remember {
        ZoomController(
            view = host.pdfView,
            document = doc.document,
            startPage = doc.reading.page.coerceIn(0, doc.document.pageCount - 1),
            onPage = viewModel::onPageChanged,
            onFit = viewModel::onFitChanged,
            onUserScroll = viewModel::onUserScroll,
        ).also { controller ->
            controller.attach(scope)
            host.pdfView.pdfDocument = doc.document
        }
    }
    val density = LocalDensity.current
    val topBar = scaledBarHeight(TOP_BAR_HEIGHT)
    LaunchedEffect(density, topBar) { host.setTopInset(with(density) { topBar.roundToPx() }) }
    LaunchedEffect(state.night) { host.setNight(state.night) }
    LaunchedEffect(state.rotation) { host.setPageRotation(state.rotation) }
    SearchEffect(state.search, host)
    BackHandler(enabled = state.search != null) { viewModel.closeSearch() }
    val listen = rememberListen(container.readAloud, container.settings, viewModel::startReading)
    FollowReading(container.readAloud, host, state.page)

    val background = if (state.night) ReaderBackgroundDark else LocalReaderBackground.current

    Box(Modifier.fillMaxSize().background(background)) {
        // PDF status bar, navigation bar aur notch ke neeche kabhi nahi jayega.
        AndroidView(
            factory = { host },
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        )
        ReaderControlsTheme(night = state.night) {
            // Controls chhupne par bhi status bar coffee rahe, warna halke icons kho jayenge.
            Spacer(
                Modifier.fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(LocalBarColors.current.container),
            )
            AnimatedVisibility(state.controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                val search = state.search
                if (search != null) {
                    PdfSearchBar(
                        state = search,
                        onQuery = viewModel::search,
                        onStep = viewModel::nextHit,
                        onClose = viewModel::closeSearch,
                    )
                } else {
                    AppTopBar(title = stringResource(R.string.app_name), subtitle = doc.name, onBack = actions.onBack) {
                        IconButton(onClick = listen) {
                            Icon(
                                painterResource(R.drawable.ic_volume_up),
                                contentDescription = stringResource(R.string.read_aloud),
                            )
                        }
                        if (fullFeatures) {
                            IconButton(onClick = viewModel::openSearch) {
                                Icon(
                                    painterResource(R.drawable.ic_search),
                                    contentDescription = stringResource(R.string.action_search),
                                )
                            }
                        }
                        ReaderMenu(
                            actions = actions,
                            extra = listOfNotNull(
                                (R.string.summary to viewModel::summarize).takeIf { canSummarize },
                                R.string.action_rotate to viewModel::rotate,
                                (if (state.night) R.string.action_night_off else R.string.action_night_on) to
                                    viewModel::toggleNight,
                            ),
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = state.pageCount >= MIN_SCROLLER_PAGES &&
                    state.search == null &&
                    (state.controlsVisible || state.scrollerVisible || state.scrubbing),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                PageScroller(
                    page = state.page,
                    pageCount = state.pageCount,
                    topInset = topBar,
                    onDragStart = viewModel::startScrub,
                    onJump = zoom::jumpTo,
                    onDragEnd = { page ->
                        zoom.jumpTo(page)
                        viewModel.endScrub(page)
                        zoom.endJump()
                    },
                    onClick = { viewModel.showPageJump(true) },
                )
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) {
                ReadAloudBar(container.readAloud, Modifier.padding(vertical = Spacing.s))
                AnimatedVisibility(
                    visible = state.controlsVisible || !state.atFit,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    BottomControls(
                        page = state.page,
                        pageCount = state.pageCount,
                        showPage = state.controlsVisible,
                        showFit = !state.atFit,
                        onPageClick = { viewModel.showPageJump(true) },
                        onFit = zoom::fit,
                    )
                }
            }
        }
    }
    if (state.showPageJump) {
        JumpDialog(
            labels = PageJump,
            count = state.pageCount,
            onJump = { page ->
                host.pdfView.scrollToPage(page)
                viewModel.showPageJump(false)
            },
            onDismiss = { viewModel.showPageJump(false) },
        )
    }
    summary?.let { SummaryDialog(it, viewModel::closeSummary) }
}

/** Night me toolbar bhi dark, chahe app ki theme light ho. */
@Composable
private fun ReaderControlsTheme(night: Boolean, content: @Composable () -> Unit) {
    if (night) KholoTheme(darkTheme = true, content = content) else content()
}

@Composable
private fun SearchEffect(search: PdfSearchState?, host: PdfViewHost) {
    val hits = search?.hits.orEmpty()
    val current = search?.current ?: -1
    LaunchedEffect(hits, current) {
        val highlights = hits.flatMapIndexed { index, hit ->
            val color = if (index == current) CURRENT_HIGHLIGHT_COLOR else HIGHLIGHT_COLOR
            hit.bounds.map { Highlight(PdfRect(hit.page, it.left, it.top, it.right, it.bottom), color) }
        }
        host.pdfView.setHighlights(highlights)
    }
    // Sirf current badalne par scroll, naye results aane par padhne ki jagah na hile.
    LaunchedEffect(current) {
        val hit = hits.getOrNull(current) ?: return@LaunchedEffect
        val box = hit.bounds.firstOrNull() ?: return@LaunchedEffect
        host.pdfView.scrollToPosition(PdfPoint(hit.page, box.left, box.top))
    }
}

/** Jo page padha ja raha hai woh screen par rahe. User ka apna scroll tab tak nahi chheda jab tak page na badle. */
@Composable
private fun FollowReading(player: ReadAloud, host: PdfViewHost, shownPage: Int) {
    val reading by player.state.collectAsStateWithLifecycle()
    val page = (reading as? ReadAloudState.Active)?.page
    LaunchedEffect(page) {
        if (page != null && page != shownPage) host.pdfView.scrollToPage(page)
    }
}

@Composable
private fun BottomControls(
    page: Int,
    pageCount: Int,
    showPage: Boolean,
    showFit: Boolean,
    onPageClick: () -> Unit,
    onFit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(Spacing.l),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showPage) {
            Surface(
                onClick = onPageClick,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = Spacing.xs,
            ) {
                Text(
                    text = stringResource(R.string.page_indicator, page + 1, pageCount),
                    modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        } else {
            Box(Modifier)
        }
        if (showFit) {
            Button(onClick = onFit, shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.action_fit)) }
        }
    }
}
