package com.cny.library.ui.reader

import kotlin.math.roundToInt

/** A piece of reader-mode content. */
data class TextBlock(
    val kind: Kind,
    val text: String,
    /** 0-based PDF page the block starts on. */
    val page: Int,
    /** Stable LazyColumn key. */
    val key: String,
) {
    enum class Kind { Heading1, Heading2, Heading3, Paragraph, ListItem, Code }
}

/**
 * Turns raw PDF paragraphs into reader-mode blocks: decides what is a heading (by font
 * size relative to body text), code (monospace) or a list item, joins wrapped lines,
 * drops running headers/footers and page numbers, and re-joins paragraphs split by a page break.
 */
object Reflow {

    /** Most common font size, weighted by characters: that's the body text. */
    fun bodySize(histogram: Map<Int, Int>): Float =
        (histogram.maxByOrNull { it.value }?.key ?: 20) / 2f

    /** Adds [paragraphs] to a font-size histogram keyed by half points. */
    fun addToHistogram(histogram: MutableMap<Int, Int>, paragraphs: List<RawParagraph>) {
        for (p in paragraphs) for (line in p.lines) {
            if (line.monoShare > 0.5f) continue
            val key = (line.fontSize * 2).roundToInt()
            histogram[key] = (histogram[key] ?: 0) + line.text.length
        }
    }

    /** Builds the blocks for one page. */
    fun pageBlocks(page: Int, paragraphs: List<RawParagraph>, body: Float): List<TextBlock> {
        val out = mutableListOf<TextBlock>()
        for (paragraph in paragraphs) {
            for (run in splitRuns(paragraph.lines, body)) {
                val text = when (run.kind) {
                    TextBlock.Kind.Code -> codeText(run.lines)
                    else -> joinLines(run.lines.map { it.text })
                }.let { if (run.kind == TextBlock.Kind.ListItem) stripBullet(it) else it }
                if (text.isBlank()) continue
                out += TextBlock(run.kind, text, page, "$page-${out.size}")
            }
        }
        return out
    }

    /**
     * Joins pages (in order) into the final list, removing repeated headers/footers and
     * merging a paragraph that continues onto the next page.
     */
    fun assemble(pages: List<List<TextBlock>>): List<TextBlock> {
        // Text that sits at the top or bottom of several pages is a running header/footer.
        val edgeCounts = HashMap<String, Int>()
        for (blocks in pages) {
            edgeBlocks(blocks).map { normalize(it.text) }.toSet().forEach {
                edgeCounts[it] = (edgeCounts[it] ?: 0) + 1
            }
        }
        val out = ArrayList<TextBlock>()
        for (blocks in pages) {
            val edges = edgeBlocks(blocks).toSet()
            for (block in blocks) {
                if (isPageNumber(block.text)) continue
                if (block in edges && block.text.length < 200 && (edgeCounts[normalize(block.text)] ?: 0) >= 3) continue
                val prev = out.lastOrNull()
                if (prev != null && continuesOnNextPage(prev, block)) {
                    // Keep the later key: when earlier pages load in afterwards, the block
                    // the reader is looking at keeps its key and the list doesn't jump.
                    out[out.lastIndex] = prev.copy(text = joinLines(listOf(prev.text, block.text)), key = block.key)
                } else {
                    out += block
                }
            }
        }
        return out
    }

    private class Run(val kind: TextBlock.Kind, val lines: MutableList<RawLine>)

