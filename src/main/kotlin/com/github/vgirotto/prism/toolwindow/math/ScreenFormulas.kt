package com.github.vgirotto.prism.toolwindow.math

/** Cells `[startColumn, endColumn)` of one buffer row; history rows are negative. */
data class CellRun(val row: Int, val startColumn: Int, val endColumn: Int)

/** A terminal row as the buffer holds it: one char per cell. */
data class ScreenRow(val row: Int, val cells: String, val wrapsIntoNext: Boolean)

/** The edge of the rows read that cuts a display formula off. */
enum class ViewportEdge { TOP, BOTTOM }

/** A LaTeX formula found on the terminal, with the cells its [screenText] occupies. */
data class ScreenFormula(
    val display: Boolean,
    val screenText: String,
    val runs: List<CellRun>,
    val cutBy: ViewportEdge? = null,
    val completedSource: String? = null,
) {
    val firstRow: Int get() = runs.first().row
    val lastRow: Int get() = runs.last().row

    /** The rows on which every cell outside this formula's runs is blank, given each row's text. */
    fun rowsAloneOn(rowText: (Int) -> String?): Set<Int> = runs.groupBy { it.row }.filter { (row, runsOnRow) ->
        val text = rowText(row) ?: return@filter false
        text.indices.all { column -> text[column].isWhitespace() || runsOnRow.any { column in it.startColumn until it.endColumn } }
    }.keys
}

private val DISPLAY = Regex("""\$\$(.+?)\$\$|\\\[(.+?)\\]""", RegexOption.DOT_MATCHES_ALL)
private val PANDOC_INLINE = Regex("""(?<![\\$\w])\$(?![\s$])([^$\\\n]*+(?:\\.[^$\\\n]*+)*+)(?<![\s\\])\$(?![\d$])|\\\((.+?)\\\)""")

/** Finds `$…$`, `$$…$$`, `\(…\)` and `\[…\]` formulas, completing those an open edge cuts with [completeFragment]. */
fun findScreenFormulas(
    rows: List<ScreenRow>,
    openTop: Boolean = false,
    openBottom: Boolean = false,
    completeFragment: (fragment: String, cutBy: ViewportEdge) -> String? = { _, _ -> null },
): List<ScreenFormula> {
    val paragraphs = paragraphsOf(rows)
    val withUnpaired = paragraphs.indices.filter { unpairedDelimiters(paragraphs[it].text) != null }
    return paragraphs.flatMapIndexed { index, paragraph ->
        val topIsOpen = openTop && index == withUnpaired.firstOrNull()
        val bottomIsOpen = openBottom && index == withUnpaired.lastOrNull()
        formulasInParagraph(paragraph, topIsOpen, bottomIsOpen, completeFragment)
    }
}

private const val NO_CELL = Int.MIN_VALUE

/** Rows joined into one text, with each character's cell, or [NO_CELL] for the space standing for a hard break. */
private class Paragraph(val text: String, private val rowOf: IntArray, private val columnOf: IntArray) {
    fun runsOf(range: IntRange): List<CellRun> {
        val runs = mutableListOf<CellRun>()
        for (index in range) {
            val row = rowOf[index]
            if (row == NO_CELL) continue
            val column = columnOf[index]
            val last = runs.lastOrNull()
            if (last != null && last.row == row && last.endColumn == column) {
                runs[runs.lastIndex] = last.copy(endColumn = column + 1)
            } else {
                runs += CellRun(row, column, column + 1)
            }
        }
        return runs
    }
}

