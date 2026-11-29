package com.github.vgirotto.prism.toolwindow

import com.jediterm.terminal.TerminalCopyPasteHandler

// Starting only at a run's first blank keeps long runs inside a line from going quadratic.
private val TRAILING_BLANKS = Regex("(?<![ \\t])[ \\t]+(?=\\r?\\n|\\z)")

/** Removes the spaces and tabs ending each line of [text]; text of only blanks and line breaks is returned as-is. */
internal fun trimTrailingWhitespace(text: String): String =
    if (text.all { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) text
    else text.replace(TRAILING_BLANKS, "")

/** Copies through [delegate], trimming each line's trailing whitespace first while [enabled] returns true. */
internal class SmartCopyHandler(
    private val delegate: TerminalCopyPasteHandler,
    private val enabled: () -> Boolean,
) : TerminalCopyPasteHandler {

    override fun setContents(text: String, useSystemSelectionClipboardIfAvailable: Boolean) =
        delegate.setContents(if (enabled()) trimTrailingWhitespace(text) else text, useSystemSelectionClipboardIfAvailable)

    override fun getContents(useSystemSelectionClipboardIfAvailable: Boolean): String? =
        delegate.getContents(useSystemSelectionClipboardIfAvailable)
}
