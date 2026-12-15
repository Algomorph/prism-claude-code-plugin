package com.github.vgirotto.prism.toolwindow.math

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jediterm.terminal.model.CharBuffer
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalTextBuffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import javax.swing.JPanel
import kotlin.math.ceil

/**
 * Renders chat text and its formulas on separate layers, as the terminal and the overlay draw them, and measures their
 * ink: no formula ink on text ink, the clearance around display formulas, and their sizes. Each render is written to
 * `build/reports/math-layout/` for a visual check.
 */
class DisplayLayoutRenderTest {
    @TempDir
    lateinit var dir: Path

    class Fixture(val name: String, val columns: Int, val reply: String, val staysText: Set<String> = emptySet()) {
        override fun toString() = name
    }

    private class Render(
        val formulas: BufferedImage,
        val text: BufferedImage,
        val painted: List<PlacedFormula>,
        val geometry: CellGeometry,
        val style: FormulaStyle,
        val displays: List<PlacedFormula>,
    )

    @ParameterizedTest(name = "{0} at {1} px, line spacing {2}")
    @MethodSource("cases")
    fun `display formulas fit their room without touching the text`(fixture: Fixture, fontSize: Int, lineSpacing: Double) {
        val render = render(fixture, fontSize, lineSpacing)
        val cell = render.geometry.cellHeight
        val report = StringBuilder("${fixture.name} ${fontSize}px ls$lineSpacing cell ${render.geometry.cellWidth}x$cell\n")

        val overlaps = inkPixels(render.formulas).count { (x, y) -> isInk(render.text.getRGB(x, y)) }
        assertEquals(0, overlaps, "formula ink on text ink")

        val drawnDisplays = render.painted.filter { it.formula.display && it.isAloneOnItsRows && it.formula.cutBy == null }
        val expectedDrawn = render.displays.filter { it.source !in fixture.staysText }
        assertEquals(expectedDrawn.map { it.source }, drawnDisplays.map { it.source }, "display formulas drawn")

        for (placed in drawnDisplays) {
            val layout = displayLayout(placed, render.geometry, render.style)!!
            assertTrue(layout.size in DISPLAY_MIN_SIZE..DISPLAY_MAX_SIZE, "size ${layout.size}")
            val ink = inkPixels(render.formulas).filter { (x, y) -> layout.area.contains(x, y) }
            val top = ink.minOf { it.second }
            val bottom = ink.maxOf { it.second }
            assertTrue(ink.all { (x, _) -> x < render.style.textAreaRight }, "ink inside the text area")

            val others = inkPixels(render.formulas).filterNot { (x, y) -> layout.area.contains(x, y) }
            val textInk = inkPixels(render.text)
            val textAbove = top - (textInk.filter { it.second < top }.maxOfOrNull { it.second } ?: Int.MIN_VALUE / 2) - 1
            val textBelow = (textInk.filter { it.second > bottom }.minOfOrNull { it.second } ?: Int.MAX_VALUE / 2) - bottom - 1
            val formulaAbove = top - (others.filter { it.second < top }.maxOfOrNull { it.second } ?: Int.MIN_VALUE / 2) - 1
            val formulaBelow = (others.filter { it.second > bottom }.minOfOrNull { it.second } ?: Int.MAX_VALUE / 2) - bottom - 1
            report.append(
                "  %-40s size %.2f%s, ink %.2f rows, clear of text %s / %s rows, of formulas %s / %s rows\n".format(
                    placed.source!!.take(40), layout.size, if (layout.keepsMargins) "" else " (margins given up)",
                    (bottom - top + 1).toDouble() / cell, rows(textAbove, cell), rows(textBelow, cell),
                    rows(formulaAbove, cell), rows(formulaBelow, cell),
                ),
            )
            if (layout.keepsMargins) {
                // A side without blank rows has no gap to keep a margin in; there only the overlap check applies.
                fun margin(blank: Int) = if (blank > 0) DISPLAY_MARGIN_ROWS * cell - 1 else Double.NEGATIVE_INFINITY
                val above = margin(placed.room.blankAbove)
                val below = margin(placed.room.blankBelow)
                assertTrue(textAbove >= above && textBelow >= below, "clear of text: $textAbove / $textBelow px")
                // An inline formula's scripts may reach 0.2 row past its row into the gap.
                assertTrue(
                    formulaAbove >= above - 0.2 * cell && formulaBelow >= below - 0.2 * cell,
                    "clear of formulas: $formulaAbove / $formulaBelow px",
                )
            }
        }
        println(report)
        save(render, fixture, fontSize, lineSpacing)
    }

