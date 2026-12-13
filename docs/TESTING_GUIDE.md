# Testing guide

Short reference for verifying ScanPro changes safely (`BUILD_AND_TEST.md` holds full history and latest numbers).

- **While editing one feature:** run only that package's tests (`./gradlew :app:testDebugUnitTest --tests "com.example.scanpro.<pkg>.*"`). Keep each IDE `gradle_build` call focused (under the 3-minute timeout); run `a11y.*` in its own batch.
- **UI / Compose layout changes:** add or update a Robolectric `*LayoutTest` rendering the real screen across phone portrait (`w360dp`), phone landscape (`w600dp`), and large font (`fontScale = 2f`), plus `a11y.*` (`ThemeContrastTest`, `SliderNamesTest`).
- **Architecture & layers:** `ArchitectureRulesTest` enforces package separation (no feature-to-feature imports, no `Compose` in `imaging/`/`data/`). Never weaken its baseline.
- **Full gates before push:** run unit tests and lint separately to avoid worker OOM:
  1. `./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:testDebugUnitTest`
  2. `./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:lintDebug`
- **Page finder or filters:** also run `scripts/scan-bench` gates (`DocScanner val >= 93/112`, `hard 12/12`, `no-page 0/12`, `EnhanceBench` 0 regressions).
- **Build config, R8, or reflection:** run `./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false` and `python3 -I scripts/ci/r8-keep-check.py`.
- **Phone install (local Mac only):** use `bash scripts/phone-release.sh --serial <serial>` in the background (never `:app:installRelease`, never wipe app data). Record checks honestly in `AUDIT_FINDINGS.md` and `docs/agents/ANDROID_STUDIO_TASKS.md`.
