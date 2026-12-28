package com.github.vgirotto.prism.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * [AgentTtyConnector.write] is the single chokepoint for every PTY write: user keystrokes,
 * sequences Prism forwards, and JediTerm's own terminal replies all pass through it. Devin
 * mishandles JediTerm's automatic OSC 10/11 color-query replies — the payload leaks into the
 * input line and the trailing BEL (Ctrl+G) fires `open_external_editor`, dropping the session
 * into vim — so the connector drops those replies and forwards everything else untouched.
 */
class AgentTtyConnectorTest {

    private class FakeProcess : Process() {
        val written = ByteArrayOutputStream()
        override fun getOutputStream(): OutputStream = written
        override fun getInputStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = 0
        override fun exitValue(): Int = 0
        override fun destroy() {}
        override fun destroyForcibly(): Process {
            destroy()
            return this
        }
    }

    private fun connectorFor(process: FakeProcess) = AgentTtyConnector(
        process = process,
        charset = StandardCharsets.UTF_8,
        writeQueue = null,
    )

    @Test
    fun `JediTerm color query replies never reach the pty`() {
        val process = FakeProcess()
        val connector = connectorFor(process)

        connector.write("\u001B]10;rgb:bcbc/bebe/c4c4\u0007")
        connector.write("\u001B]11;rgb:1e1e/1f1f/2222\u0007")

        assertEquals("", String(process.written.toByteArray(), StandardCharsets.UTF_8))
    }

    @Test
    fun `typed input and forwarded control sequences still reach the pty`() {
        val process = FakeProcess()
        val connector = connectorFor(process)

        connector.write("hello")
        connector.write("\u001B")
        connector.write("\r")

        assertEquals("hello\u001B\r", String(process.written.toByteArray(), StandardCharsets.UTF_8))
    }
}