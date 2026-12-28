package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.ConversationMessage
import com.github.vgirotto.prism.model.ConversationSummary
import java.time.Instant

/**
 * Reads Devin's conversation history from `devin list --format json` via [DevinSessionCatalog].
 *
 * Metadata-only by design: the CLI lists session id, title, working directory and activity
 * times, but exposes no transcript file in the layout [loadConversation] renders, so rows
 * map to summaries and a selected conversation loads no messages. Search is over titles —
 * the only text the listing provides — never transcript content.
 */
class DevinHistoryReader(
    private val projectBasePath: String?,
    private val catalog: DevinSessionCatalog = DevinSessionCatalog(projectBasePath),
) : HistoryReader {

    override fun listConversations(limit: Int): List<ConversationSummary> =
        summaries().take(limit).toList()

    /** Devin exposes no transcript source Prism can render; selecting a row shows nothing. */
    override fun loadConversation(sessionId: String): List<ConversationMessage> = emptyList()

    override fun searchConversations(query: String, limit: Int): List<ConversationSummary> {
        if (query.isBlank()) return listConversations(limit)
        val lower = query.lowercase()
        return summaries().filter { it.firstUserMessage.lowercase().contains(lower) }
            .take(limit).toList()
    }

    /** The listing is project-scoped already: `devin list` ran in [projectBasePath]. */
    private fun summaries(): Sequence<ConversationSummary> =
        catalog.sessions().orEmpty().asSequence()
            .map { row ->
                ConversationSummary(
                    sessionId = row.id,
                    filePath = "",
                    startTime = Instant.ofEpochSecond(row.lastActivityAt),
                    lastTime = Instant.ofEpochSecond(row.lastActivityAt),
                    messageCount = 0,
                    firstUserMessage = row.title,
                    model = "",
                    cwd = row.workingDirectory,
                )
            }
            .sortedByDescending { it.lastTime }
}
