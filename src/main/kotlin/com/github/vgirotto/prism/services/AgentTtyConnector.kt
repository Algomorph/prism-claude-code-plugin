package com.github.vgirotto.prism.services

import com.github.vgirotto.prism.model.AgentCli
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.ProcessTtyConnector
import com.pty4j.PtyProcess
import com.pty4j.WinSize
import java.nio.charset.Charset

/**
 * TtyConnector that wraps a PtyProcess for an agent CLI.
 * Intercepts writes to detect when the user sends a message (Enter key),
 * and monitors reads to detect when the agent finishes responding.
 * Parses initial output to detect model and effort/reasoning level using
 * a CLI-specific [BannerParser].
 */
class AgentTtyConnector(
    process: Process,
    charset: Charset,
    private val onUserInput: (() -> Unit)? = null,
    private val onOutputActivity: (() -> Unit)? = null,
    private val onStartupParsed: ((model: String, effort: String) -> Unit)? = null,
    private val bannerParser: BannerParser = ClaudeBannerParser,
    private val writeQueue: ((() -> Unit) -> Unit)? = null,
) : ProcessTtyConnector(process, charset) {

    constructor(
        process: Process,
        charset: Charset,
        cli: AgentCli,
        onUserInput: (() -> Unit)? = null,
        onOutputActivity: (() -> Unit)? = null,
        onStartupParsed: ((model: String, effort: String) -> Unit)? = null,
        writeQueue: ((() -> Unit) -> Unit)? = null,
    ) : this(
        process = process,
        charset = charset,
        onUserInput = onUserInput,
        onOutputActivity = onOutputActivity,
        onStartupParsed = onStartupParsed,
        bannerParser = BannerParser.forCli(cli),
        writeQueue = writeQueue,
    )

    @Volatile
    private var lastOutputTime = 0L

    /** Buffer initial output to parse model/effort from the agent's startup banner */
    private val startupBuffer = StringBuilder()

    @Volatile
    private var startupParsed = false

    override fun getName(): String = "Prism"

    override fun isConnected(): Boolean = process.isAlive

    override fun resize(termSize: TermSize) {
        val ptyProcess = process
        if (ptyProcess is PtyProcess && ptyProcess.isAlive) {
            ptyProcess.winSize = WinSize(termSize.columns, termSize.rows)
        }
    }

    override fun write(bytes: ByteArray) {
        if (bytes.any { it == '\r'.code.toByte() || it == '\n'.code.toByte() }) {
            onUserInput?.invoke()
        }
        queued { writeDirect(bytes) }
    }

    override fun write(string: String) {
        if (isOscColorQueryReply(string)) return
        if (string.contains('\r') || string.contains('\n')) {
            onUserInput?.invoke()
        }
        queued { writeDirect(string) }
    }

    /**
     * JediTerm automatically answers the OSC 10/11 foreground/background color queries
     * (`ESC]10;?` / `ESC]11;?`) agents emit at startup with `ESC]10;rgb:rr/gg/bb` + BEL.
     * Devin does not consume that reply as a color response: the payload lands in its input
     * line and the trailing BEL (Ctrl+G) then fires `open_external_editor`, dropping the
     * session into vim over an empty tempfile. An unanswered color query degrades gracefully
     * — Devin simply skips theme auto-detection and paints its TUI — so the reply is dropped
     * here rather than allowed to reach the agent's stdin. Only JediTerm's own replies match
     * this prefix; typed input and Prism's forwarded sequences never start with `ESC]10;`.
     */
    private fun isOscColorQueryReply(s: String): Boolean =
        s.startsWith("\u001B]10;") || s.startsWith("\u001B]11;")

    /**
     * Hands [write] to the session's PTY write queue when there is one, so a typed
     * character cannot land between the body and the Enter of a staged Codex sequence.
     * Keystrokes typed during a sequence are held until it finishes instead — a prompt
     * that submits a beat late beats one that submits a keystroke early.
     */
    private fun queued(write: () -> Unit) {
        val queue = writeQueue
        if (queue == null) write() else queue(write)
    }

    // super calls cannot be made from inside a lambda, so the queued write goes through
    // these instead.
    private fun writeDirect(bytes: ByteArray) = super.write(bytes)
    private fun writeDirect(string: String) = super.write(string)

    override fun read(buf: CharArray, offset: Int, length: Int): Int {
        val bytesRead = super.read(buf, offset, length)
        if (bytesRead > 0) {
            // Only treat as meaningful output if it contains printable text.
            // Cursor blink (\e[?25h / \e[?25l) and other terminal control sequences
            // are filtered out to prevent sessions from being stuck in WORKING state.
            if (containsPrintableText(buf, offset, bytesRead)) {
                lastOutputTime = System.currentTimeMillis()
                onOutputActivity?.invoke()
            }

            // Buffer output and try to parse startup banner on each read
            if (!startupParsed) {
                startupBuffer.append(buf, offset, bytesRead)
                tryParseModel()
                // Stop buffering after 16KB to avoid memory waste
                if (startupBuffer.length > 16384) {
                    startupParsed = true
                    startupBuffer.clear()
                }
            }
        }
        return bytesRead
    }

    /**
     * Returns true if the buffer contains printable text (not just escape sequences).
     * Cursor blink is typically pure CSI sequences (\e[?25h / \e[?25l) with no printable chars.
     * Real agent output always contains printable characters (text, code, etc.).
     */
    private fun containsPrintableText(buf: CharArray, offset: Int, length: Int): Boolean {
        var i = offset
        val end = offset + length
        while (i < end) {
            val c = buf[i]
            if (c == '\u001B') {
                // Skip escape sequence
                i++
                if (i >= end) break
                when (buf[i]) {
                    '[' -> {
                        // CSI sequence \e[...{final byte 0x40-0x7E}
                        i++
                        while (i < end && buf[i].code !in 0x40..0x7E) i++
                        if (i < end) i++
                    }
                    ']' -> {
                        // OSC sequence \e]...BEL
                        i++
                        while (i < end && buf[i] != '\u0007') i++
                        if (i < end) i++
                    }
                    else -> i++ // 2-byte escape
                }
            } else if (c.code >= 0x20 && c.code != 0x7F) {
                return true // printable character (ASCII or Unicode)
            } else {
                i++ // control character (\n, \r, etc.)
            }
        }
        return false
    }

    /**
     * Try to parse model/effort from accumulated output.
     * Called on each read() and also from idle monitor.
     */
    fun tryParseStartup() {
        if (!startupParsed && startupBuffer.isNotEmpty()) {
            tryParseModel()
        }
    }

    private fun tryParseModel() {
        val parsed = bannerParser.parse(startupBuffer.toString()) ?: return
        val (model, effort) = parsed
        startupParsed = true
        startupBuffer.clear()
        onStartupParsed?.invoke(model, effort)
    }

    fun getIdleTimeMs(): Long {
        val last = lastOutputTime
        return if (last == 0L) Long.MAX_VALUE else System.currentTimeMillis() - last
    }
}
