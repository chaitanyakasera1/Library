package com.cny.library.ui.shelf

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cny.library.data.shelf.Book
import com.cny.library.ui.theme.Amber
import com.cny.library.ui.theme.AmberLight
import com.cny.library.ui.theme.Sage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.absoluteValue
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.random.Random

// Bookcase woods
private val FrameLight = Color(0xFF6B4329)
private val FrameDark = Color(0xFF4A2C18)
private val BackLight = Color(0xFF3F2716)
private val BackDark = Color(0xFF2A190D)
private val PlankTopFace = Color(0xFFB58357)
private val PlankFrontLight = Color(0xFF8E5D37)
private val PlankFrontDark = Color(0xFF6A4224)
private val BrassLight = Color(0xFFE6C98A)
private val BrassDark = Color(0xFFB08A45)
private val BrassText = Color(0xFF3A2810)

private val SideFrame = 14.dp
private val InnerPad = 10.dp
private val BookGap = 10.dp
private val Headroom = 22.dp
private val PlankTop = 6.dp
private val PlankFront = 22.dp
private const val COVER_RATIO = 0.68f

/**
 * A traditional wooden bookcase: carved top, side panels, a recessed back wall in every
 * compartment, thick planks with brass name plates, and a plinth at the bottom.
 * Empty shelves fill the rest of the screen so it always reads as a piece of furniture.
 */
@Composable
internal fun Bookcase(
    books: List<Book>,
    coverFile: (Book) -> File,
    onOpen: (Book) -> Unit,
    onLongPress: (Book) -> Unit,
    modifier: Modifier = Modifier,
    /** Extra empty space under the last shelf (e.g. room for a FAB). */
    bottomPadding: Dp = 88.dp,
) {
    BoxWithConstraints(modifier.fillMaxSize().wood(FrameLight, FrameDark, horizontal = false, seed = 7)) {
        val columns = ((maxWidth - SideFrame * 2 - InnerPad * 2) / 104.dp).toInt().coerceAtLeast(3)
        val innerWidth = maxWidth - SideFrame * 2 - InnerPad * 2
        val bookWidth = (innerWidth - BookGap * (columns - 1)) / columns
        val rowHeight = Headroom + bookWidth / COVER_RATIO + PlankTop + PlankFront
        val minRows = ceil(((maxHeight - 40.dp) / rowHeight).toDouble()).toInt().coerceAtLeast(2)
        val rows = remember(books, columns, minRows) {
            val filled = books.chunked(columns)
            filled + List((minRows - filled.size).coerceAtLeast(0)) { emptyList() }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding)) {
            item(key = "crown") { Crown() }
            itemsIndexed(rows, key = { i, row -> row.firstOrNull()?.id ?: "empty-$i" }) { i, row ->
                Compartment(row, columns, i, coverFile, onOpen, onLongPress)
            }
            item(key = "plinth") { Plinth() }
        }
    }
}

/** Carved cornice across the top of the case. */
@Composable
private fun Crown() {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .wood(Color(0xFF7A4E30), FrameDark, horizontal = true, seed = 1)
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color(0xFFA27045))
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .padding(horizontal = 6.dp)
                .wood(FrameDark, Color(0xFF331E10), horizontal = true, seed = 2)
        )
    }
}

/** Kick plate at the bottom of the case. */
@Composable
private fun Plinth() {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = 6.dp)
                .wood(FrameDark, Color(0xFF2E1B0E), horizontal = true, seed = 3)
        )
    }
}

@Composable
private fun Compartment(
    row: List<Book>,
    columns: Int,
    index: Int,
    coverFile: (Book) -> File,
    onOpen: (Book) -> Unit,
    onLongPress: (Book) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = SideFrame)) {
        // Recessed back wall, shaded at the top (under the shelf above) and at the sides.
        Box(
            Modifier
                .fillMaxWidth()
                .wood(BackLight, BackDark, horizontal = true, seed = 100 + index)
                .drawWithCache {
                    val top = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.55f), 0.18f to Color.Transparent,
                        endY = size.height,
                    )
                    val sides = Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.4f), 0.04f to Color.Transparent,
                        0.96f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.4f),
                    )
                    onDrawBehind {
                        drawRect(top)
                        drawRect(sides)
                    }
                }
                .padding(start = InnerPad, end = InnerPad, top = Headroom),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BookGap), verticalAlignment = Alignment.Bottom) {
                for (i in 0 until columns) {
                    Box(Modifier.weight(1f)) {
                        row.getOrNull(i)?.let { book ->
                            BookCover(book, coverFile(book), { onOpen(book) }, { onLongPress(book) })
                        }
                    }
                }
            }
        }
        Plank(row, columns)
    }
}

/** Shelf board: lit top face, grained front edge with a brass plate under every book. */
@Composable
private fun Plank(row: List<Book>, columns: Int) {
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(PlankTop)
                .background(Brush.verticalGradient(listOf(PlankTopFace.copy(alpha = 0.85f), PlankTopFace)))
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(PlankFront)
                .wood(PlankFrontLight, PlankFrontDark, horizontal = true, seed = row.hashCode())
                .drawWithCache {
                    val edge = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.18f), 0.12f to Color.Transparent,
                        0.85f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
                    )
                    onDrawBehind { drawRect(edge) }
                }
                .padding(horizontal = InnerPad),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(BookGap)) {
                for (i in 0 until columns) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        row.getOrNull(i)?.let { NamePlate(it.title) }
                    }
                }
            }
        }
    }
}

