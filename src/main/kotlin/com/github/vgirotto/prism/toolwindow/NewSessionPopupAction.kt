package com.github.vgirotto.prism.toolwindow

import com.github.vgirotto.prism.i18n.PrismBundle
import com.github.vgirotto.prism.icons.PrismIcons
import com.github.vgirotto.prism.model.AgentCli
import com.github.vgirotto.prism.services.AgentSettingsState
import com.github.vgirotto.prism.services.ClaudeValidationService
import com.github.vgirotto.prism.services.CodexValidationService
import com.github.vgirotto.prism.services.DevinValidationService
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.PlatformDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.SimpleListCellRenderer
import java.awt.KeyboardFocusManager
import java.util.concurrent.TimeUnit
import javax.swing.JComponent
import javax.swing.Icon

/**
 * "+ New Session" entry point on the tool-window title bar.
 *
 * If more than one supported agent CLI is installed, clicking opens a small
 * popup so the user can pick one. If exactly one is installed, that CLI is
 * launched directly — a user with only one agent installed should not hit a
 * "not found" error for another agent just because it is the configured
 * [AgentSettingsState.defaultCli]. If none is installed, the default CLI is
 * used so its own installation/configuration error surfaces.
 */
class NewSessionPopupAction(
    private val createSessionTab: (AgentCli, com.intellij.ui.content.ContentManager?) -> Unit,
    private val targetManagerProvider: (AnActionEvent) -> com.intellij.ui.content.ContentManager? = {
        it.getData(PlatformDataKeys.CONTENT_MANAGER)
    },
    text: String = PrismBundle.message("toolwindow.new.session"),
    description: String = PrismBundle.message("toolwindow.new.session.desc"),
    icon: Icon? = AllIcons.General.Add,
) : DumbAwareAction(
    text,
    description,
    icon,
) {

    private val log = Logger.getInstance(NewSessionPopupAction::class.java)

    override fun actionPerformed(e: AnActionEvent) {
        // Availability checks stat the filesystem and read the login-shell environment,
        // which can block while the platform loads it, and IntelliJ forbids blocking I/O
        // on the EDT. Resolve the installed CLIs on a pooled thread, then marshal the
        // popup/session UI back to the EDT.
        val clickedAtNanos = System.nanoTime()
        val anchor = e.inputEvent?.component as? JComponent
        val targetManager = targetManagerProvider(e)
        ApplicationManager.getApplication().executeOnPooledThread {
            val installed = AgentCliAvailability.installed()
            val resolvedAtNanos = System.nanoTime()
            ApplicationManager.getApplication().invokeLater {
                // The click-to-popup phase has no other trace in the log, and it is the
                // phase users perceive as "New Session is slow".
                val availabilityMs = TimeUnit.NANOSECONDS.toMillis(resolvedAtNanos - clickedAtNanos)
                val uiMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - clickedAtNanos)
                log.info(
                    "timing: new session click → availability $availabilityMs ms → ui $uiMs ms" +
                        " (installed=${installed.joinToString(",") { it.name.lowercase() }.ifEmpty { "none" }})"
                )
                when {
                    // Let createSessionTab surface the not-installed error for the default CLI.
                    installed.isEmpty() -> createSessionTab(AgentSettingsState.getInstance().defaultCli, targetManager)
                    // Exactly one installed: launch it, not the (possibly absent) default.
                    installed.size == 1 -> createSessionTab(installed.first(), targetManager)
                    else -> showPicker(anchor, installed, targetManager)
                }
            }
        }
    }

    private fun showPicker(
        anchor: JComponent?,
        installed: List<AgentCli>,
        targetManager: com.intellij.ui.content.ContentManager?,
    ) {
        val defaultCli = AgentSettingsState.getInstance().defaultCli
        val ordered = listOf(defaultCli).filter { it in installed } + (installed - defaultCli)

        // Without focus the terminal stays the key target, and Escape reaches the running
        // agent instead of closing the picker.
        val previousFocusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
        val popup = JBPopupFactory.getInstance().createPopupChooserBuilder(ordered)
            .setTitle("New Agent Session")
            // Marked with the same icons the chat tabs carry, so the picker and its result
            // look alike. The (nullValue, Function) overload is scheduled for removal; the
            // customizer form has to blank the label itself for a null value.
            .setRenderer(
                SimpleListCellRenderer.create<AgentCli> { label, value, _ ->
                    label.text = value?.displayName().orEmpty()
                    label.icon = value?.let { PrismIcons.forCli(it) }
                }
            )
            .setRequestFocus(true)
            .setItemChosenCallback { createSessionTab(it, targetManager) }
            .createPopup()

        // Give focus back on cancel; a chosen item is left alone, since the new tab takes it.
        popup.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                if (event.isOk) return
                ApplicationManager.getApplication().invokeLater {
                    previousFocusOwner?.requestFocusInWindow()
                }
            }
        })

        if (anchor?.isShowing == true) {
            popup.showUnderneathOf(anchor)
        } else {
            popup.showInFocusCenter()
        }
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT

}

/** Shared, short-lived CLI discovery for the + button and split submenus. */
internal object AgentCliAvailability {
    private const val CACHE_NANOS = 1_000_000_000L

    @Volatile
    private var cachedAtNanos = 0L

    @Volatile
    private var cached: List<AgentCli> = emptyList()

    @Synchronized
    fun installed(): List<AgentCli> {
        val now = System.nanoTime()
        if (cachedAtNanos != 0L && now - cachedAtNanos < CACHE_NANOS) return cached

        val settings = AgentSettingsState.getInstance()
        val list = mutableListOf<AgentCli>()
        if (ClaudeValidationService.getInstance().isClaudeAvailable(settings.claudePath)) list.add(AgentCli.CLAUDE)
        if (CodexValidationService.getInstance().isCodexAvailable(settings.codexPath)) list.add(AgentCli.CODEX)
        if (DevinValidationService.getInstance().isDevinAvailable(settings.devinPath)) list.add(AgentCli.DEVIN)
        cached = list
        cachedAtNanos = now
        return cached
    }
}

/** The CLI's own product name, as users know it. Shared with the chat tab tooltips. */
internal fun AgentCli.displayName(): String = when (this) {
    AgentCli.CLAUDE -> "Claude Code"
    AgentCli.CODEX -> "Codex"
    AgentCli.DEVIN -> "Devin"
}
