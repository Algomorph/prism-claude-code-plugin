package com.github.vgirotto.prism.toolwindow

import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.model.AgentSession
import com.github.vgirotto.prism.services.ResolvedCliCommand
import com.github.vgirotto.prism.services.ResumeArgumentsTest.Companion.MALFORMED_DEVIN_SESSION_IDS
import com.github.vgirotto.prism.services.ResumeArgumentsTest.Companion.MALFORMED_SESSION_IDS
import com.github.vgirotto.prism.services.ResumeArgumentsTest.Companion.VALID_DEVIN_SESSION_IDS
import com.github.vgirotto.prism.services.ResumeArgumentsTest.Companion.VALID_SESSION_IDS
import com.github.vgirotto.prism.services.session.SessionIdentity
import com.intellij.openapi.util.Key
import com.intellij.ui.content.Content
import com.intellij.util.xmlb.XmlSerializer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Proxy

class ChatTabsRecordTest {

    private val claude = ChatEntry(AgentCli.CLAUDE, "Fix login", SessionIdentity(CLAUDE_ID, "/c1.jsonl"))
    private val codex = ChatEntry(AgentCli.CODEX, "Chat #2")
    private val sessions = mutableListOf<AgentSession>()

    @AfterEach
    fun disposeSessions() = sessions.forEach { it.dispose() }

    private fun loaded(vararg entries: ChatEntry): ChatTabsRecord {
        val source = ChatTabsRecord()
        source.attach { entries.toList() }
        source.takeRestorePlan(enabled = false, hasChats = false)
        return ChatTabsRecord().apply { loadState(source.state) }
    }

    @Test
    fun `the record survives serialization`() {
        val record = loaded(claude, codex)

        val xml = XmlSerializer.serialize(record.state)
        val reloaded = ChatTabsRecord().apply { loadState(XmlSerializer.deserialize(xml, ChatTabsRecord.SavedChats::class.java)) }

        assertEquals(listOf(claude, codex), reloaded.entries())
    }

    @Test
    fun `a chat on an agent this Prism does not know is dropped on load`() {
        val state = ChatTabsRecord.SavedChats().apply {
            chats = arrayListOf(
                ChatTabsRecord.SavedChat().apply { cli = "GEMINI"; name = "x" },
                ChatTabsRecord.SavedChat().apply { cli = "CODEX"; name = "Chat #2" },
            )
        }
        assertEquals(listOf(codex), ChatTabsRecord().apply { loadState(state) }.entries())
    }

    @Test
    fun `before restoration is decided the loaded record is kept`() {
        val record = loaded(claude, codex)
        record.attach { emptyList() }

        assertEquals(listOf(claude, codex), entriesSaved(record))
    }

    @Test
    fun `while restoring the loaded record is kept`() {
        val record = loaded(claude, codex)
        record.attach { listOf(codex) }

        assertEquals(listOf(claude, codex), record.takeRestorePlan(enabled = true, hasChats = false))
        assertEquals(listOf(claude, codex), entriesSaved(record))

        record.restoreFinished()
        assertEquals(listOf(codex), entriesSaved(record))
    }

    @Test
    fun `chats a restore could not reopen stay after the open ones`() {
        val record = loaded(codex, claude)
        record.attach { listOf(claude) }

        record.takeRestorePlan(enabled = true, hasChats = false)
        record.restoreFinished(notReopened = listOf(codex))

        assertEquals(listOf(claude, codex), entriesSaved(record))
    }

    @Test
    fun `the plan is given once, and later calls replay nothing`() {
        val record = loaded(claude)

        assertEquals(listOf(claude), record.takeRestorePlan(enabled = true, hasChats = false))
        assertNull(record.takeRestorePlan(enabled = true, hasChats = false))
    }

    @Test
    fun `no plan when the setting is off, chats are already open, or nothing was recorded, and the record goes live`() {
        for ((record, hasChats, enabled) in listOf(
            Triple(loaded(claude), false, false),
            Triple(loaded(claude), true, true),
            Triple(loaded(), false, true),
        )) {
            assertNull(record.takeRestorePlan(enabled, hasChats))
            record.attach { listOf(codex) }
            assertEquals(listOf(codex), entriesSaved(record))
        }
    }

