package com.github.vgirotto.prism.toolwindow.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScreenFormulasTest {
    private fun rows(vararg lines: String) = lines.mapIndexed { row, text -> ScreenRow(row, text, false) }

    private val aligned = """\begin{aligned} a &= b \\ c &= d \end{aligned}"""
    private val endingWith = { fragment: String, _: ViewportEdge -> aligned.takeIf { it.endsWith(fragment) } }
    private val startingWith = { fragment: String, _: ViewportEdge -> aligned.takeIf { it.startsWith(fragment) } }

    @Test
    fun `an inline formula in a sentence covers its delimiters`() {
        val line = """So the standard error is $\sigma/\sqrt{n}$. To halve it"""
        val formulas = findScreenFormulas(rows(line))
        assertEquals(listOf("""\sigma/\sqrt{n}"""), formulas.map { it.screenText })
        assertEquals(listOf(CellRun(0, line.indexOf('$'), line.lastIndexOf('$') + 1)), formulas.single().runs)
        assertEquals(false, formulas.single().display)
    }

    @Test
    fun `a formula the agent wrapped onto the next row is one formula`() {
        val formulas = findScreenFormulas(rows("""  so $\mathrm{Var}(aX) =""", """  a^2\mathrm{Var}(X)$ holds"""))
        assertEquals(listOf("""\mathrm{Var}(aX) = a^2\mathrm{Var}(X)"""), formulas.map { it.screenText })
        assertEquals(listOf(0, 1), formulas.single().runs.map { it.row })
    }

    @Test
    fun `a soft-wrapped row continues without a space`() {
        val rows = listOf(ScreenRow(0, """x is $\alpha+\b""", true), ScreenRow(1, "eta$ here", false))
        assertEquals(listOf("""\alpha+\beta"""), findScreenFormulas(rows).map { it.screenText })
    }

    @Test
    fun `currency is not math`() {
        assertEquals(emptyList<ScreenFormula>(), findScreenFormulas(rows("it costs $5 and $10 more")))
    }

    @Test
    fun `a long paragraph after a dollar sign or a long formula is matched without overflowing the stack`() {
        val long = "x + ".repeat(5000) + "y"
        assertEquals(emptyList<ScreenFormula>(), findScreenFormulas(rows("it costs \$5 and $long")))
        assertEquals(listOf(long), findScreenFormulas(rows("so \$$long\$ holds")).map { it.screenText })
        assertEquals(listOf("\\a".repeat(3000)), delimitedFormulas("\$" + "\\a".repeat(3000) + "\$").map { it.content })
    }

    @Test
    fun `a multi-line display formula covers all its rows`() {
        val formulas = findScreenFormulas(
            rows("  $$", """  \begin{aligned}""", """  a &= b \\""", "  c &= d", """  \end{aligned}""", "  $$"),
        )
        assertEquals(listOf(aligned), formulas.map { it.screenText })
        assertEquals((0..5).toList(), formulas.single().runs.map { it.row })
        assertEquals(true, formulas.single().display)
    }

    @Test
    fun `parenthesis and bracket delimiters are found`() {
        val formulas = findScreenFormulas(rows("""inline \(x^2\) and""", "", """\[ y = 1 \]"""))
        assertEquals(listOf(false to "x^2", true to "y = 1"), formulas.map { it.display to it.screenText })
    }

    @Test
    fun `a formula cut at the top is completed below the header row`() {
        val formulas = findScreenFormulas(
            rows("> Without tools, explain", """  c &= d""", """  \end{aligned}""", "  $$", "", "  so \$x\$ holds"),
            openTop = true,
            completeFragment = endingWith,
        )
        assertEquals(listOf(ViewportEdge.TOP, null), formulas.map { it.cutBy })
        assertEquals("""c &= d \end{aligned}""", formulas[0].screenText)
        assertEquals(aligned, formulas[0].completedSource)
        assertEquals(listOf(1, 2, 3), formulas[0].runs.map { it.row })
    }

    @Test
    fun `a formula cut at the bottom takes the longest prefix that completes, leaving the pill row`() {
        val formulas = findScreenFormulas(
            rows("  intro", "", "  $$", """  \begin{aligned}""", """  a &= b \\""", "  >> accept edits on"),
            openBottom = true,
            completeFragment = startingWith,
        )
        assertEquals(listOf(ViewportEdge.BOTTOM), formulas.map { it.cutBy })
        assertEquals("""\begin{aligned} a &= b \\""", formulas.single().screenText)
        assertEquals(listOf(2, 3, 4), formulas.single().runs.map { it.row })
    }

    @Test
    fun `a closing delimiter alone is a cut with nothing to complete`() {
        val formulas = findScreenFormulas(
            rows("> Without tools, explain", "  $$", "", "  then $$ x $$"),
            openTop = true,
            completeFragment = { _, _ -> null },
        )
        assertEquals(listOf(ViewportEdge.TOP, null), formulas.map { it.cutBy })
        assertEquals(null, formulas[0].completedSource)
        assertEquals(listOf(CellRun(1, 2, 4)), formulas[0].runs)
        assertEquals("x", formulas[1].screenText)
    }

    @Test
    fun `a fragment nothing completes stays as text`() {
        val formulas = findScreenFormulas(
            rows("  \\end{aligned} \$\$ then \$y\$"),
            openTop = true,
            completeFragment = { _, _ -> null },
        )
        assertEquals(listOf(null to "y"), formulas.map { it.cutBy to it.screenText })
    }

    @Test
    fun `without an open edge an unpaired delimiter is ignored`() {
        assertEquals(emptyList<ScreenFormula>(), findScreenFormulas(rows("""  x \end{aligned}""", "  $$")))
    }
}
