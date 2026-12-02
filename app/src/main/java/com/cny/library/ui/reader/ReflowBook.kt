package com.cny.library.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.floor

private val H_MARGIN = 28.dp
private val TOP_MARGIN = 40.dp
/** Room for the page indicator and reader controls that float over the bottom of the page. */
private val BOTTOM_MARGIN = 76.dp
private val MAX_TEXT_WIDTH = 640.dp
private val CODE_INNER = 12.dp

/** Part of a [TextBlock] that lands on one book page (a long paragraph can span pages). */
private class BookSlice(
    val block: TextBlock,
    val start: Int,
    val end: Int,
    val topPx: Int,
    val bottomPx: Int,
    /** Height this slice takes on the page, spacing included. */
    val usedPx: Int,
    /** False for the continuation of a list item, which has no bullet of its own. */
    val showBullet: Boolean,
) {
    val text: String get() = block.text.substring(start, end).trimEnd()
}

private class Anchor(val key: String, val start: Int, val pdfPage: Int)

/** Line geometry of a block laid out at the page's text width. */
private class Measured(val tops: IntArray, val bottoms: IntArray, val starts: IntArray, val ends: IntArray) {
    val lineCount get() = tops.size
}

/**
 * Book-mode styles. Lines are broken greedily and without hyphenation so that a paragraph
 * cut at a page break wraps exactly as it did when the pages were measured.
 */
private class BookStyles(size: Float, family: FontFamily) {
    private val base = ReflowStyles(size, family)
    val paragraph = base.paragraph.copy(
        lineBreak = LineBreak.Simple,
        hyphens = Hyphens.None,
        textAlign = TextAlign.Justify,
    )
    val h1 = base.h1
    val h2 = base.h2
    val h3 = base.h3
    val code = base.code

    fun of(kind: TextBlock.Kind) = when (kind) {
        TextBlock.Kind.Heading1 -> h1
        TextBlock.Kind.Heading2 -> h2
        TextBlock.Kind.Heading3 -> h3
        TextBlock.Kind.Paragraph, TextBlock.Kind.ListItem -> paragraph
        TextBlock.Kind.Code -> code
    }
}

private val TextBlock.Kind.isHeading
    get() = this == TextBlock.Kind.Heading1 || this == TextBlock.Kind.Heading2 || this == TextBlock.Kind.Heading3

/** Space above / below each kind of block; matches the scrolling reader. */
private fun spacing(kind: TextBlock.Kind) = when (kind) {
    TextBlock.Kind.Heading1 -> 28.dp to 12.dp
    TextBlock.Kind.Heading2 -> 22.dp to 8.dp
    TextBlock.Kind.Heading3 -> 16.dp to 6.dp
    TextBlock.Kind.Paragraph -> 8.dp to 8.dp
    TextBlock.Kind.ListItem -> 4.dp to 4.dp
    TextBlock.Kind.Code -> 8.dp to 8.dp
}

/**
 * Reader-mode text laid out into book pages and turned sideways (see [BookPager]).
 * Pages are re-laid-out when the text size, typeface or screen size changes, or as more of
 * the book is extracted, while keeping the reader on the same passage.
 */
