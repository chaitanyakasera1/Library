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

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 5f
        const val SPEED_STEP = 0.25f
        const val DEFAULT_SPEED = 1f
        private const val KEY_AUTO_SCROLL_SPEED = "auto_scroll_speed"
    }
}
