package com.github.vgirotto.prism.toolwindow.math

import com.intellij.openapi.diagnostic.Logger
import org.scilab.forge.jlatexmath.TeXIcon
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.util.concurrent.atomic.AtomicBoolean

/** Where the panel draws cells: row `r` at `(r - scrollOrigin) * cellHeight`, column `c` at `insetX + c * cellWidth`. */
data class CellGeometry(
    val cellWidth: Int,
    val cellHeight: Int,
    val insetX: Int,
    val scrollOrigin: Int,
    val visibleRows: Int,
) {
    fun rectangle(run: CellRun) = Rectangle(
        insetX + run.startColumn * cellWidth,
        (run.row - scrollOrigin) * cellHeight,
        (run.endColumn - run.startColumn) * cellWidth,
        cellHeight,
    )

    fun isVisible(row: Int) = row - scrollOrigin in 0 until visibleRows

    /** The bounds of all of [formula]'s cells. */
    fun block(formula: ScreenFormula): Rectangle = formula.runs.map(::rectangle).reduce(Rectangle::union)
}

/** What formulas take from the terminal; [baseline] is below a cell's top, and [textAreaRight] is in panel pixels. */
data class FormulaStyle(
    val foreground: Color,
    val fontSize: Float,
    val baseline: Int,
    val textAreaRight: Int,
    val background: (CellRun) -> Color,
)

/** A formula with its [source]; a cut formula's runs are the rows it has to itself, and a null source a lone closer. */
data class PlacedFormula(val formula: ScreenFormula, val source: String?, val isAloneOnItsRows: Boolean)

private const val SCRIPT_OVERHANG_ROWS = 0.2
private const val X_HEIGHT_MATCHING_SCALE = 1.15f
private const val HOVER_SLOP_PX = 2

private val log = Logger.getInstance("#com.github.vgirotto.prism.toolwindow.math.FormulaPainter")
private val paintFailureLogged = AtomicBoolean()

/** Where JediTerm draws text below a cell's top, as `TerminalPanel.establishFontMetrics` computes it. */
fun textBaseline(cellHeight: Int, fontHeight: Int, descent: Int): Int {
    val gap = maxOf(0, (cellHeight - fontHeight) / 2 * 2)
    return cellHeight - gap / 2 - descent
}

/** Where [placed] is drawn, grown by [HOVER_SLOP_PX]: its block to the text's right edge if centred there, else its runs. */
fun hitAreas(placed: PlacedFormula, geometry: CellGeometry, textAreaRight: Int): List<Rectangle> {
    val formula = placed.formula
    val areas = if (formula.display && placed.isAloneOnItsRows) {
        listOf(toTextAreaRight(geometry.block(formula), textAreaRight))
    } else {
        formula.runs.map(geometry::rectangle)
    }
    return areas.onEach { it.grow(HOVER_SLOP_PX, HOVER_SLOP_PX) }
}

/** Paints each formula over its visible rows; one without a source, or that fails to typeset, keeps its terminal text. */
fun paintFormulas(graphics: Graphics2D, formulas: List<PlacedFormula>, geometry: CellGeometry, style: FormulaStyle) {
    for (placed in formulas) {
        if (placed.formula.runs.none { geometry.isVisible(it.row) }) continue
        val g = graphics.create() as Graphics2D
        try {
            g.clipRect(0, 0, Int.MAX_VALUE, geometry.visibleRows * geometry.cellHeight)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            when {
                placed.formula.cutBy != null -> paintCutBlock(g, placed, geometry, style)
                placed.formula.display && placed.isAloneOnItsRows -> paintDisplayBlock(g, placed, geometry, style)
                else -> paintInlineStrip(g, placed, geometry, style)
            }
        } catch (e: Exception) {
            if (paintFailureLogged.compareAndSet(false, true)) log.warn("Cannot paint `${placed.source}`", e)
        } finally {
            g.dispose()
        }
    }
}

private fun mathSize(style: FormulaStyle) = style.fontSize * X_HEIGHT_MATCHING_SCALE

private fun toTextAreaRight(block: Rectangle, textAreaRight: Int) =
    Rectangle(block.x, block.y, maxOf(block.width, textAreaRight - block.x), block.height)

