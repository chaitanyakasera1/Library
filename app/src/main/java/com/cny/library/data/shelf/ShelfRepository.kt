package com.cny.library.data.shelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

data class Book(
    val id: String,
    val title: String,
    val pageCount: Int,
    val addedAt: Long,
)

/**
 * Stores PDFs the user adds. Each picked PDF is copied into app-private storage so it
 * keeps working even if the original file is moved or the picker permission expires.
 */
class ShelfRepository(private val context: Context) {

    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "shelf.json")
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** `null` while the shelf is still loading from disk. */
    private val _books = MutableStateFlow<List<Book>?>(null)
    val books: StateFlow<List<Book>?> = _books.asStateFlow()

    init {
        scope.launch { mutex.withLock { _books.value = readIndex() } }
    }

    fun pdfFile(id: String) = File(booksDir, "$id.pdf")
    fun coverFile(id: String) = File(coversDir, "$id.jpg")

    suspend fun getBook(id: String): Book? = mutex.withLock {
        (_books.value ?: readIndex().also { _books.value = it }).firstOrNull { it.id == id }
    }

    suspend fun importPdf(uri: Uri): Result<Book> = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val pdf = pdfFile(id)
        val displayName = queryDisplayName(uri)
        runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Couldn't open ${displayName ?: "file"}")
            input.use { src -> pdf.outputStream().use { src.copyTo(it) } }

            val pageCount = try {
                openRenderer(pdf) { renderer ->
                    if (renderer.pageCount == 0) error("PDF has no pages")
                    saveCover(renderer, coverFile(id))
                    renderer.pageCount
                }
            } catch (e: SecurityException) {
                error("Password-protected PDFs aren't supported yet")
            } catch (e: java.io.IOException) {
                error("Not a valid PDF")
            }

            val book = Book(
                id = id,
                title = displayName?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: "Untitled",
                pageCount = pageCount,
                addedAt = System.currentTimeMillis(),
            )
            mutex.withLock {
                val updated = (_books.value ?: readIndex()) + book
                writeIndex(updated)
                _books.value = updated
            }
            book
        }.onFailure {
            pdf.delete()
            coverFile(id).delete()
        }.recoverCatching { e ->
            throw IllegalStateException("${displayName ?: "File"}: ${e.message ?: "import failed"}", e)
        }
    }

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = (_books.value ?: readIndex()).filterNot { it.id == id }
            writeIndex(updated)
            _books.value = updated
        }
        pdfFile(id).delete()
        coverFile(id).delete()
    }

    private fun saveCover(renderer: PdfRenderer, target: File) {
        val page = renderer.openPage(0)
        try {
            val width = COVER_WIDTH_PX
            val height = (width.toFloat() * page.height / page.width).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bitmap.recycle()
        } finally {
            page.close()
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun readIndex(): List<Book> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(indexFile.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Book(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    pageCount = o.optInt("pageCount"),
                    addedAt = o.optLong("addedAt"),
                )
            }.filter { pdfFile(it.id).exists() }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(books: List<Book>) {
        val array = JSONArray()
        books.forEach { b ->
            array.put(
                JSONObject()
                    .put("id", b.id)
                    .put("title", b.title)
                    .put("pageCount", b.pageCount)
                    .put("addedAt", b.addedAt)
            )
        }
        val tmp = File(indexFile.parentFile, "${indexFile.name}.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(indexFile)
    }

    private companion object {
        const val COVER_WIDTH_PX = 360
    }
}

internal inline fun <T> openRenderer(file: File, block: (PdfRenderer) -> T): T {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
        val renderer = PdfRenderer(pfd)
        try {
            return block(renderer)
        } finally {
            renderer.close()
        }
    } finally {
        pfd.close()
    }
}
