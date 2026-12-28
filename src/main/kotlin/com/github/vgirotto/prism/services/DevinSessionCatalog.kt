package com.github.vgirotto.prism.services

import com.google.gson.JsonParser
import com.intellij.openapi.diagnostic.Logger
import java.io.File
import java.util.concurrent.TimeUnit

/** One row of `devin list --format json`: a saved Devin session's metadata. */
data class DevinSessionRow(
    val id: String,
    val title: String,
    val workingDirectory: String,
    val lastActivityAt: Long,
)

/**
 * The supported read channel for Devin's saved sessions: `devin list --format json`, run
 * in the IDE project's directory so the CLI itself scopes the listing to the project.
 *
 * [CliProbe] is deliberately not reused: it merges stderr into stdout, inherits the IDE's
 * working directory, and never checks the exit code — all three would corrupt the JSON or
 * the failure signal. Results are cached for [ttlMs] so a restore batch or a panel open
  * pays one process spawn, not one per caller.
 */
class DevinSessionCatalog(
    private val projectBasePath: String?,
    private val listOutput: () -> String? = { runList(projectBasePath) },
    private val ttlMs: Long = CACHE_TTL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private data class Cached(val atMs: Long, val rows: List<DevinSessionRow>?)

    @Volatile private var cached: Cached? = null

    /** This project's saved sessions, or null when the listing itself failed. */
    fun sessions(): List<DevinSessionRow>? {
        cached?.let { if (now() - it.atMs < ttlMs) return it.rows }
        val rows = listOutput()?.let(::parse)
        cached = Cached(now(), rows)
        return rows
    }

    /** True when [sessionId] is a listed session; false on a failed listing too (fail closed). */
    fun contains(sessionId: String): Boolean =
        sessions()?.any { it.id == sessionId } == true

    /** The listed title of [sessionId], or null when unlisted or the listing failed. */
    fun titleOf(sessionId: String): String? =
        sessions()?.firstOrNull { it.id == sessionId }?.title

    /** The session row [idOrPrefix] names, only when it names exactly one. */
    fun complete(idOrPrefix: String): DevinSessionRow? =
        sessions()?.filter { it.id == idOrPrefix || it.id.startsWith(idOrPrefix) }
            ?.singleOrNull()

    companion object {
        private val log = Logger.getInstance(DevinSessionCatalog::class.java)
        private const val LIST_TIMEOUT_SEC = 10L
        private const val CACHE_TTL_MS = 2_000L

        internal fun parse(json: String): List<DevinSessionRow>? = try {
            JsonParser.parseString(json).asJsonArray.mapNotNull { element ->
                // A bad row — or merely an explicit JSON null field — drops only itself.
                runCatching {
                    val row = element.asJsonObject
                    val id = row.get("id")?.takeUnless { it.isJsonNull }?.asString
                        ?: return@mapNotNull null
                    DevinSessionRow(
                        id = id,
                        title = row.get("title")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                        workingDirectory = row.get("working_directory")
                            ?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
                        lastActivityAt = row.get("last_activity_at")
                            ?.takeUnless { it.isJsonNull }?.asLong ?: 0L,
                    )
                }.getOrNull()
            }
        } catch (e: Exception) {
            log.debug("Failed to parse devin list output", e)
            null
        }

        /**
         * `devin list --format json` in [basePath]'s directory; stdout on exit 0, else null.
         * Only the resolved executable is used — the configured command's arguments are
         * interactive-launch options (a `--` prompt among them would turn this read-only
         * probe into a normal invocation). Stderr stays separate so diagnostics cannot
         * corrupt the JSON payload.
         */
        private fun runList(basePath: String?): String? {
            val settings = AgentSettingsState.getInstance()
            val executable = DevinValidationService.getInstance()
                .getDevinCommand(settings.devinPath)?.executable ?: return null
            var process: Process? = null
            val stdout = java.util.concurrent.atomic.AtomicReference<ByteArray>()
            var drain: Thread? = null
            return try {
                process = ProcessBuilder(executable, "list", "--format", "json").apply {
                    basePath?.let { directory(File(it)) }
                    redirectErrorStream(false)
                }.start()
                drain = Thread {
                    try {
                        stdout.set(process.inputStream.readBytes())
                    } catch (_: Exception) { /* stream closed on kill */ }
                }.apply { isDaemon = true; start() }
                Thread { try { process.errorStream.readBytes() } catch (_: Exception) {} }
                    .apply { isDaemon = true; start() }
                if (!process.waitFor(LIST_TIMEOUT_SEC, TimeUnit.SECONDS)) {
                    return null
                }
                drain.join(1_000)
                if (process.exitValue() != 0) null else stdout.get()?.let(::String)
            } catch (e: Exception) {
                log.debug("devin list failed", e)
                null
            } finally {
                if (process?.isAlive == true) {
                    process.destroyForcibly() // also a configured wrapper's surviving children
                    try {
                        process.toHandle().descendants().forEach { it.destroyForcibly() }
                    } catch (_: Exception) {}
                }
                drain?.join(1_000)
            }
        }
    }
}