    @Test
    fun `a frozen record keeps the chats open when it froze`() {
        val record = loaded()
        var open = listOf(claude, codex)
        record.attach { open }
        record.takeRestorePlan(enabled = true, hasChats = false)

        record.freeze()
        open = emptyList()

        assertEquals(listOf(claude, codex), entriesSaved(record))
    }

    @Test
    fun `a tool window that is gone leaves the record as it was`() {
        val record = loaded(claude)
        record.takeRestorePlan(enabled = false, hasChats = false)
        record.attach { null }

        assertEquals(listOf(claude), entriesSaved(record))
    }

    @Test
    fun `the snapshot keeps chat order, skips other tabs, and reads a starting chat from its creation entry`() {
        val attached = AgentSession(name = "Renamed", cli = AgentCli.CLAUDE).also(sessions::add)
        attached.identity = SessionIdentity("c9", "/c9.jsonl")
        val contents = listOf(
            content(CHAT_ENTRY_KEY to ChatEntry(AgentCli.CLAUDE, "Chat #1"), AgentToolWindowFactory.SESSION_ID_KEY to attached.id),
            content(AgentToolWindowFactory.HISTORY_TAB_KEY to true),
            content(CHAT_ENTRY_KEY to codex),
        )

        val snapshot = ChatTabsRecord.snapshot(contents) { id -> attached.takeIf { it.id == id } }

        assertEquals(listOf(ChatEntry(AgentCli.CLAUDE, "Renamed", attached.identity), codex), snapshot)
    }

    @Test
    fun `a chat resumes only with sessions on, a recorded conversation and its transcript`() {
        val exists = { path: String -> path == "/c1.jsonl" }

        assertEquals(claude.identity, ChatTabsRecord.resumeTarget(claude, sessionsEnabled = true, exists))
        assertNull(ChatTabsRecord.resumeTarget(claude, sessionsEnabled = false, exists))
        assertNull(ChatTabsRecord.resumeTarget(claude, sessionsEnabled = true, exists = { false }))
        assertNull(ChatTabsRecord.resumeTarget(codex, sessionsEnabled = true, exists = { true }))
        val noTranscript = claude.copy(identity = SessionIdentity(CLAUDE_ID, null))
        assertNull(ChatTabsRecord.resumeTarget(noTranscript, sessionsEnabled = true, exists = { true }))
    }

    @Test
    fun `a Devin chat resumes on its identity alone, with no transcript to check`() {
        // Devin keeps its sessions in the CLI's own store: no transcript path to
        // probe, but the session must still appear in `devin list` to resume.
        val devin = ChatEntry(AgentCli.DEVIN, "Add a button", SessionIdentity("luxurious-blizzard", null))
        assertEquals(
            devin.identity,
            ChatTabsRecord.resumeTarget(devin, sessionsEnabled = true, devinListed = { true }),
        )
        assertNull(
            ChatTabsRecord.resumeTarget(devin, sessionsEnabled = true, devinListed = { false }),
        )
        assertNull(ChatTabsRecord.resumeTarget(devin, sessionsEnabled = false, devinListed = { true }))
    }

    @Test
    fun `a malformed session ID is dropped on load, keeping the chat to start a new conversation`(@TempDir dir: File) {
        val transcript = File(dir, "t.jsonl").apply { writeText("{}") }.path
        for (cli in AgentCli.entries) {
            // Devin's ids are slugs, not UUIDs: most "malformed UUIDs" are valid slug
            // segments, so it gets its own malformed list (uppercase, spaces, empty,
            // option-lookalikes).
            val malformed = if (cli == AgentCli.DEVIN) MALFORMED_DEVIN_SESSION_IDS else MALFORMED_SESSION_IDS
            for (bad in malformed) {
                val entries = recorded(cli, bad, transcript).entries()

                assertEquals(listOf(ChatEntry(cli, "Recorded")), entries, "$cli '$bad'")
                assertNull(
                    ChatTabsRecord.resumeTarget(
                        entries.single(), sessionsEnabled = true, devinListed = { true },
                    ),
                    "$cli '$bad'",
                )
            }
        }
    }

