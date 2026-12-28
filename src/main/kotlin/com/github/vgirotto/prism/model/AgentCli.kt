package com.github.vgirotto.prism.model

import com.github.vgirotto.prism.services.session.SessionIdentity

/**
 * The CLI backing an agent session.
 *
 * Prism supports multiple agent CLIs as embedded PTY processes; each session
 * is bound to one of these at creation time.
 */
enum class AgentCli {
    CLAUDE,
    CODEX,
    DEVIN;

    companion object {
        val DEFAULT: AgentCli = CLAUDE

        private val DEVIN_SESSION_ID = Regex("[a-z0-9]+(-[a-z0-9]+)*")

        /** Whether [id] has this CLI's session-id shape, so it can never pass as an option. */
        fun AgentCli.isValidSessionId(id: String): Boolean = when (this) {
            CLAUDE, CODEX -> SessionIdentity.isValidId(id)
            // Devin names its sessions with word slugs ("luxurious-blizzard"), not UUIDs.
            DEVIN -> id.length <= 64 && DEVIN_SESSION_ID.matches(id)
        }
    }
}
