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
                    if (state is ReaderUiState.Ready) {
                        FilledTonalIconToggleButton(
                            checked = showZoom,
                            onCheckedChange = { showZoom = it },
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom controls")
                        }
                        FilledTonalIconToggleButton(
                            checked = showAutoScroll,
                            onCheckedChange = { open ->
                                showAutoScroll = open
                                playing = open
                                panelExpanded = open
                            },
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = "Auto-scroll")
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
                is ReaderUiState.Ready -> {
                    PdfPages(
                        aspectRatios = s.aspectRatios,
                        renderPage = viewModel::renderPage,
                        initialPosition = s.initialPosition,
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
                                visible = showZoom,
                                enter = scaleIn() + fadeIn(),
                                exit = scaleOut() + fadeOut(),
                            ) {
                                ZoomControls(
                                    zoom = zoom,
                                    onZoomOut = { zoomRequest = ZoomRequest(steppedZoom(zoom, up = false)) },
                                    onZoomIn = { zoomRequest = ZoomRequest(steppedZoom(zoom, up = true)) },
                                    onReset = { zoomRequest = ZoomRequest(1f) },
                                )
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
