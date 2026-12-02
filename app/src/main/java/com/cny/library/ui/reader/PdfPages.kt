package com.cny.library.ui.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MAX_RENDER_WIDTH_PX = 2800

/**
 * Vertically scrolling list of PDF pages with pinch-to-zoom, two-finger pan,
 * one-finger horizontal pan while zoomed, and double-tap to zoom in/out.
 *
 * Zoom is applied by actually laying pages out larger (not by scaling pixels), and pages
 * are re-rendered at the new resolution once a gesture ends, so text stays sharp.
 */
@Composable
fun PdfPages(
    aspectRatios: FloatArray,
    renderPage: suspend (index: Int, widthPx: Int) -> Bitmap?,
    modifier: Modifier = Modifier,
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
        val listState = rememberLazyListState()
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

        // Re-render resolution follows zoom in 0.5 steps, only after a gesture settles.
        val renderWidth = remember(pages, settledScale) {
            val quantized = (ceil(settledScale * 2f) / 2f).coerceIn(MIN_ZOOM, MAX_ZOOM)
            min(pages.pageWidth(quantized), MAX_RENDER_WIDTH_PX)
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

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pages) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var multiTouch = false
                        do {
                            // Initial pass: we see events before the LazyColumn so two-finger
                            // gestures can be claimed for zoom instead of scrolling.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                multiTouch = true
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
                        } while (event.changes.any { it.pressed })
                        if (multiTouch) settledScale = scale
                    }
                }
                .pointerInput(pages) {
                    detectTapGestures(onDoubleTap = { tap ->
                        scope.launch {
                            val target = if (scale > MIN_ZOOM + 0.05f) MIN_ZOOM else DOUBLE_TAP_ZOOM
                            animate(scale, target, animationSpec = tween(250)) { value, _ ->
                                transform(value, from = tap, to = tap)
                            }
                            settledScale = scale
                        }
                    })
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

            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    "$currentPage / ${pages.pageCount}",
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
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
