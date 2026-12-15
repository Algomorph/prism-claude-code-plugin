package com.github.vgirotto.prism.toolwindow.math

import com.intellij.openapi.diagnostic.Logger
import org.scilab.forge.jlatexmath.TeXIcon
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.floor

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

/** The blank rows next to a display formula's rows, and whether another display formula faces it across them. */
data class DisplayRoom(
    val blankAbove: Int = 0,
    val blankBelow: Int = 0,
    val facesDisplayAbove: Boolean = false,
    val facesDisplayBelow: Boolean = false,
)

/** A formula with its [source]; a cut formula's runs are the rows it has to itself, and a null source a lone closer. */
data class PlacedFormula(
    val formula: ScreenFormula,
    val source: String?,
    val isAloneOnItsRows: Boolean,
    val room: DisplayRoom = DisplayRoom(),
)

/** Where a display formula is drawn centred, at [size] times the terminal font's size; [keepsMargins] is false at the floor. */
data class DisplayLayout(val area: Rectangle, val size: Double, val keepsMargins: Boolean)

const val DISPLAY_MIN_SIZE = 0.8
const val DISPLAY_MAX_SIZE = 1.2
const val DISPLAY_MARGIN_ROWS = 0.4

private const val SCRIPT_OVERHANG_ROWS = 0.2
private const val X_HEIGHT_MATCHING_SCALE = 1.15f
internal const val HOVER_SLOP_PX = 2

private val log = Logger.getInstance("#com.github.vgirotto.prism.toolwindow.math.FormulaPainter")
private val paintFailureLogged = AtomicBoolean()

/** Where JediTerm draws text below a cell's top, as `TerminalPanel.establishFontMetrics` computes it. */
fun textBaseline(cellHeight: Int, fontHeight: Int, descent: Int): Int {
    val gap = maxOf(0, (cellHeight - fontHeight) / 2 * 2)
    return cellHeight - gap / 2 - descent
}

/** [ownRows] grown into the blank rows [room] gives, keeping [marginRows] clear of text and sharing a gap with a display. */
internal fun roomArea(ownRows: Rectangle, room: DisplayRoom, cellHeight: Int, marginRows: Double): Rectangle {
    fun taken(blank: Int, facesDisplay: Boolean) =
        (maxOf(0.0, blank - marginRows).let { if (facesDisplay) it / 2 else it } * cellHeight).toInt()
    val top = ownRows.y - taken(room.blankAbove, room.facesDisplayAbove)
    val bottom = ownRows.y + ownRows.height + taken(room.blankBelow, room.facesDisplayBelow)
    return Rectangle(ownRows.x, top, ownRows.width, bottom - top)
}

/**
 * The size of an icon measured at the font's size, and the area it is centred in: [ownRows], grown to the icon's height
 * around their centre and shifted only as far as the room requires. Null when it doesn't fit at [DISPLAY_MIN_SIZE].
 */
fun displayLayout(iconWidth: Int, iconHeight: Int, ownRows: Rectangle, room: DisplayRoom, geometry: CellGeometry): DisplayLayout? {
    var keepsMargins = true
    var area = roomArea(ownRows, room, geometry.cellHeight, DISPLAY_MARGIN_ROWS)
    var size = fittingSize(iconWidth, iconHeight, area, geometry)
    if (size < DISPLAY_MIN_SIZE) {
        area = roomArea(ownRows, room, geometry.cellHeight, 0.0)
        if (fittingSize(iconWidth, iconHeight, area, geometry) < DISPLAY_MIN_SIZE) return null
        size = DISPLAY_MIN_SIZE
        keepsMargins = false
    }
    val height = iconHeight * size
    val top = (ownRows.centerY - height / 2).coerceIn(area.y.toDouble(), maxOf(area.y.toDouble(), area.y + area.height - height))
    // Fitting a side exactly leaves a rounding error that must not add a pixel row.
    val bottom = ceil(top + height - 1e-6).toInt()
    val band = Rectangle(ownRows.x, floor(top + 1e-6).toInt(), ownRows.width, bottom - floor(top + 1e-6).toInt())
    return DisplayLayout(ownRows.union(band), size, keepsMargins)
}

/** [displayLayout] for a display formula alone on its rows, or null when it stays as text. */
fun displayLayout(placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle): DisplayLayout? {
    val icon = FormulaTypesetter.icon(placed.source ?: return null, display = true, style.fontSize) ?: return null
    val ownRows = toTextAreaRight(geometry.block(placed.formula), style.textAreaRight)
    return displayLayout(icon.iconWidth, icon.iconHeight, ownRows, placed.room, geometry)
}

private fun fittingSize(iconWidth: Int, iconHeight: Int, area: Rectangle, geometry: CellGeometry) = minOf(
    DISPLAY_MAX_SIZE,
    (area.width - geometry.cellWidth).toDouble() / iconWidth,
    area.height.toDouble() / iconHeight,
)

