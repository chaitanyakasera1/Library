package com.cny.library.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cny.library.data.settings.ReaderPreferences
import kotlin.math.roundToInt

/**
 * Reader mode: the book's text reflowed into headings, paragraphs, lists and code at a
 * chosen text size, instead of fixed PDF page images.
 */
@Composable
fun ReflowText(
    content: ReflowContent?,
    /** 0-based PDF page to open at. */
    startPage: Int,
    textSize: Float,
    serif: Boolean,
    /** Reports the 0-based PDF page of the text at the top of the screen. */
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    autoScrollDpPerSecond: Float? = null,
    onAutoScrollFinished: () -> Unit = {},
    onTap: () -> Unit = {},
    /** Lay the text out in pages turned sideways like a book, instead of one long scroll. */
    bookMode: Boolean = false,
) {
    val background = if (bookMode) bookPaperColor() else MaterialTheme.colorScheme.surface
    Box(modifier.fillMaxSize().background(background)) {
        when {
            content == null -> Preparing(null)
            content.failed -> Text(
                "Couldn't read the text of this PDF.",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
            startPage !in content.readyPages && content.totalPages > 0 -> Preparing(content)
            bookMode -> ReflowBook(
                content, startPage, textSize, serif, onPageChanged,
                autoScrollDpPerSecond, onAutoScrollFinished, onTap,
            )
            else -> ReflowList(
                content, startPage, textSize, serif, onPageChanged,
                autoScrollDpPerSecond, onAutoScrollFinished, onTap,
            )
        }
    }
}

@Composable
private fun Preparing(content: ReflowContent?) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(
            if (content == null) "Preparing reader mode…"
            else "Preparing reader mode… ${content.readyPages.size} / ${content.totalPages} pages",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun ReflowList(
    content: ReflowContent,
    startPage: Int,
    textSize: Float,
    serif: Boolean,
    onPageChanged: (Int) -> Unit,
    autoScrollDpPerSecond: Float?,
    onAutoScrollFinished: () -> Unit,
    onTap: () -> Unit,
) {
    val blocks = content.blocks
    val initialIndex = remember {
        blocks.indexOfFirst { it.page >= startPage }.let { if (it < 0) blocks.lastIndex else it }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    val latestBlocks by rememberUpdatedState(blocks)
    val latestOnPage by rememberUpdatedState(onPageChanged)
    LaunchedEffect(listState) {
        snapshotFlow { latestBlocks.getOrNull(listState.firstVisibleItemIndex)?.page }
            .collect { page -> if (page != null) latestOnPage(page) }
    }

    val density = LocalDensity.current
    AutoScrollEffect(
        listState = listState,
        pxPerSecond = autoScrollDpPerSecond?.let { with(density) { it.dp.toPx() } },
        onFinished = onAutoScrollFinished,
    )

    val family = if (serif) FontFamily.Serif else FontFamily.SansSerif
    val styles = remember(textSize, family) { ReflowStyles(textSize, family) }
    val latestOnTap by rememberUpdatedState(onTap)

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 160.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Single taps (pause/resume auto-scroll), seen before the list handles them.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var tap = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (event.changes.size > 1 ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) break
                        if (!change.pressed) {
                            tap = change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                            break
                        }
                    }
                    if (tap) latestOnTap()
                }
            },
    ) {
        items(blocks, key = { it.key }, contentType = { it.kind }) { block ->
            Block(block, styles, Modifier.widthIn(max = 720.dp).fillMaxWidth())
        }
        if (content.readyPages.size < content.totalPages) {
            item(key = "loading") {
                Text(
                    "Loading more pages… ${content.readyPages.size} / ${content.totalPages}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

internal class ReflowStyles(size: Float, family: FontFamily) {
    val paragraph = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        lineHeight = (size * 1.6f).sp,
        hyphens = Hyphens.Auto,
        lineBreak = LineBreak.Paragraph,
    )
    val h1 = TextStyle(fontFamily = family, fontSize = (size * 1.6f).sp, lineHeight = (size * 2f).sp, fontWeight = FontWeight.Bold)
    val h2 = TextStyle(fontFamily = family, fontSize = (size * 1.3f).sp, lineHeight = (size * 1.7f).sp, fontWeight = FontWeight.Bold)
    val h3 = TextStyle(fontFamily = family, fontSize = (size * 1.1f).sp, lineHeight = (size * 1.5f).sp, fontWeight = FontWeight.SemiBold)
    val code = TextStyle(fontFamily = FontFamily.Monospace, fontSize = (size * 0.8f).sp, lineHeight = (size * 1.25f).sp)
}

@Composable
private fun Block(block: TextBlock, styles: ReflowStyles, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurface
    when (block.kind) {
        TextBlock.Kind.Heading1 -> Text(block.text, style = styles.h1, color = color, modifier = modifier.padding(top = 28.dp, bottom = 12.dp))
        TextBlock.Kind.Heading2 -> Text(block.text, style = styles.h2, color = color, modifier = modifier.padding(top = 22.dp, bottom = 8.dp))
        TextBlock.Kind.Heading3 -> Text(block.text, style = styles.h3, color = color, modifier = modifier.padding(top = 16.dp, bottom = 6.dp))
        TextBlock.Kind.Paragraph -> Text(block.text, style = styles.paragraph, color = color, modifier = modifier.padding(vertical = 8.dp))
        TextBlock.Kind.ListItem -> Row(modifier.padding(vertical = 4.dp)) {
            Text("•", style = styles.paragraph, color = color, modifier = Modifier.padding(start = 4.dp, end = 12.dp))
            Text(block.text, style = styles.paragraph, color = color, modifier = Modifier.weight(1f))
        }
        TextBlock.Kind.Code -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(8.dp),
            modifier = modifier.padding(vertical = 8.dp),
        ) {
            Text(
                block.text,
                style = styles.code,
                color = color,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
            )
        }
    }
}

/** Pill with smaller/larger text, the current size, and a serif/sans toggle. */
@Composable
fun TextSettingsControls(
    textSize: Float,
    serif: Boolean,
    onTextSizeChange: (Float) -> Unit,
    onSerifChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        tonalElevation = 2.dp,
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onTextSizeChange(textSize - 1f) }, enabled = textSize > ReaderPreferences.MIN_TEXT_SIZE) {
                Icon(Icons.Filled.TextDecrease, contentDescription = "Smaller text")
            }
            Text(
                "${textSize.roundToInt()}",
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Reset text size") { onTextSizeChange(ReaderPreferences.DEFAULT_TEXT_SIZE) }
                    .padding(vertical = 8.dp),
            )
            IconButton(onClick = { onTextSizeChange(textSize + 1f) }, enabled = textSize < ReaderPreferences.MAX_TEXT_SIZE) {
                Icon(Icons.Filled.TextIncrease, contentDescription = "Larger text")
            }
            VerticalDivider(Modifier.height(24.dp))
            Text(
                if (serif) "Serif" else "Sans",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = if (serif) FontFamily.Serif else FontFamily.SansSerif,
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Switch typeface") { onSerifChange(!serif) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}
