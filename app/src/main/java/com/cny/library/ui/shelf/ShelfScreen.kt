package com.cny.library.ui.shelf

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth as fillWidth
import androidx.compose.ui.text.font.FontWeight
import com.cny.library.ui.menu.AppDrawer
import com.cny.library.ui.menu.LibraryStats
import com.cny.library.ui.menu.MenuItem
import com.cny.library.ui.theme.AmberLight
import com.cny.library.ui.theme.Sage
import com.cny.library.ui.theme.Amber
import kotlinx.coroutines.launch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cny.library.data.shelf.Book
import com.cny.library.ui.theme.PlankBottom
import com.cny.library.ui.theme.PlankTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.absoluteValue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    onOpenBook: (Book) -> Unit,
    onLoggedOut: () -> Unit,
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingRemoval by remember { mutableStateOf<Book?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val allBooks = books.orEmpty()
    val stats = remember(allBooks) {
        LibraryStats(
            total = allBooks.size,
            reading = allBooks.count { it.isOpened && !it.isFinished },
            finished = allBooks.count { it.isFinished },
        )
    }
    val continueBook = remember(allBooks) {
        allBooks.filter { it.isOpened && !it.isFinished }.maxByOrNull { it.lastOpenedAt }
    }

    val onMenuItemClick: (MenuItem) -> Unit = { item ->
        scope.launch { drawerState.close() }
        when (item) {
            MenuItem.Shelf -> Unit
            MenuItem.ContinueReading ->
                if (continueBook != null) onOpenBook(continueBook)
                else scope.launch { snackbarHostState.showSnackbar("Open a book to start reading") }
            MenuItem.About -> showAbout = true
            MenuItem.Favorites,
            MenuItem.Collections,
            MenuItem.Settings,
            MenuItem.Help -> scope.launch { snackbarHostState.showSnackbar("${item.label} is coming soon") }
        }
    }

    val pickPdfs = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> viewModel.addPdfs(uris) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawer(
                user = user,
                stats = stats,
                selected = MenuItem.Shelf,
                continueReadingTitle = continueBook?.title,
                onItemClick = onMenuItemClick,
                onLogout = {
                    scope.launch { drawerState.close() }
                    viewModel.logout(onLoggedOut)
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text("My Shelf")
                                user?.let {
                                    Text(
                                        "Hi, ${it.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                            }
                        },
                    )
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { pickPdfs.launch(arrayOf("application/pdf")) },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add PDF") },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            val current = books
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                when {
                    current == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    current.isEmpty() -> EmptyShelf()
                    else -> Bookshelf(
                        books = current,
                        coverFile = viewModel::coverFile,
                        onOpen = onOpenBook,
                        onLongPress = { pendingRemoval = it },
                    )
                }
            }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
            title = { Text("Library") },
            text = { Text("Version 1.0\n\nYour personal shelf for PDFs stored on this device.") },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("OK") } },
        )
    }

    pendingRemoval?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove from shelf?") },
            text = { Text("\"${book.title}\" will be removed from your shelf. The original file on your device isn't affected.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(book)
                    pendingRemoval = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun EmptyShelf() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("Your shelf is empty", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            "Tap \"Add PDF\" to put a book from your device on the shelf.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        repeat(2) {
            Spacer(Modifier.height(56.dp))
            ShelfPlank()
        }
    }
}

@Composable
private fun Bookshelf(
    books: List<Book>,
    coverFile: (Book) -> File,
    onOpen: (Book) -> Unit,
    onLongPress: (Book) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ((maxWidth - 32.dp) / 112.dp).toInt().coerceAtLeast(3)
        val rows = remember(books, columns) { books.chunked(columns) }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(rows, key = { _, row -> row.first().id }) { _, row ->
                ShelfRow(row, columns, coverFile, onOpen, onLongPress)
            }
        }
    }
}

@Composable
private fun ShelfRow(
    row: List<Book>,
    columns: Int,
    coverFile: (Book) -> File,
    onOpen: (Book) -> Unit,
    onLongPress: (Book) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (i in 0 until columns) {
                Box(Modifier.weight(1f)) {
                    row.getOrNull(i)?.let { book ->
                        BookCover(book, coverFile(book), { onOpen(book) }, { onLongPress(book) })
                    }
                }
            }
        }
        ShelfPlank()
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (i in 0 until columns) {
                Box(Modifier.weight(1f)) {
                    row.getOrNull(i)?.let { book ->
                        Text(
                            book.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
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
    val shape = RoundedCornerShape(topStart = 2.dp, topEnd = 6.dp, bottomEnd = 6.dp, bottomStart = 2.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.7f)
            .shadow(6.dp, shape)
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
        } ?: Text(
            book.title,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(8.dp),
        )
        ReadingBadge(book, Modifier.align(Alignment.TopEnd).padding(6.dp))
        if (book.isOpened) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillWidth()
                    .height(4.dp)
                    .background(Color.Black.copy(alpha = 0.25f))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillWidth(book.progress.coerceIn(0f, 1f))
                        .background(if (book.isFinished) Sage else AmberLight)
                )
            }
        }
        // Spine highlight on the left edge
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.06f to Color.Transparent,
                    )
                )
        )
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
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            if (book.isFinished) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.size(2.dp))
            }
            Text(
                label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ShelfPlank() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .shadow(4.dp, RoundedCornerShape(3.dp))
            .background(Brush.verticalGradient(listOf(PlankTop, PlankBottom)))
    )
}

private val fallbackPalette = listOf(
    Color(0xFF6D4C41), Color(0xFF455A64), Color(0xFF6B7F5E), Color(0xFF8D5A3B), Color(0xFF5C4B7A),
)

private fun fallbackColor(id: String) = fallbackPalette[id.hashCode().absoluteValue % fallbackPalette.size]