@Composable
internal fun ReflowBook(
    content: ReflowContent,
    startPage: Int,
    textSize: Float,
    serif: Boolean,
    onPageChanged: (Int) -> Unit,
    autoScrollDpPerSecond: Float?,
    onAutoScrollFinished: () -> Unit,
    onTap: () -> Unit,
) {
    val family = if (serif) FontFamily.Serif else FontFamily.SansSerif
    val styles = remember(textSize, family) { BookStyles(textSize, family) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val textWidth = minOf(maxWidth - H_MARGIN * 2, MAX_TEXT_WIDTH)
        val textHeight = maxHeight - TOP_MARGIN - BOTTOM_MARGIN
        val widthPx = with(density) { textWidth.roundToPx() }.coerceAtLeast(1)
        val heightPx = with(density) { textHeight.roundToPx() }.coerceAtLeast(1)
        val fontResolver = LocalFontFamilyResolver.current
        val layoutDirection = LocalLayoutDirection.current

        val cache = remember(styles, widthPx) { ConcurrentHashMap<String, Measured>() }
        var pages by remember { mutableStateOf<List<List<BookSlice>>?>(null) }
        LaunchedEffect(content.blocks, styles, widthPx, heightPx) {
            val measurer = TextMeasurer(fontResolver, density, layoutDirection, cacheSize = 0)
            pages = withContext(Dispatchers.Default) {
                paginate(content.blocks, styles, measurer, density, widthPx, heightPx, cache)
            }
        }

        val current = pages
        if (current == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else {
            val loadingMore = content.readyPages.size < content.totalPages
            val state = rememberPagerState(initialPage = remember { pageForPdfPage(current, startPage) }) {
                (pages?.size ?: 0) + if (loadingMore) 1 else 0
            }

            // Keep the reader on the same passage when the pages are laid out again.
            var anchor by remember { mutableStateOf<Anchor?>(null) }
            var applied by remember { mutableStateOf<List<List<BookSlice>>?>(null) }
            LaunchedEffect(current) {
                anchor?.let { a ->
                    val target = pageForAnchor(current, a)
                    if (target != state.currentPage) state.scrollToPage(target)
                }
                applied = current
            }
            LaunchedEffect(state) {
                snapshotFlow { applied?.takeIf { it === pages }?.getOrNull(state.settledPage)?.firstOrNull() }
                    .collect { first ->
                        if (first != null) anchor = Anchor(first.block.key, first.start, first.block.page)
                    }
            }
            val latestOnPage by rememberUpdatedState(onPageChanged)
            LaunchedEffect(state) {
                snapshotFlow { applied?.takeIf { it === pages }?.getOrNull(state.currentPage)?.firstOrNull()?.block?.page }
                    .collect { page -> if (page != null) latestOnPage(page) }
            }

            val textColor = if (bookPaperColor().luminance() > 0.5f) Color(0xFF2B2420) else MaterialTheme.colorScheme.onSurface
            BookPager(
                state = state,
                autoTurnIntervalMs = autoScrollDpPerSecond?.let { (textHeight.value / it * 1000).toLong() },
                onAutoTurnFinished = onAutoScrollFinished,
                onTap = onTap,
            ) { page ->
                val slices = current.getOrNull(page)
                Box(Modifier.fillMaxSize()) {
                    Text(
                        "${page + 1}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = family),
                        color = textColor.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp),
                    )
                    if (slices == null) {
                        Column(
                            Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                "Loading more pages… ${content.readyPages.size} / ${content.totalPages}",
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor,
                            )
                        }
                    } else {
                        Column(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = TOP_MARGIN)
                                .width(textWidth)
                                .height(textHeight)
                                .clipToBounds()
                        ) {
                            slices.forEach { SliceText(it, styles, textColor) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SliceText(slice: BookSlice, styles: BookStyles, color: Color) {
    val density = LocalDensity.current
    val modifier = Modifier
        .fillMaxWidth()
        .padding(
            top = with(density) { slice.topPx.toDp() },
            bottom = with(density) { slice.bottomPx.toDp() },
        )
    val style = styles.of(slice.block.kind)
    when (slice.block.kind) {
        TextBlock.Kind.ListItem -> Row(modifier) {
            Text(
                "•",
                style = styles.paragraph,
                color = if (slice.showBullet) color else Color.Transparent,
                modifier = Modifier.padding(start = 4.dp, end = 12.dp),
            )
            Text(slice.text, style = style, color = color, modifier = Modifier.weight(1f))
        }
        TextBlock.Kind.Code -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(8.dp),
            modifier = modifier,
        ) {
            Text(
                slice.text,
                style = style,
                color = color,
                softWrap = false,
                modifier = Modifier.padding(CODE_INNER),
            )
        }
        else -> Text(slice.text, style = style, color = color, modifier = modifier)
    }
}

/** First book page showing text from 0-based PDF page [pdfPage] or later. */
private fun pageForPdfPage(pages: List<List<BookSlice>>, pdfPage: Int): Int {
    val i = pages.indexOfFirst { page -> page.any { it.block.page >= pdfPage } }
    return if (i >= 0) i else pages.lastIndex.coerceAtLeast(0)
}

private fun pageForAnchor(pages: List<List<BookSlice>>, a: Anchor): Int {
    val i = pages.indexOfFirst { page ->
        page.any { it.block.key == a.key && a.start >= it.start && a.start < maxOf(it.end, it.start + 1) }
    }
    return if (i >= 0) i else pageForPdfPage(pages, a.pdfPage)
}

/**
 * Packs blocks into pages [heightPx] tall. Paragraphs, list items and code split across
 * pages at line boundaries; headings never split and are kept with the text after them,
 * and a paragraph never leaves a single line alone at the bottom of a page.
 */
private suspend fun paginate(
    blocks: List<TextBlock>,
    styles: BookStyles,
    measurer: TextMeasurer,
    density: Density,
    widthPx: Int,
    heightPx: Int,
    cache: MutableMap<String, Measured>,
): List<List<BookSlice>> {
    val pages = ArrayList<List<BookSlice>>()
    var cur = ArrayList<BookSlice>()
    var used = 0
    fun flush() {
        if (cur.isNotEmpty()) pages += cur
        cur = ArrayList()
        used = 0
    }

    val px = { d: androidx.compose.ui.unit.Dp -> with(density) { d.roundToPx() } }
    val bulletPx = measurer.measure("•", styles.paragraph).size.width + px(16.dp)
    val codeInnerPx = px(CODE_INNER)
    // A couple of pixels' slack so rounding at draw time can't push a word onto a new line.
    val slack = 2

    fun measure(block: TextBlock): Measured {
        val code = block.kind == TextBlock.Kind.Code
        val width = when (block.kind) {
            TextBlock.Kind.ListItem -> widthPx - bulletPx
            TextBlock.Kind.Code -> Constraints.Infinity
            else -> widthPx
        }
        val r = measurer.measure(
            block.text,
            styles.of(block.kind),
            softWrap = !code,
            constraints = if (code) Constraints() else Constraints(maxWidth = (width - slack).coerceAtLeast(1)),
        )
        val n = r.lineCount
        return Measured(
            tops = IntArray(n) { floor(r.getLineTop(it)).toInt() },
            bottoms = IntArray(n) { ceil(r.getLineBottom(it)).toInt() },
            starts = IntArray(n) { r.getLineStart(it) },
            ends = IntArray(n) { r.getLineEnd(it) },
        )
    }

    for (block in blocks) {
        currentCoroutineContext().ensureActive()
        if (block.text.isBlank()) continue
        val m = cache.getOrPut("${block.key}|${block.text.length}|${block.text.hashCode()}") { measure(block) }
        val n = m.lineCount
        if (n == 0) continue
        val (padTop, padBottom) = spacing(block.kind).let { px(it.first) to px(it.second) }
        val extra = if (block.kind == TextBlock.Kind.Code) codeInnerPx * 2 else 0
        val heading = block.kind.isHeading

        var line = 0
        while (line < n) {
            val atTop = cur.isEmpty()
            val topPx = if (atTop || line > 0) 0 else padTop
            val avail = heightPx - used - topPx - extra
            var fit = 0
            while (line + fit < n && m.bottoms[line + fit] - m.tops[line] <= avail) fit++
            val rest = n - line

            if (!atTop) {
                val tooLittle = fit == 0 ||
                    (heading && fit < rest) ||
                    (line == 0 && fit == 1 && rest > 1) // lone first line at the page bottom
                if (tooLittle) {
                    // Don't leave a heading stranded at the bottom of the previous page.
                    val carry = cur.lastOrNull()?.takeIf { line == 0 && it.block.kind.isHeading && cur.size > 1 }
                    if (carry != null) cur.removeAt(cur.lastIndex)
                    flush()
                    if (carry != null) {
                        cur += BookSlice(
                            carry.block, carry.start, carry.end, 0, carry.bottomPx,
                            carry.usedPx - carry.topPx, carry.showBullet,
                        )
                        used = carry.usedPx - carry.topPx
                    }
                    continue
                }
            }
            if (fit == 0) fit = 1 // taller than a whole page: show what fits

            val end = line + fit
            val last = end == n
            val bottomPx = if (last) padBottom else 0
            val slice = BookSlice(
                block = block,
                start = m.starts[line],
                end = if (last) block.text.length else m.ends[end - 1],
                topPx = topPx,
                bottomPx = bottomPx,
                usedPx = topPx + (m.bottoms[end - 1] - m.tops[line]) + extra + bottomPx,
                showBullet = line == 0,
            )
            cur += slice
            used += slice.usedPx
            line = end
            if (!last) flush()
        }
    }
    flush()
    return pages
}