    @Test
    fun `a UUIDv4 or UUIDv7 session ID survives load and resumes`(@TempDir dir: File) {
        val transcript = File(dir, "t.jsonl").apply { writeText("{}") }.path
        for (cli in AgentCli.entries) {
            val valid = if (cli == AgentCli.DEVIN) VALID_DEVIN_SESSION_IDS else VALID_SESSION_IDS
            for (good in valid) {
                val entry = recorded(cli, good, transcript).entries().single()

                assertEquals(
                    SessionIdentity(good, transcript),
                    ChatTabsRecord.resumeTarget(
                        entry, sessionsEnabled = true, devinListed = { true },
                    ),
                    "$cli '$good'",
                )
            }
        }
    }

    @Test
    fun `restored chats keep the recorded order, whichever agent resolved first`() {
        val claude2 = ChatEntry(AgentCli.CLAUDE, "Chat #3")
        val claudeCommand = ResolvedCliCommand("/bin/claude", emptyList())
        val codexCommand = ResolvedCliCommand("/bin/codex", emptyList())

        for (commands in listOf(
            linkedMapOf(AgentCli.CODEX to codexCommand, AgentCli.CLAUDE to claudeCommand),
            linkedMapOf(AgentCli.CLAUDE to claudeCommand, AgentCli.CODEX to codexCommand),
        )) {
            val restore = restoreSteps(listOf(claude, codex, claude2), commands) { it.identity }
            assertEquals(
                listOf(
                    RestoreStep(claude, claudeCommand, claude.identity),
                    RestoreStep(codex, codexCommand, null),
                    RestoreStep(claude2, claudeCommand, null),
                ),
                restore.steps,
            )
            assertEquals(emptyList<ChatEntry>(), restore.skipped)
            assertEquals(emptyList<AgentCli>(), restore.missing)
        }
    }

    @Test
    fun `a chat whose configured arguments pick a conversation opens without its recorded one`() {
        val codexChat = ChatEntry(AgentCli.CODEX, "Fix tests", SessionIdentity(CLAUDE_ID, "/x.jsonl"))
        val claudeCommand = ResolvedCliCommand("/bin/claude", listOf("--continue"))
        val codexCommand = ResolvedCliCommand("/bin/codex", listOf("resume", "--last", "-c", "tui.terminal_title=[]"))

        val restore = restoreSteps(
            listOf(claude, codexChat),
            mapOf(AgentCli.CLAUDE to claudeCommand, AgentCli.CODEX to codexCommand),
        ) { it.identity }

        assertEquals(
            listOf(RestoreStep(claude, claudeCommand, null), RestoreStep(codexChat, codexCommand, null)),
            restore.steps,
        )
    }

    @Test
    fun `chats on a missing agent are skipped and the agent is reported once`() {
        val claudeCommand = ResolvedCliCommand("/bin/claude", emptyList())
        val restore = restoreSteps(
            listOf(codex, claude, codex.copy(name = "Chat #3")),
            mapOf(AgentCli.CLAUDE to claudeCommand, AgentCli.CODEX to null),
        ) { null }

        assertEquals(listOf(RestoreStep(claude, claudeCommand, null)), restore.steps)
        assertEquals(listOf(codex, codex.copy(name = "Chat #3")), restore.skipped)
        assertEquals(listOf(AgentCli.CODEX), restore.missing)
    }

    private fun recorded(cli: AgentCli, sessionId: String, transcript: String) = ChatTabsRecord().apply {
        loadState(ChatTabsRecord.SavedChats().apply {
            chats = arrayListOf(ChatTabsRecord.SavedChat().apply {
                this.cli = cli.name
                name = "Recorded"
                this.sessionId = sessionId
                transcriptPath = transcript
            })
        })
    }

    private fun entriesSaved(record: ChatTabsRecord): List<ChatEntry> =
        ChatTabsRecord().apply { loadState(record.state) }.entries()

    private fun content(vararg data: Pair<Key<*>, Any>): Content {
        val userData = data.toMap()
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Content::class.java)) { proxy, method, args ->
            when (method.name) {
                "getUserData" -> userData[args[0]]
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                else -> null
            }
        } as Content
    }

    private companion object {
        const val CLAUDE_ID = "0b7c9a3e-5f1d-4c2b-9a8e-3d4f5a6b7c8d"
    }
}
