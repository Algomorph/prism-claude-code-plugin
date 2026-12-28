package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.ConversationSummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.Instant

/**
 * Devin history: listing rows become summaries from the catalog, and a selected
 * conversation loads its messages from the CLI's transcript file — user and agent
 * steps map to messages, system steps never render, and an unreadable transcript
 * leaves the conversation as its summary alone.
 */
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

    private fun reader(
        listOutput: () -> String? = { listing },
        transcriptsDir: File? = null,
    ) = DevinHistoryReader(
        null,
        DevinSessionCatalog(null, listOutput = listOutput),
        transcriptsDir ?: File(System.getProperty("user.home"), ".local/share/devin/cli/transcripts"),
    )

    @Test
    fun `rows map to metadata-only summaries, newest first`() {
        assertEquals(listOf(blizzard, otter), reader().listConversations(10))
    }

    @Test
    fun `the limit pages the listing`() {
        assertEquals(listOf(blizzard), reader().listConversations(1))
    }

    @Test
    fun `search matches titles only, case-insensitively`() {
        val reader = reader()
        assertEquals(listOf(otter), reader.searchConversations("parser", 10))
        assertEquals(listOf(blizzard), reader.searchConversations("DEVIN", 10))
        assertTrue(reader.searchConversations("otter", 10).isEmpty()) // Ids are not searched.
        assertTrue(reader.searchConversations("nothing like this", 10).isEmpty())
    }

    @Test
    fun `a blank query lists everything`() {
        val reader = reader()
        assertEquals(reader.listConversations(10), reader.searchConversations("   ", 10))
    }

    @Test
    fun `a failed catalog lists nothing`() {
        val reader = reader(listOutput = { null })
        assertTrue(reader.listConversations(10).isEmpty())
        assertTrue(reader.searchConversations("devin", 10).isEmpty())
    }

    // ── Transcript messages ──

    /** A realistic ATIF trace: system prompt, user turn, tool-only agent step, agent reply. */
    private val blizzardTranscript = """
        {
          "schema_version": "ATIF-v1.7",
          "session_id": "luxurious-blizzard",
          "steps": [
            {"step_id": 1, "timestamp": "2026-12-28T10:00:00Z", "source": "system",
             "message": "You are Devin, an interactive command line agent."},
            {"step_id": 2, "timestamp": "2026-12-28T10:00:01Z", "source": "user",
             "message": "Add Devin as a first-class agent."},
            {"step_id": 3, "timestamp": "2026-12-28T10:00:02Z", "source": "agent",
             "message": "", "model_name": "swe-2-medium",
             "tool_calls": [{"tool_call_id": "read:0#abc", "function_name": "read",
                             "arguments": {"file_path": "/p/README.md"}}],
             "observation": {"results": [{"source_call_id": "read:0#abc", "content": "file body"}]}},
            {"step_id": 4, "timestamp": "2026-12-28T10:00:03Z", "source": "agent",
             "message": "Done — the toolbar maps CLEAR to /clear.",
             "model_name": "swe-2-medium", "reasoning_content": "internal chain of thought"},
            {"step_id": 5, "timestamp": "not-a-time", "source": "agent", "message": "orphan"}
          ]
        }
    """.trimIndent()

    @Test
    fun `transcript steps map to user and assistant messages, system steps omitted`(@TempDir tmp: Path) {
        File(tmp.toFile(), "luxurious-blizzard.json").writeText(blizzardTranscript)
        val messages = reader(transcriptsDir = tmp.toFile()).loadConversation("luxurious-blizzard")

        // The system step and the untimestampable step are not conversation; the
        // remaining steps map in order.
        assertEquals(3, messages.size)

        val user = messages[0]
        assertEquals("user", user.role)
        assertEquals("user", user.type)
        assertEquals("Add Devin as a first-class agent.", user.content)
        assertNull(user.model)
        assertTrue(user.toolUses.isEmpty())

        val toolOnly = messages[1]
        assertEquals("assistant", toolOnly.role)
        assertEquals("", toolOnly.content) // HistoryPanel collapses tool-only steps.
        assertEquals("swe-2-medium", toolOnly.model)
        assertEquals(listOf("read" to "read:0#abc"), toolOnly.toolUses.map { it.name to it.id })

        val reply = messages[2]
        assertEquals("assistant", reply.role)
        assertEquals("Done — the toolbar maps CLEAR to /clear.", reply.content)
        assertEquals("swe-2-medium", reply.model)
        assertTrue(reply.toolUses.isEmpty())
        // reasoning_content and observation are internal and never surface.
    }

    @Test
    fun `a missing transcript loads nothing`(@TempDir tmp: Path) {
        assertTrue(reader(transcriptsDir = tmp.toFile()).loadConversation("luxurious-blizzard").isEmpty())
        assertTrue(reader(transcriptsDir = tmp.toFile()).loadConversation("nonexistent").isEmpty())
    }

    @Test
    fun `a transcript for another session loads nothing`(@TempDir tmp: Path) {
        File(tmp.toFile(), "luxurious-blizzard.json").writeText(
            blizzardTranscript.replace("\"luxurious-blizzard\"", "\"luxurious-otter\"")
        )
        assertTrue(reader(transcriptsDir = tmp.toFile()).loadConversation("luxurious-blizzard").isEmpty())
    }

    @Test
    fun `a malformed transcript loads nothing`(@TempDir tmp: Path) {
        File(tmp.toFile(), "luxurious-blizzard.json").writeText("{not json")
        assertTrue(reader(transcriptsDir = tmp.toFile()).loadConversation("luxurious-blizzard").isEmpty())
    }

    @Test
    fun `a transcript without steps loads nothing`(@TempDir tmp: Path) {
        File(tmp.toFile(), "luxurious-blizzard.json").writeText(
            """{"schema_version":"ATIF-v1.7","session_id":"luxurious-blizzard"}"""
        )
        assertTrue(reader(transcriptsDir = tmp.toFile()).loadConversation("luxurious-blizzard").isEmpty())
    }
}