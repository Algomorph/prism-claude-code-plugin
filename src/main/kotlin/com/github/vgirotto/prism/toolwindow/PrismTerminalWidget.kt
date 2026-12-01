package com.github.vgirotto.prism.toolwindow

import com.github.vgirotto.prism.services.AgentSettingsState
import com.github.vgirotto.prism.toolwindow.math.FormulaOverlay
import com.github.vgirotto.prism.toolwindow.math.TerminalView
import com.github.vgirotto.prism.toolwindow.math.textBaseline
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.terminal.JBTerminalPanel
import com.intellij.terminal.JBTerminalSystemSettingsProviderBase
import com.intellij.terminal.JBTerminalWidget
import com.jediterm.terminal.TerminalCopyPasteHandler
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalTextBuffer
import com.jediterm.terminal.ui.settings.SettingsProvider
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.util.Collections
import java.util.WeakHashMap

/** The chat terminal: a [JBTerminalWidget] whose copies go through Smart copy and that draws the agent's LaTeX formulas typeset. */
internal class PrismTerminalWidget(
    project: Project,
    settingsProvider: JBTerminalSystemSettingsProviderBase,
    parent: Disposable,
) : JBTerminalWidget(project, settingsProvider, parent) {

    /** The chat's transcript file, once its session is known. */
    @Volatile
    var transcriptPath: () -> String? = { null }

    override fun createTerminalPanel(
        settingsProvider: SettingsProvider,
        styleState: StyleState,
        textBuffer: TerminalTextBuffer,
    ): JBTerminalPanel {
        val panel = PrismTerminalPanel(settingsProvider as JBTerminalSystemSettingsProviderBase, textBuffer, styleState) {
            transcriptPath()
        }
        Disposer.register(this, panel)
        return panel
    }
}

internal class PrismTerminalPanel(
    settingsProvider: JBTerminalSystemSettingsProviderBase,
    private val buffer: TerminalTextBuffer,
    styleState: StyleState,
    transcriptPath: () -> String?,
) : JBTerminalPanel(settingsProvider, buffer, styleState) {

    private val overlay = FormulaOverlay(buffer, this, transcriptPath, ::isRenderingMath)
    private var metricsCellSize: Dimension? = null
    private var fontSize = 0f
    private var baseline = 0

    init {
        live += this
        Disposer.register(this, overlay)
        val pointer = object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) = overlay.pointerMoved(e.point)
            override fun mouseDragged(e: MouseEvent) = overlay.pointerMoved(e.point)
            override fun mouseExited(e: MouseEvent) = overlay.pointerMoved(null)
        }
        addMouseMotionListener(pointer)
        addMouseListener(pointer)
    }

    // Runs inside TerminalPanel's constructor, so it must not read this class's own state.
    override fun createCopyPasteHandler(): TerminalCopyPasteHandler =
        SmartCopyHandler(super.createCopyPasteHandler()) { AgentSettingsState.getInstance().smartCopy }

    override fun paintComponent(g: Graphics) {
        if (!isRenderingMath()) {
            super.paintComponent(g)
            return
        }
        buffer.lock()
        try {
            super.paintComponent(g)
            overlay.paint(g as Graphics2D, view(), selection)
        } finally {
            buffer.unlock()
        }
    }

    override fun dispose() {
        live -= this
        super.dispose()
    }

    private fun isRenderingMath() = AgentSettingsState.getInstance().renderMath

    private fun view(): TerminalView {
        if (myCharSize != metricsCellSize) {
            val font = createFont()
            val metrics = getFontMetrics(font)
            fontSize = font.size2D
            baseline = textBaseline(myCharSize.height, metrics.height, metrics.descent)
            metricsCellSize = Dimension(myCharSize)
        }
        return TerminalView(
            myCharSize.width, myCharSize.height, insetX, myClientScrollOrigin, height, foreground, fontSize, baseline,
        )
    }

    companion object {
        private val live: MutableSet<PrismTerminalPanel> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

        /** Repaints every open chat terminal, as after the math setting changes. */
        fun repaintAll() = synchronized(live) { live.toList() }.forEach { it.repaint() }
    }
}