/** Small engraved brass label, like on library shelves. */
@Composable
private fun NamePlate(title: String) {
    Box(
        Modifier
            .fillMaxWidth(0.92f)
            .height(14.dp)
            .shadow(1.dp, RoundedCornerShape(2.dp))
            .background(Brush.verticalGradient(listOf(BrassLight, BrassDark)), RoundedCornerShape(2.dp))
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title,
            color = BrassText,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCover(book: Book, cover: File, onClick: () -> Unit, onLongClick: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, cover) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(cover.path)?.asImageBitmap() }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(topStart = 1.dp, topEnd = 4.dp, bottomEnd = 2.dp, bottomStart = 1.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(COVER_RATIO)
            .shadow(8.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(fallbackColor(book.id))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        } ?: ClothCover(book.title)

        // Hardcover hinge: dark spine edge, a groove, then a soft highlight.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.05f to Color.Black.copy(alpha = 0.1f),
                        0.075f to Color.Black.copy(alpha = 0.35f),
                        0.09f to Color.White.copy(alpha = 0.18f),
                        0.16f to Color.Transparent,
                        0.85f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.18f),
                    )
                )
        )
        // Light from above.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 0.3f to Color.Transparent))
        )

        ReadingBadge(book, Modifier.align(Alignment.TopEnd).padding(5.dp))
        if (book.isOpened) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.Black.copy(alpha = 0.35f))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(book.progress.coerceIn(0f, 1f))
                        .background(if (book.isFinished) Sage else AmberLight)
                )
            }
        }
    }
}

/** Cover for books without a thumbnail: cloth colour, gilt frame and a title label. */
@Composable
private fun ClothCover(title: String) {
    Box(Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val gilt = Color(0xFFD9B66F).copy(alpha = 0.8f)
                    onDrawBehind {
                        drawRect(gilt, style = Stroke(width = 1.dp.toPx()))
                        val inset = 3.dp.toPx()
                        drawRect(
                            gilt.copy(alpha = 0.5f),
                            topLeft = Offset(inset, inset),
                            size = size.copy(width = size.width - inset * 2, height = size.height - inset * 2),
                            style = Stroke(width = 0.6.dp.toPx()),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                title,
                color = Color(0xFFF3E2B8),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

@Composable
private fun ReadingBadge(book: Book, modifier: Modifier = Modifier) {
    val (label, background) = when {
        !book.isOpened -> "NEW" to Amber
        book.isFinished -> "Done" to Sage
        else -> "${(book.progress * 100).toInt().coerceIn(0, 99)}%" to Color.Black.copy(alpha = 0.65f)
    }
    Surface(shape = RoundedCornerShape(50), color = background, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            if (book.isFinished) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Wood fill: a gradient plus wavy grain lines. [seed] keeps each board's grain stable
 * and different from its neighbours.
 */
internal fun Modifier.wood(light: Color, dark: Color, horizontal: Boolean, seed: Int): Modifier =
    drawWithCache {
        val rnd = Random(seed)
        val base = if (horizontal) {
            Brush.verticalGradient(listOf(light, dark))
        } else {
            Brush.horizontalGradient(listOf(dark, light, dark))
        }
        val length = if (horizontal) size.width else size.height
        val across = if (horizontal) size.height else size.width
        val lineCount = (across / 3.dp.toPx()).toInt().coerceIn(3, 60)
        val grain = List(lineCount) {
            val pos = rnd.nextFloat() * across
            val amp = 0.5f + rnd.nextFloat() * 2.5f
            val freq = 0.004f + rnd.nextFloat() * 0.012f
            val phase = rnd.nextFloat() * 6.28f
            val path = Path()
            var t = 0f
            val step = 8f
            while (t <= length + step) {
                val off = pos + sin(t * freq + phase) * amp
                if (horizontal) {
                    if (t == 0f) path.moveTo(t, off) else path.lineTo(t, off)
                } else {
                    if (t == 0f) path.moveTo(off, t) else path.lineTo(off, t)
                }
                t += step
            }
            Triple(path, 0.05f + rnd.nextFloat() * 0.12f, 0.6f + rnd.nextFloat() * 1.2f)
        }
        onDrawBehind {
            drawRect(base)
            for ((path, alpha, width) in grain) {
                drawPath(path, Color.Black.copy(alpha = alpha), style = Stroke(width = width))
            }
        }
    }

private val fallbackPalette = listOf(
    Color(0xFF7B2D26), Color(0xFF1F3A5F), Color(0xFF2F5233), Color(0xFF5A3E1B), Color(0xFF4B2E5A), Color(0xFF6B1F3A),
)

private fun fallbackColor(id: String) = fallbackPalette[id.hashCode().absoluteValue % fallbackPalette.size]