/** Where [placed] is drawn, grown by [HOVER_SLOP_PX]: its display area if centred in one, else its runs. */
fun hitAreas(placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle): List<Rectangle> {
    val formula = placed.formula
    val areas = if (formula.display && placed.isAloneOnItsRows) {
        val block = toTextAreaRight(geometry.block(formula), style.textAreaRight)
        listOf(if (formula.cutBy == null) displayLayout(placed, geometry, style)?.area ?: block else block)
    } else {
        formula.runs.map(geometry::rectangle)
    }
    return areas.onEach { it.grow(HOVER_SLOP_PX, HOVER_SLOP_PX) }
}

/** Paints each formula over its visible rows and returns those drawn; the others keep their terminal text. */
fun paintFormulas(
    graphics: Graphics2D,
    formulas: List<PlacedFormula>,
    geometry: CellGeometry,
    style: FormulaStyle,
): List<PlacedFormula> {
    val drawn = mutableListOf<PlacedFormula>()
    for (placed in formulas) {
        if (placed.formula.runs.none { geometry.isVisible(it.row) }) continue
        val g = graphics.create() as Graphics2D
        try {
            g.clipRect(0, 0, Int.MAX_VALUE, geometry.visibleRows * geometry.cellHeight)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            val isDrawn = when {
                placed.formula.cutBy != null -> paintCutBlock(g, placed, geometry, style)
                placed.formula.display && placed.isAloneOnItsRows -> paintDisplayBlock(g, placed, geometry, style)
                else -> paintInlineStrip(g, placed, geometry, style)
            }
            if (isDrawn) drawn += placed
        } catch (e: Exception) {
            if (paintFailureLogged.compareAndSet(false, true)) log.warn("Cannot paint `${placed.source}`", e)
        } finally {
            g.dispose()
        }
    }
    return drawn
}

private fun mathSize(style: FormulaStyle) = style.fontSize * X_HEIGHT_MATCHING_SCALE

private fun toTextAreaRight(block: Rectangle, textAreaRight: Int) =
    Rectangle(block.x, block.y, maxOf(block.width, textAreaRight - block.x), block.height)

private fun paintDisplayBlock(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle): Boolean {
    val icon = FormulaTypesetter.icon(placed.source ?: return false, display = true, style.fontSize) ?: return false
    val layout = displayLayout(placed, geometry, style) ?: return false
    val ownRows = toTextAreaRight(geometry.block(placed.formula), style.textAreaRight)
    g.color = style.background(placed.formula.runs.first())
    g.fillRect(ownRows.x, ownRows.y, ownRows.width, ownRows.height)
    paintCentred(g, icon, layout.area, layout.area, layout.size, style)
    return true
}

private fun paintCutBlock(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle): Boolean {
    val formula = placed.formula
    val source = placed.source
    if (source == null) {
        for (run in formula.runs) fillRun(g, run, geometry, style)
        return true
    }
    val icon = FormulaTypesetter.icon(source, display = true, style.fontSize) ?: return false
    val shown = toTextAreaRight(geometry.block(formula), style.textAreaRight)
    val fullHeight = (source.lines().size + 2) * geometry.cellHeight
    val top = if (formula.cutBy == ViewportEdge.TOP) {
        geometry.rectangle(formula.runs.last()).let { closer -> closer.y + closer.height - fullHeight }
    } else {
        geometry.rectangle(formula.runs.first()).y
    }
    val layout = Rectangle(shown.x, top, shown.width, fullHeight)
    val size = fittingSize(icon.iconWidth, icon.iconHeight, layout, geometry)
    if (size < DISPLAY_MIN_SIZE) return false
    g.color = style.background(formula.runs.first())
    g.fillRect(shown.x, shown.y, shown.width, shown.height)
    paintCentred(g, icon, shown, layout, size, style)
    return true
}

/** Draws [icon] at [scale], centred in [layout] and clipped to [shown]. */
private fun paintCentred(g: Graphics2D, icon: TeXIcon, shown: Rectangle, layout: Rectangle, scale: Double, style: FormulaStyle) {
    g.clipRect(shown.x, shown.y, shown.width, shown.height)
    g.translate(
        layout.x + (layout.width - icon.iconWidth * scale) / 2,
        layout.y + (layout.height - icon.iconHeight * scale) / 2,
    )
    g.scale(scale, scale)
    icon.setForeground(style.foreground)
    icon.paintIcon(null, g, 0, 0)
}

private fun paintInlineStrip(g: Graphics2D, placed: PlacedFormula, geometry: CellGeometry, style: FormulaStyle): Boolean {
    val source = placed.source ?: return false
    val inlineSource = FormulaTypesetter.slashFractions(source)
    val icon = FormulaTypesetter.icon(inlineSource, display = false, mathSize(style)) ?: return false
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
    return true
}

private fun fillRun(g: Graphics2D, run: CellRun, geometry: CellGeometry, style: FormulaStyle) {
    g.color = style.background(run)
    val cells = geometry.rectangle(run)
    g.fillRect(cells.x, cells.y, cells.width, cells.height)
}
