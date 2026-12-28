package com.github.vgirotto.prism.services

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * [stagedSubmitChunks] decides how a [AgentProcessManager.sendText] payload is
 * delivered to a CLI that treats a text+newline burst as a paste (Codex, Devin):
 * submitting inputs are staged as `[body, "\r"]` so the Enter keystroke arrives
 * separately (a text+newline burst is otherwise swallowed as a paste), while
 * non-submitting inputs are written verbatim.
 */
class StagedSubmitChunksTest {

    @Test
    fun `slash command with carriage return is staged`() {
        assertEquals(listOf("/resume", "\r"), stagedSubmitChunks("/resume\r"))
    }

    @Test
    fun `prompt with newline is staged`() {
        assertEquals(listOf("ask something", "\r"), stagedSubmitChunks("ask something\n"))
    }

    @Test
    fun `multiline prompt keeps its interior newlines and submits once`() {
        assertEquals(listOf("line one\nline two", "\r"), stagedSubmitChunks("line one\nline two\n"))
    }

    @Test
    fun `insert-only text without a terminator is written verbatim`() {
        // e.g. a "@folder" mention or a selection reference ending in a space.
        assertNull(stagedSubmitChunks("@src/main "))
        assertNull(stagedSubmitChunks("Foo.kt:10-20 "))
    }

    @Test
    fun `bare control keys and escape sequences are written verbatim`() {
        assertNull(stagedSubmitChunks("\u001B"))                       // ESC
        assertNull(stagedSubmitChunks("\u0016"))                       // Ctrl-V
        assertNull(stagedSubmitChunks("\u001B[13;2u"))                 // CSI key sequence
        assertNull(stagedSubmitChunks("\u001B[200~paste\u001B[201~"))  // bracketed paste
    }

    @Test
    fun `empty and whitespace-only terminators are written verbatim`() {
        assertNull(stagedSubmitChunks(""))
        assertNull(stagedSubmitChunks("\n"))
        assertNull(stagedSubmitChunks("   \n"))
    }
}