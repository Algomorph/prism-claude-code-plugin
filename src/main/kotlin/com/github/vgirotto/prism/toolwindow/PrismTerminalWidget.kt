package com.github.vgirotto.prism.toolwindow

import com.github.vgirotto.prism.services.AgentSettingsState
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

/** The chat terminal: a [JBTerminalWidget] whose copies go through Smart copy. */
internal class PrismTerminalWidget(
    project: Project,
    settingsProvider: JBTerminalSystemSettingsProviderBase,
    parent: Disposable,
) : JBTerminalWidget(project, settingsProvider, parent) {

    override fun createTerminalPanel(
        settingsProvider: SettingsProvider,
        styleState: StyleState,
        textBuffer: TerminalTextBuffer,
    ): JBTerminalPanel {
        val panel = PrismTerminalPanel(settingsProvider as JBTerminalSystemSettingsProviderBase, textBuffer, styleState)
        Disposer.register(this, panel)
        return panel
    }
}

private class PrismTerminalPanel(
    settingsProvider: JBTerminalSystemSettingsProviderBase,
    textBuffer: TerminalTextBuffer,
    styleState: StyleState,
) : JBTerminalPanel(settingsProvider, textBuffer, styleState) {

    // Runs inside TerminalPanel's constructor, so it must not read this class's own state.
    override fun createCopyPasteHandler(): TerminalCopyPasteHandler =
        SmartCopyHandler(super.createCopyPasteHandler()) { AgentSettingsState.getInstance().smartCopy }
}
