package com.github.vgirotto.prism.toolwindow.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage
import kotlin.math.abs

class FormulaPainterTest {
    private val geometry = CellGeometry(cellWidth = 8, cellHeight = 16, insetX = 0, scrollOrigin = 0, visibleRows = 10)
    private val unpainted = Color(128, 128, 128).rgb
    private val style = FormulaStyle(Color.BLACK, 13f, baseline = 12, textAreaRight = 200, background = { Color.WHITE })

    private var drawn: List<PlacedFormula> = emptyList()

    private fun paint(
        vararg formulas: PlacedFormula,
        style: FormulaStyle = this.style,
        geometry: CellGeometry = this.geometry,
    ): BufferedImage {
        val image = BufferedImage(200, 160, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(unpainted)
        g.fillRect(0, 0, image.width, image.height)
        drawn = paintFormulas(g, formulas.toList(), geometry, style)
        g.dispose()
        return image
    }

    private fun display(source: String, vararg rows: Int, room: DisplayRoom = DisplayRoom()) = PlacedFormula(
        ScreenFormula(true, source, rows.map { CellRun(it, 0, 20) }), source, isAloneOnItsRows = true, room = room,
    )

    private val ownRow = Rectangle(0, 32, 200, 16)

    private fun pixels(image: BufferedImage) =
        (0 until image.height).flatMap { y -> (0 until image.width).map { x -> Triple(x, y, image.getRGB(x, y)) } }

    private fun isInk(rgb: Int) = Color(rgb).let { it.red + it.green + it.blue < 3 * 100 }

    private fun inline(source: String?, vararg runs: CellRun) =
        PlacedFormula(ScreenFormula(false, "x^2", runs.toList()), source, isAloneOnItsRows = false)

    @Test
    fun `an inline formula paints only its runs and their script overhang`() {
        val run = CellRun(2, 3, 10)
        val allowed = geometry.rectangle(run).apply { grow(0, 3) }
        val changed = pixels(paint(inline("x^2", run))).filter { it.third != unpainted }
        assertTrue(changed.any { isInk(it.third) })
        assertTrue(changed.all { (x, y) -> allowed.contains(x, y) })
    }

    @Test
    fun `each run is filled with its own background`() {
        val rowColours = mapOf(2 to Color.RED, 3 to Color.BLUE)
        val image = paint(
            inline("x", CellRun(2, 20, 25), CellRun(3, 0, 4)),
            style = style.copy(background = { rowColours.getValue(it.row) }),
        )
        assertEquals(Color.RED.rgb, image.getRGB(20 * 8, 3 * 16 - 1))
        val secondRun = geometry.rectangle(CellRun(3, 0, 4))
        assertTrue(pixels(image).filter { (x, y) -> secondRun.contains(x, y) }.all { it.third == Color.BLUE.rgb })
    }

    @Test
    fun `a display formula taller than its room is scaled down to fit, into the blank rows beside it`() {
        val source = """\dfrac{a}{\dfrac{b}{\dfrac{c}{d}}}"""
        val icon = FormulaTypesetter.icon(source, display = true, size = 13f)!!
        val placed = display(source, 3, 4, room = DisplayRoom(blankAbove = 1, blankBelow = 1))
        val layout = displayLayout(placed, geometry, style)!!
        assertEquals(Rectangle(0, 39, 200, 50), layout.area)
        assertEquals(50.0 / icon.iconHeight, layout.size, 1e-9)
        val ink = pixels(paint(placed)).filter { isInk(it.third) }
        assertTrue(ink.all { (x, y) -> layout.area.contains(x, y) })
        assertTrue(ink.minOf { it.second } < 48 && ink.maxOf { it.second } >= 80, "reaches into the blank rows")
    }

    @Test
    fun `the room is the formula's rows and the blank rows beside them, less the margins`() {
        fun area(room: DisplayRoom) = roomArea(ownRow, room, geometry.cellHeight, DISPLAY_MARGIN_ROWS)
        assertEquals(ownRow, area(DisplayRoom()))
        assertEquals(Rectangle(0, 23, 200, 34), area(DisplayRoom(blankAbove = 1, blankBelow = 1)))
        assertEquals(Rectangle(0, 28, 200, 24), area(DisplayRoom(1, 1, facesDisplayAbove = true, facesDisplayBelow = true)))
        assertEquals(Rectangle(0, 32 - 41, 200, 16 + 41), area(DisplayRoom(blankAbove = 3)))
    }

    @Test
    fun `a display formula stays centred on its own rows, shifted only as far as its room requires`() {
        assertEquals(Rectangle(0, 32, 200, 16), displayLayout(100, 10, ownRow, DisplayRoom(blankBelow = 10), geometry)!!.area)
        assertEquals(Rectangle(0, 32, 200, 24), displayLayout(100, 20, ownRow, DisplayRoom(blankBelow = 10), geometry)!!.area)
        assertEquals(Rectangle(0, 28, 200, 24), displayLayout(100, 20, ownRow, DisplayRoom(3, 3), geometry)!!.area)
    }

    @Test
    fun `a display formula is drawn at most 1_2 times the font size, and shrinks to fit its room`() {
        assertEquals(1.2, displayLayout(100, 10, ownRow, DisplayRoom(), geometry)!!.size)
        assertEquals(16.0 / 15, displayLayout(100, 15, ownRow, DisplayRoom(), geometry)!!.size, 1e-9)
        assertEquals((200.0 - 8) / 200, displayLayout(200, 10, ownRow, DisplayRoom(), geometry)!!.size, 1e-9)
    }

    @Test
    fun `below 0_8 a display formula gives up its margins to stay at 0_8, and otherwise stays as text`() {
        val room = DisplayRoom(blankAbove = 1, blankBelow = 1)
        assertEquals(DisplayLayout(Rectangle(0, 22, 200, 36), 0.8, keepsMargins = false), displayLayout(100, 45, ownRow, room, geometry))
        assertEquals(null, displayLayout(100, 61, ownRow, room, geometry))
        assertEquals(null, displayLayout(300, 10, ownRow, room, geometry))
        assertEquals(null, displayLayout(100, 30, ownRow, DisplayRoom(), geometry))
    }

    @Test
    fun `a display formula that doesn't fit at 0_8 is not drawn`() {
        val untouched = pixels(paint()).map { it.third }
        assertEquals(untouched, pixels(paint(display("""\dfrac{a}{\dfrac{b}{\dfrac{c}{d}}}""", 3))).map { it.third })
        assertEquals(emptyList<PlacedFormula>(), drawn)
    }

    @Test
    fun `a display formula alone on its rows is centred in the text area`() {
        val formula = ScreenFormula(true, "x + y", listOf(CellRun(1, 0, 2), CellRun(2, 0, 5), CellRun(3, 0, 2)))
        val ink = pixels(paint(PlacedFormula(formula, "x + y", isAloneOnItsRows = true))).filter { isInk(it.third) }
        val centre = (ink.minOf { it.first } + ink.maxOf { it.first }) / 2.0
        assertTrue(abs(centre - 100) <= geometry.cellWidth, "ink centred at $centre")
    }

    @Test
    fun `a display formula running past the last visible row paints nothing below it`() {
        val shown = geometry.copy(visibleRows = 4)
        val formula = ScreenFormula(true, "x + y", listOf(CellRun(3, 0, 2), CellRun(4, 0, 5), CellRun(5, 0, 2)))
        val changed = pixels(paint(PlacedFormula(formula, "x + y", isAloneOnItsRows = true), geometry = shown))
            .filter { it.third != unpainted }
        assertTrue(changed.isNotEmpty())
        assertTrue(changed.all { (_, y) -> y < 4 * shown.cellHeight })
    }

    @Test
    fun `a formula without a source or that fails to typeset is left as it is`() {
        val run = CellRun(2, 3, 10)
        val untouched = pixels(paint()).map { it.third }
        assertEquals(untouched, pixels(paint(inline(null, run))).map { it.third })
        assertEquals(untouched, pixels(paint(inline("""\notacommand{x}""", run))).map { it.third })
    }

    @Test
    fun `a formula cut at the top draws nothing above its first owned row`() {
        val formula = ScreenFormula(
            true, """\dfrac{b}{c}}""", listOf(CellRun(2, 0, 12), CellRun(3, 0, 2)), ViewportEdge.TOP, "",
        )
        val image = paint(PlacedFormula(formula, """\dfrac{a}{\dfrac{b}{c}}""", isAloneOnItsRows = true))
        val painted = pixels(image).filter { it.third != unpainted }
        assertTrue(painted.all { it.second >= 2 * 16 })
        assertTrue(painted.any { isInk(it.third) })
    }

    @Test
    fun `a lone closing delimiter is painted as its background`() {
        val closer = ScreenFormula(true, "", listOf(CellRun(1, 2, 4)), ViewportEdge.TOP)
        val painted = pixels(paint(PlacedFormula(closer, null, isAloneOnItsRows = true))).filter { it.third != unpainted }
        assertEquals(Rectangle(16, 16, 16, 16), painted.map { Rectangle(it.first, it.second, 1, 1) }.reduce(Rectangle::union))
        assertTrue(painted.all { it.third == Color.WHITE.rgb })
    }

    @Test
    fun `hit areas cover the text width for a display block, and the runs otherwise`() {
        val runs = listOf(CellRun(1, 2, 4), CellRun(2, 2, 6))
        val block = PlacedFormula(ScreenFormula(true, "x", runs), "x", isAloneOnItsRows = true)
        assertEquals(listOf(Rectangle(14, 14, 188, 36)), hitAreas(block, geometry, style))
        val shared = block.copy(isAloneOnItsRows = false)
        assertEquals(listOf(Rectangle(14, 14, 20, 20), Rectangle(14, 30, 36, 20)), hitAreas(shared, geometry, style))
        val roomy = block.copy(source = """\dfrac{a}{\dfrac{b}{c}}""", room = DisplayRoom(blankAbove = 1))
        assertEquals(listOf(Rectangle(14, 5, 188, 45)), hitAreas(roomy, geometry, style))
    }

    @Test
    fun `a cut formula that fits only below 0_8 is not drawn`() {
        val formula = ScreenFormula(true, "d}}}", listOf(CellRun(2, 0, 12)), ViewportEdge.TOP, "")
        val untouched = pixels(paint()).map { it.third }
        val image = paint(PlacedFormula(formula, """\dfrac{a}{\dfrac{b}{\dfrac{c}{\dfrac{d}{e}}}}""", isAloneOnItsRows = true))
        assertEquals(untouched, pixels(image).map { it.third })
    }

    @Test
    fun `the text baseline follows JediTerm's metrics at line spacing 1 and 1_2`() {
        assertEquals(13, textBaseline(cellHeight = 17, fontHeight = 17, descent = 4))
        assertEquals(15, textBaseline(cellHeight = 20, fontHeight = 17, descent = 4))
    }
}
