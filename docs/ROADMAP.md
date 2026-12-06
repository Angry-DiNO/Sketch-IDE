# Roadmap and status

| Phase | Scope | Status |
| --- | --- | --- |
| 1 | Foundation: project, Material 3, dashboard, navigation | Implemented (see build status in README) |
| 2 | Project manager, file explorer, code editor, XML designer | Not started |
| 3 | Visual block editor, Java generation and parsing | Not started |
| 4 | JDK, Gradle, SDK and library managers | Not started |
| 5 | AI agent, GitHub manager, cloud build | Not started |
| 6 | Firebase, AdMob, Google Maps | Not started |
| 7 | Compatibility, Material 3, manifest, logo/image editor, signing | Not started |
| 8 | Final testing, documentation, release APK | Not started |

## Phase 2 status (project manager, explorer, editor, designer)

Implemented: project create/open/import (folder, ZIP)/rename/duplicate/delete/details/settings with six templates; file explorer with tree, search, sort, file operations and breadcrumbs; Java/Kotlin/XML code editor with highlighting, undo/redo, tabs, search/replace, problems/output/search panels; XML visual designer (design/XML/split) over the same files.

Known limitations: no real compiler diagnostics (only structural checks), 1 MB editor file limit, preview is an approximation built from standard views (not the Android runtime; custom/unsupported views show placeholders), the first design edit re-serialises the XML in Android Studio style, tablet layout stacks panels side by side but has no persistent explorer pane, not yet exercised on a physical device (verified by CI build and unit tests only).
