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

    fun coverFile(book: Book) = shelf.coverFile(book.id)

    fun addPdfs(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            val errors = mutableListOf<String>()
            var added = 0
            for (uri in uris) {
                shelf.importPdf(uri)
                    .onSuccess { added++ }
                    .onFailure { errors += it.message ?: "Import failed" }
            }
            _importing.value = false
            when {
                errors.isEmpty() -> _messages.send(
                    if (added == 1) "Added to your shelf" else "Added $added books to your shelf"
                )
                added == 0 && errors.size == 1 -> _messages.send(errors.first())
                else -> _messages.send("Added $added, couldn't add ${errors.size}: ${errors.first()}")
            }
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
