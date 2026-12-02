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
        val margin = 14.dp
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
            val ratio = aspectRatios[page]
            // Fit the page inside the sheet, keeping its proportions.
            val w = min(availW, availH / ratio)
            val h = w * ratio
            val renderWidth = min(w.roundToInt(), MAX_BOOK_RENDER_WIDTH_PX).coerceAtLeast(1)
            var bitmap by remember(page) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page, renderWidth) { renderPage(page, renderWidth)?.let { bitmap = it } }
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
