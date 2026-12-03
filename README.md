# <img src="src/main/resources/icons/prism.svg" width="24" height="24" /> Prism — IDE Companion for Claude Code and Codex

[![Version](https://img.shields.io/badge/version-1.6.0-blue.svg)](https://github.com/VGirotto/prism-claude-code-plugin/releases)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![JetBrains](https://img.shields.io/badge/JetBrains-2024.3+-orange.svg)](https://plugins.jetbrains.com/plugin/31025-prism--ide-companion-for-claude-code-and-codex)

> [Leia em Português](README.pt-BR.md)

A full-featured JetBrains plugin that integrates both the **Claude Code CLI** and the **OpenAI Codex CLI** directly into your IDE — with a graphical interface, per-interaction diff view, conversation history, and multiple sessions in tabs or split panes.

Prism is a **local visual wrapper** — it spawns each agent CLI via a real PTY and makes **no external API calls**. You must have the CLI(s) installed and authenticated independently.

<img src="docs/images/prism.gif" width="80%" />

> **Disclaimer:** This is an unofficial community plugin, not affiliated with or endorsed by Anthropic, PBC or OpenAI. "Claude" and "Claude Code" are trademarks of Anthropic, PBC. "Codex" is a trademark of OpenAI.

---

## 🚀 Quick Install

> **3 steps to get started — no build required!**

### Prerequisites

| Requirement | Version | Notes |
|-------------|---------|-------|
| 🖥️ **JetBrains IDE** | 2024.3+ | IntelliJ IDEA, GoLand, WebStorm, PyCharm, CLion |
| 🤖 **Claude Code CLI** | 1.0+ | `npm install -g @anthropic-ai/claude-code` (optional if you only use Codex) |
| 🧠 **Codex CLI** | 0.10+ | `npm install -g @openai/codex` (optional if you only use Claude) |

At least one of the two CLIs is required. The "New Session" button shows a picker when both are installed.

### Option 1: JetBrains Marketplace (Recommended) ⭐

Install directly from the [**JetBrains Marketplace**](https://plugins.jetbrains.com/plugin/31025-prism--ide-companion-for-claude-code-and-codex), the official JetBrains plugin catalog — quick and easy.

1. ⚙️ Open **Settings → Plugins → Marketplace** in your IDE
2. 🔎 Search for **Prism - IDE Companion for Claude Code and Codex** and click **Install**
3. 🚀 Restart the IDE if prompted, then open **View → Tool Windows → Prism**

That's it! 🎉 You can manage future updates from **Settings → Plugins → Installed**.

<img src="docs/images/marketplace.png" alt="Prism listed in the JetBrains Marketplace" width="60%" />

### Option 2: Download from GitHub Releases 📦

1. 📦 Download the latest `.zip` from [**Releases**](https://github.com/VGirotto/prism-claude-code-plugin/releases)
2. ⚙️ In the IDE: **Settings → Plugins → ⚙️ Gear icon → Install Plugin from Disk**
3. 🚀 Restart the IDE if prompted, then open **View → Tool Windows → Prism**

### Option 3: Build Locally 🔧

<details>
<summary>Click to expand build instructions</summary>

```bash
git clone https://github.com/VGirotto/prism-claude-code-plugin.git
cd prism-claude-code-plugin

# Set JAVA_HOME to a JDK 21 installation
export JAVA_HOME="/path/to/jdk-21"

./gradlew buildPlugin

# Install: Settings > Plugins > Install Plugin from Disk
# Select: build/distributions/*.zip
```

</details>

---

## 🎬 Features in Action

### 🖥️ Interactive Terminal

Full agent terminal running inside the IDE with ANSI color support and real PTY (pty4j + JediTerm). Pick Claude Code or Codex when starting a new session.

Compact toolbar with quick actions: **Resume**, **Compact**, **Clear**, **Model**, **Effort**, **Cost**, **Templates**, and **Settings**. Every button works in both Claude Code and Codex sessions, mapped to each agent's own commands (for example, **Cost** runs `/cost` for Claude and opens Codex's `/usage` token-activity views).

<img src="docs/images/commands.gif" width="80%" />

---

### 📝 Agent Changes Panel

Automatic diff view of all files modified per interaction — native IDE side-by-side diff with history navigation between interactions. Works for both Claude and Codex sessions.

<img src="docs/images/changes.gif" width="80%" />

Navigate through interaction history:

<img src="docs/images/interactions.gif" width="80%" />

Revert per file or per entire interaction with a single click:

<img src="docs/images/revert.gif" width="80%" />

---

### 🖱️ Context Menu & IDE Integration

Right-click in editor to access: **Explain** / **Review** / **Fix** / **Generate Tests** / **Refactor**.

<img src="docs/images/context-menu.png" width="60%" />

- 📎 File reference with `@path` in the terminal
- 🎯 Auto-capture of context (active file, selection, open files)

---

### 🏷️ Named Chat Tabs

Chat tabs show the conversation name and an icon identifying Claude Code or Codex. Names update when you rename or switch conversations, making it easier to find the right chat among multiple sessions.

---

### Restore Chats After Restart

Reopen a project and continue where you left off: Prism restores chat tabs in the same order, with their agents and conversations. Enabled by default and configurable in Prism settings.

---

### 🪟 Split Sessions

Keep Claude Code and Codex sessions visible at the same time, side by side or stacked. Open **Split Sessions** in the Prism title bar to:

- Move the selected session into a **right** or **bottom** split when multiple tabs are open in its pane.
- Create a **new independent session** directly in a right or bottom split, choosing Claude Code or Codex.
- Use **Unsplit Sessions** to bring the panes back together.

Each session keeps its own terminal and toolbar. Editor actions target the last focused Prism session. The split menu appears when the IDE supports Tool Window tab splitting.

<img src="docs/images/split.png" alt="Claude Code and Codex sessions side by side with the Split Sessions menu open" width="80%" />

---

### 📋 Prompt Templates & Multi-Session

Reusable [Prompt Templates](docs/prompt-templates.md) with `{selection}`, `{file}`, `{language}` variables. Keep multiple independent sessions in tabs, or use Split Sessions to view them together.

<img src="docs/images/template-multisession.gif" width="80%" />

---

### 🕐 Conversation History

Browse past conversations with full-text search. Resume any previous session. The history view scopes to the active session's CLI:

- **Claude** sessions are read from `~/.claude/projects/<escaped-project-path>/*.jsonl`
- **Codex** sessions are read from `~/.codex/sessions/YYYY/MM/DD/rollout-*.jsonl` and filtered to the IDE project by `cwd`

<img src="docs/images/history.gif" width="80%" />

---

### 🎨 Terminal Appearance & Font Settings

Prism uses the IDE's terminal settings, so you can customize its appearance:

- **Font, size, and line spacing**: open **Settings → Tools → Terminal → Font Settings**. On IDEs 2025.1.1+, the Prism options menu (**⋮ → Font Settings…**) takes you there directly. Changes apply to open Prism terminals, and **Ctrl+mouse wheel** adjusts the font size.
- **Colors**: adjust the terminal palette in **Settings → Editor → Color Scheme → Console Colors**. The agent CLI's own theme also affects how its output looks.

On older IDEs, font settings are under **Settings → Editor → Color Scheme → Console Font**. The gear button in the agent toolbar opens **Prism settings**; the **Font Settings** entry is in the tool window's options menu.

<img src="docs/images/font-settings.png" alt="Prism terminal with the Font Settings entry in the tool window options menu" width="80%" />

---

### 🧮 Rendered Math

When Claude Code or Codex writes LaTeX in a chat, Prism draws each formula typeset over its text in the terminal: `$…$` and `\(…\)` inline, `$$…$$` and `\[…\]` as display blocks. The LaTeX comes from the agent's own messages in the chat's transcript, not from the screen, so a formula the agent's markdown renderer has damaged still typesets correctly. A formula that appears only in your prompt, or inside code, stays as text.

- Hover over a formula, or select across it, to see its terminal text. Copying always yields the text on the terminal.
- An inline formula is usually narrower than its source, so it leaves a gap before the text that follows it.
- Codex often writes math as Unicode symbols rather than LaTeX. That text is left as it is.
- A formula JLaTeXMath can't typeset, or one that would load an image or define commands or colours, stays as text.
- A Claude chat whose command passes its own `--settings` keeps its formulas as text: Prism can't tell which transcript it writes to.

Turn it off with **Render LaTeX math in chats** in **Settings › Tools › Prism › Appearance**.

Prism bundles [JLaTeXMath](https://github.com/opencollab/jlatexmath) 1.0.7, unmodified, under GPL-2.0-or-later with the Classpath Exception. Its source is at <https://github.com/opencollab/jlatexmath>.

---

### ⚙️ Settings

Configure shell, **default agent**, **Claude path**, **Codex path**, language, exclusions, auto-start, and toggles.
Snapshot exclusions accept comma-separated names or wildcard patterns, for example `node_modules`, `cmake-build-*`, or `**/generated`.
**Persist LLM chat tabs on IDE restart** (on by default) reopens a project's chats in the same order, each on its agent. **Persist LLM sessions on IDE restart** (on by default, and available only while the first option is on) also resumes each chat's conversation, so you don't have to run `/resume` after a restart.
**Link file paths in chats** chooses which file paths an agent prints become links that open the file in the editor: **Every existing file** (the default), **Only paths with a line number**, such as `src/app.ts:42` or `src/app.ts#L42`, or **None**. Claude Code and Codex both cite code in that `path:line` form, so the middle choice keeps their citations clickable and leaves passing mentions of files as text. The choice applies to output printed after you change it.

<img src="docs/images/settings.png" width="60%" />

---

## ⌨️ Keyboard Shortcuts

| Shortcut | Action | Platform |
|----------|--------|----------|
| `Cmd+Shift+C` | Toggle Prism | macOS |
| `Alt+Shift+C` | Toggle Prism | Linux/Windows |
| `Ctrl+Shift+D` | Show Agent Changes (diff) | macOS |
| `Ctrl+Alt+Shift+D` | Show Agent Changes (diff) | Linux/Windows |
| `Ctrl+Shift+Enter` | Send selection to agent | macOS |
| `Ctrl+Alt+Shift+Enter` | Send selection to agent | Linux/Windows |
| `Ctrl+Shift+K` | Insert @file reference | macOS |
| `Ctrl+Alt+Shift+K` | Insert @file reference | Linux/Windows |

> On macOS, `Ctrl` refers to the physical Control key (not Cmd).

#### Switching tabs from a chat

While a chat has focus, the keys your keymap assigns to *Window › Active Tool Window › Select Next Tab* and *Select Previous Tab* switch Prism tabs, as in the IDE terminal (for example `Ctrl+PageDown`/`Ctrl+PageUp` in the Eclipse, NetBeans and Sublime Text keymaps, `Cmd+Shift+]`/`Cmd+Shift+[` on macOS). In a chat, those keys no longer reach the agent: the default `Alt+Left`/`Alt+Right` (Windows, Linux) and `Ctrl+Left`/`Ctrl+Right` (macOS) are also Codex's word-movement keys. **Settings › Tools › Prism › Keyboard** shows the current keys, warns about such clashes, and links to the actions in the keymap.

#### Smart copy

Text copied out of a chat loses the spaces and tabs at the end of each line, which Claude Code and Codex pad their output with. This applies to every way the terminal copies a selection: `Ctrl+C` with a selection, the keys bound to Copy (such as `Ctrl+Insert`, `Ctrl+Shift+C` or `Cmd+C`), the context-menu Copy, and copy-on-select. Leading and inner whitespace and blank lines are kept. Turn **Smart copy** off in **Settings › Tools › Prism › General** when trailing whitespace matters, for example a Markdown line break (two trailing spaces).

#### Paste in the agent terminal (Linux)

On Linux, `Ctrl+V` inspects the system clipboard: if it holds an image, the image bytes are written to a temporary PNG and the file path is pasted into the prompt (the agent attaches the file). Otherwise the clipboard text is pasted (wrapped in bracketed-paste escapes, so multi-line content doesn't auto-submit). Use `Ctrl+Shift+V` to force a plain-text paste. On macOS and Windows, `Ctrl+V` keeps its native agent CLI behavior.

### 🔗 Quick Access

- **IDE Menu**: `Tools > Toggle Prism`
- **Settings**: `Settings > Tools > Prism`
- **Status Bar**: Click the widget to open the agent panel

---

## 🤝 Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for development setup, build commands, and contribution workflow.

Found a bug or have an idea? Open an [Issue](https://github.com/VGirotto/prism-claude-code-plugin/issues) 🐛

---

## 📚 Documentation

- [Prompt Templates Guide](docs/prompt-templates.md)
- [Architecture & Project Structure](docs/architecture.md)

---

## 📄 License

Apache License 2.0 — see [LICENSE](LICENSE) for details.
