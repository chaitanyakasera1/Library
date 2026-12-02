package com.cny.library.ui.reader

import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cny.library.data.settings.ReaderPreferences
import com.cny.library.data.shelf.ReadingPosition
import com.cny.library.data.shelf.ShelfRepository
import com.cny.library.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReaderUiState {
    val title: String

    data class Loading(override val title: String = "") : ReaderUiState
    data class Error(override val title: String, val message: String) : ReaderUiState
    class Ready(
        override val title: String,
        val aspectRatios: FloatArray,
        /** Position to restore when the book opens. */
        val initialPosition: ReadingPosition,
    ) : ReaderUiState
}

@OptIn(FlowPreview::class)
class ReaderViewModel(
    savedStateHandle: SavedStateHandle,
    private val shelf: ShelfRepository,
    private val preferences: ReaderPreferences,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle[Routes.BOOK_ID])
    private var document: PdfDocument? = null

    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Loading())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val autoScrollSpeed: StateFlow<Float> = preferences.autoScrollSpeed

    private val position = MutableStateFlow<ReadingPosition?>(null)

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
                val start = ReadingPosition(
                    page = book.lastPage.coerceIn(0, (ratios.size - 1).coerceAtLeast(0)),
                    pageOffset = book.lastPageOffset,
                    progress = book.progress,
                )
                // Opening counts as "started", even before the first scroll.
                shelf.saveReadingPosition(book.id, start)
                _state.value = ReaderUiState.Ready(book.title, ratios, start)
            } catch (e: Exception) {
                _state.value = ReaderUiState.Error(book.title, "Couldn't open this PDF.")
            }
        }
        // Save shortly after the user stops scrolling instead of on every frame.
        viewModelScope.launch {
            position.filterNotNull().debounce(500).collect { shelf.saveReadingPosition(bookId, it) }
        }
    }

    fun onPositionChanged(newPosition: ReadingPosition) {
        position.value = newPosition
    }

    fun setAutoScrollSpeed(speed: Float) = preferences.setAutoScrollSpeed(speed)

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        val key = "$index@$widthPx"
        cache.get(key)?.let { return it }
        return document?.renderPage(index, widthPx)?.also { cache.put(key, it) }
    }

    override fun onCleared() {
        // Flush the latest position in case the debounce hadn't fired yet.
        position.value?.let { shelf.saveReadingPosition(bookId, it) }
        val doc = document ?: return
        // viewModelScope is already cancelled here; close on a separate scope so we wait
        // for any in-flight render to finish before releasing the native renderer.
        CoroutineScope(Dispatchers.IO).launch { doc.close() }
    }
}
