package com.cny.library.ui.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Thin wrapper over the platform [PdfRenderer]. The renderer only allows one open page at
 * a time and isn't thread-safe, so every access goes through [mutex].
 */
class PdfDocument private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    private val mutex = Mutex()
    private var closed = false

    val pageCount: Int = renderer.pageCount

    /** Width/height ratio for every page, used to lay pages out before they're rendered. */
    suspend fun pageAspectRatios(): FloatArray? = access {
        FloatArray(pageCount) { i ->
            val page = renderer.openPage(i)
            try {
                page.height.toFloat() / page.width.coerceAtLeast(1)
            } finally {
                page.close()
            }
        }
    }

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? = access {
        val page = renderer.openPage(index)
        try {
            val height = (widthPx.toFloat() * page.height / page.width).roundToInt().coerceAtLeast(1)
            Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        } finally {
            page.close()
        }
    }

    suspend fun close() {
        mutex.withLock {
            if (closed) return
            closed = true
            renderer.close()
            pfd.close()
        }
    }

    private suspend fun <T> access(block: () -> T): T? = withContext(Dispatchers.IO) {
        mutex.withLock { if (closed) null else block() }
    }

    companion object {
        fun open(file: File): PdfDocument {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                PdfDocument(pfd, PdfRenderer(pfd))
            } catch (e: Exception) {
                pfd.close()
                throw e
            }
        }
    }
}
