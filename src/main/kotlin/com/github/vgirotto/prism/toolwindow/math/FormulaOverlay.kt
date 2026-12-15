package com.github.vgirotto.prism.toolwindow.math

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.logger
import com.intellij.util.concurrency.AppExecutorUtil
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.model.TerminalModelListener
import com.jediterm.terminal.model.TerminalSelection
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jediterm.terminal.ui.TerminalPanel
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import java.lang.reflect.Method
import java.util.concurrent.Executor
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JComponent

/** What one paint of a terminal panel shows; [baseline] is where its text sits below a cell's top. */
internal data class TerminalView(
    val cellWidth: Int,
    val cellHeight: Int,
    val insetX: Int,
    val scrollOrigin: Int,
    val panelHeight: Int,
    val foreground: Color,
    val fontSize: Float,
    val baseline: Int,
)

private const val MARGIN_ROWS = 30
private const val TRANSCRIPT_CHECK_SECONDS = 1L

private val log = logger<FormulaOverlay>()
private val backgroundFailureLogged = AtomicBoolean()

private val EFFECTIVE_BACKGROUND: Method? = try {
    TerminalPanel::class.java.getDeclaredMethod("getEffectiveBackground", TextStyle::class.java).apply { isAccessible = true }
} catch (e: ReflectiveOperationException) {
    backgroundFailureLogged.set(true)
    log.warn("Formulas are drawn on the panel's background: TerminalPanel.getEffectiveBackground is missing", e)
    null
}

/** The rows shown and [MARGIN_ROWS] around them, from the current screen's own rows only. */
internal fun rowsToRead(fullscreen: Boolean, historyLines: Int, height: Int, scrollOrigin: Int, visibleRows: Int): IntRange {
    val first = if (fullscreen) 0 else maxOf(-historyLines, scrollOrigin - MARGIN_ROWS)
    return first..minOf(height - 1, scrollOrigin + visibleRows + MARGIN_ROWS)
}

/** Pairs each formula with its source, dropping those without one, and gives each display block its [DisplayRoom]. */
internal fun placeFormulas(
    formulas: List<ScreenFormula>,
    rowText: (Int) -> String?,
    sourceFor: (String) -> String?,
): List<PlacedFormula> {
    val placed = formulas.mapNotNull { place(it, rowText, sourceFor) }
    val blocks = placed.filter { it.isCentredBlock() }
    val blockRows = blocks.flatMap { it.formula.firstRow..it.formula.lastRow }.toSet()
    return placed.map { if (it in blocks) it.copy(room = roomAround(it.formula, rowText, blockRows)) else it }
}

private fun PlacedFormula.isCentredBlock() = formula.display && isAloneOnItsRows && formula.cutBy == null

private fun place(formula: ScreenFormula, rowText: (Int) -> String?, sourceFor: (String) -> String?): PlacedFormula? {
    val rowsAloneOn = formula.rowsAloneOn(rowText)
    if (formula.cutBy != null) {
        val ownRuns = formula.runs.filter { it.row in rowsAloneOn }
        if (ownRuns.isEmpty()) return null
        return PlacedFormula(formula.copy(runs = ownRuns), formula.completedSource, isAloneOnItsRows = true)
    }
    val source = sourceFor(formula.screenText) ?: return null
    return PlacedFormula(formula, source, isAloneOnItsRows = rowsAloneOn.size == formula.runs.distinctBy { it.row }.size)
}

private fun roomAround(formula: ScreenFormula, rowText: (Int) -> String?, blockRows: Set<Int>): DisplayRoom {
    fun blankFrom(row: Int, step: Int) = generateSequence(row) { it + step }.takeWhile { rowText(it)?.isBlank() == true }.count()
    val above = blankFrom(formula.firstRow - 1, -1)
    val below = blankFrom(formula.lastRow + 1, 1)
    return DisplayRoom(
        blankAbove = above,
        blankBelow = below,
        facesDisplayAbove = formula.firstRow - 1 - above in blockRows,
        facesDisplayBelow = formula.lastRow + 1 + below in blockRows,
    )
}

