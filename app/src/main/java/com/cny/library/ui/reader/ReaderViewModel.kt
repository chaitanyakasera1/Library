package com.cny.library.ui.reader

import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cny.library.data.settings.PageStyle
import com.cny.library.data.settings.ReaderPreferences
import com.cny.library.data.shelf.ReadingPosition
import com.cny.library.data.shelf.ShelfRepository
import com.cny.library.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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

/** Reader-mode text, filled in progressively as pages are extracted. */
class ReflowContent(
    val blocks: List<TextBlock>,
    /** 0-based pages whose text has been extracted so far. */
    val readyPages: Set<Int>,
    val totalPages: Int,
    val failed: Boolean = false,
)

/** Pages extracted per step; small so the first screen of text shows up quickly. */
private const val REFLOW_CHUNK = 4

@OptIn(FlowPreview::class)
class ReaderViewModel(
    savedStateHandle: SavedStateHandle,
    private val shelf: ShelfRepository,
    private val preferences: ReaderPreferences,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle[Routes.BOOK_ID])
    private var document: PdfDocument? = null
    private var pdfFile: File? = null

    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Loading())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val autoScrollSpeed: StateFlow<Float> = preferences.autoScrollSpeed
    val readerMode: StateFlow<Boolean> = preferences.readerMode
    val textSize: StateFlow<Float> = preferences.textSize
    val serif: StateFlow<Boolean> = preferences.serif
    val pageStyle: StateFlow<PageStyle> = preferences.pageStyle

    private val _reflow = MutableStateFlow<ReflowContent?>(null)
    val reflow: StateFlow<ReflowContent?> = _reflow.asStateFlow()
    private var reflowJob: Job? = null
    private var extractor: PdfTextExtractor? = null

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
                val file = shelf.pdfFile(book.id)
                pdfFile = file
                val doc = withContext(Dispatchers.IO) { PdfDocument.open(file) }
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
    fun setReaderMode(enabled: Boolean) = preferences.setReaderMode(enabled)
    fun setTextSize(size: Float) = preferences.setTextSize(size)
    fun setSerif(serif: Boolean) = preferences.setSerif(serif)
    fun setPageStyle(style: PageStyle) = preferences.setPageStyle(style)

    /**
     * Starts extracting the book's text for reader mode (once). Extraction begins at
     * [fromPage] and runs to the end, then fills in the earlier pages, so the page the
     * reader is on appears first.
     */
    fun startReflow(fromPage: Int) {
        if (reflowJob != null) return
        val file = pdfFile ?: return
        reflowJob = viewModelScope.launch(Dispatchers.Default) {
            val ex = try {
                withContext(Dispatchers.IO) { PdfTextExtractor.open(file) }
            } catch (e: Exception) {
                _reflow.value = ReflowContent(emptyList(), emptySet(), 0, failed = true)
                return@launch
            }
            extractor = ex
            val total = ex.pageCount
            val start = fromPage.coerceIn(0, (total - 1).coerceAtLeast(0))
            val chunks = buildList {
                var p = start
                while (p < total) { add(p..minOf(p + REFLOW_CHUNK - 1, total - 1)); p += REFLOW_CHUNK }
                p = start - 1
                while (p >= 0) { add(maxOf(0, p - REFLOW_CHUNK + 1)..p); p -= REFLOW_CHUNK }
            }
            val raw = sortedMapOf<Int, List<RawParagraph>>()
            val histogram = HashMap<Int, Int>()
            _reflow.value = ReflowContent(emptyList(), emptySet(), total)
            for (range in chunks) {
                val paragraphs = try {
                    ex.extract(range.first, range.last)
                } catch (e: Exception) {
                    emptyList() // one bad page shouldn't stop the rest of the book
                }
                val byPage = paragraphs.groupBy { it.page }
                for (page in range) raw[page] = byPage[page].orEmpty()
                Reflow.addToHistogram(histogram, paragraphs)
                val body = Reflow.bodySize(histogram)
                val blocks = Reflow.assemble(raw.map { (page, paras) -> Reflow.pageBlocks(page, paras, body) })
                _reflow.value = ReflowContent(blocks, raw.keys.toSet(), total)
            }
        }
    }

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? {
        val key = "$index@$widthPx"
        cache.get(key)?.let { return it }
        return document?.renderPage(index, widthPx)?.also { cache.put(key, it) }
    }

    override fun onCleared() {
        // Flush the latest position in case the debounce hadn't fired yet.
        position.value?.let { shelf.saveReadingPosition(bookId, it) }
        val doc = document
        val ex = extractor
        // viewModelScope is already cancelled here; close on a separate scope so we wait
        // for any in-flight render/extraction to finish before releasing resources.
        CoroutineScope(Dispatchers.IO).launch {
            doc?.close()
            ex?.close()
        }
    }
}
