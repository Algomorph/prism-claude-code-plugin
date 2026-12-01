package com.github.vgirotto.prism.toolwindow.math

import com.intellij.openapi.diagnostic.logger
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import org.scilab.forge.jlatexmath.TeXIcon
import java.util.Collections

/** Typesets LaTeX with JLaTeXMath, caching each icon; a formula it can't parse gives null. */
object FormulaTypesetter {
    private data class IconKey(val source: String, val display: Boolean, val size: Float)

    private const val CACHED_ICONS = 512

    private val log = logger<FormulaTypesetter>()
    private val loggedFailures = Collections.synchronizedSet(HashSet<String>())
    private val icons = Collections.synchronizedMap(object : LinkedHashMap<IconKey, TeXIcon?>(CACHED_ICONS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<IconKey, TeXIcon?>) = size > CACHED_ICONS
    })

    // These read files or URLs on the painting thread, or redefine commands and colours for every later formula.
    private val SIDE_EFFECTS = Regex("""\\(includegraphics|(re)?new(command|environment)|DeclareMathOperator|definecolor|jlm[A-Za-z]*)(?![A-Za-z])""")

    /** The typeset [source], in display or text style at [size] pixels, or null when JLaTeXMath can't or mustn't parse it. */
    fun icon(source: String, display: Boolean, size: Float): TeXIcon? {
        if (SIDE_EFFECTS.containsMatchIn(source)) return null
        val key = IconKey(source, display, size)
        synchronized(icons) {
            if (icons.containsKey(key)) return icons[key]
        }
        val icon = try {
            TeXFormula(withSupportedNames(source))
                .createTeXIcon(if (display) TeXConstants.STYLE_DISPLAY else TeXConstants.STYLE_TEXT, size)
        } catch (e: Exception) {
            if (loggedFailures.add(source)) log.info("Cannot typeset `$source`: ${e.message}")
            null
        }
        icons[key] = icon
        return icon
    }

    private val UNSUPPORTED_NAMES = listOf(
        Regex("""\\(begin|end)\{align\*}""") to """\\$1{align}""",
        Regex("""\\operatorname\*\{([^}]*)}""") to """\\mathop{\\mathrm{$1}}\\limits""",
    )

    private fun withSupportedNames(source: String): String =
        UNSUPPORTED_NAMES.fold(source) { text, (pattern, replacement) -> pattern.replace(text, replacement) }

    private val FRACTION = Regex("""\\[dt]?frac(?![a-zA-Z])""")
    private val SINGLE_TOKEN = Regex("""[A-Za-z0-9]|\\[A-Za-z]+""")
    private val THIN_SPACES = Regex("""^(\s|\\[,:;!])*""")
    private val SEPARATING_COMMAND =
        Regex("""^\\(right|cdot|times|leq?|geq?|neq?|approx|pm|mp|q?quad|to|[lc]?dots|end)(?![a-zA-Z])""")

    /** [source] with each `\frac{a}{b}` written as `a/b`, in parentheses wherever the slash would read ambiguously. */
    fun slashFractions(source: String): String {
        val out = StringBuilder()
        var at = 0
        while (at < source.length) {
            val command = FRACTION.find(source, at) ?: break
            out.append(source, at, command.range.first)
            val afterCommand = command.range.last + 1
            val numerator = argument(source, afterCommand)
            val denominator = numerator?.let { argument(source, it.end) }
            if (numerator == null || denominator == null) {
                out.append(command.value)
                at = afterCommand
                continue
            }
            val fraction = "${side(numerator.text)}/${side(denominator.text)}"
            val factorFollows = isFactor(source.substring(denominator.end).replaceFirst(THIN_SPACES, ""))
            val dividedInto = out.trimEnd().endsWith('/')
            out.append(if (factorFollows || dividedInto) "{\\left($fraction\\right)}" else "{$fraction}")
            at = denominator.end
        }
        if (at < source.length) out.append(source, at, source.length)
        return out.toString()
    }

    private fun isFactor(next: String): Boolean {
        val first = next.firstOrNull() ?: return false
        return first.isLetterOrDigit() || first in "{(^_" || first == '\\' && !SEPARATING_COMMAND.containsMatchIn(next)
    }

    private fun side(text: String): String {
        val inner = slashFractions(text).trim()
        return if (SINGLE_TOKEN.matches(inner)) "{$inner}" else "{\\left($inner\\right)}"
    }

    private class Argument(val text: String, val end: Int)

    /** One TeX argument starting at [from]: a braced group, a control word, or one character. */
    private fun argument(text: String, from: Int): Argument? {
        var at = from
        while (at < text.length && text[at] == ' ') at++
        if (at >= text.length) return null
        return when (text[at]) {
            '{' -> {
                var depth = 0
                for (end in at until text.length) {
                    if (text[end] == '{') depth++
                    if (text[end] == '}' && --depth == 0) return Argument(text.substring(at + 1, end), end + 1)
                }
                null
            }
            '\\' -> {
                val end = maxOf((at + 1 until text.length).firstOrNull { !text[it].isLetter() } ?: text.length, at + 2)
                Argument(text.substring(at, end), end)
            }
            else -> Argument(text[at].toString(), at + 1)
        }
    }
}
