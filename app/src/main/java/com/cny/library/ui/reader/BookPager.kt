package com.cny.library.ui.reader

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** Share of the page width, on each side, where a tap turns the page instead of calling onTap. */
private const val TURN_ZONE = 0.28f
private const val TAP_TURN_MS = 450

/** Warm paper in light theme; the normal surface in dark theme so night reading stays dark. */
@Composable
internal fun bookPaperColor(): Color {
    val surface = MaterialTheme.colorScheme.surface
    return if (surface.luminance() > 0.5f) Color(0xFFFAF4E8) else surface
}

/**
 * One page at a time, turned sideways like a paper book: the page you leave folds over the
 * spine on the left while the next one is revealed underneath, shaded as the page lifts.
 *
 * Swipe to turn, or tap the left / right edge. A tap in the middle calls [onTap].
 *
 * @param autoTurnIntervalMs time on each page before turning on its own, or null when off.
 */
@Composable
internal fun BookPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    autoTurnIntervalMs: Long? = null,
    /** False while the page is zoomed, so one-finger drags pan instead of turning. */
    userScrollEnabled: Boolean = true,
    onAutoTurnFinished: () -> Unit = {},
    onTap: () -> Unit = {},
    pageContent: @Composable (page: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnTap by rememberUpdatedState(onTap)
    val latestInterval by rememberUpdatedState(autoTurnIntervalMs)
    val latestOnFinished by rememberUpdatedState(onAutoTurnFinished)
    val paper = bookPaperColor()
    val dark = paper.luminance() < 0.5f

    // Auto-turn: wait on each page, then turn. Restarts whenever the page changes,
    // so a manual swipe gives the new page its full time.
    LaunchedEffect(state, autoTurnIntervalMs != null) {
        if (autoTurnIntervalMs == null) return@LaunchedEffect
        snapshotFlow { state.settledPage }.collectLatest { page ->
            delay(latestInterval ?: return@collectLatest)
            snapshotFlow { state.isScrollInProgress }.first { !it }
            if (page >= state.pageCount - 1) {
                latestOnFinished()
            } else {
                state.animateScrollToPage(page + 1, animationSpec = tween(TAP_TURN_MS * 2))
            }
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(if (dark) Color.Black else Color(0xFF5D4037))
            .pointerInput(state) {
                detectTapGestures { pos ->
                    val w = size.width
                    when {
                        pos.x < w * TURN_ZONE && state.currentPage > 0 -> scope.launch {
                            state.animateScrollToPage(state.currentPage - 1, animationSpec = tween(TAP_TURN_MS))
                        }
                        pos.x > w * (1 - TURN_ZONE) && state.currentPage < state.pageCount - 1 -> scope.launch {
                            state.animateScrollToPage(state.currentPage + 1, animationSpec = tween(TAP_TURN_MS))
                        }
                        else -> latestOnTap()
                    }
                }
            }
    ) {
        // The pager only drives gestures and state; its pages are empty. The sheets are drawn
        // here in a fixed order so the page being turned is always on top of the one underneath
        // (zIndex inside pager items can't reorder them, and the pager draws later pages last).
        val current = state.currentPage
        for (page in listOf(current + 1, current, current - 1)) {
            if (page !in 0 until state.pageCount) continue
            key(page) {
                BookSheet(
                    page = page,
                    // 0 = this page is open; -1..0 = being turned away to the left (on top);
                    // 0..1 = the next page, lying underneath and being revealed.
                    offset = { (page - state.currentPage) - state.currentPageOffsetFraction },
                    paper = paper,
                    dark = dark,
                    content = pageContent,
                )
            }
        }
        HorizontalPager(
            state = state,
            key = { it },
            userScrollEnabled = userScrollEnabled,
            modifier = Modifier.fillMaxSize(),
        ) { Box(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun BookSheet(
    page: Int,
    offset: () -> Float,
    paper: Color,
    dark: Boolean,
    content: @Composable (page: Int) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val o = offset()
                // Pages not taking part in the current turn stay hidden (but composed, so the
                // next page is already rendered when the turn starts).
                alpha = if (o > -1f && o < 1f) 1f else 0f
                transformOrigin = TransformOrigin(0f, 0.5f)
                rotationY = if (o < 0f) o * 90f else 0f
                cameraDistance = 14f * density
            }
            .background(paper)
            .drawWithContent {
                drawContent()
                // Shadow from the page lifting over this one / shading on the turning page.
                val o = offset()
                val shade = when {
                    o > 0f -> 0.45f * o.coerceAtMost(1f)
                    o < 0f -> 0.3f * o.absoluteValue.coerceAtMost(1f)
                    else -> 0f
                }
                if (shade > 0f) drawRect(Color.Black.copy(alpha = shade))
            }
    ) {
        content(page)
        // Gutter: the page curving into the spine.
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(28.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = if (dark) 0.35f else 0.14f), Color.Transparent)
                    )
                )
        )
        // Fore-edge: a thin hint of the stacked pages on the right.
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(6.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.25f else 0.08f))
                    )
                )
        )
    }
}