/** Draws the formulas on [panel]'s terminal [buffer] typeset, with sources from the transcript at [transcriptPath]. */
internal class FormulaOverlay(
    private val buffer: TerminalTextBuffer,
    private val panel: JComponent,
    transcriptPath: () -> String?,
    isEnabled: () -> Boolean,
    reader: Executor = AppExecutorUtil.getAppExecutorService(),
    scheduler: ScheduledExecutorService = AppExecutorUtil.getAppScheduledExecutorService(),
) : Disposable {
    private data class FindingKey(
        val firstRow: Int,
        val lastRow: Int,
        val width: Int,
        val alternate: Boolean,
        val bufferVersion: Int,
        val transcriptVersion: Int,
    )

    private val bufferVersion = AtomicInteger()
    private val transcriptVersion = AtomicInteger()
    private val modelListener = TerminalModelListener { bufferVersion.incrementAndGet() }
    private val transcript = TranscriptFormulas(transcriptPath, reader) {
        transcriptVersion.incrementAndGet()
        panel.repaint()
    }
    private val transcriptCheck = scheduler.scheduleWithFixedDelay(
        { if (isEnabled() && panel.isShowing) transcript.refresh() },
        TRANSCRIPT_CHECK_SECONDS,
        TRANSCRIPT_CHECK_SECONDS,
        TimeUnit.SECONDS,
    )

    private var findingKey: FindingKey? = null
    private var found: List<PlacedFormula> = emptyList()
    private var hitAreas: Map<PlacedFormula, List<Rectangle>> = emptyMap()
    private var pointer: Point? = null

    /** How many times formulas were looked for on the terminal. */
    internal var findings = 0
        private set

    /** The formulas the last paint drew. */
    internal var painted: List<PlacedFormula> = emptyList()
        private set

    init {
        buffer.addModelListener(modelListener)
    }

    /** Reads what was appended to the transcript, off this thread. */
    internal fun refreshTranscript() = transcript.refresh()

    /** Paints the formulas over the terminal's text, leaving the hovered and the selected ones; call with the buffer locked. */
    fun paint(g: Graphics2D, view: TerminalView, selection: TerminalSelection?) {
        val visibleRows = minOf(view.panelHeight / view.cellHeight.coerceAtLeast(1), buffer.height)
        val geometry = CellGeometry(view.cellWidth, view.cellHeight, view.insetX, view.scrollOrigin, visibleRows)
        val textAreaRight = view.insetX + buffer.width * view.cellWidth
        val formulas = formulasOnScreen(view.scrollOrigin, visibleRows)
        val style = FormulaStyle(view.foreground, view.fontSize, view.baseline, textAreaRight, ::background)
        hitAreas = formulas.associateWith { hitAreas(it, geometry, style) }
        val hovered = formulaAt(pointer)
        val shown = formulas.filter { it != hovered && !it.isTouchedBy(selection, geometry) }
        painted = paintFormulas(g, shown, geometry, style)
    }

    /** Moves the pointer to [point], or off the panel when null, and repaints if another formula is now under it. */
    fun pointerMoved(point: Point?) {
        val before = formulaAt(pointer)
        pointer = point
        if (formulaAt(point) != before) panel.repaint()
    }

    override fun dispose() {
        transcriptCheck.cancel(false)
        buffer.removeModelListener(modelListener)
    }

    private fun formulaAt(point: Point?): PlacedFormula? =
        point?.let { p -> hitAreas.entries.firstOrNull { (_, areas) -> areas.any { it.contains(p) } }?.key }

    private fun PlacedFormula.isTouchedBy(selection: TerminalSelection?, geometry: CellGeometry): Boolean {
        if (selection == null) return false
        if (!formula.display || !isAloneOnItsRows) {
            return formula.runs.any { selection.intersects(it.startColumn, it.row, it.endColumn - it.startColumn) }
        }
        val start = formula.runs.minOf { it.startColumn }
        return rowsCovered(geometry).any { selection.intersects(start, it, buffer.width - start) }
    }

    /** The rows a display formula's hit area reaches, which include blank rows it is drawn over. */
    private fun PlacedFormula.rowsCovered(geometry: CellGeometry): IntRange {
        val area = hitAreas[this]?.singleOrNull() ?: return formula.firstRow..formula.lastRow
        fun rowAt(y: Int) = geometry.scrollOrigin + Math.floorDiv(y, geometry.cellHeight)
        return minOf(formula.firstRow, rowAt(area.y + HOVER_SLOP_PX))..maxOf(formula.lastRow, rowAt(area.y + area.height - HOVER_SLOP_PX - 1))
    }

    private fun formulasOnScreen(scrollOrigin: Int, visibleRows: Int): List<PlacedFormula> {
        val fullscreen = buffer.isUsingAlternateBuffer
        val range = rowsToRead(fullscreen, buffer.historyLinesCount, buffer.height, scrollOrigin, visibleRows)
        val (firstRow, lastRow) = range.first to range.last
        val key = FindingKey(firstRow, lastRow, buffer.width, fullscreen, bufferVersion.get(), transcriptVersion.get())
        if (key == findingKey) return found
        findings++
        val rows = range.map { row ->
            val line = buffer.getLine(row)
            // TerminalLine.text stops at the first erased (NUL) cells, though text written after them is shown.
            val cells = buildString { line.forEachEntry { append(it.text) } }.replace('\u0000', ' ')
            ScreenRow(row, cells, line.isWrapped)
        }
        val textByRow = rows.associate { it.row to it.cells }
        val formulas = findScreenFormulas(
            rows,
            openTop = fullscreen || firstRow == -buffer.historyLinesCount,
            openBottom = fullscreen,
            completeFragment = transcript::completeFragment,
        )
        found = placeFormulas(formulas, textByRow::get, transcript::sourceFor)
        findingKey = key
        return found
    }

    private fun background(run: CellRun): Color {
        val method = EFFECTIVE_BACKGROUND ?: return panel.background
        return try {
            method.invoke(panel, buffer.getLine(run.row).getStyleAt(run.startColumn)) as Color
        } catch (e: Exception) {
            if (backgroundFailureLogged.compareAndSet(false, true)) {
                log.warn("Formulas are drawn on the panel's background: getEffectiveBackground failed", e)
            }
            panel.background
        }
    }
}
