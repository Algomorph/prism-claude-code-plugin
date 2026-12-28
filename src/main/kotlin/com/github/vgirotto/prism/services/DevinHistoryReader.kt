package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.ConversationMessage
import com.github.vgirotto.prism.model.ConversationSummary
import com.github.vgirotto.prism.model.ToolUseEntry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.openapi.diagnostic.Logger
import java.io.File
import java.time.Instant

/**
 * Reads Devin's conversation history: session metadata from `devin list --format json`
 * via [DevinSessionCatalog], and a selected conversation's messages from the CLI's own
 * transcript file, `transcripts/<session_id>.json` in its data directory — the same
 * directory the session locks live in.
 *
 * The transcript is an ATIF trace: one JSON object per session with a `steps` array.
 * Each step carries a `source` (`system`, `user`, `agent`), a `message`, and — for
 * agent steps — the model name and any tool calls. User steps become user messages,
 * agent steps become assistant messages carrying the model and tool-call names;
 * system steps are the CLI's internal prompts and rules, and never render. The
 * format is internal and schema-versioned: a missing, unparseable, or
 * session-mismatched transcript leaves the conversation as its summary alone. Search
 * is over titles — the only text the listing provides — never transcript content.
 */
class DevinHistoryReader(
    private val projectBasePath: String?,
    private val catalog: DevinSessionCatalog = DevinSessionCatalog(projectBasePath),
    private val transcriptsDir: File =
        File(System.getProperty("user.home"), ".local/share/devin/cli/transcripts"),
) : HistoryReader {

    private val log = Logger.getInstance(DevinHistoryReader::class.java)

    override fun listConversations(limit: Int): List<ConversationSummary> =
        summaries().take(limit).toList()

    /**
     * The session's transcript messages, or empty when the session has no readable
     * transcript — [HistoryPanel] then shows the summary alone, which it already
     * renders for a conversation without messages.
     */
    override fun loadConversation(sessionId: String): List<ConversationMessage> {
        val file = File(transcriptsDir, "$sessionId.json")
        if (!file.isFile) return emptyList()

        val root = try {
            JsonParser.parseString(file.readText()).asJsonObject
        } catch (e: Exception) {
            log.debug("Failed to parse Devin transcript: ${file.name}", e)
            return emptyList()
        }
        // A transcript for another session must never stand in for this one.
        if (root.get("session_id")?.takeUnless { it.isJsonNull }?.asString != sessionId) {
            return emptyList()
        }

        val steps = try {
            root.getAsJsonArray("steps")
        } catch (_: Exception) {
            null
        } ?: return emptyList()

        val messages = mutableListOf<ConversationMessage>()
        var index = 0
        for (element in steps) {
            val step = element as? JsonObject ?: continue
            val msg = runCatching { parseStep(step, index) }.getOrNull() ?: continue
            messages.add(msg)
            index++
        }
        return messages
    }

    /**
     * Maps one ATIF step. Only `user` and `agent` steps are conversation; `system`
     * steps are the CLI's internal prompts and rules. A step without a parseable
     * timestamp is not placeable in the conversation and is dropped, as the other
     * readers drop it.
     */
    private fun parseStep(step: JsonObject, index: Int): ConversationMessage? {
        val source = step.get("source")?.takeUnless { it.isJsonNull }?.asString ?: return null
        if (source != "user" && source != "agent") return null

        val timestamp = step.get("timestamp")?.takeUnless { it.isJsonNull }?.asString?.let {
            try {
                Instant.parse(it)
            } catch (_: Exception) {
                null
            }
        } ?: return null

        val content = step.get("message")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        if (source == "user") {
            return ConversationMessage(
                uuid = "$index",
                timestamp = timestamp,
                type = "user",
                role = "user",
                content = content,
                model = null,
                toolUses = emptyList(),
            )
        }

        val model = step.get("model_name")?.takeUnless { it.isJsonNull }?.asString
        val toolUses = step.getAsJsonArray("tool_calls")?.mapNotNull { element ->
            val call = element as? JsonObject ?: return@mapNotNull null
            ToolUseEntry(
                name = call.get("function_name")?.takeUnless { it.isJsonNull }?.asString
                    ?: "unknown",
                id = call.get("tool_call_id")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
            )
        } ?: emptyList()

        return ConversationMessage(
            uuid = "$index",
            timestamp = timestamp,
            type = "assistant",
            role = "assistant",
            content = content,
            model = model,
            toolUses = toolUses,
        )
    }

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