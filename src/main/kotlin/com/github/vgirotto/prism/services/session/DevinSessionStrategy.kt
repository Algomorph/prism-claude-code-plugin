package com.github.vgirotto.prism.services.session

import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.model.AgentCli.Companion.isValidSessionId
import com.github.vgirotto.prism.services.ResolvedCliCommand
import com.intellij.openapi.diagnostic.Logger
import java.io.File
import java.nio.file.Path

/**
 * Devin: the CLI's own terminal title is `devin: <dirname>` — it carries neither the chat
 * name nor the session id, so it is only a "this is a Devin frame" marker ([parseTitle]).
 * The tab's name therefore does not come from the title: the tracker reads it from
 * `devin list` through a [ChatSessionTracker.NameSource] wired per tab, so the tab follows
 * Devin's auto-generated and `/rename`d session names instead of keeping the placeholder.
 *
 * Identity instead comes from Devin's on-disk session locks ([DevinLockIdentitySource]):
 * a live session holds `session_locks/<id>.lock` containing a worker PID. A lock is stale
 * forever after the session dies, so the PID must be a live descendant of this tab's PTY
 * process — which is also what makes the mapping per-tab: two Devin tabs hold two locks
 * with two different PIDs. The source reports absolute state ([clearsWhenAbsent]): when no
 * live lock matches, the identity is gone, not merely unreported.
 */
class DevinSessionStrategy(
    private val locksDir: Path = defaultLocksDir(),
) : AgentSessionStrategy {

    override fun launchCommand(tab: TabSessionFiles, command: ResolvedCliCommand): ResolvedCliCommand =
        command

    override fun launchEnvironment(): Map<String, String?> = emptyMap()

    override fun parseTitle(title: String): TitleReading? =
        if (TITLE_PREFIX.matchEntire(title.trim()) != null) TitleReading.Unnamed(null) else null

    /** Locks report every switch: `/new`, `/resume` and `/fork` each move the tab to another session. */
    override fun reportsSwitches(): Boolean = true

    override fun followsSwitches(): Boolean = true

    override fun identityEvents(tab: TabSessionFiles): IdentityEventSource =
        DevinLockIdentitySource({ descendantsOf(tab.process) }, locksDir)

    /** Devin titles carry no id hint; [IdHint] is never produced for this agent. */
    override fun resolveIdentity(hint: IdHint): SessionIdentity? = null

    /** Devin titles carry no name, so there is no cut-off name to complete. */
    override fun fullName(identity: SessionIdentity, shown: String): String? = null

    companion object {
        /** `devin: <anything>` — the fixed prefix of Devin's OSC title. */
        private val TITLE_PREFIX = Regex("devin: .*")

        internal fun defaultLocksDir(): Path =
            File(System.getProperty("user.home"), ".local/share/devin/cli/session_locks").toPath()
    }
}

/**
 * Resolves this tab's Devin session id from the session locks: the lock file's name is the
 * session id, its content the session's worker PID. The id counts only when that PID is a
 * live descendant of [process] — stale locks survive their session, and the descendant
 * check is also what separates concurrent tabs, each of which owns a distinct worker.
 *
 * Absolute state: no live match means the tab has no identifiable session (none started
 * yet, or it ended), so [clearsWhenAbsent] is true and a null [poll] clears identity.
 */
class DevinLockIdentitySource(
    private val descendants: () -> Set<Long>,
    private val locksDir: Path,
) : IdentityEventSource {

    override fun clearsWhenAbsent(): Boolean = true

    override fun poll(): SessionIdentity? {
        val descendants = descendants()
        if (descendants.isEmpty()) return null

        val locks = try {
            locksDir.toFile().listFiles { f -> f.isLockCandidate() }?.toList().orEmpty()
        } catch (e: Exception) {
            log.debug("Could not list Devin session locks in $locksDir", e)
            return null
        }

        val matches = locks.mapNotNull { lock ->
            val pid = try {
                // PID-sized bound: the scan must not block on an unbounded read.
                lock.inputStream().use { String(it.readNBytes(MAX_LOCK_BYTES)) }.trim().toLongOrNull()
            } catch (_: Exception) {
                null
            }
            if (pid != null && pid in descendants) lock.name.removeSuffix(LOCK_SUFFIX) else null
        }
        return matches.singleOrNull()?.let { SessionIdentity(it, null) }
    }

    private companion object {
        private val log = Logger.getInstance(DevinLockIdentitySource::class.java)
        private const val LOCK_SUFFIX = ".lock"

        /** A lock file holds a decimal PID; anything past this is not one. */
        private const val MAX_LOCK_BYTES = 32

        /**
         * Regular, unlinked files with a valid Devin slug name only — a malformed or
         * special file must neither block the scan nor count toward ambiguity.
         */
        private fun File.isLockCandidate(): Boolean =
            name.endsWith(LOCK_SUFFIX) &&
                AgentCli.DEVIN.isValidSessionId(name.removeSuffix(LOCK_SUFFIX)) &&
                java.nio.file.Files.isRegularFile(
                    toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS,
                )
    }
}

/** Live descendant PIDs of [process] (its whole tree below the PTY shell); empty when none. */
private fun descendantsOf(process: Process?): Set<Long> {
    val pids = HashSet<Long>()
    try {
        // pty4j's Process does not implement toHandle(); resolve through the PID.
        val pid = process?.pid() ?: return emptySet()
        ProcessHandle.of(pid).ifPresent { it.descendants().forEach { d -> pids.add(d.pid()) } }
    } catch (_: Exception) {}
    return pids
}
