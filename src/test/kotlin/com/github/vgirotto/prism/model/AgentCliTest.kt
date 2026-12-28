package com.github.vgirotto.prism.model

import com.github.vgirotto.prism.model.AgentCli.Companion.isValidSessionId
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AgentCliTest {

    @Test
    fun `DEFAULT is CLAUDE`() {
        assertEquals(AgentCli.CLAUDE, AgentCli.DEFAULT)
    }

    @Test
    fun `enum has CLAUDE and CODEX values`() {
        val names = AgentCli.values().map { it.name }.toSet()
        assertEquals(setOf("CLAUDE", "CODEX", "DEVIN"), names)
    }

    @Test
    fun `valueOf round-trips`() {
        for (cli in AgentCli.values()) {
            assertEquals(cli, AgentCli.valueOf(cli.name))
        }
    }

    @Test
    fun `AgentSession defaults cli to CLAUDE`() {
        val session = AgentSession()
        assertEquals(AgentCli.CLAUDE, session.cli)
    }

    @Test
    fun `AgentSession accepts explicit cli`() {
        val codex = AgentSession(cli = AgentCli.CODEX)
        assertEquals(AgentCli.CODEX, codex.cli)
    }

    @Test
    fun `Devin accepts lowercase dash-separated slugs up to 64 characters`() {
        for (good in listOf("luxurious-blizzard", "abc123", "a", "a-b-c-1", "a".repeat(64))) {
            assertTrue(AgentCli.DEVIN.isValidSessionId(good), good)
        }
    }

    @Test
    fun `Devin rejects ids that are not slugs`() {
        for (bad in listOf("Luxurious-Blizzard", "--flag", "", "a_b", "a".repeat(65), " leading", "trailing ", "a--b")) {
            assertFalse(AgentCli.DEVIN.isValidSessionId(bad), bad)
        }
    }
}
