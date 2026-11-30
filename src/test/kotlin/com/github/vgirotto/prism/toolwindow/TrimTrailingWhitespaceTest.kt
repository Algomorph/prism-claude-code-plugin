package com.github.vgirotto.prism.toolwindow

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrimTrailingWhitespaceTest {

    @Test
    fun `padded agent output loses the padding of each line`() =
        assertEquals("Done.\n  - item one\n", trimTrailingWhitespace("Done.      \n  - item one   \n"))

    @Test
    fun `the last line is trimmed without a line break`() =
        assertEquals("first\nsecond", trimTrailingWhitespace("first   \nsecond   "))

    @Test
    fun `windows line breaks are kept and the blanks before them removed`() =
        assertEquals("a\r\nb\r\n", trimTrailingWhitespace("a  \r\nb\t\r\n"))

    @Test
    fun `blank lines between paragraphs are kept, emptied`() =
        assertEquals("one\n\ntwo", trimTrailingWhitespace("one\n      \ntwo"))

    @Test
    fun `whitespace-only text on one line is unchanged`() =
        assertEquals("   \t ", trimTrailingWhitespace("   \t "))

    @Test
    fun `whitespace-only text across lines is unchanged`() =
        assertEquals("  \n\t", trimTrailingWhitespace("  \n\t"))

    @Test
    fun `leading and inner whitespace is kept`() =
        assertEquals("  key   value\n\tindented", trimTrailingWhitespace("  key   value  \n\tindented\t"))

    @Test
    fun `trailing tabs and mixed blanks are removed`() =
        assertEquals("x\ny", trimTrailingWhitespace("x\t \t\ny \t"))

    @Test
    fun `empty text stays empty`() = assertEquals("", trimTrailingWhitespace(""))
}
