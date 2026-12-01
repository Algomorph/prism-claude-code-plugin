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

    private fun paint(
        vararg formulas: PlacedFormula,
        style: FormulaStyle = this.style,
        geometry: CellGeometry = this.geometry,
    ): BufferedImage {
        val image = BufferedImage(200, 160, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(unpainted)
        g.fillRect(0, 0, image.width, image.height)
        paintFormulas(g, formulas.toList(), geometry, style)
        g.dispose()
        return image
    }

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
    fun `a display formula taller than its block is scaled down to fit`() {
        val source = """\dfrac{a}{\dfrac{b}{\dfrac{c}{d}}}"""
        val icon = FormulaTypesetter.icon(source, display = true, size = 13f * 1.15f)!!
        val formula = ScreenFormula(true, source, listOf(CellRun(2, 0, 20), CellRun(3, 0, 20)))
        val image = paint(PlacedFormula(formula, source, isAloneOnItsRows = true))
        val ink = pixels(image).filter { it.third != unpainted && it.third != Color.WHITE.rgb }
        assertTrue(icon.iconHeight > 2 * geometry.cellHeight)
        assertTrue(ink.maxOf { it.first } - ink.minOf { it.first } < icon.iconWidth * 0.9, "scaled, not clipped")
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
        assertEquals(listOf(Rectangle(14, 14, 188, 36)), hitAreas(block, geometry, textAreaRight = 200))
        val shared = block.copy(isAloneOnItsRows = false)
        assertEquals(listOf(Rectangle(14, 14, 20, 20), Rectangle(14, 30, 36, 20)), hitAreas(shared, geometry, 200))
    }

    @Test
    fun `the text baseline follows JediTerm's metrics at line spacing 1 and 1_2`() {
        assertEquals(13, textBaseline(cellHeight = 17, fontHeight = 17, descent = 4))
        assertEquals(15, textBaseline(cellHeight = 20, fontHeight = 17, descent = 4))
    }
}
