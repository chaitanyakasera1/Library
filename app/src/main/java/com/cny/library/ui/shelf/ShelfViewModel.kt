package com.cny.library.ui.shelf

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cny.library.data.auth.AuthRepository
import com.cny.library.data.shelf.Book
import com.cny.library.data.shelf.ShelfRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class ShelfViewModel(
    private val shelf: ShelfRepository,
    private val auth: AuthRepository,
) : ViewModel() {

    val books: StateFlow<List<Book>?> = shelf.books
    val user = auth.currentUser

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    /** Books that should be opened in the reader right away (e.g. a single PDF shared to the app). */
    private val _openBook = Channel<Book>(Channel.BUFFERED)
    val openBook: Flow<Book> = _openBook.receiveAsFlow()

    fun coverFile(book: Book) = shelf.coverFile(book.id)

    /**
     * Copies the PDFs onto the shelf. With [openIfSingle], a single successfully added book is
     * opened in the reader instead of just showing a confirmation.
     */
    fun addPdfs(uris: List<Uri>, openIfSingle: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            val errors = mutableListOf<String>()
            val added = mutableListOf<Book>()
            for (uri in uris) {
                shelf.importPdf(uri)
                    .onSuccess { added += it }
                    .onFailure { errors += it.message ?: "Import failed" }
            }
            _importing.value = false
            if (openIfSingle && uris.size == 1 && added.size == 1) {
                _openBook.send(added.single())
                return@launch
            }
            reportImport(added.size, errors)
        }
    }

    private suspend fun reportImport(added: Int, errors: List<String>) {
        when {
            errors.isEmpty() -> _messages.send(
                if (added == 1) "Added to your shelf" else "Added $added books to your shelf"
            )
            added == 0 && errors.size == 1 -> _messages.send(errors.first())
            else -> _messages.send("Added $added, couldn't add ${errors.size}: ${errors.first()}")
        }
    }

    fun remove(book: Book) {
        viewModelScope.launch {
            shelf.remove(book.id)
            _messages.send("Removed \"${book.title}\"")
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.logout()
            onDone()
        }
    }
}
