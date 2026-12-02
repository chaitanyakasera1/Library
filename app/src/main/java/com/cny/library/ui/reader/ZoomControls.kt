package com.cny.library.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Zoom step for the +/- buttons (10%), fine enough to trim page margins precisely. */
private const val ZOOM_STEP = 0.1f

/** Next zoom level up/down, snapped to the [ZOOM_STEP] grid. */
fun steppedZoom(current: Float, up: Boolean): Float {
    val steps = (current / ZOOM_STEP).roundToInt() + if (up) 1 else -1
    return (steps * ZOOM_STEP).coerceIn(MIN_ZOOM, MAX_ZOOM)
}

/**
 * Pill with zoom out / percentage / zoom in. Tapping the percentage resets to 100%.
 */
@Composable
fun ZoomControls(
    zoom: Float,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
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
            IconButton(onClick = onZoomOut, enabled = zoom > MIN_ZOOM + 0.01f) {
                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
            }
            Text(
                "${(zoom * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Reset zoom", onClick = onReset)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
            IconButton(onClick = onZoomIn, enabled = zoom < MAX_ZOOM - 0.01f) {
                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
            }
        }
    }
}
