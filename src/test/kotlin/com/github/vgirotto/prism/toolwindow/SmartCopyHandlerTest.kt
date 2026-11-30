package com.github.vgirotto.prism.toolwindow

import com.jediterm.terminal.TerminalCopyPasteHandler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SmartCopyHandlerTest {

    private class RecordingHandler : TerminalCopyPasteHandler {
        val copies = mutableListOf<Pair<String, Boolean>>()
        val reads = mutableListOf<Boolean>()

        override fun setContents(text: String, useSystemSelectionClipboardIfAvailable: Boolean) {
            copies += text to useSystemSelectionClipboardIfAvailable
        }

        override fun getContents(useSystemSelectionClipboardIfAvailable: Boolean): String {
            reads += useSystemSelectionClipboardIfAvailable
            return "x   \n"
        }
    }

    private val delegate = RecordingHandler()

    @Test
    fun `copies are trimmed while enabled`() {
        SmartCopyHandler(delegate) { true }.setContents("Done.      \n", false)
        assertEquals(listOf("Done.\n" to false), delegate.copies)
    }

    @Test
    fun `copies are verbatim while disabled`() {
        SmartCopyHandler(delegate) { false }.setContents("Done.      \n", false)
        assertEquals(listOf("Done.      \n" to false), delegate.copies)
    }

    @Test
    fun `the setting is read at each copy`() {
        var enabled = true
        val handler = SmartCopyHandler(delegate) { enabled }
        handler.setContents("a  ", false)
        enabled = false
        handler.setContents("a  ", false)
        assertEquals(listOf("a" to false, "a  " to false), delegate.copies)
    }

    @Test
    fun `the selection-clipboard flag is passed through`() {
        SmartCopyHandler(delegate) { true }.setContents("a  ", true)
        assertEquals(listOf("a" to true), delegate.copies)
    }

    @Test
    fun `paste reads the clipboard untouched`() {
        assertEquals("x   \n", SmartCopyHandler(delegate) { true }.getContents(true))
        assertEquals(listOf(true), delegate.reads)
    }
}
