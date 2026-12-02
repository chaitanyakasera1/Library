package com.cny.library.data.settings

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reader settings that should survive app restarts. */
class ReaderPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

    private val _autoScrollSpeed = MutableStateFlow(
        prefs.getFloat(KEY_AUTO_SCROLL_SPEED, DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED)
    )
    /** Auto-scroll speed multiplier, [MIN_SPEED]..[MAX_SPEED]. */
    val autoScrollSpeed: StateFlow<Float> = _autoScrollSpeed.asStateFlow()

    fun setAutoScrollSpeed(speed: Float) {
        val value = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _autoScrollSpeed.value = value
        prefs.edit { putFloat(KEY_AUTO_SCROLL_SPEED, value) }
    }

    private val _readerMode = MutableStateFlow(prefs.getBoolean(KEY_READER_MODE, false))
    /** Reader mode: show the book's text reflowed (headings + paragraphs) instead of PDF pages. */
    val readerMode: StateFlow<Boolean> = _readerMode.asStateFlow()

    fun setReaderMode(enabled: Boolean) {
        _readerMode.value = enabled
        prefs.edit { putBoolean(KEY_READER_MODE, enabled) }
    }

    private val _textSize = MutableStateFlow(
        prefs.getFloat(KEY_TEXT_SIZE, DEFAULT_TEXT_SIZE).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
    )
    /** Reader-mode paragraph size in sp. */
    val textSize: StateFlow<Float> = _textSize.asStateFlow()

    fun setTextSize(size: Float) {
        val value = size.coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
        _textSize.value = value
        prefs.edit { putFloat(KEY_TEXT_SIZE, value) }
    }

    private val _serif = MutableStateFlow(prefs.getBoolean(KEY_SERIF, true))
    /** Reader-mode typeface: serif (book-like) or sans-serif. */
    val serif: StateFlow<Boolean> = _serif.asStateFlow()

    fun setSerif(serif: Boolean) {
        _serif.value = serif
        prefs.edit { putBoolean(KEY_SERIF, serif) }
    }

    private val _pageStyle = MutableStateFlow(
        PageStyle.entries.firstOrNull { it.name == prefs.getString(KEY_PAGE_STYLE, null) } ?: PageStyle.Scroll
    )
    /** How pages move: a continuous vertical scroll, or book-style horizontal page turns. */
    val pageStyle: StateFlow<PageStyle> = _pageStyle.asStateFlow()

    fun setPageStyle(style: PageStyle) {
        _pageStyle.value = style
        prefs.edit { putString(KEY_PAGE_STYLE, style.name) }
    }

    /** Puts every reading setting back to its factory default. */
    fun resetToDefaults() {
        setAutoScrollSpeed(DEFAULT_SPEED)
        setReaderMode(false)
        setTextSize(DEFAULT_TEXT_SIZE)
        setSerif(true)
        setPageStyle(PageStyle.Scroll)
    }

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 5f
        const val SPEED_STEP = 0.25f
        const val DEFAULT_SPEED = 1f
        const val MIN_TEXT_SIZE = 12f
        const val MAX_TEXT_SIZE = 34f
        const val DEFAULT_TEXT_SIZE = 19f
        private const val KEY_AUTO_SCROLL_SPEED = "auto_scroll_speed"
        private const val KEY_READER_MODE = "reader_mode"
        private const val KEY_TEXT_SIZE = "text_size"
        private const val KEY_SERIF = "serif"
        private const val KEY_PAGE_STYLE = "page_style"
    }
}

enum class PageStyle {
    /** Pages stacked top to bottom, scrolled continuously. */
    Scroll,
    /** One page at a time, turned sideways like a paper book. */
    Book,
}
