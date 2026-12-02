package com.cny.library.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cny.library.data.settings.PageStyle
import com.cny.library.data.shelf.ReadingPosition
import kotlinx.coroutines.delay

/** Auto-scroll speed at 1×, in dp per second. */
private const val BASE_AUTO_SCROLL_DP_PER_SECOND = 30f

/** How long the full speed panel stays open while scrolling before shrinking to a chip. */
private const val PANEL_AUTO_HIDE_MS = 3000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(viewModel: ReaderViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speed by viewModel.autoScrollSpeed.collectAsStateWithLifecycle()
    val readerMode by viewModel.readerMode.collectAsStateWithLifecycle()
    val reflow by viewModel.reflow.collectAsStateWithLifecycle()
    val textSize by viewModel.textSize.collectAsStateWithLifecycle()
    val serif by viewModel.serif.collectAsStateWithLifecycle()
    val pageStyle by viewModel.pageStyle.collectAsStateWithLifecycle()
    val bookMode = pageStyle == PageStyle.Book
    // 0-based page reader mode opens at (-1 = the book's saved position).
    var reflowStartPage by rememberSaveable { mutableIntStateOf(-1) }
    // Where the PDF view resumes after leaving reader mode (null = the book's saved position).
    var pdfResume by remember { mutableStateOf<ReadingPosition?>(null) }
    var showAutoScroll by rememberSaveable { mutableStateOf(false) }
    var playing by rememberSaveable { mutableStateOf(false) }
    var currentPage by rememberSaveable { mutableIntStateOf(1) }
    // Full speed panel vs compact chip. The panel collapses on its own once scrolling.
    var panelExpanded by rememberSaveable { mutableStateOf(false) }
    var showZoom by rememberSaveable { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoomRequest by remember { mutableStateOf<ZoomRequest?>(null) }
    // Bumped on each tap-to-pause/resume to flash a play/pause badge.
    var tapFeedback by remember { mutableIntStateOf(0) }
    var showTapBadge by remember { mutableStateOf(false) }

    LaunchedEffect(panelExpanded, playing, speed) {
        if (panelExpanded && playing) {
            delay(PANEL_AUTO_HIDE_MS)
            panelExpanded = false
        }
    }
    LaunchedEffect(tapFeedback) {
        if (tapFeedback == 0) return@LaunchedEffect
        showTapBadge = true
        delay(700)
        showTapBadge = false
    }

    // Stop auto-scroll when the screen turns off or the app leaves the foreground,
    // so the page doesn't keep moving while nobody can see it.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { playing = false }

    // Keep the screen awake while the page is moving on its own.
    val view = LocalView.current
    DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    val ready = state as? ReaderUiState.Ready
                    if (ready != null) {
                        FilledTonalIconToggleButton(
                            checked = readerMode,
                            onCheckedChange = { on ->
                                playing = false
                                val page = currentPage - 1
                                if (on) {
                                    reflowStartPage = page
                                } else {
                                    pdfResume = ReadingPosition(page, 0f, pageProgress(page, ready.aspectRatios.size))
                                }
                                viewModel.setReaderMode(on)
                            },
                        ) {
                            Icon(Icons.Filled.ChromeReaderMode, contentDescription = "Reader mode")
                        }
                        FilledTonalIconToggleButton(
                            checked = bookMode,
                            onCheckedChange = { book ->
                                playing = false
                                val page = currentPage - 1
                                // Reopen at the page being read in the other layout.
                                if (readerMode) {
                                    reflowStartPage = page
                                } else {
                                    pdfResume = ReadingPosition(page, 0f, pageProgress(page, ready.aspectRatios.size))
                                    showZoom = false
                                    zoom = 1f
                                }
                                viewModel.setPageStyle(if (book) PageStyle.Book else PageStyle.Scroll)
                            },
                        ) {
                            Icon(Icons.Filled.AutoStories, contentDescription = "Book page turning")
                        }
                        // Zoom isn't available while turning PDF pages like a book.
                        if (readerMode || !bookMode) {
                            FilledTonalIconToggleButton(
                                checked = showZoom,
                                onCheckedChange = { showZoom = it },
                            ) {
                                Icon(
                                    if (readerMode) Icons.Filled.FormatSize else Icons.Filled.ZoomIn,
                                    contentDescription = if (readerMode) "Text size" else "Zoom controls",
                                )
                            }
                        }
                        FilledTonalIconToggleButton(
                            checked = showAutoScroll,
                            onCheckedChange = { open ->
                                showAutoScroll = open
                                playing = open
                                panelExpanded = open
                            },
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = if (bookMode) "Auto page turn" else "Auto-scroll")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val s = state) {
                is ReaderUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is ReaderUiState.Error -> Text(
                    s.message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
                is ReaderUiState.Ready -> Box(Modifier.fillMaxSize()) { if (readerMode) {
                    val startPage = if (reflowStartPage >= 0) reflowStartPage else s.initialPosition.page
                    LaunchedEffect(Unit) { viewModel.startReflow(startPage) }
                    ReflowText(
                        content = reflow,
                        startPage = startPage,
                        textSize = textSize,
                        serif = serif,
                        onPageChanged = { page ->
                            currentPage = page + 1
                            viewModel.onPositionChanged(
                                ReadingPosition(page, 0f, pageProgress(page, s.aspectRatios.size))
                            )
                        },
                        autoScrollDpPerSecond = if (playing) BASE_AUTO_SCROLL_DP_PER_SECOND * speed else null,
                        onAutoScrollFinished = { playing = false },
                        onTap = {
                            if (showAutoScroll) {
                                playing = !playing
                                tapFeedback++
                            }
                        },
                        bookMode = bookMode,
                    )
                } else if (bookMode) {
                    PdfBook(
                        aspectRatios = s.aspectRatios,
                        renderPage = viewModel::renderPage,
                        initialPage = (pdfResume ?: s.initialPosition).page,
                        onPositionChanged = viewModel::onPositionChanged,
                        onPageChanged = { currentPage = it },
                        autoScrollDpPerSecond = if (playing) BASE_AUTO_SCROLL_DP_PER_SECOND * speed else null,
                        onAutoScrollFinished = { playing = false },
                        onTap = {
                            if (showAutoScroll) {
                                playing = !playing
                                tapFeedback++
                            }
                        },
                    )
                } else {
                    PdfPages(
                        aspectRatios = s.aspectRatios,
                        renderPage = viewModel::renderPage,
                        initialPosition = pdfResume ?: s.initialPosition,
                        onPositionChanged = viewModel::onPositionChanged,
                        onPageChanged = { currentPage = it },
                        autoScrollDpPerSecond = if (playing) BASE_AUTO_SCROLL_DP_PER_SECOND * speed else null,
                        onAutoScrollFinished = { playing = false },
                        onTap = {
                            if (showAutoScroll) {
                                playing = !playing
                                tapFeedback++
                            }
                        },
                        zoomRequest = zoomRequest,
                        onZoomChanged = { zoom = it },
                    )
                }

                    AnimatedVisibility(
                        visible = showTapBadge,
                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                        exit = fadeOut() + scaleOut(targetScale = 1.1f),
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.75f),
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ) {
                            Icon(
                                if (playing) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(16.dp)
                                    .size(40.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PageIndicator(currentPage, s.aspectRatios.size)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnimatedVisibility(
                                visible = showZoom && (readerMode || !bookMode),
                                enter = scaleIn() + fadeIn(),
                                exit = scaleOut() + fadeOut(),
                            ) {
                                if (readerMode) {
                                    TextSettingsControls(
                                        textSize = textSize,
                                        serif = serif,
                                        onTextSizeChange = viewModel::setTextSize,
                                        onSerifChange = viewModel::setSerif,
                                    )
                                } else {
                                    ZoomControls(
                                        zoom = zoom,
                                        onZoomOut = { zoomRequest = ZoomRequest(steppedZoom(zoom, up = false)) },
                                        onZoomIn = { zoomRequest = ZoomRequest(steppedZoom(zoom, up = true)) },
                                        onReset = { zoomRequest = ZoomRequest(1f) },
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = showAutoScroll && !panelExpanded,
                                enter = scaleIn() + fadeIn(),
                                exit = scaleOut() + fadeOut(),
                            ) {
                                AutoScrollChip(
                                    playing = playing,
                                    speed = speed,
                                    onPlayPause = { playing = !playing },
                                    onExpand = { panelExpanded = true },
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = showAutoScroll && panelExpanded,
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut(),
                        ) {
                            AutoScrollPanel(
                                playing = playing,
                                speed = speed,
                                onPlayPause = { playing = !playing },
                                onSpeedChange = viewModel::setAutoScrollSpeed,
                                onClose = {
                                    showAutoScroll = false
                                    playing = false
                                    panelExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pageProgress(page: Int, total: Int): Float =
    if (total <= 1) 1f else (page.toFloat() / (total - 1)).coerceIn(0f, 1f)

@Composable
private fun PageIndicator(current: Int, total: Int) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
    ) {
        Text(
            "$current / $total",
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
