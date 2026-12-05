# Testing

```bash
./gradlew testDebugUnitTest
```

Current unit tests (`app/src/test`):

- `FeatureRegistryTest`: unique ids, valid phases, quick actions resolve, and only
  implemented features are marked available.
- `ThemeModeTest`: persisted theme keys map to modes with a safe fallback.

UI behaviour (navigation, theme switching, Dynamic Color) is not covered by automated
tests yet.
