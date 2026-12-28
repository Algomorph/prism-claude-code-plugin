package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.services.session.SessionIdentity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** How a restored chat's agent is launched on its recorded conversation. */
class ResumeArgumentsTest {

    private val conversation = SessionIdentity("0b7c9a3e-0000-4000-8000-000000000000", "/t.jsonl")
    private val id = conversation.sessionId

    @Test
    fun `nothing to resume adds nothing`() {
        assertNull(resumeArguments(AgentCli.CLAUDE, listOf("--model", "opus"), null))
        assertNull(resumeArguments(AgentCli.CODEX, listOf("--model", "o3"), null))
    }

    @Test
    fun `Claude resumes after the configured arguments`() {
        assertEquals(
            listOf("--model", "opus", "--resume", id),
            resumeArguments(AgentCli.CLAUDE, listOf("--model", "opus"), conversation),
        )
    }

    @Test
    fun `Codex resumes with the subcommand ahead of the configured arguments`() {
        assertEquals(
            listOf("resume", id, "-c", "model=\"o3\"", "fix the build"),
            resumeArguments(AgentCli.CODEX, listOf("-c", "model=\"o3\"", "fix the build"), conversation),
        )
    }

    @Test
    fun `configured Claude arguments that pick a conversation take precedence`() {
        for (configured in listOf(listOf("--continue"), listOf("-c"), listOf("--resume", "x"), listOf("--session-id=y"))) {
            assertNull(resumeArguments(AgentCli.CLAUDE, configured, conversation), configured.toString())
        }
    }

    @Test
    fun `configured Codex subcommands that pick a conversation take precedence`() {
        assertNull(resumeArguments(AgentCli.CODEX, listOf("resume", "--last"), conversation))
        assertNull(resumeArguments(AgentCli.CODEX, listOf("fork", "x"), conversation))
    }

    @Test
    fun `an ID that is not a session ID resumes nothing on either agent`() {
        for (bad in MALFORMED_SESSION_IDS) {
            val tampered = SessionIdentity(bad, "/t.jsonl")
            assertNull(resumeArguments(AgentCli.CLAUDE, emptyList(), tampered), bad)
            assertNull(resumeArguments(AgentCli.CODEX, emptyList(), tampered), bad)
        }
    }

    @Test
    fun `UUIDv4 and UUIDv7 IDs resume, in either case`() {
        for (good in VALID_SESSION_IDS) {
            val conversation = SessionIdentity(good, "/t.jsonl")
            assertEquals(listOf("--resume", good), resumeArguments(AgentCli.CLAUDE, emptyList(), conversation))
            assertEquals(listOf("resume", good), resumeArguments(AgentCli.CODEX, emptyList(), conversation))
        }
    }

    companion object {
        /** Session IDs a tampered or damaged record could hold, none of which may reach a command line. */
        val MALFORMED_SESSION_IDS = listOf(
            "--dangerously-bypass-approvals-and-sandbox",
            "",
            "   ",
            "0b7c9a3e-0000-4000-8000-00000000000",
            "0b7c9a3e-0000-4000-8000-00000000000g",
            " 0b7c9a3e-0000-4000-8000-000000000000",
            "0b7c9a3e-0000-4000-8000-000000000000 ",
            "0b7c9a3e-0000-4000-8000-000000000000 --yolo",
            "x0b7c9a3e-0000-4000-8000-000000000000",
        )

        /** A UUIDv4, a UUIDv7, and an uppercase one. */
        val VALID_SESSION_IDS = listOf(
            "0b7c9a3e-5f1d-4c2b-9a8e-3d4f5a6b7c8d",
            "019abc12-3def-7a45-8b67-89abcdef0123",
            "019ABC12-3DEF-7A45-8B67-89ABCDEF0123",
        )

        /** Devin ids are lowercase dash-separated slugs (e.g. "luxurious-blizzard"), not UUIDs. */
        val MALFORMED_DEVIN_SESSION_IDS = listOf(
            "--dangerously-bypass-approvals-and-sandbox",
            "",
            "   ",
            "Luxurious-Blizzard",
            "luxurious--blizzard",
            "luxurious_blizzard",
            " luxurious-blizzard",
            "luxurious-blizzard ",
            "luxurious-blizzard --yolo",
            "a".repeat(65),
        )

        val VALID_DEVIN_SESSION_IDS = listOf(
            "luxurious-blizzard",
            "abc123",
            "a-b-c-1",
        )
    }
}
