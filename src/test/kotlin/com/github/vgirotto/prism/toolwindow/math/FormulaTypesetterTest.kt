package com.github.vgirotto.prism.toolwindow.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class FormulaTypesetterTest {

    @ParameterizedTest
    @ValueSource(
        strings = [
            """\begin{aligned} a &= b & c &= d \\ e &= f & g &= h \end{aligned}""",
            """\begin{split} I &= \int_0^1 x\,dx \\ &= \tfrac{1}{2} \end{split}""",
            """\dfrac{1}{2} + \operatorname{Var}(X)""",
            """\begin{align*} a &= b \\ c &= d \end{align*}""",
            """\operatorname*{arg\,max}_x f(x)""",
        ],
    )
    fun `typesets the amsmath forms agents write`(source: String) {
        assertNotNull(FormulaTypesetter.icon(source, display = true, size = 20f))
    }

    @Test
    fun `a typeset formula is served from the cache`() {
        val first = FormulaTypesetter.icon("x^2 + y^2", display = false, size = 14f)
        assertSame(first, FormulaTypesetter.icon("x^2 + y^2", display = false, size = 14f))
    }

    @Test
    fun `a command JLaTeXMath does not know gives null`() {
        assertNull(FormulaTypesetter.icon("""\notacommand{x}""", display = false, size = 14f))
        assertNull(FormulaTypesetter.icon("""\notacommand{x}""", display = false, size = 14f))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """\includegraphics{missing.png}""",
            """\newcommand{\half}{\frac{1}{2}} \half""",
            """\renewcommand{\alpha}{a} \alpha""",
            """\newenvironment{box}{[}{]} x""",
            """\DeclareMathOperator{\Tr}{Tr} \Tr A""",
            """\definecolor{ink}{rgb}{1,0,0} x""",
            """\jlmExternalFont{Serif} x""",
        ],
    )
    fun `a formula that would load a file or change JLaTeXMath's shared state is not typeset`(source: String) {
        assertNull(FormulaTypesetter.icon(source, display = false, size = 14f))
    }

    @Test
    fun `a fraction followed by a factor is parenthesised whole`() {
        assertEquals("""-{\left({1}/{2}\right)}e^{x}""", FormulaTypesetter.slashFractions("""-\frac{1}{2}e^{x}"""))
    }

    @Test
    fun `a fraction followed by a script or after a thin space is parenthesised whole`() {
        assertEquals("""{\left({2}/{3}\right)}^2""", FormulaTypesetter.slashFractions("""\frac{2}{3}^2"""))
        assertEquals("""{\left({1}/{2}\right)}\,e^x""", FormulaTypesetter.slashFractions("""\frac{1}{2}\,e^x"""))
    }

    @Test
    fun `a fraction divided into is parenthesised whole`() {
        assertEquals("""x / {\left({a}/{b}\right)}""", FormulaTypesetter.slashFractions("""x / \frac{a}{b}"""))
    }

    @Test
    fun `a fraction followed by an operator keeps no outer parentheses`() {
        assertEquals("""{{1}/{n}}\cdot x""", FormulaTypesetter.slashFractions("""\frac{1}{n}\cdot x"""))
    }

    @Test
    fun `a side of more than one token is parenthesised`() {
        assertEquals("""{{\left(a+b\right)}/{c}}""", FormulaTypesetter.slashFractions("""\frac{a+b}{c}"""))
    }

    @Test
    fun `nested fractions are rewritten`() {
        assertEquals(
            """{{\left({{1}/{2}}\right)}/{\left({{3}/{4}}\right)}}""",
            FormulaTypesetter.slashFractions("""\dfrac{\frac{1}{2}}{\tfrac{3}{4}}"""),
        )
    }

    @Test
    fun `a fraction without arguments is left as it is`() {
        assertEquals("""x = \frac""", FormulaTypesetter.slashFractions("""x = \frac"""))
    }
}