    /** Splits a paragraph where the style changes, e.g. a heading glued to its first paragraph. */
    private fun splitRuns(lines: List<RawLine>, body: Float): List<Run> {
        val runs = mutableListOf<Run>()
        for (line in lines) {
            val kind = lineKind(line, body)
            val last = runs.lastOrNull()
            val startsNew = last == null || last.kind != kind ||
                kind == TextBlock.Kind.ListItem // each bullet is its own item
            if (startsNew) {
                runs += Run(kind, mutableListOf(line))
            } else {
                last!!.lines += line
            }
        }
        // Lines after a bullet that aren't bullets themselves belong to that item.
        val merged = mutableListOf<Run>()
        for (run in runs) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.kind == TextBlock.Kind.ListItem && run.kind == TextBlock.Kind.Paragraph &&
                !startsWithBullet(run.lines.first().text) && prev.lines.size == 1
            ) {
                prev.lines += run.lines
            } else {
                merged += run
            }
        }
        // A "bold heading" that runs for many lines is really bold body text.
        return merged.map {
            if (it.kind == TextBlock.Kind.Heading3 && it.lines.size > 2) Run(TextBlock.Kind.Paragraph, it.lines) else it
        }
    }

    private fun lineKind(line: RawLine, body: Float): TextBlock.Kind {
        if (line.monoShare > 0.6f) return TextBlock.Kind.Code
        if (startsWithBullet(line.text)) return TextBlock.Kind.ListItem
        val ratio = line.fontSize / body
        return when {
            ratio >= 1.6f -> TextBlock.Kind.Heading1
            ratio >= 1.2f -> TextBlock.Kind.Heading2
            line.boldShare > 0.8f && ratio >= 0.95f && line.text.length < 100 -> TextBlock.Kind.Heading3
            else -> TextBlock.Kind.Paragraph
        }
    }

    /** Joins wrapped lines with spaces, undoing end-of-line hyphenation ("pro-" + "gram"). */
    private fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (sb.isEmpty()) {
                sb.append(line)
            } else if (sb.length > 1 && sb.last() == '-' && sb[sb.length - 2].isLetter() && line.first().isLowerCase()) {
                sb.setLength(sb.length - 1)
                sb.append(line)
            } else {
                sb.append(' ').append(line)
            }
        }
        return sb.toString().replace(WHITESPACE, " ")
    }

    /** Code keeps its line breaks; indentation is rebuilt from each line's x position. */
    private fun codeText(lines: List<RawLine>): String {
        val left = lines.minOf { it.startX }
        val charWidth = lines.map { it.charWidth }.sorted()[lines.size / 2]
        return lines.joinToString("\n") { line ->
            val indent = ((line.startX - left) / charWidth).roundToInt().coerceIn(0, 40)
            " ".repeat(indent) + line.text
        }
    }

    private fun edgeBlocks(blocks: List<TextBlock>): List<TextBlock> =
        if (blocks.size <= 4) blocks else blocks.take(2) + blocks.takeLast(2)

    private fun continuesOnNextPage(prev: TextBlock, next: TextBlock): Boolean =
        prev.kind == TextBlock.Kind.Paragraph && next.kind == TextBlock.Kind.Paragraph &&
            next.page == prev.page + 1 &&
            prev.text.isNotEmpty() && prev.text.last() !in SENTENCE_END &&
            next.text.firstOrNull()?.isLetterOrDigit() == true

    private fun startsWithBullet(text: String) = text.firstOrNull() in BULLETS
    private fun stripBullet(text: String) = text.trimStart { it in BULLETS || it.isWhitespace() }

    private fun isPageNumber(text: String) = PAGE_NUMBER.matches(text.trim())

    private fun normalize(text: String) = text.lowercase().replace(DIGITS, "#").replace(WHITESPACE, " ").trim()

    private val BULLETS = setOf('•', '●', '▪', '■', '◦', '○', '‣', '∙', '·', '\uF0B7')
    private val SENTENCE_END = setOf('.', '!', '?', ':', '"', '”', ')', ';')
    private val PAGE_NUMBER = Regex("""(?i:page\s*)?\d{1,4}(\s*(?i:of|/)\s*\d{1,4})?|[ivxlc]{1,6}""")
    private val DIGITS = Regex("""\d+""")
    private val WHITESPACE = Regex("""\s+""")
}
