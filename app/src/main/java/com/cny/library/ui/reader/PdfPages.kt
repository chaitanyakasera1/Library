package com.cny.library.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import com.cny.library.data.shelf.ReadingPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

internal const val MIN_ZOOM = 1f
internal const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MAX_RENDER_WIDTH_PX = 2800

/**
 * Vertically scrolling list of PDF pages with pinch-to-zoom, two-finger pan,
 * one-finger horizontal pan while zoomed, double-tap to zoom in/out and auto-scroll.
 *
 * Zoom is applied by actually laying pages out larger (not by scaling pixels), and pages
 * are re-rendered at the new resolution once a gesture ends, so text stays sharp.
 */
@Composable
fun PdfPages(
    aspectRatios: FloatArray,
    renderPage: suspend (index: Int, widthPx: Int) -> Bitmap?,
    initialPosition: ReadingPosition,
    onPositionChanged: (ReadingPosition) -> Unit,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Auto-scroll speed in dp per second, or null when auto-scroll is off. */
    autoScrollDpPerSecond: Float? = null,
    onAutoScrollFinished: () -> Unit = {},
    /** Called on a single tap (fires after the double-tap window has passed). */
    onTap: () -> Unit = {},
    /** Zoom to apply from outside (e.g. zoom buttons); a new instance re-applies it. */
    zoomRequest: ZoomRequest? = null,
    /** Current zoom, reported whenever it changes by pinch, double tap or [zoomRequest]. */
    onZoomChanged: (Float) -> Unit = {},
) {
    val density = LocalDensity.current
    val padPx = with(density) { 12.dp.roundToPx() }
    val gapPx = with(density) { 12.dp.roundToPx() }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clipToBounds()
    ) {
        val viewportWidth = constraints.maxWidth
        val pages = remember(aspectRatios, viewportWidth, padPx, gapPx) {
            PageLayout(aspectRatios, viewportWidth, padPx, gapPx)
        }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = initialPosition.page.coerceIn(0, (pages.pageCount - 1).coerceAtLeast(0)),
            initialFirstVisibleItemScrollOffset = if (pages.pageCount == 0) 0 else
                (initialPosition.pageOffset * pages.itemHeight(initialPosition.page, 1f)).roundToInt(),
        )
        val scope = rememberCoroutineScope()
        var scale by remember { mutableFloatStateOf(1f) }
        var settledScale by remember { mutableFloatStateOf(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }

        fun clampX(x: Float, s: Float): Float {
            val overflow = (pages.contentWidth(s) - viewportWidth).coerceAtLeast(0)
            return x.coerceIn(-overflow.toFloat(), 0f)
        }

        /**
         * Changes zoom to [newScale] so that the content under [from] (at the old zoom)
         * ends up under [to]. Handles pinch, pan and double-tap in one place.
         */
        fun transform(newScale: Float, from: Offset, to: Offset) {
            val old = scale
            val new = newScale.coerceIn(MIN_ZOOM, MAX_ZOOM)

            val scrollY = pages.offsetOf(listState.firstVisibleItemIndex, old) +
                listState.firstVisibleItemScrollOffset
            val (index, offsetInItem) = pages.locate(scrollY + from.y, old)
            val fraction = offsetInItem / pages.itemHeight(index, old)
            val targetY = pages.offsetOf(index, new) + fraction * pages.itemHeight(index, new) - to.y
            val (newIndex, newOffset) = pages.locate(targetY.coerceAtLeast(0f), new)
            listState.requestScrollToItem(newIndex, newOffset.roundToInt())

            val contentX = from.x - offsetX
            val newContentX = contentX * pages.contentWidth(new) / pages.contentWidth(old)
            offsetX = clampX(to.x - newContentX, new)
            scale = new
        }

        LaunchedEffect(viewportWidth) { offsetX = clampX(offsetX, scale) }

        // While zoom is changing, auto-scroll pauses. Zooming moves the scroll position
        // itself, and the two fighting over the list is what used to freeze the app.
        var pinching by remember { mutableStateOf(false) }
        var zoomAnimations by remember { mutableIntStateOf(0) }

        suspend fun animateZoom(target: Float, durationMs: Int, anchor: Offset) {
            zoomAnimations++
            try {
                animate(scale, target, animationSpec = tween(durationMs)) { value, _ ->
                    transform(value, from = anchor, to = anchor)
                }
            } finally {
                zoomAnimations--
                settledScale = scale
            }
        }

        val viewportHeight = constraints.maxHeight
        LaunchedEffect(zoomRequest) {
            val request = zoomRequest ?: return@LaunchedEffect
            // Zoom around the screen centre so the page's left and right margins are
            // trimmed evenly.
            val center = Offset(viewportWidth / 2f, viewportHeight / 2f)
            val target = request.scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
            animateZoom(target, durationMs = 150, anchor = center)
        }

        val latestOnZoom by rememberUpdatedState(onZoomChanged)
        LaunchedEffect(Unit) { snapshotFlow { scale }.collect { latestOnZoom(it) } }

        val latestOnTap by rememberUpdatedState(onTap)
        var pendingTap by remember { mutableStateOf<Job?>(null) }
        var lastTapUptime by remember { mutableStateOf(0L) }

        fun doubleTapZoom(tap: Offset) {
            scope.launch {
                val target = if (scale > MIN_ZOOM + 0.05f) MIN_ZOOM else DOUBLE_TAP_ZOOM
                animateZoom(target, durationMs = 250, anchor = tap)
            }
        }

        // Re-render resolution follows zoom in 0.5 steps, only after a gesture settles.
        val renderWidth = remember(pages, settledScale) {
            val quantized = (ceil(settledScale * 2f) / 2f).coerceIn(MIN_ZOOM, MAX_ZOOM)
            min(pages.pageWidth(quantized), MAX_RENDER_WIDTH_PX)
        }

        val latestOnPosition by rememberUpdatedState(onPositionChanged)
        val latestOnPage by rememberUpdatedState(onPageChanged)
        LaunchedEffect(pages) {
            snapshotFlow {
                PositionSnapshot(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    scale,
                    listState.layoutInfo.viewportSize.height,
                )
            }.collect { snap ->
                if (snap.viewportHeight == 0 || pages.pageCount == 0) return@collect
                val scrollY = pages.offsetOf(snap.index, snap.scale) + snap.offset
                val maxScroll = pages.offsetOf(pages.pageCount, snap.scale) - snap.viewportHeight
                val progress = if (maxScroll <= 0f) 1f else (scrollY / maxScroll).coerceIn(0f, 1f)
                latestOnPosition(
                    ReadingPosition(
                        page = snap.index,
                        pageOffset = snap.offset.toFloat() / pages.itemHeight(snap.index, snap.scale),
                        progress = progress,
                    )
                )
            }
        }

        // Auto-scroll: a frame-driven scroll that pauses while the user drags/flings
        // and resumes afterwards. Speed changes apply live without restarting.
        val speedPxPerSecond = autoScrollDpPerSecond?.let { with(density) { it.dp.toPx() } }
        val latestSpeed by rememberUpdatedState(speedPxPerSecond)
        val latestOnFinished by rememberUpdatedState(onAutoScrollFinished)
        LaunchedEffect(speedPxPerSecond != null) {
            if (speedPxPerSecond == null) return@LaunchedEffect
            while (true) {
                snapshotFlow { listState.isScrollInProgress || pinching || zoomAnimations > 0 }
                    .first { !it }
                if (!listState.canScrollForward) {
                    latestOnFinished()
                    return@LaunchedEffect
                }
                try {
                    listState.scroll(MutatePriority.Default) {
                        var lastFrame = withFrameNanos { it }
                        var pending = 0f
                        while (listState.canScrollForward && !pinching && zoomAnimations == 0) {
                            val frame = withFrameNanos { it }
                            pending += (latestSpeed ?: 0f) * (frame - lastFrame) / 1_000_000_000f
                            lastFrame = frame
                            val whole = pending.toInt()
                            if (whole > 0) {
                                scrollBy(whole.toFloat())
                                pending -= whole
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    // Interrupted by the user touching the list or by zoom: stop only if we
                    // were cancelled ourselves.
                    currentCoroutineContext().ensureActive()
                    // Wait a frame before retrying. Retrying straight away spins forever:
                    // whoever interrupted us has not started yet, so scroll() keeps failing
                    // immediately and they never get the main thread to start.
                    withFrameNanos { }
                }
            }
        }

        val currentPage by remember {
            derivedStateOf {
                val info = listState.layoutInfo
                val visible = info.visibleItemsInfo
                if (visible.isEmpty()) {
                    1
                } else {
                    val center = info.viewportEndOffset / 2
                    (visible.firstOrNull { it.offset + it.size > center } ?: visible.last()).index + 1
                }
            }
        }

        LaunchedEffect(Unit) { snapshotFlow { currentPage }.collect { latestOnPage(it) } }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pages) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var multiTouch = false
                        pinching = false // in case a previous gesture was cut off mid-pinch
                        var moved = false
                        var upUptime = down.uptimeMillis
                        do {
                            // Initial pass: we see events before the LazyColumn so two-finger
                            // gestures can be claimed for zoom instead of scrolling.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                multiTouch = true
                                pinching = true
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid != Offset.Unspecified) {
                                    transform(scale * zoom, from = centroid - pan, to = centroid)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (pressed == 1 && !multiTouch && scale > MIN_ZOOM) {
                                // Let the list handle vertical scroll; we add horizontal pan.
                                val change = event.changes.first { it.pressed }
                                val dx = change.position.x - change.previousPosition.x
                                offsetX = clampX(offsetX + dx, scale)
                            }
                            event.changes.firstOrNull { it.id == down.id }?.let { change ->
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                }
                                upUptime = change.uptimeMillis
                            }
                        } while (event.changes.any { it.pressed })
                        if (multiTouch) {
                            pinching = false
                            settledScale = scale
                        } else if (!moved && upUptime - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                            // Taps are detected here (Initial pass) rather than with
                            // detectTapGestures, because a scrolling list swallows the press.
                            val sinceLast = down.uptimeMillis - lastTapUptime
                            if (pendingTap?.isActive == true && sinceLast < viewConfiguration.doubleTapTimeoutMillis) {
                                pendingTap?.cancel()
                                pendingTap = null
                                doubleTapZoom(down.position)
                            } else {
                                lastTapUptime = upUptime
                                pendingTap = scope.launch {
                                    delay(viewConfiguration.doubleTapTimeoutMillis)
                                    latestOnTap()
                                }
                            }
                        }
                    }
                }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.layout { measurable, constraints ->
                    // The list is as wide as the zoomed content and shifted by offsetX.
                    val placeable = measurable.measure(
                        Constraints.fixed(pages.contentWidth(scale), constraints.maxHeight)
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(offsetX.roundToInt(), 0)
                    }
                },
            ) {
                items(count = pages.pageCount, key = { it }) { index ->
                    PdfPage(
                        index = index,
                        pages = pages,
                        scale = { scale },
                        renderWidth = renderWidth,
                        renderPage = renderPage,
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPage(
    index: Int,
    pages: PageLayout,
    scale: () -> Float,
    renderWidth: Int,
    renderPage: suspend (Int, Int) -> Bitmap?,
) {
    // Keep the previous bitmap on screen while a sharper one renders.
    var bitmap by remember(index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, renderWidth) {
        renderPage(index, renderWidth)?.let { bitmap = it }
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }

    Box(
        Modifier
            .layout { measurable, _ ->
                val s = scale()
                val placeable = measurable.measure(
                    Constraints.fixed(pages.pageWidth(s), pages.pageHeight(index, s))
                )
                layout(pages.contentWidth(s), pages.itemHeight(index, s)) {
                    placeable.place(pages.pad, pages.gap / 2)
                }
            }
            .shadow(2.dp)
            .background(Color.White)
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private data class PositionSnapshot(
    val index: Int,
    val offset: Int,
    val scale: Float,
    val viewportHeight: Int,
)

/** Pixel geometry of the page list at a given zoom, shared by layout and gesture math. */
private class PageLayout(
    private val ratios: FloatArray,
    private val viewportWidth: Int,
    val pad: Int,
    val gap: Int,
) {
    val pageCount: Int get() = ratios.size

    fun contentWidth(scale: Float) = (viewportWidth * scale).roundToInt().coerceAtLeast(1)
    fun pageWidth(scale: Float) = (contentWidth(scale) - 2 * pad).coerceAtLeast(1)
    fun pageHeight(index: Int, scale: Float) =
        (pageWidth(scale) * ratios[index]).roundToInt().coerceAtLeast(1)
    fun itemHeight(index: Int, scale: Float) = pageHeight(index, scale) + gap

    fun offsetOf(index: Int, scale: Float): Float {
        var y = 0f
        for (i in 0 until index.coerceAtMost(ratios.size)) y += itemHeight(i, scale)
        return y
    }

    /** Item containing content position [y], and the offset of [y] within that item. */
    fun locate(y: Float, scale: Float): Pair<Int, Float> {
        var top = 0f
        for (i in ratios.indices) {
            val h = itemHeight(i, scale)
            if (y < top + h || i == ratios.lastIndex) return i to (y - top).coerceIn(0f, h.toFloat())
            top += h
        }
        return 0 to 0f
    }
}

/** A one-off request to change zoom. Each instance is applied once, even if [scale] repeats. */
class ZoomRequest(val scale: Float)
