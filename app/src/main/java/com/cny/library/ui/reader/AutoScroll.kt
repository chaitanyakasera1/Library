package com.cny.library.ui.reader

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Auto-scroll: a frame-driven scroll of [listState] that pauses while the user drags/flings
 * (or while [isBlocked] is true) and resumes afterwards. Speed changes apply live.
 *
 * @param pxPerSecond speed, or null when auto-scroll is off.
 */
@Composable
internal fun AutoScrollEffect(
    listState: LazyListState,
    pxPerSecond: Float?,
    onFinished: () -> Unit,
    isBlocked: () -> Boolean = { false },
) {
    val latestSpeed by rememberUpdatedState(pxPerSecond)
    val latestOnFinished by rememberUpdatedState(onFinished)
    val latestBlocked by rememberUpdatedState(isBlocked)
    LaunchedEffect(listState, pxPerSecond != null) {
        if (pxPerSecond == null) return@LaunchedEffect
        while (true) {
            snapshotFlow { listState.isScrollInProgress || latestBlocked() }.first { !it }
            if (!listState.canScrollForward) {
                latestOnFinished()
                return@LaunchedEffect
            }
            try {
                listState.scroll(MutatePriority.Default) {
                    var lastFrame = withFrameNanos { it }
                    var pending = 0f
                    while (listState.canScrollForward && !latestBlocked()) {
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
}
