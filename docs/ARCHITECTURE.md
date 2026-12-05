# Architecture

## Phase 1

Single `app` module, package `com.sketchide.app`:

| Package | Purpose |
| --- | --- |
| `core` | Theme settings (`ThemeMode`, `ThemePrefs`), `DeviceInfo`, and `FeatureRegistry`, the single source of truth for every IDE module and its status |
| `ui` | `FeatureAdapter` and click handling shared by the dashboard and Tools screen |
| `ui.home / projects / tools / settings` | One fragment per bottom-navigation destination |

- Single-activity app using Jetpack Navigation; the bottom navigation menu ids equal the
  navigation destination ids.
- Material 3 theme `Theme.SketchIde` (DayNight) with a fallback light and dark scheme.
  Dynamic Color is applied per activity when enabled and supported.
- Layout is responsive through `values-w600dp` and `values-w840dp` grid span resources.

## Planned module split

The prompt suggests per-feature Gradle modules (`project-manager`, `code-editor`,
`xml-designer`, `block-editor`, `ai-agent`, `sdk-manager`, ...). Phase 1 keeps one module
so the build stays simple; features are split into modules as they gain real code, with
shared contracts in `core`.

## Constraints that shape later phases

- Desktop Android SDK and JDK binaries do not run on an unrooted Android device, so local
  builds need a compatible environment. The Build Manager will offer cloud builds through
  GitHub Actions.
- Arbitrary Java cannot always become blocks; the block editor will support a defined Java
  subset and preserve everything else untouched.
