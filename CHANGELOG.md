# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- **Smart copy**: text copied out of a Claude Code or Codex chat no longer ends each line with the spaces the agent pads its output with. It applies to the copy keys, the terminal's context-menu Copy, and copy-on-select. Leading and inner whitespace and blank lines are kept. It is on by default; turn it off in **Settings › Tools › Prism › General** to copy trailing whitespace verbatim.
- **Rendered math**: LaTeX formulas that Claude Code and Codex write in a chat are drawn typeset over their text: `$…$` and `\(…\)` inline, on the text line at its size, and `$$…$$` and `\[…\]` as centred blocks, including those a fullscreen agent's view cuts off. The LaTeX is taken from the agent's own messages in the chat's transcript, so a formula the agent's renderer damaged still typesets correctly, and dollar signs in your prompt or in code stay as text. Hover over a formula, or select across it, to see its terminal text; copying yields that text. An inline formula is usually narrower than its source and leaves a gap before the text that follows. It is on by default; turn it off with **Render LaTeX math in chats** in **Settings › Tools › Prism › Appearance**.
- **Link file paths in chats** setting: choose whether every existing file path an agent prints becomes a link, only paths with a line number such as `src/app.ts:42` (the form Claude Code and Codex cite code in), or none. It defaults to every file, as before; change it in **Settings › Tools › Prism › General**.

### Fixed

- **Tab switching from a chat**: the keymap's *Select Next Tab* and *Select Previous Tab* keys (Window › Active Tool Window) switch Prism tabs while a chat has focus, as in the IDE terminal. **Settings › Tools › Prism › Keyboard** shows those keys, opens them in the keymap, and warns when they are keys Claude Code or Codex also use, such as the default `Alt+Left`/`Alt+Right` (Codex's word movement).

## [1.6.0] — 2026-11-29

### Added

- **Chats come back after a restart**:
  - **Behavior**: when a project opens again, Prism reopens its chats in the same order and on the same agents, and each chat continues its conversation (`--resume` for Claude, `codex resume` for Codex).
  - **Settings**: **Persist LLM chat tabs on IDE restart** and **Persist LLM sessions on IDE restart**, both on by default; the second applies only while the first is on.
  - **Fallback**: a chat whose conversation is unknown, or whose transcript is gone, starts a new conversation in the same position. Configured arguments that already select a conversation take precedence.
  - **Scope**: the list is kept per project in its workspace file, which is not shared through version control. Restored chats open in the main pane, without the split layout.

### Fixed

- **Codex file links**: Prism disables Codex's workspace UI by default so file links remain available to open in the IDE editor. This also disables Codex's built-in file viewer; explicit CLI arguments can re-enable the workspace UI.

## [1.5.0] — 2026-11-19

### Added

- **Named chat tabs**:
  - **Behavior**: tabs follow the conversation name as the agent generates a title, renames a chat, or switches conversations.
  - **Display**: unnamed chats keep their number; long names are shortened in the tab and shown in full in the tooltip.
  - **Integration**: conversation names also appear in the status bar, session-ended notifications, and new interactions in the Changes panel.
  - **Compatibility**: Codex names require Codex 0.159.0 or later and no custom `tui.terminal_title` command argument. With Claude, an existing `--settings` argument prevents Prism from tracking conversation switches through its session hook; tab names still follow the terminal title.
- **Agent marks**: chat tabs, the New Session picker, and the Split menu identify Claude Code and Codex with distinct Prism icons.
- **Clickable file links**: open existing local files from terminal output directly in the IDE editor, including links with line and column numbers.

### Fixed

- **Automatic startup**: if the default agent CLI is unavailable, Prism starts another installed agent. Explicit agent selections still report that agent's configuration error.

## [1.4.0] — 2026-10-03

### Added

- **Split agent sessions**: move Prism session tabs into right or bottom Tool Window splits, reunite them with Unsplit, or create a new independent session directly in a split.
- **Terminal font and terminal settings**: Prism now follows the IDE terminal settings for font, line spacing, zoom, and other terminal preferences.
- **Font Settings menu entry**: open the IDE terminal settings from `Font Settings` in the options (⋮) menu. Dedicated font settings and this menu entry require build **251.25410+** (IntelliJ IDEA **2025.1.1+**). The toolbar gear opens Prism settings.
- **Changelog viewer**: a button beside Prism settings opens the full changelog with Markdown formatting, in English, Brazilian Portuguese, or Spanish according to the Prism interface language. The changelogs are included in the plugin and available offline.

### Changed

- **Session-targeted controls**: terminal shortcuts and toolbar actions now stay bound to their owning session when multiple panes are visible; editor actions continue targeting the last focused Prism session.
- **Project-wide Diff timeline**: sequential sessions keep independent numbered interactions, while overlapping sessions share one baseline and produce one `Multiple chats` entry after every participant becomes idle.

