package com.github.vgirotto.prism.toolwindow.math

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

class TranscriptFormulasTest {
    @TempDir
    lateinit var dir: Path

    private var changes = 0
    private var path: String? = null
    private val formulas = TranscriptFormulas({ path }, { it.run() }, { changes++ })

    private fun block(type: String, field: String, text: String) =
        JsonObject().apply { addProperty("type", type); addProperty(field, text) }

    private fun claude(type: String, vararg blocks: JsonObject) = JsonObject().apply {
        addProperty("type", type)
        add("message", JsonObject().apply { add("content", JsonArray().apply { blocks.forEach(::add) }) })
    }.toString()

    private fun reply(text: String) = claude("assistant", block("text", "text", text))

    private fun codex(role: String, text: String) = JsonObject().apply {
        addProperty("type", "response_item")
        add("payload", JsonObject().apply {
            addProperty("type", "message")
            addProperty("role", role)
            add("content", JsonArray().apply { add(block("output_text", "text", text)) })
        })
    }.toString()

    private fun transcript(vararg lines: String, name: String = "chat.jsonl"): Path =
        dir.resolve(name).also { Files.writeString(it, lines.joinToString("") { line -> line + "\n" }) }

    private fun read(vararg lines: String, name: String = "chat.jsonl") {
        path = transcript(*lines, name = name).toString()
        formulas.refresh()
    }

    @Test
    fun `only the text blocks of Claude's assistant records are read`() {
        read(
            claude("user", block("text", "text", "what is \$x_i\$?")),
            claude(
                "assistant",
                block("thinking", "thinking", "maybe \$y\$"),
                block("text", "text", "So \$\$a^2 + b^2\$\$ holds"),
                block("tool_use", "name", "echo \$z\$"),
            ),
        )
        assertEquals("a^2 + b^2", formulas.sourceFor("a^2 + b^2"))
        assertNull(formulas.sourceFor("x_i"))
        assertNull(formulas.sourceFor("y"))
        assertNull(formulas.sourceFor("z"))
    }

    @Test
    fun `only Codex's assistant messages are read`() {
        read(codex("developer", "\$d\$"), codex("user", "\$u\$"), codex("assistant", "so \$e^x\$"))
        assertEquals("e^x", formulas.sourceFor("e^x"))
        assertNull(formulas.sourceFor("d"))
        assertNull(formulas.sourceFor("u"))
    }

    @Test
    fun `a record of an unexpected shape is skipped`() {
        read("""{"type":"assistant","message":null}""", """{"type":{}}""", "[1]", reply("\$a + 1\$"))
        assertEquals("a + 1", formulas.sourceFor("a + 1"))
    }

    @Test
    fun `dollars in code are not formulas`() {
        assertEquals(listOf("w"), formulasIn("run `echo \$HOME \$PATH` then\n```sh\n\$x\$\n```\nbut \$w\$"))
    }

    @Test
    fun `a longer fence ends only at a run at least as long`() {
        val reply = "````md\n```sh\n\$x\$\n```\n````\nso \$w\$\n~~~\n\$y\$\n~~~~\nand \$v\$"
        assertEquals(listOf("w", "v"), formulasIn(reply))
    }

    @Test
    fun `an appended reply adds its formulas`() {
        read(reply("\$a\$"))
        Files.writeString(Path.of(path!!), reply("\$b\$") + "\n", StandardOpenOption.APPEND)
        formulas.refresh()
        assertEquals(listOf("a", "b"), listOf(formulas.sourceFor("a"), formulas.sourceFor("b")))
        assertEquals(2, changes)
    }

    @Test
    fun `a new path or a truncated file replaces the formulas`() {
        read(reply("\$a + 1\$"))
        read(reply("\$c + 1\$"), name = "other.jsonl")
        assertEquals(listOf(null, "c + 1"), listOf(formulas.sourceFor("a + 1"), formulas.sourceFor("c + 1")))
        read(reply("\$d\$"), name = "other.jsonl")
        assertEquals(listOf(null, "d"), listOf(formulas.sourceFor("c + 1"), formulas.sourceFor("d")))
    }

    @Test
    fun `screen text damaged by Claude's renderer finds its source`() {
        read(reply("so \$r\\,dr\$ and \$\\sum_{i=1}^n i\$"))
        assertEquals("""r\,dr""", formulas.sourceFor("r,dr"))
        assertEquals("""\sum_{i=1}^n i""", formulas.sourceFor("""\sum{i=1}^n i"""))
    }

    @Test
    fun `short formulas match`() {
        read(reply("\$x\$ and \$x_i\$"))
        assertEquals("x", formulas.sourceFor("x"))
        assertEquals("x_i", formulas.sourceFor("x_i"))
    }

    @Test
    fun `screen text that several sources share stays unmatched`() {
        read(reply("\$a\\,b\$ and \$a,b\$"))
        assertNull(formulas.sourceFor("a,b"))
    }

    @Test
    fun `a cut fragment completes only from a single source`() {
        val aligned = """\begin{aligned} a &= b \\ c &= d \end{aligned}"""
        read(reply("$$$aligned$$"), reply("""$$\begin{aligned} e &= f \end{aligned}$$"""))
        assertEquals(aligned, formulas.completeFragment("""c &= d \end{aligned}""", ViewportEdge.TOP))
        assertEquals(aligned, formulas.completeFragment("""\begin{aligned} a &= b""", ViewportEdge.BOTTOM))
        assertNull(formulas.completeFragment("""\end{aligned}""", ViewportEdge.TOP))
        assertNull(formulas.completeFragment("d", ViewportEdge.TOP))
    }
}
