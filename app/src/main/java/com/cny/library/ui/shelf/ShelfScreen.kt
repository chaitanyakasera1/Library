package com.cny.library.ui.shelf

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontWeight
import com.cny.library.ui.menu.AppDrawer
import com.cny.library.ui.menu.LibraryStats
import com.cny.library.ui.menu.MenuItem
import com.cny.library.ui.theme.AmberLight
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.font.FontFamily
import com.cny.library.ui.theme.Ink
import com.cny.library.ui.theme.Parchment
import com.cny.library.ui.theme.Walnut
import com.cny.library.ui.theme.WalnutDark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cny.library.data.shelf.Book
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    onOpenBook: (Book) -> Unit,
    onOpenSettings: () -> Unit,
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
            MenuItem.Settings -> onOpenSettings()
            MenuItem.Favorites,
            MenuItem.Collections,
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
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = WalnutDark,
                            titleContentColor = Parchment,
                            navigationIconContentColor = Parchment,
                        ),
                        title = {
                            Column {
                                Text("My Shelf", fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
                                user?.let {
                                    Text(
                                        "Hi, ${it.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AmberLight,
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
                    current.isEmpty() -> EmptyShelf(viewModel::coverFile)
                    else -> Bookcase(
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

/** Empty bookcase with a parchment note pinned in front. */
@Composable
private fun EmptyShelf(coverFile: (Book) -> File) {
    Box(Modifier.fillMaxSize()) {
        Bookcase(books = emptyList(), coverFile = coverFile, onOpen = {}, onLongPress = {})
        Surface(
            color = Parchment,
            shape = RoundedCornerShape(4.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 40.dp),
        ) {
            Column(
                Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = Walnut,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text("Your shelf is empty", style = MaterialTheme.typography.titleMedium, color = Ink, fontFamily = FontFamily.Serif)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tap \"Add PDF\" to put a book from your device on the shelf.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