    @ParameterizedTest(name = "{0} at {1} px, line spacing {2}")
    @MethodSource("jPointCases")
    fun `one-line display formulas between paragraphs are drawn at least at the text's size`(
        fixture: Fixture,
        fontSize: Int,
        lineSpacing: Double,
    ) {
        val render = render(fixture, fontSize, lineSpacing)
        val sizes = render.painted.filter { it.formula.display }.map { displayLayout(it, render.geometry, render.style)!!.size }
        assertEquals(2, sizes.size)
        assertTrue(sizes.all { it >= 1.0 }, "sizes $sizes")
    }

    private fun rows(px: Int, cell: Int) = if (px > 10_000) "-" else "%.2f".format(px.toDouble() / cell)

    private fun render(fixture: Fixture, fontSize: Int, lineSpacing: Double): Render {
        val font = Font(Font.MONOSPACED, Font.PLAIN, fontSize)
        val metrics = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().run {
            hints(this)
            getFontMetrics(font).also { dispose() }
        }
        val cellWidth = metrics.charWidth('W')
        val cellHeight = ceil(metrics.height * lineSpacing).toInt()
        val baseline = textBaseline(cellHeight, metrics.height, metrics.descent)
        val rows = wrap(fixture.reply, fixture.columns)

        val buffer = TerminalTextBuffer(fixture.columns, rows.size, StyleState())
        rows.forEachIndexed { row, text -> if (text.isNotEmpty()) buffer.writeString(0, row + 1, CharBuffer(text)) }
        val transcript = dir.resolve("chat.jsonl")
        Files.writeString(transcript, transcriptLine(fixture.reply))
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val panel = JPanel().apply { background = Color(0, 0, 0, 0) }
        val overlay = FormulaOverlay(buffer, panel, { transcript.toString() }, { false }, { it.run() }, scheduler)
        try {
            overlay.refreshTranscript()
            val view = TerminalView(cellWidth, cellHeight, 0, 0, rows.size * cellHeight, Color.WHITE, fontSize.toFloat(), baseline)
            val width = fixture.columns * cellWidth
            val height = rows.size * cellHeight
            val formulas = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            formulas.createGraphics().apply { overlay.paint(this, view, null) }.dispose()
            val painted = overlay.painted
            val hidden = painted.flatMap { it.formula.runs }
            val text = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            text.createGraphics().apply {
                hints(this)
                this.font = font
                color = Color.LIGHT_GRAY
                rows.forEachIndexed { row, cells ->
                    cells.forEachIndexed { column, char ->
                        val isHidden = hidden.any { it.row == row && column in it.startColumn until it.endColumn }
                        if (!isHidden && !char.isWhitespace()) drawString(char.toString(), column * cellWidth, row * cellHeight + baseline)
                    }
                }
            }.dispose()
            val geometry = CellGeometry(cellWidth, cellHeight, 0, 0, rows.size)
            val style = FormulaStyle(Color.WHITE, fontSize.toFloat(), baseline, width) { Color(0, 0, 0, 0) }
            val found = findScreenFormulas(rows.mapIndexed { row, cells -> ScreenRow(row, cells, wrapsIntoNext = false) })
            val sources = TranscriptFormulas({ transcript.toString() }, { it.run() }) {}.apply { refresh() }
            val displays = placeFormulas(found, rows::getOrNull, sources::sourceFor)
                .filter { it.formula.display && it.isAloneOnItsRows }
            return Render(formulas, text, painted, geometry, style, displays)
        } finally {
            overlay.dispose()
            scheduler.shutdownNow()
        }
    }

