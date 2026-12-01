package com.github.vgirotto.prism.services

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ClaudeHistoryReaderTest {
    private fun json(line: String) = JsonParser.parseString(line).asJsonObject

    @Test
    fun `assistantText joins the text blocks of an assistant record`() {
        val record = json(
            """{"type":"assistant","message":{"content":[{"type":"thinking","thinking":"hmm"},{"type":"text","text":"first"},""" +
                """{"type":"tool_use","name":"Bash","id":"t1","input":{}},{"type":"text","text":"second\n"}]}}""",
        )
        assertEquals("first\nsecond", ClaudeHistoryReader.assistantText(record))
    }

    @Test
    fun `assistantText is null for a user record`() {
        assertNull(ClaudeHistoryReader.assistantText(json("""{"type":"user","message":{"content":"a question"}}""")))
    }
}
