## Summary

<!-- Briefly describe what this PR changes and why. -->

- Closes #<!-- issue number if applicable -->

## Verification Checklist

### Automated Tests & Audits
- [ ] All 5 unit test suites pass (`:core:model:test`, `:core:database:testDebugUnitTest`, `:core:designsystem:testDebugUnitTest`, `:core:timer:testDebugUnitTest`, `:app:testDebugUnitTest`)
- [ ] `:app:verifyManifestPermissions` passes for both `debug` and `release` (all 9 invasive permissions blocked; `android:usesCleartextTraffic="false"` preserved)
- [ ] `:app:assembleBenchmark` completes cleanly under R8 Full Mode

### Persistence & Schema Invariants (if touching `:core:database`)
- [ ] No `fallbackToDestructiveMigration()` anywhere
- [ ] Historical exported Room schema JSONs (`1.json`–`4.json`) remain untouched
- [ ] Schema changes include an explicit `Migration` in `DatabaseMigrations.ALL_MIGRATIONS`, new exported `<version>.json`, and a SQL verification test

### Hardware Performance & UI Invariants (if touching `:core:designsystem` or `:app`)
- [ ] All `letterSpacing` values use `.sp` (never `.em`)
- [ ] Surfaces use analytic `RoundedCornerShape` via `StudyTrackerThemeTokens.shapes` / `drawStudySquircle` (no `SquircleShape` `Outline.Generic` clip/shadow on Skia OpenGL)
- [ ] No root `Haze` blur or AGSL runtime shaders attached to scrolling surfaces; no `Modifier.composed`
- [ ] No 1Hz `StateFlow` timer ticks emitted from `TimerEngine` or ViewModels (leaf-only ticking)
- [ ] Glance widgets keep every `Row`/`Column` at `<= 10` direct children and preserve R8 keep rules in `app/proguard-rules.pro`

## Screenshots / Frame Timing (Optional)

<!-- Attach before/after screenshots or `adb shell dumpsys gfxinfo com.nibanus.studytracker framestats` results for UI/performance changes. -->