    private fun hints(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF)
    }

    private fun isInk(argb: Int) = argb ushr 24 > 40

    private fun inkPixels(image: BufferedImage) = sequence {
        for (y in 0 until image.height) for (x in 0 until image.width) if (isInk(image.getRGB(x, y))) yield(x to y)
    }.toList()

    private fun save(render: Render, fixture: Fixture, fontSize: Int, lineSpacing: Double) {
        val out = BufferedImage(render.text.width, render.text.height, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            color = Color(0x1E, 0x1F, 0x22)
            fillRect(0, 0, out.width, out.height)
            drawImage(render.text, 0, 0, null)
            drawImage(render.formulas, 0, 0, null)
        }.dispose()
        val dir = File("build/reports/math-layout").apply { mkdirs() }
        ImageIO.write(out, "png", File(dir, "${fixture.name}-${fontSize}px-ls$lineSpacing.png"))
    }

    private fun transcriptLine(reply: String): String = JsonObject().apply {
        addProperty("type", "assistant")
        val text = JsonObject().apply { addProperty("type", "text"); addProperty("text", reply) }
        add("message", JsonObject().apply { add("content", JsonArray().apply { add(text) }) })
    }.toString() + "\n"

    companion object {
        private val J_POINT = Fixture(
            "j-point",
            110,
            """
            There are three standard ways to define the J point mathematically. I'd use the first and fall back to the second.

            Setup. Let ${'$'}x(t)${'$'} be the beat on the best view. Differentiate a smoothed copy rather than the raw trace, since raw derivatives amplify noise:

            ${'$'}${'$'}x_\sigma = g_\sigma * x, \qquad \sigma \approx 4\text{–}8\ \text{ms}${'$'}${'$'}

            Here ${'$'}g_\sigma${'$'} is a Gaussian; a Savitzky-Golay filter does the same job. Let ${'$'}t_R${'$'} be the R peak and ${'$'}t_T${'$'} the T peak. With no S, the R downstroke stays above the baseline. The steepest point of the downstroke is

            ${'$'}${'$'}t_d = \arg\min_{t \in (t_R,\, t_T)} x_\sigma'(t),${'$'}${'$'}

            and ${'$'}s_{\max} = |x_\sigma'(t_d)|${'$'} is its slope.
            """.trimIndent(),
        )

        private val FIXTURES = listOf(
            J_POINT,
            Fixture(
                "tall-blocks",
                90,
                """
                A sum with a fraction, then an integral:

                ${'$'}${'$'}\sum_{i=1}^{n} \frac{a_i}{b_i} = \int_0^1 f(x)\,dx${'$'}${'$'}

                An aligned block, written with its delimiters on rows of their own:

                ${'$'}${'$'}
                \begin{aligned} a &= b + c \\ d &= e \end{aligned}
                ${'$'}${'$'}

                And a matrix:

                ${'$'}${'$'}\begin{pmatrix} a & b \\ c & d \end{pmatrix}${'$'}${'$'}

                That is all.
                """.trimIndent(),
            ),
            Fixture(
                "no-room",
                90,
                """
                A short formula squeezed between two lines:
                ${'$'}${'$'}x + y = z${'$'}${'$'}
                and the text goes on right below it.

                A tall formula squeezed the same way:
                ${'$'}${'$'}\sum_{i=1}^{n} \frac{a_i}{b_i}${'$'}${'$'}
                stays as text.
                """.trimIndent(),
                staysText = setOf("""\sum_{i=1}^{n} \frac{a_i}{b_i}"""),
            ),
            Fixture(
                "adjacent",
                90,
                """
                Two display formulas one blank row apart:

                ${'$'}${'$'}\int_0^1 f(x)\,dx${'$'}${'$'}

                ${'$'}${'$'}\sum_{k=0}^{\infty} \frac{x^k}{k!}${'$'}${'$'}

                and text after them.
                """.trimIndent(),
            ),
            Fixture(
                "narrow",
                40,
                """
                A long formula in a narrow terminal:

                ${'$'}${'$'}f(x) = a_0 + a_1 x + a_2 x^2 + a_3 x^3 + a_4 x^4 + a_5 x^5${'$'}${'$'}

                and text after it.
                """.trimIndent(),
            ),
        )

        private val SIZES = listOf(13, 28)
        private val LINE_SPACINGS = listOf(1.0, 1.2)

        @JvmStatic
        fun cases() = FIXTURES.flatMap { fixture ->
            SIZES.flatMap { size -> LINE_SPACINGS.map { spacing -> Arguments.of(fixture, size, spacing) } }
        }

        @JvmStatic
        fun jPointCases() = SIZES.flatMap { size -> LINE_SPACINGS.map { spacing -> Arguments.of(J_POINT, size, spacing) } }

        /** The reply's lines as the terminal shows them: each wrapped at [columns] by words, blank lines kept. */
        fun wrap(reply: String, columns: Int): List<String> = reply.lines().flatMap { line ->
            if (line.isBlank()) return@flatMap listOf("")
            val rows = mutableListOf<String>()
            var current = ""
            for (word in line.split(' ')) {
                var rest = word
                while (rest.isNotEmpty()) {
                    val candidate = if (current.isEmpty()) rest else "$current $rest"
                    when {
                        candidate.length <= columns -> { current = candidate; rest = "" }
                        current.isNotEmpty() -> { rows += current; current = "" }
                        else -> { rows += rest.take(columns); rest = rest.drop(columns) }
                    }
                }
            }
            rows + current
        }
    }
}