private fun paragraphsOf(rows: List<ScreenRow>): List<Paragraph> {
    val paragraphs = mutableListOf<Paragraph>()
    var current = mutableListOf<ScreenRow>()
    for (row in rows) {
        if (row.cells.isNotBlank()) {
            current += row
        } else if (current.isNotEmpty()) {
            paragraphs += join(current)
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) paragraphs += join(current)
    return paragraphs
}

private fun join(rows: List<ScreenRow>): Paragraph {
    val text = StringBuilder()
    val rowOf = ArrayList<Int>()
    val columnOf = ArrayList<Int>()
    rows.forEachIndexed { index, row ->
        val continuesSoftWrap = index > 0 && rows[index - 1].wrapsIntoNext
        val start = if (continuesSoftWrap) 0 else row.cells.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val end = if (row.wrapsIntoNext) row.cells.length else row.cells.trimEnd().length
        if (index > 0 && !continuesSoftWrap) {
            text.append(' ')
            rowOf += NO_CELL
            columnOf += NO_CELL
        }
        for (column in start until end) {
            text.append(row.cells[column])
            rowOf += row.row
            columnOf += column
        }
    }
    return Paragraph(text.toString(), rowOf.toIntArray(), columnOf.toIntArray())
}

/** Where a paragraph's display delimiters fail to pair: a closer before any opener, and an opener after the last closer. */
private class UnpairedDelimiters(val open: String, val close: String, val firstClose: Int, val lastOpen: Int)

private fun unpairedDelimiters(text: String): UnpairedDelimiters? {
    val dollars = positionsOf("$$", text)
    if (dollars.size % 2 == 1) return UnpairedDelimiters("$$", "$$", dollars.first(), dollars.last())
    val opens = positionsOf("\\[", text)
    val closes = positionsOf("\\]", text)
    val firstClose = closes.firstOrNull()?.takeIf { close -> opens.none { it < close } } ?: -1
    val lastOpen = opens.lastOrNull()?.takeIf { open -> closes.none { it > open } } ?: -1
    return if (firstClose < 0 && lastOpen < 0) null else UnpairedDelimiters("\\[", "\\]", firstClose, lastOpen)
}

private fun positionsOf(token: String, text: String): List<Int> =
    generateSequence(text.indexOf(token).takeIf { it >= 0 }) { from ->
        text.indexOf(token, from + token.length).takeIf { it >= 0 }
    }.toList()

private class CutFormula(val formula: ScreenFormula, val range: IntRange)

private fun formulasInParagraph(
    paragraph: Paragraph,
    topIsOpen: Boolean,
    bottomIsOpen: Boolean,
    completeFragment: (String, ViewportEdge) -> String?,
): List<ScreenFormula> {
    val delimiters = unpairedDelimiters(paragraph.text)
    val cut = delimiters?.let {
        (if (topIsOpen && it.firstClose >= 0) formulaCutAtTop(paragraph, it, completeFragment) else null)
            ?: (if (bottomIsOpen && it.lastOpen >= 0) formulaCutAtBottom(paragraph, it, completeFragment) else null)
    }
    // The cut is blanked so that its unpaired delimiter can't pair with a later one.
    val searched = StringBuilder(paragraph.text).apply { cut?.range?.forEach { setCharAt(it, ' ') } }.toString()
    val whole = delimitedFormulas(searched).map { ScreenFormula(it.display, it.content, paragraph.runsOf(it.range)) }
    return (listOfNotNull(cut?.formula) + whole)
        .sortedWith(compareBy({ it.firstRow }, { it.runs.first().startColumn }))
}

private fun wordStarts(text: String): List<Int> =
    text.indices.filter { !text[it].isWhitespace() && (it == 0 || text[it - 1].isWhitespace()) }

private fun wordEnds(text: String): List<Int> =
    (1..text.length).filter { !text[it - 1].isWhitespace() && (it == text.length || text[it].isWhitespace()) }

private fun formulaCutAtTop(
    paragraph: Paragraph,
    delimiters: UnpairedDelimiters,
    completeFragment: (String, ViewportEdge) -> String?,
): CutFormula? {
    val text = paragraph.text
    val closer = delimiters.firstClose
    val end = closer + delimiters.close.length
    val completed = wordStarts(text).filter { it < closer }.firstNotNullOfOrNull { start ->
        text.substring(start, closer).trim().takeIf { it.isNotEmpty() }
            ?.let { completeFragment(it, ViewportEdge.TOP) }
            ?.let { start to it }
    }
    if (completed != null) {
        val (start, source) = completed
        val formula = ScreenFormula(
            true, text.substring(start, closer).trim(), paragraph.runsOf(start until end), ViewportEdge.TOP, source,
        )
        return CutFormula(formula, start until end)
    }
    // A closer that ends its paragraph is all that is left of a formula scrolled wholly above.
    if (text.substring(end).isNotBlank()) return null
    return CutFormula(ScreenFormula(true, "", paragraph.runsOf(closer until end), ViewportEdge.TOP), closer until end)
}

private fun formulaCutAtBottom(
    paragraph: Paragraph,
    delimiters: UnpairedDelimiters,
    completeFragment: (String, ViewportEdge) -> String?,
): CutFormula? {
    val text = paragraph.text
    val opener = delimiters.lastOpen
    val contentStart = opener + delimiters.open.length
    val (end, source) = wordEnds(text).filter { it > contentStart }.reversed().firstNotNullOfOrNull { end ->
        text.substring(contentStart, end).trim().takeIf { it.isNotEmpty() }
            ?.let { completeFragment(it, ViewportEdge.BOTTOM) }
            ?.let { end to it }
    } ?: return null
    val formula = ScreenFormula(
        true, text.substring(contentStart, end).trim(), paragraph.runsOf(opener until end), ViewportEdge.BOTTOM, source,
    )
    return CutFormula(formula, opener until end)
}

/** A formula's place in a text: [range] spans its delimiters, and [content] is what they enclose, trimmed. */
internal class DelimitedFormula(val display: Boolean, val range: IntRange, val content: String)

/** The `$$…$$` and `\[…\]` formulas in [text], then the `$…$` and `\(…\)` ones that overlap none before them. */
internal fun delimitedFormulas(text: String): List<DelimitedFormula> {
    val formulas = mutableListOf<DelimitedFormula>()
    val taken = BooleanArray(text.length)
    for ((pattern, display) in listOf(DISPLAY to true, PANDOC_INLINE to false)) {
        for (match in pattern.findAll(text)) {
            if (match.range.any { taken[it] }) continue
            match.range.forEach { taken[it] = true }
            formulas += DelimitedFormula(display, match.range, (match.groups[1] ?: match.groups[2])!!.value.trim())
        }
    }
    return formulas
}
