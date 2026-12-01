package com.github.vgirotto.prism.toolwindow.math

import com.github.vgirotto.prism.services.ClaudeHistoryReader
import com.github.vgirotto.prism.services.CodexHistoryReader
import com.github.vgirotto.prism.services.session.AppendedLines
import com.google.gson.JsonParser
import java.nio.file.Path
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** [source] without the characters Claude's markdown renderer eats or styles: `\`, `_`, `*` and whitespace. */
fun matchKey(source: String): String = source.filterNot { it == '\\' || it == '_' || it == '*' || it.isWhitespace() }

private val FENCED_CODE = Regex("""^ {0,3}(```|~~~).*?(^ {0,3}\1[ \t]*$|\z)""", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
private val CODE_SPAN = Regex("""(`+)(?!`).+?(?<!`)\1(?!`)""", RegexOption.DOT_MATCHES_ALL)

/** The sources of the formulas in markdown [text], outside its code. */
fun formulasIn(text: String): List<String> {
    val prose = CODE_SPAN.replace(FENCED_CODE.replace(text, "\n"), "\n")
    return delimitedFormulas(prose).map { it.content }.filter { it.isNotEmpty() }
}

private const val MIN_FRAGMENT_KEY_LENGTH = 3

/** The formulas in the agent's messages of the transcript at [path], read on [reader]; [changed] runs there too. */
class TranscriptFormulas(
    private val path: () -> String?,
    private val reader: Executor,
    private val changed: () -> Unit,
) {
    private class Snapshot(val sourcesByKey: Map<String, Set<String>>) {
        val completions: MutableMap<Pair<String, ViewportEdge>, String?> = Collections.synchronizedMap(HashMap())
    }

    @Volatile
    private var snapshot = Snapshot(emptyMap())
    private val reading = AtomicBoolean()

    private var followedPath: String? = null
    private var lines: AppendedLines? = null
    private val sourcesByKey = HashMap<String, MutableSet<String>>()

    /** The source of the formula shown as [screenText], or null when no source, or more than one, has its key. */
    fun sourceFor(screenText: String): String? = snapshot.sourcesByKey[matchKey(screenText)]?.singleOrNull()

    /** The one source that ends ([ViewportEdge.TOP]) or starts ([ViewportEdge.BOTTOM]) with [fragment], or null. */
    fun completeFragment(fragment: String, cutBy: ViewportEdge): String? {
        val current = snapshot
        val cacheKey = fragment to cutBy
        synchronized(current.completions) {
            if (current.completions.containsKey(cacheKey)) return current.completions[cacheKey]
        }
        val completion = completionIn(current, matchKey(fragment), cutBy)
        current.completions[cacheKey] = completion
        return completion
    }

    private fun completionIn(current: Snapshot, fragmentKey: String, cutBy: ViewportEdge): String? {
        if (fragmentKey.length < MIN_FRAGMENT_KEY_LENGTH) return null
        val candidates = current.sourcesByKey.filterKeys {
            if (cutBy == ViewportEdge.TOP) it.endsWith(fragmentKey) else it.startsWith(fragmentKey)
        }.values.flatten().toSet()
        return candidates.singleOrNull()
    }

    /** Reads what was appended to the transcript since the last read, unless a read is already under way. */
    fun refresh() {
        if (!reading.compareAndSet(false, true)) return
        try {
            reader.execute {
                try {
                    readAppended()
                } finally {
                    reading.set(false)
                }
            }
        } catch (_: RejectedExecutionException) {
            reading.set(false)
        }
    }

    private fun readAppended() {
        var mapChanged = false
        val current = path()
        if (current != followedPath) {
            followedPath = current
            lines = current?.let { AppendedLines(Path.of(it)) }
            mapChanged = sourcesByKey.isNotEmpty()
            sourcesByKey.clear()
        }
        lines?.read(onReset = {
            mapChanged = mapChanged || sourcesByKey.isNotEmpty()
            sourcesByKey.clear()
        }) { line ->
            val text = agentText(line) ?: return@read
            for (source in formulasIn(text)) {
                if (sourcesByKey.getOrPut(matchKey(source)) { mutableSetOf() }.add(source)) mapChanged = true
            }
        }
        if (!mapChanged) return
        snapshot = Snapshot(sourcesByKey.mapValues { it.value.toSet() })
        changed()
    }

    private fun agentText(line: String): String? {
        val json = try {
            JsonParser.parseString(line).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        return ClaudeHistoryReader.assistantText(json) ?: CodexHistoryReader.assistantText(json)
    }
}
