package com.github.vgirotto.prism.toolwindow.math

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jediterm.core.compatibility.Point
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.model.CharBuffer
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalSelection
import com.jediterm.terminal.model.TerminalTextBuffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import javax.swing.JPanel

class FormulaOverlayTest {
    @TempDir
    lateinit var dir: Path

    private val aligned = """\begin{aligned} a &= b \\ c &= d \end{aligned}"""
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val buffer = TerminalTextBuffer(40, 60, StyleState())
    private var transcript: Path? = null
    private val overlay = FormulaOverlay(buffer, JPanel(), { transcript?.toString() }, { false }, { it.run() }, scheduler)

    @AfterEach
    fun tearDown() {
        overlay.dispose()
        scheduler.shutdownNow()
    }

    private fun write(row: Int, text: String) = buffer.writeString(0, row + 1, CharBuffer(text))

    private fun view(scrollOrigin: Int = 0, rows: Int = 10) =
        TerminalView(8, 16, 0, scrollOrigin, rows * 16, Color.BLACK, 13f, baseline = 12)

    private fun paint(view: TerminalView = view(), selection: TerminalSelection? = null): List<String?> {
        val image = BufferedImage(320, 320, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        overlay.paint(g, view, selection)
        g.dispose()
        return overlay.painted.map { it.source }
    }

    private fun transcriptSays(vararg replies: String) {
        val lines = replies.map { reply ->
            JsonObject().apply {
                addProperty("type", "assistant")
                val text = JsonObject().apply { addProperty("type", "text"); addProperty("text", reply) }
                add("message", JsonObject().apply { add("content", JsonArray().apply { add(text) }) })
            }.toString() + "\n"
        }
        transcript = dir.resolve("chat.jsonl").also { Files.writeString(it, lines.joinToString("")) }
        overlay.refreshTranscript()
    }

    @Test
    fun `formulas are found again only when the buffer, the view or the transcript changes`() {
        write(0, "so \$x\$ holds")
        paint()
        paint()
        assertEquals(1, overlay.findings)
        write(1, "more")
        paint()
        paint(view(scrollOrigin = 3))
        paint(view(scrollOrigin = 3, rows = 5))
        assertEquals(4, overlay.findings)
        transcriptSays("\$x\$")
        paint(view(scrollOrigin = 3, rows = 5))
        assertEquals(5, overlay.findings)
        assertEquals(listOf("x"), paint())
    }

    @Test
    fun `a display block's room is the blank rows around it, shared with a facing display block`() {
        val rows = listOf("text", "", "\$\$a\$\$", "", "", "\$\$b\$\$", "text", "", "  \$\$c\$\$ and text")
        val rowText = { row: Int -> rows.getOrNull(row) }
        val found = findScreenFormulas(rows.mapIndexed { row, cells -> ScreenRow(row, cells, wrapsIntoNext = false) })
        val rooms = placeFormulas(found, rowText) { it }.associate { it.source to it.room }
        assertEquals(DisplayRoom(blankAbove = 1, blankBelow = 2, facesDisplayBelow = true), rooms["a"])
        assertEquals(DisplayRoom(blankAbove = 2, blankBelow = 0, facesDisplayAbove = true), rooms["b"])
        assertEquals(DisplayRoom(), rooms["c"])
    }

    @Test
    fun `a selection in the blank rows a display formula is drawn over keeps it from being painted`() {
        write(0, "text")
        write(2, "\$\$\\dfrac{a}{\\dfrac{b}{c}}\$\$")
        write(4, "text")
        transcriptSays("\$\$\\dfrac{a}{\\dfrac{b}{c}}\$\$")
        assertEquals(listOf("\\dfrac{a}{\\dfrac{b}{c}}"), paint())
        assertEquals(emptyList<String?>(), paint(selection = TerminalSelection(Point(20, 1), Point(25, 1))))
    }

    @Test
    fun `a display formula sharing its row with text is not alone on it`() {
        write(0, "  $$ x + y $$")
        write(1, "see $$ x - y $$ here")
        transcriptSays("$$ x + y $$ and $$ x - y $$")
        paint()
        assertEquals(listOf(true, false), overlay.painted.map { it.isAloneOnItsRows })
    }

    @Test
    fun `a cut formula is completed once its source reaches the transcript`() {
        buffer.useAlternateBuffer(true)
        write(0, "  c &= d")
        write(1, """  \end{aligned}""")
        write(2, "  $$")
        assertEquals(listOf(null), paint())
        transcriptSays("$$$aligned$$")
        assertEquals(listOf(aligned), paint())
        assertEquals(listOf(0, 1, 2), overlay.painted.single().formula.runs.map { it.row })
    }

    @Test
    fun `in the alternate screen rows above 0 are not read, and both edges are open`() {
        buffer.historyBuffer.addNewLine(TextStyle.EMPTY, CharBuffer("  $$ x"))
        buffer.useAlternateBuffer(true)
        write(0, "  y")
        write(1, "  $$")
        write(3, "  $$")
        write(4, """  \begin{aligned}""")
        write(5, """  a &= b \\     Jump to bottom""")
        transcriptSays("$$ x y $$", "$$$aligned$$")
        paint()
        assertEquals(listOf(ViewportEdge.TOP, ViewportEdge.BOTTOM), overlay.painted.map { it.formula.cutBy })
        assertEquals(listOf(null, aligned), overlay.painted.map { it.source })
        assertEquals(listOf(3, 4), overlay.painted[1].formula.runs.map { it.row })
    }

    @Test
    fun `a formula written into an erased row is found`() {
        buffer.getLine(0).clearArea(0, buffer.width, TextStyle.EMPTY)
        buffer.writeString(6, 1, CharBuffer("so \$x\$"))
        transcriptSays("\$x\$")
        assertEquals(listOf("x"), paint())
        assertEquals(listOf(CellRun(0, 9, 12)), overlay.painted.single().formula.runs)
    }

    @Test
    fun `rows read stay within the current screen's rows`() {
        assertEquals(0..9, rowsToRead(fullscreen = false, historyLines = 0, height = 10, scrollOrigin = 0, visibleRows = 10))
        assertEquals(-80..-10, rowsToRead(fullscreen = false, historyLines = 100, height = 10, scrollOrigin = -50, visibleRows = 10))
        assertEquals(0..9, rowsToRead(fullscreen = true, historyLines = 100, height = 10, scrollOrigin = 0, visibleRows = 10))
    }

    @Test
    fun `a centred display formula is not painted when the selection touches the blank cells beside its source`() {
        write(0, "  $$ x + y $$")
        transcriptSays("$$ x + y $$")
        assertEquals(listOf("x + y"), paint())
        assertEquals(emptyList<String?>(), paint(selection = TerminalSelection(Point(30, 0), Point(35, 0))))
    }

    @Test
    fun `a formula under the pointer or touched by the selection is not painted`() {
        write(0, "so \$x\$ and \$y\$")
        transcriptSays("\$x\$ \$y\$")
        assertEquals(listOf("x", "y"), paint())
        overlay.pointerMoved(java.awt.Point(4 * 8 + 4, 8))
        assertEquals(listOf("y"), paint())
        overlay.pointerMoved(null)
        assertEquals(listOf("x"), paint(selection = TerminalSelection(Point(12, 0), Point(13, 0))))
    }
}
