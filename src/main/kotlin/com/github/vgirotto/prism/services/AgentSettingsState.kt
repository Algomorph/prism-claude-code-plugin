package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.model.FileLinks
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@Service(Service.Level.APP)
@State(
    name = "ClaudeCodeWrapperSettings",
    storages = [Storage("ClaudeCodeWrapper.xml")]
)
class AgentSettingsState : PersistentStateComponent<AgentSettingsState.State> {

    data class State(
        var claudePath: String = "claude",
        var codexPath: String = "codex",
        var defaultCli: AgentCli = AgentCli.DEFAULT,
        var autoStartOnOpen: Boolean = true,
        var smartCopy: Boolean = true,
        var shellPath: String = System.getenv("SHELL") ?: "/bin/zsh",
        var showChangesOnStartup: Boolean = true,
        var renderMath: Boolean = true,
        var showStatusBarWidget: Boolean = true,
        var excludedPatterns: String = DEFAULT_EXCLUDED_PATTERNS,
        var maxFileSizeKb: Int = 512,
        var language: String = "en",
        var persistChatTabs: Boolean = true,
        var persistChatSessions: Boolean = true,
        var fileLinks: FileLinks = FileLinks.ALL,
    )

    private var state = State()

    override fun getState(): State = state

    override fun loadState(state: State) {
        this.state = state
    }

    var claudePath: String
        get() = state.claudePath
        set(value) { state.claudePath = value }

    var codexPath: String
        get() = state.codexPath
        set(value) { state.codexPath = value }

    var defaultCli: AgentCli
        get() = state.defaultCli
        set(value) { state.defaultCli = value }

    fun cliPath(cli: AgentCli): String = when (cli) {
        AgentCli.CLAUDE -> claudePath
        AgentCli.CODEX -> codexPath
    }

    var autoStartOnOpen: Boolean
        get() = state.autoStartOnOpen
        set(value) { state.autoStartOnOpen = value }

    /** Whether text copied out of a chat terminal loses the trailing whitespace of each line. */
    var smartCopy: Boolean
        get() = state.smartCopy
        set(value) { state.smartCopy = value }

    /** Which file paths printed in a chat become links that open the file. */
    var fileLinks: FileLinks
        get() = state.fileLinks
        set(value) { state.fileLinks = value }

    var shellPath: String
        get() = state.shellPath
        set(value) { state.shellPath = value }

    var showChangesOnStartup: Boolean
        get() = state.showChangesOnStartup
        set(value) { state.showChangesOnStartup = value }

    /** Whether chat terminals draw the LaTeX formulas the agent writes typeset over their text. */
    var renderMath: Boolean
        get() = state.renderMath
        set(value) { state.renderMath = value }

    var showStatusBarWidget: Boolean
        get() = state.showStatusBarWidget
        set(value) { state.showStatusBarWidget = value }

    var excludedPatterns: String
        get() = state.excludedPatterns
        set(value) { state.excludedPatterns = value }

    var maxFileSizeKb: Int
        get() = state.maxFileSizeKb
        set(value) { state.maxFileSizeKb = value }

    var language: String
        get() = state.language
        set(value) { state.language = value }

    /** Whether a project's chat tabs reopen, in order and on their agents, when the IDE restarts. */
    var persistChatTabs: Boolean
        get() = state.persistChatTabs
        set(value) { state.persistChatTabs = value }

    /** The user's choice to resume each reopened chat's conversation; see [effectivePersistChatSessions]. */
    var persistChatSessions: Boolean
        get() = state.persistChatSessions
        set(value) { state.persistChatSessions = value }

    /** Whether reopened chats resume their conversations: only while their tabs reopen at all. */
    val effectivePersistChatSessions: Boolean
        get() = persistChatTabs && persistChatSessions

    /**
     * Accepts both the legacy comma-separated form and the multiline form used by the settings UI.
     */
    fun getExcludedPatterns(): List<String> =
        parseExcludedPatterns(excludedPatterns)

    companion object {
        const val DEFAULT_EXCLUDED_PATTERNS =
            ".git\nnode_modules\nbuild\nout\n.gradle\n.idea\ntarget\ndist\n.next\n__pycache__\n.venv\nvendor\n" +
                ".intellijPlatform\n.DS_Store\n.cls\n.cache"

        fun parseExcludedPatterns(value: String): List<String> =
            value.split(Regex("[,\\r\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }

        fun getInstance(): AgentSettingsState =
            ApplicationManager.getApplication().getService(AgentSettingsState::class.java)
    }
}
