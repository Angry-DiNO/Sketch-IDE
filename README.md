# Sketch-IDE

AI-Powered Android IDE with Visual Designer and Block Programming.

> **Status: Phase 1 of 8 (foundation).** Sketch-IDE is under active development.
> Only the items listed under "Implemented" below work today. Everything else is
> shown in the app as *planned* and is not implemented yet.

## Implemented (Phase 1)

- Android project with Gradle Wrapper, Kotlin, View Binding (min SDK 26, target SDK 35).
- Material 3 design system with Dynamic Color (Android 12+), a built-in light/dark fallback
  scheme, edge-to-edge layout and responsive grids for phones and tablets.
- Home dashboard: quick actions, recent projects (empty state), device environment
  (Android version, ABIs), build history (empty state).
- Bottom navigation: Home, Projects, Tools, Settings.
- Tools screen listing every planned module with its real status and target phase.
- Settings: System / Light / Dark theme and a Dynamic Color switch (persisted).
- GitHub Actions workflow that runs unit tests and builds a debug APK.

## Not implemented yet

Everything else in the roadmap: project manager, code editor, XML designer, block editor,
JDK/Gradle/SDK/library managers, AI agent, GitHub manager, build manager, Firebase, AdMob,
Maps, compatibility, Material 3, manifest, logo/image editor and signature managers.
See [docs/ROADMAP.md](docs/ROADMAP.md).

## Build

Requirements: JDK 17, Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Cloud build: run the **Build APK** workflow under the Actions tab (also runs on every push
to `main`); the APK is uploaded as the `sketch-ide-debug-apk` artifact.

## Install

Download the APK artifact from a successful workflow run, enable "install unknown apps"
for your file manager, and open the APK on your device.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap and status](docs/ROADMAP.md)
- [Testing](docs/TESTING.md)

## Security

No API keys, tokens or signing keys are stored in this repository. `.gitignore` excludes
keystores and `google-services.json`.

## License

MIT, see [LICENSE](LICENSE).