private fun paintDisplayBlock(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle) {
    val icon = FormulaTypesetter.icon(placed.source ?: return, display = true, mathSize(style)) ?: return
    val shown = toTextAreaRight(geometry.block(placed.formula), style.textAreaRight)
    paintCentred(g, icon, shown, shown, style.background(placed.formula.runs.first()), geometry, style)
}

private fun paintCutBlock(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle) {
    val formula = placed.formula
    val source = placed.source
    if (source == null) {
        for (run in formula.runs) fillRun(g, run, geometry, style)
        return
    }
    val icon = FormulaTypesetter.icon(source, display = true, mathSize(style)) ?: return
    val shown = toTextAreaRight(geometry.block(formula), style.textAreaRight)
    val fullHeight = (source.lines().size + 2) * geometry.cellHeight
    val top = if (formula.cutBy == ViewportEdge.TOP) {
        geometry.rectangle(formula.runs.last()).let { closer -> closer.y + closer.height - fullHeight }
    } else {
        geometry.rectangle(formula.runs.first()).y
    }
    val layout = Rectangle(shown.x, top, shown.width, fullHeight)
    paintCentred(g, icon, shown, layout, style.background(formula.runs.first()), geometry, style)
}

private fun paintCentred(
    g: Graphics2D,
    icon: TeXIcon,
    shown: Rectangle,
    layout: Rectangle,
    background: Color,
    geometry: CellGeometry,
    style: FormulaStyle,
) {
    val scale = minOf(
        1.0,
        (layout.width - geometry.cellWidth).toDouble() / icon.iconWidth,
        layout.height.toDouble() / icon.iconHeight,
    )
    g.color = background
    g.fillRect(shown.x, shown.y, shown.width, shown.height)
    g.clipRect(shown.x, shown.y, shown.width, shown.height)
    g.translate(
        layout.x + (layout.width - icon.iconWidth * scale) / 2,
        layout.y + (layout.height - icon.iconHeight * scale) / 2,
    )
    g.scale(scale, scale)
    icon.setForeground(style.foreground)
    icon.paintIcon(null, g, 0, 0)
}

private fun paintInlineStrip(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle) {
    val source = placed.source ?: return
    val inlineSource = FormulaTypesetter.slashFractions(source)
    val icon = FormulaTypesetter.icon(inlineSource, display = false, mathSize(style)) ?: return
    val runs = placed.formula.runs.map(geometry::rectangle)
    val slices = runs.firstOrNull { it.width >= icon.iconWidth }?.let(::listOf) ?: runs
    val overhang = (geometry.cellHeight * SCRIPT_OVERHANG_ROWS).toInt()
    val ascent = (icon.iconHeight - icon.iconDepth).coerceAtLeast(1)
    val depth = icon.iconDepth.coerceAtLeast(1)
    val scale = minOf(
        1.0,
        slices.sumOf { it.width }.toDouble() / icon.iconWidth,
        (style.baseline + overhang).toDouble() / ascent,
        (geometry.cellHeight - style.baseline + overhang).toDouble() / depth,
    )
    for (run in placed.formula.runs) fillRun(g, run, geometry, style)
    icon.setForeground(style.foreground)
    var drawnWidth = 0
    for (slice in slices) {
        val sliceGraphics = g.create() as Graphics2D
        try {
            sliceGraphics.clipRect(slice.x, slice.y - overhang, slice.width, slice.height + 2 * overhang)
            sliceGraphics.translate(slice.x - drawnWidth.toDouble(), slice.y + style.baseline - ascent * scale)
            sliceGraphics.scale(scale, scale)
            icon.paintIcon(null, sliceGraphics, 0, 0)
        } finally {
            sliceGraphics.dispose()
        }
        drawnWidth += slice.width
        if (drawnWidth >= icon.iconWidth * scale) break
    }
}

private fun fillRun(g: Graphics2D, run: CellRun, geometry: CellGeometry, style: FormulaStyle) {
    g.color = style.background(run)
    val cells = geometry.rectangle(run)
    g.fillRect(cells.x, cells.y, cells.width, cells.height)
}
