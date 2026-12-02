package com.cny.library.ui.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.cny.library.data.shelf.ReadingPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_BOOK_RENDER_WIDTH_PX = 2000

/** PDF pages shown one at a time with book-style page turns (see [BookPager]). */
@Composable
fun PdfBook(
    aspectRatios: FloatArray,
    renderPage: suspend (index: Int, widthPx: Int) -> Bitmap?,
    initialPage: Int,
    onPositionChanged: (ReadingPosition) -> Unit,
    /** 1-based page number of the open page. */
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    autoScrollDpPerSecond: Float? = null,
    onAutoScrollFinished: () -> Unit = {},
    onTap: () -> Unit = {},
) {
    val count = aspectRatios.size
    val state = rememberPagerState(initialPage = initialPage.coerceIn(0, (count - 1).coerceAtLeast(0))) { count }

    val latestOnPosition by rememberUpdatedState(onPositionChanged)
    val latestOnPage by rememberUpdatedState(onPageChanged)
    LaunchedEffect(state) {
        snapshotFlow { state.currentPage }.collect { latestOnPage(it + 1) }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.collect { page ->
            val progress = if (count <= 1) 1f else page.toFloat() / (count - 1)
            latestOnPosition(ReadingPosition(page, 0f, progress))
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // Leave room at the bottom for the page indicator and reader controls.
        val margin = 8.dp
        val bottomReserve = 44.dp
        val availW = with(density) { (maxWidth - margin * 2).toPx() }
        val availH = with(density) { (maxHeight - margin - bottomReserve).toPx() }
        // Auto-scroll speed is in dp/s; in book mode it becomes "time to read one screen".
        val pageSeconds = maxHeight.value / (autoScrollDpPerSecond ?: 1f)

        BookPager(
            state = state,
            autoTurnIntervalMs = autoScrollDpPerSecond?.let { (pageSeconds * 1000).toLong() },
            onAutoTurnFinished = onAutoScrollFinished,
            onTap = onTap,
        ) { page ->
            var crop by remember(page) { mutableStateOf<ContentBounds?>(null) }
            var bitmap by remember(page) { mutableStateOf<Bitmap?>(null) }
            // Fit the trimmed page inside the sheet, keeping its proportions.
            val c = crop ?: ContentBounds.FULL
            val ratio = aspectRatios[page] * c.height / c.width
            val w = min(availW, availH / ratio)
            val h = w * ratio
            // Render the whole page wide enough that the trimmed part fills w at full sharpness.
            val renderWidth = min((w / c.width).roundToInt(), MAX_BOOK_RENDER_WIDTH_PX).coerceAtLeast(1)
            LaunchedEffect(page) {
                // First pass at screen width just to find where the content is.
                val probe = renderPage(page, availW.roundToInt().coerceAtLeast(1)) ?: return@LaunchedEffect
                crop = withContext(Dispatchers.Default) { findContentBounds(probe) }
            }
            LaunchedEffect(page, renderWidth, crop) {
                val bounds = crop ?: return@LaunchedEffect
                val full = renderPage(page, renderWidth) ?: return@LaunchedEffect
                bitmap = withContext(Dispatchers.Default) { bounds.cropOf(full) }
            }
            val image = remember(bitmap) { bitmap?.asImageBitmap() }

            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = margin, end = margin, top = margin, bottom = bottomReserve),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                        .shadow(1.dp)
                        .background(Color.White)
                ) {
                    image?.let {
                        Image(
                            bitmap = it,
                            contentDescription = "Page ${page + 1}",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/** Part of a page holding content, as fractions of its width and height. */
private data class ContentBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    /** This region cut out of [page] (the page bitmap itself when nothing is trimmed). */
    fun cropOf(page: Bitmap): Bitmap {
        if (this == FULL) return page
        val x = (left * page.width).roundToInt().coerceIn(0, page.width - 1)
        val y = (top * page.height).roundToInt().coerceIn(0, page.height - 1)
        val cw = (width * page.width).roundToInt().coerceIn(1, page.width - x)
        val ch = (height * page.height).roundToInt().coerceIn(1, page.height - y)
        return Bitmap.createBitmap(page, x, y, cw, ch)
    }

    companion object {
        val FULL = ContentBounds(0f, 0f, 1f, 1f)
    }
}

/** Colour distance from the page background above which a pixel counts as content. */
private const val CONTENT_THRESHOLD = 40
/** Space kept around the content, as a share of the page width. */
private const val CONTENT_PADDING = 0.025f

/**
 * Finds the box around everything that isn't page background (judged from the corner pixel),
 * so blank margins can be trimmed and the text shown larger. Blank pages stay whole.
 */
private fun findContentBounds(page: Bitmap): ContentBounds {
    val w = page.width
    val h = page.height
    if (w < 8 || h < 8) return ContentBounds.FULL
    val pixels = IntArray(w * h)
    page.getPixels(pixels, 0, w, 0, 0, w, h)
    val bg = pixels[0]
    val bgR = (bg shr 16) and 0xFF
    val bgG = (bg shr 8) and 0xFF
    val bgB = bg and 0xFF
    var minX = w
    var minY = h
    var maxX = -1
    var maxY = -1
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            val p = pixels[row + x]
            val d = kotlin.math.abs(((p shr 16) and 0xFF) - bgR) +
                kotlin.math.abs(((p shr 8) and 0xFF) - bgG) +
                kotlin.math.abs((p and 0xFF) - bgB)
            if (d > CONTENT_THRESHOLD) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
    }
    if (maxX < 0) return ContentBounds.FULL
    val padX = CONTENT_PADDING
    val padY = CONTENT_PADDING * w / h
    val bounds = ContentBounds(
        left = max(0f, minX.toFloat() / w - padX),
        top = max(0f, minY.toFloat() / h - padY),
        right = min(1f, (maxX + 1).toFloat() / w + padX),
        bottom = min(1f, (maxY + 1).toFloat() / h + padY),
    )
    // Tiny content (a lone page number, a speck) would blow up absurdly; keep the page whole.
    return if (bounds.width < 0.3f || bounds.height < 0.2f) ContentBounds.FULL else bounds
}
