package com.cny.library.ui.reader

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.Writer

/** One line of text as laid out in the PDF, with the style hints reader mode needs. */
class RawLine(
    val text: String,
    /** Average font size of the line, in points. */
    val fontSize: Float,
    /** Share of characters set in a monospace font (0..1); high means code. */
    val monoShare: Float,
    /** Share of characters set in a bold font (0..1). */
    val boldShare: Float,
    /** Left edge of the line and a typical character width, to rebuild code indentation. */
    val startX: Float,
    val charWidth: Float,
)

/** A paragraph as PdfBox detected it (by line spacing and indentation). */
class RawParagraph(val page: Int, val lines: List<RawLine>)

/**
 * Pulls text out of a PDF with PdfBox, keeping enough layout information (font sizes,
 * fonts, paragraph breaks) to rebuild headings and paragraphs for reader mode.
 * PdfBox documents aren't thread-safe, so access goes through [mutex].
 */
class PdfTextExtractor private constructor(private val document: PDDocument) {
    private val mutex = Mutex()
    private var closed = false

    val pageCount: Int = document.numberOfPages

    /** Paragraphs on pages [from]..[to] (0-based, inclusive). */
    suspend fun extract(from: Int, to: Int): List<RawParagraph> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (closed) return@withContext emptyList()
            val collector = Collector()
            collector.startPage = from + 1
            collector.endPage = to + 1
            collector.writeText(document, NullWriter)
            collector.paragraphs
        }
    }

    suspend fun close() {
        mutex.withLock {
            if (closed) return
            closed = true
            document.close()
        }
    }

    companion object {
        fun open(file: File): PdfTextExtractor = PdfTextExtractor(PDDocument.load(file))
    }
}

/**
 * [PDFTextStripper] normally writes plain text to a [Writer]. Here every hook is
 * overridden to collect lines and paragraphs instead, together with their font info.
 */
private class Collector : PDFTextStripper() {
    val paragraphs = mutableListOf<RawParagraph>()

    private var lines = mutableListOf<RawLine>()
    private val text = StringBuilder()
    private var sizeSum = 0f
    private var chars = 0
    private var mono = 0
    private var bold = 0
    private var startX = Float.NaN
    private var widthSum = 0f

    override fun writeString(string: String, positions: List<TextPosition>) {
        if (startX.isNaN() && positions.isNotEmpty()) startX = positions.first().xDirAdj
        text.append(string)
        for (p in positions) {
            if (p.unicode.isNullOrBlank()) continue
            val size = p.fontSizeInPt.takeIf { it > 0.5f } ?: p.heightDir
            sizeSum += size
            widthSum += p.widthDirAdj
            chars++
            val name = p.font?.name.orEmpty().lowercase()
            if (MONO_HINTS.any { it in name }) mono++
            if ("bold" in name || "black" in name || "heavy" in name || "semibold" in name) bold++
        }
    }

    override fun writeWordSeparator() {
        text.append(' ')
    }

    override fun writeLineSeparator() = endLine()

    override fun writeParagraphStart() = endParagraph()

    override fun writeParagraphEnd() = endParagraph()

    override fun writePageEnd() = endParagraph()

    private fun endLine() {
        val line = text.toString().trim()
        if (line.isNotEmpty() && chars > 0) {
            lines += RawLine(
                text = line,
                fontSize = sizeSum / chars,
                monoShare = mono.toFloat() / chars,
                boldShare = bold.toFloat() / chars,
                startX = if (startX.isNaN()) 0f else startX,
                charWidth = (widthSum / chars).coerceAtLeast(0.1f),
            )
        }
        text.setLength(0)
        sizeSum = 0f; chars = 0; mono = 0; bold = 0; widthSum = 0f
        startX = Float.NaN
    }

    private fun endParagraph() {
        endLine()
        if (lines.isNotEmpty()) {
            paragraphs += RawParagraph(page = currentPageNo - 1, lines = lines)
            lines = mutableListOf()
        }
    }

    companion object {
        private val MONO_HINTS = listOf("mono", "courier", "consol", "menlo", "code", "inconsolata", "fixed")
    }
}

private object NullWriter : Writer() {
    override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
    override fun flush() = Unit
    override fun close() = Unit
}