### Fixed

- **Terminal keys**: ESC, Shift+Enter, Ctrl+V (including image paste on Linux), and agent shortcuts work with `Override IDE shortcuts` enabled or disabled.
- **Startup lifecycle**: closing a session while its PTY is starting can no longer attach a terminal after disposal or leave an orphan process.
- **Diff snapshot coordination**: opening another session, startup output, tab selection, and manual refresh no longer reset pending work or append duplicate interaction numbers.

## [1.3.1] — 2026-08-26

### Fixed

- **Custom CLI arguments**: Claude Code and Codex command settings now accept optional arguments, including quoted paths with spaces. Prism validates the executable separately and preserves each argument when starting the session (fixes #13).
- **Reordering chat tabs**: dragging a tab to a new position no longer freezes it. The platform reorders a tab by removing its content and re-adding it at the new index, which Prism read as the tab being closed and used as the cue to kill that session's agent process — the tab came back with its terminal still painted but nothing running behind it. Session teardown is now tied to the tab actually being disposed, which only a real close does.
- **Changes panel HTML injection**: file names shown in the Agent Changes panel (list label and tooltip) are now escaped before being rendered as HTML, so a file created or renamed with characters like `<`, `>`, or `&` — including by an AI agent acting on the project — can no longer inject markup or trigger unintended content in the panel.

## [1.3.0] — 2026-08-18

### Added

- **Codex integration**: Prism now supports both Claude Code and OpenAI Codex CLI sessions from the same tool window.
- **New Session picker**: when both supported CLIs are installed, the New Session action lets you choose whether to start a Claude Code or Codex session.
- **Default agent setting**: settings now include a default CLI plus separate executable paths for Claude Code and Codex.
- **Codex conversation history**: the History panel can browse Codex sessions from `~/.codex/sessions`, filtered to the current IDE project by `cwd`.
- **Full toolbar for Codex**: the Resume, Compact, Clear, Model, Effort, and Cost buttons now work in Codex sessions, mapped to their Codex equivalents. Resume/Compact/Clear send the identical slash command; Model and Effort drive Codex's interactive `/model` picker (model list and reasoning level) via keystrokes; Cost is a dropdown that opens Codex's `/usage` token-activity view for the daily, weekly, or cumulative period.

### Changed

- **Agent Changes panel**: the changes window is now agent-agnostic, so Codex sessions use the same per-interaction snapshots, diff navigation, and revert workflow as Claude sessions.
- **Agent terminology**: user-facing actions, settings, status, and documentation now refer to Prism or the active agent where behavior applies to both Claude Code and Codex.
- **Plugin metadata**: plugin name, Marketplace description, README, and localized messages now describe support for Claude Code and Codex.
- **Excluded patterns field**: settings now use a multiline text area (one pattern per line) instead of a single-line field, with a live count of patterns defined; comma-separated values remain supported for backward compatibility.

### Fixed

- **Snapshot/revert symlink safety**: snapshots and revert operations now skip any path that crosses a symbolic link, preventing an interaction diff from reading or overwriting files outside the project directory through a symlinked folder.

## [1.2.2] — 2026-06-30

### Changed

- **Ctrl+V on Linux**: now pastes whatever is on the clipboard. If the clipboard holds an image, the image bytes are written to a temporary PNG and the file path is pasted into the prompt (Claude attaches the file); otherwise the clipboard text is pasted using bracketed-paste escapes so multi-line content doesn't auto-submit. Force plain-text paste with `Ctrl+Shift+V`. macOS and Windows keep the native `Ctrl+V` paste.

## [1.2.1] — 2026-06-15

### Added

- **Wildcard snapshot exclusions**: exclusion patterns now support `*`, `?`, and `**` (e.g. `cmake-build-*`, `**/generated`)

### Changed

- **Exclusion matching**: exact patterns (`build`, `target`, etc.) now match any path segment, so they also exclude nested directories like `src/build/`

### Fixed

- **EDT freeze**: diff computation is now dispatched to a background thread, eliminating IDE freezes on projects with many tracked files (fixes #9)

## [1.2.0] — 2026-04-17

### Added

- **Clear button**: new toolbar button that sends `/clear` with a confirmation dialog (same UX pattern as Compact)
- **Effort: xhigh level**: added `xhigh` effort level between `high` and `max` in the effort dropdown
- **Effort picker**: "Open effort picker..." option in the effort dropdown — sends `/effort` to open Claude's native interactive slider in the terminal
- **Model picker**: "Open model picker..." option in the model dropdown — sends `/model` to open Claude's native interactive model selector in the terminal
- **Mention in Claude**: new "Mention in Claude" right-click action in the Project Explorer — inserts `@relative/path` at the terminal cursor for any file or folder

### Fixed

- **Send Selection shortcut**: selection reference (`@file:line`) is now inserted with a trailing space instead of a newliner

## [1.1.2] — 2026-03-31

### Fixed

- **API compliance**: replaced 8 usages of internal `ActionToolbarImpl` with public `ActionManager.createActionToolbar()` API across ClaudeToolbar, DiffPanel, and HistoryPanel
- **Deprecated API**: replaced `FileChooserDescriptorFactory.createSingleFileDescriptor()` with `FileChooserDescriptor` constructor in settings

## [1.1.1] — 2026-03-30

### Fixed

- **DiffPanel**: resolved `Write-unsafe context` error when refreshing VFS during tab selection — wrapped `VirtualFile.refresh()` in `invokeLater` for proper write-safe context

### Changed

- **Description**: rewritten plugin description for Marketplace with disclaimer, Apache 2.0 license notice, and contribution links
- **Icon**: added `pluginIcon_dark.svg` for better visibility on dark themes
- **Metadata**: removed hardcoded `<version>` from plugin.xml (now sourced solely from gradle.properties), updated vendor email

## [1.1.0] — 2026-03-27

### Changed

- **Compatibility**: removed upper IDE build limit (`untilBuild`) — plugin now works with IntelliJ 2024.3 and all future versions (fixes install error on 2026.1+)
- **Dependencies**: updated IntelliJ Platform Gradle Plugin (2.2.1 → 2.11.0), JUnit Jupiter (5.10.2 → 5.11.4), Gradle wrapper (8.10.2 → 8.13)

### Fixed

- **Actions**: added explicit `ActionUpdateThread.BGT` override to `AskClaudeAction`, `SendSelectionAction`, `ShowDiffAction`, `InsertFileReferenceAction`, and `OpenClaudeAction` (best practice for IntelliJ 241+, eliminates deprecation warnings on newer builds)

## [1.0.1] — 2026-03-26

### Fixed

- **History**: fix project path escaping for directories containing underscores (e.g. `my_cool-project`). Claude Code replaces both `/` and `_` with `-`, but the plugin only replaced `/`. Added multi-strategy resolution with fuzzy fallback.

### Changed

- **Icon**: new minimalist diamond outline icon replacing the old "C" letter badge.

## [1.0.0] — 2026-03-26

### Added

**Terminal & Process Management**
- Interactive terminal with Claude Code CLI integrated into the IDE
- Full ANSI color and text formatting support
- Real PTY (pty4j + JediTerm) for maximum compatibility
- Multi-session: multiple independent sessions in simultaneous tabs
- Auto-start Claude when opening a project (configurable)

**Diff View & Change Tracking**
- Claude Changes panel: visualize files modified per interaction
- Native IDE side-by-side diff (original vs. modified)
- Incremental snapshots on disk (zero RAM overhead for large repositories)
- Revert by file or by complete interaction
- History navigation between interactions (previous / next)
- Automatic refresh after Claude finishes
- "Clear Interactions" button with confirmation and cross-panel synchronization

**IDE Integration & Context**
- Send Selection: send selected text to Claude
- Insert File Reference: insert @path into the terminal
- Context menu actions: Explain / Review / Fix / Generate Tests / Refactor
- Auto-capture of context (active file, selection, open files)
- Customizable keyboard shortcuts (Cmd/Alt on macOS, Ctrl/Alt on Linux)

**Toolbar & Productivity**
- Compact toolbar with quick-action buttons
- Dropdowns: Model (opus/sonnet/haiku), Effort (auto/low/medium/high/max), Cost
- Buttons: Compact, Resume, Templates
- Prompt Templates: reusable with variables {selection}, {file}, {language}

**Settings & Configuration**
- Appearance: toggle Changes panel on startup, Status Bar widget
- Snapshot: exclusion patterns, maximum file size
- Configurable Claude path, shell, and auto-start
- Language: English, Portuguese, Spanish (selectable in settings)

**History & Sessions**
- Conversation History browser: navigate previous conversations
- Full-text search across history
- Support for multiple parallel sessions with independent state
- History view with native IDE formatting

**Status Visibility**
- Status Bar widget: shows Claude state (working / idle / stopped)
- Model and effort visible in real time
- Click the widget to open the Claude panel
- Multi-session support: [2/4 working]

### Technical

- **Language**: Kotlin + Gradle Kotlin DSL
- **Platform**: IntelliJ Platform Plugin 2.x, IDE 2024.3+
- **Runtime**: JDK 17+
- **Testing**: 34+ unit tests covering the main services
- **CI/CD**: GitHub Actions ready for build, test, verify, and release
