package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.model.FileLinks
import com.intellij.openapi.util.JDOMUtil
import com.intellij.util.xmlb.XmlSerializer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AgentSettingsStateTest {

    @Test
    fun `default state has expected values`() {
        val state = AgentSettingsState.State()

        assertEquals("claude", state.claudePath)
        assertEquals("codex", state.codexPath)
        assertEquals(AgentCli.DEFAULT, state.defaultCli)
        assertTrue(state.autoStartOnOpen)
        assertNotNull(state.shellPath)
        assertTrue(state.showChangesOnStartup)
        assertTrue(state.showStatusBarWidget)
        assertTrue(state.excludedPatterns.contains(".git"))
        assertEquals(512, state.maxFileSizeKb)
    }

    @Test
    fun `state properties are mutable`() {
        val settings = AgentSettingsState()

        settings.loadState(AgentSettingsState.State(
            claudePath = "/usr/local/bin/claude",
            autoStartOnOpen = false,
            shellPath = "/bin/bash"
        ))

        assertEquals("/usr/local/bin/claude", settings.claudePath)
        assertFalse(settings.autoStartOnOpen)
        assertEquals("/bin/bash", settings.shellPath)
    }

    @Test
    fun `getState returns current state`() {
        val settings = AgentSettingsState()
        settings.loadState(AgentSettingsState.State(claudePath = "custom-claude"))

        val state = settings.state
        assertEquals("custom-claude", state.claudePath)
    }

    @Test
    fun `setting individual properties updates state`() {
        val settings = AgentSettingsState()

        settings.claudePath = "/opt/claude"
        settings.autoStartOnOpen = false
        settings.shellPath = "/bin/fish"
        settings.showChangesOnStartup = false
        settings.showStatusBarWidget = false
        settings.excludedPatterns = ".git,build"
        settings.maxFileSizeKb = 1024

        assertEquals("/opt/claude", settings.state.claudePath)
        assertFalse(settings.state.autoStartOnOpen)
        assertEquals("/bin/fish", settings.state.shellPath)
        assertFalse(settings.state.showChangesOnStartup)
        assertFalse(settings.state.showStatusBarWidget)
        assertEquals(".git,build", settings.state.excludedPatterns)
        assertEquals(1024, settings.state.maxFileSizeKb)
    }

    @Test
    fun `loadState replaces entire state`() {
        val settings = AgentSettingsState()
        settings.claudePath = "old"

        settings.loadState(AgentSettingsState.State(claudePath = "new"))

        assertEquals("new", settings.claudePath)
    }

    @Test
    fun `getExcludedPatterns parses comma-separated patterns`() {
        val settings = AgentSettingsState()
        settings.excludedPatterns = ".git, node_modules , build"

        val patterns = settings.getExcludedPatterns()
        assertEquals(listOf(".git", "node_modules", "build"), patterns)
    }

    @Test
    fun `getExcludedPatterns parses multiline patterns and keeps comma compatibility`() {
        val settings = AgentSettingsState()
        settings.excludedPatterns = ".git\nnode_modules, build\r\n**/generated"

        assertEquals(listOf(".git", "node_modules", "build", "**/generated"), settings.getExcludedPatterns())
    }

    @Test
    fun `getExcludedPatterns handles empty string`() {
        val settings = AgentSettingsState()
        settings.excludedPatterns = ""

        assertTrue(settings.getExcludedPatterns().isEmpty())
    }

    @Test
    fun `codexPath defaults to codex and is mutable`() {
        val settings = AgentSettingsState()
        assertEquals("codex", settings.codexPath)
        settings.codexPath = "/opt/codex"
        assertEquals("/opt/codex", settings.state.codexPath)
    }

    @Test
    fun `defaultCli defaults to AgentCli DEFAULT and is mutable`() {
        val settings = AgentSettingsState()
        assertEquals(AgentCli.DEFAULT, settings.defaultCli)
        settings.defaultCli = AgentCli.CODEX
        assertEquals(AgentCli.CODEX, settings.state.defaultCli)
    }

    @Test
    fun `cliPath returns the per-CLI executable path`() {
        val settings = AgentSettingsState()
        settings.claudePath = "/opt/claude"
        settings.codexPath = "/opt/codex"
        assertEquals("/opt/claude", settings.cliPath(AgentCli.CLAUDE))
        assertEquals("/opt/codex", settings.cliPath(AgentCli.CODEX))
    }

    @Test
    fun `chat tabs and sessions persist by default`() {
        val settings = AgentSettingsState()

        assertTrue(settings.persistChatTabs)
        assertTrue(settings.persistChatSessions)
        assertTrue(settings.effectivePersistChatSessions)
    }

    @Test
    fun `a saved state from before the persistence options keeps them on`() {
        val settings = AgentSettingsState()

        settings.loadState(AgentSettingsState.State(claudePath = "/opt/claude"))

        assertTrue(settings.persistChatTabs)
        assertTrue(settings.persistChatSessions)
    }

    @Test
    fun `sessions persist only while chat tabs do`() {
        val settings = AgentSettingsState()

        settings.persistChatTabs = false
        assertTrue(settings.persistChatSessions)
        assertFalse(settings.effectivePersistChatSessions)

        settings.persistChatTabs = true
        settings.persistChatSessions = false
        assertFalse(settings.effectivePersistChatSessions)
    }

    @Test
    fun `smart copy defaults on and is mutable`() {
        val settings = AgentSettingsState()
        assertTrue(settings.smartCopy)
        settings.smartCopy = false
        assertFalse(settings.state.smartCopy)
    }

    @Test
    fun `smart copy stays on when loading settings saved before it existed`() {
        val saved = JDOMUtil.load("""<State><option name="claudePath" value="/opt/claude" /></State>""")

        val state = XmlSerializer.deserialize(saved, AgentSettingsState.State::class.java)

        assertEquals("/opt/claude", state.claudePath)
        assertTrue(state.smartCopy)
    }

    @Test
    fun `rendering math defaults on and is mutable`() {
        val settings = AgentSettingsState()
        assertTrue(settings.renderMath)
        settings.renderMath = false
        assertFalse(settings.state.renderMath)
    }

    @Test
    fun `rendering math stays on when loading settings saved before it existed`() {
        val saved = JDOMUtil.load("""<State><option name="claudePath" value="/opt/claude" /></State>""")

        val state = XmlSerializer.deserialize(saved, AgentSettingsState.State::class.java)

        assertEquals("/opt/claude", state.claudePath)
        assertTrue(state.renderMath)
    }

    @Test
    fun `file links default to every file and are mutable`() {
        val settings = AgentSettingsState()
        assertEquals(FileLinks.ALL, settings.fileLinks)
        settings.fileLinks = FileLinks.WITH_LINE
        assertEquals(FileLinks.WITH_LINE, settings.state.fileLinks)
    }

    @Test
    fun `file links stay on every file when loading settings saved before the option existed`() {
        val saved = JDOMUtil.load("""<State><option name="claudePath" value="/opt/claude" /></State>""")

        val state = XmlSerializer.deserialize(saved, AgentSettingsState.State::class.java)

        assertEquals("/opt/claude", state.claudePath)
        assertEquals(FileLinks.ALL, state.fileLinks)
    }

    @Test
    fun `a saved file links choice is read back`() {
        val state = XmlSerializer.deserialize(
            XmlSerializer.serialize(AgentSettingsState.State(fileLinks = FileLinks.NONE)),
            AgentSettingsState.State::class.java,
        )

        assertEquals(FileLinks.NONE, state.fileLinks)
    }
}
