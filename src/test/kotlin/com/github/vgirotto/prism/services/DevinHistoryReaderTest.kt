package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.ConversationSummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/** Devin history is metadata-only: listing rows become summaries, and nothing ever loads messages. */
class DevinHistoryReaderTest {

    private val blizzard = ConversationSummary(
        sessionId = "luxurious-blizzard",
        filePath = "",
        startTime = Instant.ofEpochSecond(1798420288),
        lastTime = Instant.ofEpochSecond(1798420288),
        messageCount = 0,
        firstUserMessage = "Add Devin",
        model = "",
        cwd = "/p",
    )
    private val otter = ConversationSummary(
        sessionId = "luxurious-otter",
        filePath = "",
        startTime = Instant.ofEpochSecond(1798420100),
        lastTime = Instant.ofEpochSecond(1798420100),
        messageCount = 0,
        firstUserMessage = "Fix the parser",
        model = "",
        cwd = "/q",
    )

    /** The older session first in the listing, so the newest-first sort is visible. */
    private val listing = """
        [
          {"id":"luxurious-otter","working_directory":"/q","last_activity_at":1798420100,"title":"Fix the parser"},
          {"id":"luxurious-blizzard","working_directory":"/p","last_activity_at":1798420288,"title":"Add Devin"}
        ]
    """.trimIndent()

    private fun reader(listOutput: () -> String?) =
        DevinHistoryReader(null, DevinSessionCatalog(null, listOutput = listOutput))

    @Test
    fun `rows map to metadata-only summaries, newest first`() {
        assertEquals(listOf(blizzard, otter), reader { listing }.listConversations(10))
    }

    @Test
    fun `the limit pages the listing`() {
        assertEquals(listOf(blizzard), reader { listing }.listConversations(1))
    }

    @Test
    fun `search matches titles only, case-insensitively`() {
        val reader = reader { listing }
        assertEquals(listOf(otter), reader.searchConversations("parser", 10))
        assertEquals(listOf(blizzard), reader.searchConversations("DEVIN", 10))
        assertTrue(reader.searchConversations("otter", 10).isEmpty()) // Ids are not searched.
        assertTrue(reader.searchConversations("nothing like this", 10).isEmpty())
    }

    @Test
    fun `a blank query lists everything`() {
        val reader = reader { listing }
        assertEquals(reader.listConversations(10), reader.searchConversations("   ", 10))
    }

    @Test
    fun `a failed catalog lists nothing`() {
        val reader = reader { null }
        assertTrue(reader.listConversations(10).isEmpty())
        assertTrue(reader.searchConversations("devin", 10).isEmpty())
    }

    @Test
    fun `no conversation ever loads messages`() {
        val reader = reader { listing }
        assertTrue(reader.loadConversation("luxurious-blizzard").isEmpty())
        assertTrue(reader.loadConversation("nonexistent").isEmpty())
    }
}