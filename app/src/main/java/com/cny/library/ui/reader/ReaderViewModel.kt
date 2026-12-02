package com.cny.library.ui.reader

import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cny.library.data.shelf.ShelfRepository
import com.cny.library.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReaderUiState {
    val title: String

    data class Loading(override val title: String = "") : ReaderUiState
    data class Error(override val title: String, val message: String) : ReaderUiState
    class Ready(override val title: String, val aspectRatios: FloatArray) : ReaderUiState
}

class ReaderViewModel(
    savedStateHandle: SavedStateHandle,
    private val shelf: ShelfRepository,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle[Routes.BOOK_ID])
    private var document: PdfDocument? = null

    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Loading())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 6).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    init {
        viewModelScope.launch {
            val book = shelf.getBook(bookId)
            if (book == null) {
                _state.value = ReaderUiState.Error("", "This book is no longer on your shelf.")
                return@launch
            }
            _state.value = ReaderUiState.Loading(book.title)
            try {
                val doc = withContext(Dispatchers.IO) { PdfDocument.open(shelf.pdfFile(book.id)) }
                document = doc
                val ratios = doc.pageAspectRatios() ?: return@launch
                _state.value = ReaderUiState.Ready(book.title, ratios)
            } catch (e: Exception) {
                _state.value = ReaderUiState.Error(book.title, "Couldn't open this PDF.")
            }
        }
    }

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        val key = "$index@$widthPx"
        cache.get(key)?.let { return it }
        return document?.renderPage(index, widthPx)?.also { cache.put(key, it) }
    }

    override fun onCleared() {
        val doc = document ?: return
        // viewModelScope is already cancelled here; close on a separate scope so we wait
        // for any in-flight render to finish before releasing the native renderer.
        CoroutineScope(Dispatchers.IO).launch { doc.close() }
    }
}
