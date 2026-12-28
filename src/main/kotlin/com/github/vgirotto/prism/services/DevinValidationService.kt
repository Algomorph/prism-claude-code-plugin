package com.github.vgirotto.prism.services

import com.intellij.openapi.diagnostic.Logger
import java.util.concurrent.TimeUnit

/**
 * Service for validating Devin CLI installation and process health.
 *
 * Mirrors [CodexValidationService]; all three delegate path lookup to
 * [CliBinaryLocator] so the search strategy stays consistent.
 */
class DevinValidationService {

    private val log = Logger.getInstance(DevinValidationService::class.java)

    private val locator get() = LOCATOR

    /** True if the Devin CLI is available in known locations or on PATH. */
    fun isDevinAvailable(): Boolean = locator.exists()

    /**
     * True if [configuredPath] (typically [AgentSettingsState.devinPath])
     * resolves to a runnable binary, either directly or via PATH lookup.
     */
    fun isDevinAvailable(configuredPath: String): Boolean = getDevinCommand(configuredPath) != null

    /** Full path to the Devin CLI, or null if it cannot be located. */
    fun getDevinPath(): String? = locator.locate()

    /** Resolves [configuredPath] to a runnable binary, or null if it cannot. */
    fun getDevinPath(configuredPath: String): String? = locator.resolve(configuredPath)

    /** Resolves a configured Devin command, including literal arguments. */
    fun getDevinCommand(configuredCommand: String): ResolvedCliCommand? = locator.resolveCommand(configuredCommand)

    fun validateDevinVersion(): Boolean {
        return try {
            val process = ProcessBuilder("devin", "--version").start()
            val completed = process.waitFor(5, TimeUnit.SECONDS)
            completed && process.exitValue() == 0
        } catch (e: Exception) {
            log.debug("Devin version validation failed", e)
            false
        }
    }

    /** Parse the semantic version from `devin --version` (e.g. "devin 3000.18.13 (...)"). */
    fun getDevinVersion(devinCommand: String = "devin"): String? =
        CliProbe.versionIn(CliProbe.run(listOf(devinCommand, "--version"), 5))

    fun getDevinNotFoundMessage(): String {
        return """
            |Devin CLI is not installed.
            |
            |Install it with:
            |  curl -fsSL https://cli.devin.ai/install.sh | bash
            |Then authenticate with:
            |  devin auth login
            |
            |Then just start a new session — no IDE restart needed.
            |
            |If it still isn't found, restart the IDE so it re-reads your
            |shell's PATH, or set the full path in Settings > Prism.
        """.trimMargin()
    }

    companion object {
        private val LOCATOR = CliBinaryLocator(
            binaryName = "devin",
            candidatePaths = listOf(
                "~/.local/bin/devin",       // documented curl|bash install target on Linux/Mac
                "~/.npm-global/bin/devin",  // alternative npm global directory
                "/usr/local/bin/devin",     // Homebrew on Intel Mac
                "/opt/homebrew/bin/devin",  // Homebrew on Apple Silicon Mac
                "/usr/bin/devin",
            ),
        )

        private val INSTANCE = DevinValidationService()

        fun getInstance(): DevinValidationService = INSTANCE
    }
}
