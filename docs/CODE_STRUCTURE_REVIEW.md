# Code structure review and tidy-up plan (review only, nothing changed)

Date: 2026-12-11. Base: `33650a2d` (tip of `claude/awesome-clarke-ussjo3`). Scope: `:app` (388 main Kotlin files, 116,413 lines),
build files, repository root. Builds on `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md` (T117), which already did most package moves.
Nothing was compiled or run for this review; every figure comes from `grep`, `wc` and reading files.

**Owner constraint (2026-12-11): nothing may break a feature or reduce speed or quality.** So every step below is a pure move or
rename, or documentation only. Anything that cannot be proven neutral without a phone is marked **owner phone check** or **dropped**.

## 1. Headline findings

1. **Layering is already in good shape and enforced.** `ArchitectureRulesTest` (+ `test/resources/architecture/baseline.txt`, 2 lines left)
   bans Compose in `model/data/imaging/ocr/intelligence/work/backup`, and upward imports from `imaging`, `scanner`, `model`, `data`.
   Re-checked by grep: `imaging` imports nothing from `feature`, `ui`, `navigation`, `scanner`, `core.ui`, `core.designsystem`.
   `core` (non-UI) imports only `data` (`SettingsStore`, `DocumentLibrary`) and `core/ui` imports `imaging`/`data`/`scanner` helpers.
   Remaining upward edges, all small:
   - `data/PageOrganiser.kt`, `data/DocumentImporter.kt` -> `scanner.OpenCvScanProcessor` (baselined; fixing needs an interface, so not a pure move: **drop**).
   - `work/{CacheCleaner,KeptScans,ImportScanWorker}.kt` -> `scanner.ui.SESSION_*` constants and `scannerSessionRoot` (non-UI package depends on a UI package; not covered by a rule).
   - `core/ui/CropEditorDialog.kt` -> `scanner.{DocumentDetection,DocumentMlRuntime,QuadGeometry,translateEdge,turnQuad}` (core depends on scanner).
   - `ui/` -> `feature` (3 files) and `navigation` -> `feature`/`scanner` (expected: app shell on top).
   - `feature` siblings: `document -> library` (1), `settings -> feedback` (3). Fine.
2. **Size is the real structure problem, and most of it cannot be split without a refactor.** 30 files exceed 800 lines (table in section 3).
   In 17 of them the code is one `object`/`class`/composable function (for example `DocumentEdgeDetector` 3 top-level declarations,
   `CameraScannerScreen` is one 2,345-line composable, `AutoEnhance` one object). Kotlin cannot spread a class or a function over files,
   so splitting them means extracting members, which changes visibility, captured state and call paths. Under the owner's constraint these are **dropped**.
3. **Splitting files with many `private` top-level helpers needs `private` -> `internal`.** `ScanProBoatChariotAnimations.kt` has 109 of 119
   top-level declarations private; `HeaderScenes.kt` 64 of 70; `EditPdfPanels.kt` 43 of 49. Any split widens visibility
   (compile-time only, same bytecode behaviour, but it is a visibility change). These need the owner's explicit yes, plus a phone check for the animations.
4. **Repository root has 41 Markdown/text files plus a mockup HTML and a store icon.** About 27 can move to `docs/` safely (section 5).
5. **Tooling reads some source files by path.** A move or rename of these breaks tests or scripts silently (section 6, "Hidden couplings").
6. **No ktlint, detekt, spotless or `.editorconfig`.** Only Android lint (`app/lint.xml`) and the hand-written `ArchitectureRulesTest`.
   Adding detekt/ktlint is a new build dependency: needs the owner's yes (`AGENT_PRIORITY_RULES.md` hard limits).
7. **Build files are tidy.** 5 modules, one version catalog (128 lines), `app/build.gradle.kts` 368 lines, no hard-coded dependency strings in
   module scripts. Exception: root `build.gradle.kts` declares plugin versions inline (AGP `9.6.0-alpha08` three times, KSP, Hilt, Compose plugin)
   rather than in the catalog's `[plugins]` section; moving them is possible but touches the AGP/Kotlin upgrade path the owner keeps separate: leave.
8. **TODO/FIXME debt is nil:** `grep -rn "TODO\|FIXME\|HACK\|XXX" app/src/main app/src/test --include=*.kt` finds 0 matches. No triage step needed.

## 2. Package layout (item 1)

Sizes (main): `feature` 128 files, `imaging` 77, `core` 62, `scanner` 51 (+9 in `scanner/ui`), `data` 26, `ui` 9, `work` 7, `intelligence` 5,
`navigation` 4, `model` 3, `ocr` 3, `backup` 3, `licences` 2, `widget` 2. Plus `android/print/ScanProPdfPrinter.kt` (package `android.print` on purpose, to reach a hidden API; keep).

| Observation | Assessment | Action |
|---|---|---|
| `imaging/` has 72 flat files plus `metadata/` | dumping-ground risk: PDF tools, office export, filters, titles, text layer all side by side | Do **not** move: `baseline-prof.txt` lists 12 `imaging/<Class>**` patterns and `scripts/scan-bench` copies named files from the flat `imaging/` and `scanner/` directories. Sub-packages would drop profile coverage (startup speed) and break the bench. Mitigate with the README map instead. |
| `scanner/` has 42 flat files + `ui/` | same, but already split pipeline vs UI | Leave. |
| `data/` 26 flat files | mixes Room (`DocumentDatabase`), stores, importers, exporters | Leave (`check-room-schema.sh` reads `DocumentDatabase.kt` by path; Room schema must not be touched). |
| `ui/` vs `core/ui` vs `core/designsystem` | names overlap: `ui` is the app shell (Welcome, Home tour, dialogs), `core/ui` shared dialogs/launchers | Document in README; no rename (baseline profile lists `ui/**`, `core/**`). |
| `core/designsystem/scenes/` holds artwork (`HeaderScenes`, `ToolDemos*`, `LoadingAnimations`, `header/ScanProBoatChariotAnimations.kt`) | art, not components; file name is misleading (it holds all header scenes, not only boat and chariot) | File rename only (step 6). |
| `feature/tools` 55 files + sub-packages `convert edit image pages redact sign` | already split by tool family | Leave. |
| `work/` -> `scanner.ui` constants | wrong direction | Optional step 5 (constants only). |

Manifest and R8: manifest names `.widget.*`, `.work.HydrationActionReceiver`, `.core.operations.OperationForegroundService`, `.MainActivity`
by package-relative name, so **`widget`, `work`, `core/operations` must not change package**. `app/proguard-rules.pro` has one app-specific keep
(`com.example.scanpro.translate.MlKitTranslator`, a different module's package); `compose_stability.conf` lists only JDK/Android types;
`baseline-prof.txt` uses package wildcards only (no `Kt` file-class names): a same-package split changes none of them, a package move can.

## 3. Oversized files (item 2): every Kotlin file over 800 lines

"Top / private" = top-level declarations in the file / how many are `private`. Verdict: **A** = pure verbatim split possible;
**B** = needs `private` -> `internal` (owner yes first); **X** = one class/function, no neutral split, dropped (leave as is).

| Lines | File (under `app/src/main/java/com/example/scanpro/`) | Top/priv | Verdict | Concrete split (public API and imports unchanged: same package, same names) |
|---|---|---|---|---|
| 5,238 | `core/designsystem/scenes/header/ScanProBoatChariotAnimations.kt` | 119/109 | B, owner phone check | By scene: `HeaderScenePalette.kt` (lines 82-260: `ScenePalette`, `HeaderScene`, `scanProScenePalette`, `ScanProAnimatedHeader`, `sceneTravelX`, `drawHeaderArt`), `HeaderArtDrawing.kt` (264-442: `Art`, `Pens`, `Paints`, `line/ellipse/box/curve/placed`, `renderScene`), then one file per scene family: `RegattaScene.kt` (`environment`..`paddleAndHands`), `ProcessionScene.kt` (`horse`..`indianSoldier`, ...). Needs the helpers `fract/mix/ease/path/q/c` as `internal`. This is the per-frame draw path: frame pacing unmeasurable here -> device check on a release build. |
| 2,599 | `scanner/ui/CameraScannerScreen.kt` | 9/3 | X | `CameraScannerScreen` is one ~2,345-line composable (line 241 to 2586). Extracting overlays/controls changes composition scopes, remembered state and recomposition skipping. Hot path. Dropped. Only the small leading helpers (`initialDetectMode`, `initialHdCapture`, `autoGuidanceRes`, `isFreshInstall`, `IncomingImportProgress`, lines 208-240 and 2586+) could move to `CameraScannerState.kt` unchanged (they are `internal` already; `AUTO_HINT_SEEN` and `DetectMode` are private: leave). Gain is about 60 lines: not worth a commit. |
| 1,922 | `core/designsystem/scenes/HeaderScenes.kt` | 70/64 | B | `HeaderSceneStrip.kt` (lines 71-411: `HeaderScene`, bag, strip, alpha, power-save), `HeaderScenePalette.kt` (462-499), `HeaderVehicles.kt` (`raceCar`, `bike`, `auto`, `lorry`, `train`, `racingBike`), `HeaderCharacters.kt` (`monkey*`, `figure`, `oldLady`, `kid`, `dog*`, `birds`). Private colour vals and `DrawScope.*` helpers become internal. Draw path: owner phone check. |
| 1,777 | `feature/tools/PdfToolsScreen.kt` | 21/16 | B | Two `PdfToolsScreen` overloads (144 and 1494) stay. Move the tail (1633-1776: tool-set constants, `mimeFor`, `PickedFileNames`, `UriListSaver`, previews) to `PdfToolsScreenSupport.kt`: all private, so `internal`. About 140 lines only; the screen bodies stay. Low value: optional. |
| 1,685 | `feature/document/DocumentScreen.kt` | 5/2 | X | `DocumentRoute` (241-388) and `DocumentDetailScreen` (389-end, ~1,300 lines) are single composables. Dropped. (`DocumentRoute` could move to `DocumentRoute.kt` verbatim; it is public, but its private callees would need widening: check before doing.) |
| 1,657 | `scanner/DocumentEdgeDetector.kt` | 3/0 | X | `DocumentDetection`, `Guidance`, `DocumentEdgeDetector` (one class, ~1,500 lines). Only the two data types (lines 26-137) can move verbatim to `DocumentDetection.kt`. **After the current helpers merge**, and `scan-bench` copies this file by name (see section 6): the type move needs the bench include list extended in the same commit. Gain tiny: recommended **drop**. |
| 1,566 | `feature/tools/PdfToolsViewModel.kt` | 2/1 | X | One ViewModel class (89-end). A ViewModel cannot be split without delegating collaborators: behaviour-bearing. Dropped. |
| 1,396 | `imaging/OfficeToHtml.kt` | 2/0 | X | Two types; one `object` holds the converter. Dropped. |
| 1,366 | `imaging/PdfTextEditor.kt` | 2/0 | X | One object. Dropped. |
| 1,349 | `feature/tools/pages/PageToolPages.kt` | 31/21 | B | One file per page composable (`SplitPage`, `RotatePage` ... as the file defines them); shared private helpers go `internal`. |
| 1,312 | `feature/viewer/PdfViewerScreen.kt` | 24/9 | B | Source-text test `PdfViewerGoToPageIconTest` reads this file by path: it would need its path updated, which is a test change. Optional, low priority. |
| 1,301 | `imaging/ImageProcessor.kt` | 3/2 | X | One object. Dropped. |
| 1,300 | `scanner/ui/CameraScannerParts.kt` | 67/6 | **A** | Best candidate: 61 non-private top-level declarations. Split by concern into `CameraControls.kt`, `CameraOverlays.kt`, `CameraHints.kt`, `CameraCapturedStrip.kt`; leave the 6 private declarations with their only callers (check by compile). Pure move if no moved declaration calls a remaining private one. Compose-hot (camera preview overlays): check that moves are verbatim and add an **owner phone check** of the camera screen. |
| 1,251 | `imaging/PdfToolsEngine.kt` | 2/1 | X | One object; a unit test reads it by path (`PdfToolsEngine.kt`). Dropped. |
| 1,226 | `imaging/AutoEnhance.kt` | 1/0 | X | One object; also copied by name into scan-bench. Helpers are editing it. Dropped. |
| 1,190 | `feature/phonepdfs/PhonePdfsScreen.kt` | 33/21 | B | `PhonePdfsRows.kt`, `PhonePdfsDialogs.kt`; private helpers widen. Optional. |
| 1,186 | `scanner/ui/ScanReviewScreen.kt` | 7/3 | X | One large composable. Dropped. |
| 1,107 | `imaging/PdfCropRedactTools.kt` | 2/0 | X | Dropped (read by path in a test). |
| 1,076 | `feature/tools/edit/EditPdfPanels.kt` | 49/43 | B | One file per panel family (`EditPdfTextPanel.kt`, `EditPdfShapePanel.kt` ...). Optional. |
| 1,051 | `feature/tools/ToolsLanding.kt` | 33/17 | B | `ToolsLandingCards.kt`, `ToolsLandingSearch.kt`. Optional. |
| 1,018 | `feature/tools/convert/ConvertToolPages.kt` | 31/19 | B | One file per conversion page. Optional. |
| 997 | `feature/library/LibraryScreen.kt` | 3/0 | X | Composables are large. Dropped (`LibraryScreenParts.kt` already holds extracted parts). |
| 946 | `feature/tools/pages/PageOrganizer.kt` | 13/2 | **A** | 11 non-private declarations; split row/grid helpers from the screen. Grid/list hot path: verbatim only, phone check. |
| 911 | `imaging/MatFilters.kt` | 1/0 | X | One object; scan-bench copies it by name. Dropped. |
| 899 | `imaging/PdfAExportTools.kt` | 1/0 | X | One object; read by path in a test. Dropped. |
| 889 | `imaging/ImageToolsEngine.kt` | 9/0 | **A** | 8 non-private types: move the result/option types to `ImageToolsTypes.kt`, engine stays. |
| 888 | `feature/tools/edit/EditPdfTextEditor.kt` | 33/16 | B | Optional. |
| 861 | `data/DocumentDatabase.kt` | 35/15 | X | Room entities/DAOs; `scripts/ci/check-room-schema.sh` reads this path; schema export must stay byte-identical. Dropped. |
| 858 | `feature/library/LibraryScreenParts.kt` | 12/7 | B | Optional. |

Summary: 3 verdict-A files (about 1,300 + 946 + 889 lines), 11 verdict-B (owner's yes on visibility), 16 dropped. Past the 5 files named by the
owner: `DocumentEdgeDetector`, `PdfToolsViewModel`, `DocumentScreen`, `CameraScannerScreen` are all X (one class/function each).
The previous attempt (T117 steps 8 to 10, "partial, main function remains") reached the same limit.

**Proof for any split (steps 7 and 8):** (a) same package, so no import, R8 or baseline-profile change (`baseline-prof.txt` has no `Kt` class names;
`proguard-rules.pro` keeps nothing in these packages); (b) top-level declarations moved verbatim, including their KDoc; copy file-level
`@file:Suppress/@file:OptIn` annotations and the `import` lines they need; (c) a throw-away script (not committed) checks that the sorted multiset of
non-blank lines of the old file equals the union of the new files, minus `package`/`import` lines, so no line was edited; (d) `git diff --color-moved=dimmed-zebra`
shows only moves; (e) compile with no `private`/`internal` edit (verdict A) or only those listed (verdict B); (f) file-class names change
(`FooKt` becomes `BarKt`): nothing references them (no `@JvmName`, no reflection, manifest uses classes not file classes; confirm with `grep "Kt\b"`).
A top-level `val` moved to another file initialises when that file's class loads, not when the old one did; verdict-A moves must not carry `val` initialisers that have side effects.

## 4. Naming and consistency (item 3)

- Suffixes in use: 14 `*ViewModel`, 17 `*Screen`, 15 `*Engine`, 13 `*Tools`, 7 `*Parts`, 6 `*Store`, 6 `*Pages`. Consistent enough; `*Tools` in `imaging` is
  mixed (objects of PDF operations) and `*Parts`/`*Pages` mean "split-out composables". Documented in README, not renamed.
- Spelling: `data/PageOrganiser.kt` versus `feature/tools/pages/PageOrganizer.kt` (British/American). Project rule: never rename identifiers for spelling. Leave.
- `ScanProBoatChariotAnimations.kt` is the whole header-art file; rename to `HeaderArtScenes.kt` in the same package (class `ScanProBoatChariotAnimationsKt` is referenced nowhere: grep found no other file). Step 6.
- String resources: 47 `strings_<topic>.xml` per locale (hi, ta, te, kn, ml mirror the base set: 47 vs 48 files, the extra base file is `scanpro_icon_colors.xml`/themes), topic names stable. Some suffixes are history (`strings_intros_new`, `strings_qr_new`, `strings_settings_new`, `strings_tools_new`, `strings_tools_upgrade`). File names do not matter to Android (only `name=`), so a rename is safe, but would touch 47 x 6 files for no runtime gain: **optional, low value**; leave for now.
- Tests: `app/src/test/java/com/example/scanpro` mirrors main packages (`feature`, `scanner`, `imaging`, `data`, `core`...) plus cross-cutting `a11y`, `security`, `architecture`, `ui/screenshots` and 5 root-package tests. 464 test files. Layout tests for `scanner/ui` sit in `scanner/` (not `scanner/ui/`): moving them requires a `package` edit in the test: **leave**.
- `app/src/androidTest` has `scanner` and `ocr` folders plus 5 root tests. Fine.

## 5. Repository root clutter (item 4)

Keep in root (convention or tooling depends on it): `README.md`, `CLAUDE.md`, `AGENTS.md`, `GEMINI.md` (Gemini tool convention), `SECURITY.md` (GitHub convention),
`THIRD_PARTY_NOTICES.md` (licence convention; `tools/licence-catalog.py` writes it, `gradle/libs.versions.toml` links it),
`AGENT_PRIORITY_RULES.md`, `PROJECT_CONTEXT_FOR_AGENTS.md`, `AGENT_HANDOFF.md`, `AUDIT_FINDINGS.md`, `BUILD_AND_TEST.md`, `ARCHITECTURE.md`,
`REMAINING_WORK.md` (`scripts/remaining-work.py` hard-codes `ROOT/AUDIT_FINDINGS.md` and `ROOT/REMAINING_WORK.md`), `DOCS_INDEX.md`.

Move to `docs/` (proposed sub-folder in brackets). "Non-md refs" are the scripts/code that name the file; "md refs" is how many other tracked Markdown/text files link it
(counts from a grep of tracked files excluding `docs/archive`). Comment-only mentions in `.kt` are listed so the mover can leave them or fix them (a comment edit is neutral, but do not touch comments in `scanner/DocumentEdgeDetector.kt` or `imaging/AutoEnhance*` before the helpers merge).

| File | md refs | Non-md refs (must be updated or left) |
|---|---|---|
| `AGENT_COORDINATION.md` (agents/) | 14 | `docs/external/ScanPro_WorldClass.py` |
| `AGENT_DEBUGGING_LESSONS.md` (agents/) | 6 | none (linked from `AGENTS.md`) |
| `ANDROID_STUDIO_TASKS.md` (agents/) | 16 | none |
| `GEMINI_TASKS.md` (agents/) | 9 | none |
| `CHANGELOG_4.2.0.md` (releases/) | 2 | none |
| `CLOSED_TEST_PLAN.md` (release/) | 3 | none |
| `PLAY_STORE_CHECKLIST.md` (release/) | 11 | `docs/external/ScanPro_WorldClass.py`, `docs/playstore-release/*`; comments in `core/notifications/AppNotifications.kt`, `work/HydrationReminders.kt` |
| `PLAY_ALL_FILES_ACCESS.md` (release/) | 16 | comment in `app/build.gradle.kts:330` |
| `PRIVACY_POLICY_TEMPLATE.md` (release/) | 5 | none |
| `RELEASE_PLAN.md` (release/) | 10 | none |
| `ROADMAP.md`, `NUMBER_ONE_PLAN.md`, `FEATURE_MATRIX.md`, `PENDING_TASKS.md` (planning/) | 12, 8, 8, 5 | none |
| `UX_PLAN.md` (planning/) | 5 | comments in `ui/WelcomeScreen.kt`, `ui/WelcomeCameraFirstTest.kt` |
| `UNDO_PERSISTENCE_DESIGN.md` (design/) | 6 | none |
| `THREAT_MODEL.md` (security/) | 10 | `SECURITY.md`; comments in `imaging/PdfSignatureCheck.kt`, `ManifestSecurityTest.kt` |
| `ML_DETECTION_PLAN.md`, `ML_PENDING.md` (ml/) | 11, 8 | docstrings in 7 files under `scripts/ml-detector/*.py`, `scripts/scan-bench/src/Bench.kt` (comment) |
| `OCR_INDIC_FEASIBILITY.md` (ocr/) | 4 | comments in `ocr/OcrScoring.kt` |
| `SCAN_QUALITY_TEST_PLAN.md`, `REAL_PHOTO_SET.md`, `SMOOTHNESS_CHECK.md` (testing/) | 9, 10, 6 | `docs/external/ScanPro_WorldClass.py` (first only) |
| `PHONE_PASS.md` (testing/) | 22 | **functional text**: `scripts/phone-release.sh` (stop-rule message), `.claude/skills/run-scanproultimate/driver.sh`; comments in `scanner/PageTurnDetector.kt`, `A11yScreensTest.kt`. Move last, or leave in root. |
| `REVIEW_REPORT.md`, `TRANSLATION_REVIEW.md` (reviews/) | 2, 4 | none |
| `VALIDATION_REPORT.txt`, `scanpro-mockup.html` (archive/ or design/) | 0, 0 | none. `scanpro-store-icon.png`: move to `store/` after checking `store/` scripts and `docs/playstore-release` for the name. |

Other docs that name root files (all `.md`): `CLAUDE.md` (15 root-file links), `AGENTS.md` (17), `DOCS_INDEX.md`, `PROJECT_CONTEXT_FOR_AGENTS.md`, `AGENT_HANDOFF.md`, `AUDIT_FINDINGS.md`
(45 files link it: it stays), `BUILD_AND_TEST.md` (37: stays). `docs/archive/*` links are historical: leave. `.github/dependabot.yml` and `scripts/*.sh` mention only `AGENTS.md` (stays).
Remaining-work, hygiene and CI scripts: `scripts/ci/hygiene-check.py` is a secret scan and **does not check links**; `.github/workflows/*.yml` reference no root doc.
Proposed addition (new file, no dependency): `scripts/ci/check-doc-links.py`, standard library only, fails on a relative Markdown link whose target is missing; run before and after the move.

## 6. Build, lint, dead code, tests (item 5)

- Modules: `:app` (all product code), `:opencv` (generated wrappers, do not touch), `:translate`, `:baselineprofile`, `:macrobenchmark`. `scripts/scan-bench` is a separate Gradle build that
  compiles copies of named files from the app. Module boundaries are sensible; a `:scanner-core` module stays out (T117 step 12, section 5 of the 2026-12-05 audit).
- Version catalog: all libraries via `libs.*`; root plugin versions inline (finding 7).
- Convention duplication: only 5 small module scripts; no convention plugin needed.
- Lint/format: Android lint with `app/lint.xml`; no `.editorconfig`, ktlint, detekt, spotless. Options in step 4.
- Dead code candidates (list only, nothing deleted; each needs a grep including tests, manifest and reflection): the T117 list of single-reference top-level types (`CompatScannerSession`, `CameraStateWatch`, `FlattenLoad`, `HomeTip`, `HexCell`, `Examples`, `NewThing`, `Art`);
  `docs/archive/scanning-before-f168/*.kt` (4 old Kotlin copies, not built, 84 tracked files in `docs/archive`); `docs/wip-patches/*.patch`; `docs/external/ScanPro_WorldClass.py`;
  unused resources: run Android lint `UnusedResources` (needs the Gradle run on the owner's Mac) and compare with the split `strings_*.xml` files.
- Hidden couplings that a move or rename would break:
  - `scripts/scan-bench/build.gradle.kts` copies by file name from flat `scanner/` (`DocumentEdgeDetector.kt`, `QuadGeometry.kt`, `PageQuality.kt`, `ScanAlignment.kt`, `LineQuadFinder.kt`, `PageFraming.kt`, `PageLikeness.kt`, `OutlineTracker.kt`, `GutterF...` and more, list truncated in `build.gradle.kts`) and `imaging/` (`MatFilters.kt`, `AutoEnhance.kt`, `CurvedPage.kt`, `CurveDetector.kt`, `WhiteboardLook.kt`).
  - `scripts/ci/check-room-schema.sh` reads `data/DocumentDatabase.kt`.
  - 27 unit tests read source text; named files include `PdfCleanupTools.kt`, `PdfCropRedactTools.kt`, `PdfPreviewSession.kt`, `PdfToolsEngine.kt`, `PdfAExportTools.kt`, `feature/viewer/PdfViewerScreen.kt`, plus tests under `a11y`, `scanner`, `core/diagnostics`, `architecture` that scan `src/main/java`. Run `grep -rn "src/main/java" app/src/test` before touching any file.
  - `ArchitectureRulesTest` walks directories by name (`scanner/ui/` special-cased).
- TODO/FIXME: none (finding 8).
- Test layout: unit tests under `app/src/test` mirror main; 105 `imaging` and 56 `scanner` test files are the safety net; instrumented tests in `androidTest`.

## 7. Onboarding README section (item 6): proposal

Add to `README.md` (about 35 lines; check the current README first and merge, do not duplicate):

```
## Where things live
:app          the application (package com.example.scanpro)
:opencv       OpenCV Java wrappers (generated; do not edit)
:translate    on-device translation module
:baselineprofile, :macrobenchmark   startup profile and benchmarks
scripts/      build, release, bench and CI helper scripts (scan-bench is its own Gradle build)
docs/         plans, audits, release and test documents (index: DOCS_INDEX.md)

app/src/main/java/com/example/scanpro
  ui/ navigation/            app shell, routes, bottom bar
  feature/<name>/            one screen family each: screens + view models (library, document, tools, viewer, settings, ...)
  scanner/                   capture and detection pipeline (headless); scanner/ui = camera and review screens
  imaging/                   image and PDF engines, filters, exporters (no Compose, no feature imports)
  data/ model/               Room database, stores, importers; plain model types
  core/                      shared: designsystem (components, header art), ui (shared dialogs), util, text, security, operations
  work/ backup/ widget/      background workers, encrypted backups, home-screen widget and tile
  ocr/ intelligence/         OCR scoring, translation, business-card and layout parsing

Dependency direction: ui -> feature -> data/imaging/scanner -> model/core. Enforced by ArchitectureRulesTest.

## Build and test
./gradlew :app:compileDebugKotlin
./gradlew :app:testDebugUnitTest          (full unit suite)
./gradlew :app:lintDebug
bash scripts/scan-bench/check-floors.sh   (scanner/imaging quality floors; required when those packages change)
bash scripts/phone-release.sh --serial <serial>   (release build on a phone)
Details and JAVA_HOME: BUILD_AND_TEST.md, AGENTS.md.
```

## 8. Plan: fewer, safer steps

Status 2026-12-12: steps 1 to 7 are done (5, 6 and 7 as F606 in `AUDIT_FINDINGS.md`); step 8 still waits for the owner's written yes.

Common rules: one commit per step; `git pull --rebase`; push in batches (GitHub Actions budget in `AGENTS.md`); docs-only commits carry `[skip ci]` but never as the last commit of a push containing code.
Each code step starts with `git status` clean and ends with the verification set named. "Full gate" = compile, full unit suite (`:app:testDebugUnitTest`), `:app:lintDebug`.
"Release gate" = 16 KB release build (`scripts/ci/check-16kb-*.sh` on the release bundle) and `scripts/ci/r8-keep-check.py`, run once before the push, as the project rules say.
Estimates are for a Sonnet-class agent with a local Gradle.

| # | Step | Kind | Risk | Proof of neutrality | Verification | Est. |
|---|---|---|---|---|---|---|
| 1 | Add `scripts/ci/check-doc-links.py` (stdlib only), run it on the current tree and record broken links as findings | new script, no app code | none | no app file touched | script self-test, `python3 -I scripts/ci/hygiene-check.py` | 1 h |
| 2 | Move the ~27 root documents of section 5 into `docs/<topic>/`, except `PHONE_PASS.md`; rewrite relative links in every referencing `.md`; update the docstring/comment mentions in scripts that are not helper-owned; update links, leave no stubs | docs only | low: broken links, `docs/external/ScanPro_WorldClass.py` text, `scripts/ml-detector/*.py` docstrings | no `.kt` code line changes; comment edits in `.kt` skipped (leave stale file names or fix after helpers merge) | `check-doc-links.py` zero broken links before/after; `python3 -I scripts/remaining-work.py` unchanged output; `bash -n` on touched scripts; `git diff --diff-filter=D --stat` lists only moved pairs; no Gradle run needed | 3 h |
| 3 | README "Where things live" and build section (section 7) | docs only | none | no code touched | `check-doc-links.py` | 1 h |
| 4 | Add `.editorconfig` (indent 4, final newline, max line off; **no reformat**). Detekt/ktlint: **owner decision**, new dependency; if yes, introduce with a generated baseline so nothing existing fails and no source changes | config only | low (`.editorconfig` can make Android Studio reformat on save: the file must not enable ktlint rules) | no source file touched | open the project in the IDE; `:app:compileDebugKotlin` | 1 h (detekt: 4 h, separate) |
| 5 | (optional) Move `SESSION_*` constants and `scannerSessionRoot` from `scanner/ui` to a new file in package `scanner`; update imports in `work/` (3 files) and `scanner/ui`. Compile-time constants, no state | package move of constants | low-medium: `scannerSessionRoot` is a function; `baseline-prof` covers `scanner/**` only by 2 entries; moving a `const` has no runtime effect | declarations copied verbatim; compile shows no other change | full gate; scan-bench floors (touches `scanner/`); **after the current helpers merge** only if the helpers edit `scanner/ui` files (they edit `DocumentEdgeDetector.kt`, not these) | 1 h |
| 6 | Rename `core/designsystem/scenes/header/ScanProBoatChariotAnimations.kt` to `HeaderArtScenes.kt` (file only, same package) | rename | low | `grep -rn ScanProBoatChariot` shows no other user; `git mv` shows 100 % similarity | compile, screenshot tests under `ui/screenshots` (`:app:testDebugUnitTest --tests '*screenshot*'` or the full suite), lint. No behaviour change, so no phone check | 0.5 h |
| 7 | Verdict-A splits, one file per commit: `scanner/ui/CameraScannerParts.kt`, `feature/tools/pages/PageOrganizer.kt`, `imaging/ImageToolsEngine.kt` (types only) | file splits, same package | low-medium (Compose list/grid and camera overlays are hot paths) | section 3 proof (a)-(f); no `private`/`internal` edit; `scanner/ui` and `feature/tools/pages` are not in the scan-bench include list; check `grep -rn "<File>.kt" app/src/test scripts` first | full gate; scan-bench floors for `scanner/` and `imaging/` file; release gate once; **owner phone check** for the camera screen and the Organise pages grid (scroll, drag, capture) | 2 h each |
| 8 | Verdict-B splits (`HeaderScenes.kt`, `ScanProBoatChariotAnimations.kt`/`HeaderArtScenes.kt`, `PageToolPages.kt`, `EditPdfPanels.kt`, `ToolsLanding.kt`, `ConvertToolPages.kt`, ...) | needs `private` -> `internal` | medium: visibility change (owner rule), animation frame pacing | only after the owner agrees in writing that compile-time visibility widening is acceptable; proof as step 7 plus a list of every widened declaration in the commit message | full gate, release gate, **owner phone check** (header animation smoothness on a release build, Tools landing scroll) | 3 h per file |

Dropped (not worth the risk): `CameraScannerScreen`, `DocumentScreen`, `DocumentEdgeDetector`, `PdfToolsViewModel`, `ScanReviewScreen`, all single-object `imaging` engines
(`OfficeToHtml`, `PdfTextEditor`, `ImageProcessor`, `PdfToolsEngine`, `AutoEnhance`, `MatFilters`, `PdfAExportTools`, `PdfCropRedactTools`), `DocumentDatabase`, `LibraryScreen`;
the `data` -> `scanner` edge (needs an interface); sub-packaging `imaging/`, `scanner/`, `data/` (loses baseline-profile patterns and breaks scan-bench copies);
moving string files; renaming `PageOrganiser`/`PageOrganizer`; removing dead-code candidates (list only, needs per-item proof and a lint run).
If the owner wants smaller files in the dropped set, that is a refactor project with its own tests and phone checks, not a tidy-up.

Priority by value for a reviewer: 2 and 3 (root clutter and README: the first thing a developer sees), then 1, then 4, then 7. Steps 5, 6, 8 are optional.
Steps touching `scanner/DocumentEdgeDetector.kt` or `imaging/AutoEnhance*` (the `DocumentDetection` type move; the comment-only mentions of root docs in those two files): **after the current helpers merge**; the plan above avoids both.

## 9. Do not touch

- `:opencv` (generated OpenCV Java wrappers) and its build script settings.
- Signing: upload/QA keys, `~/ScanProQA`, `scripts/setup-upload-key.sh` behaviour, `local.properties`, the local Gradle mirror script; never print or commit them.
- Room: `data/DocumentDatabase.kt` entities and DAOs, `app/schemas`, `scripts/ci/check-room-schema.sh` (no database change without a tested migration).
- Package names `com.example.scanpro` and applicationId `com.scanpro.android`; manifest-named classes (`MainActivity`, `.widget.*`, `.work.HydrationActionReceiver`, `.core.operations.OperationForegroundService`).
- `app/proguard-rules.pro`, `compose_stability.conf`, `app/src/main/baseline-prof.txt` (regenerating the profile needs a phone), `app/lint.xml`.
- The files scan-bench copies by name (section 6) and the ones source-text tests read by path, unless the same commit updates that list or test.
- `android/print/ScanProPdfPrinter.kt` (package `android.print` is deliberate).
- Root plugin versions (AGP/Kotlin upgrade is its own task with the checksum kept).
- Files the other helpers are editing: `scanner/DocumentEdgeDetector.kt`, `imaging/AutoEnhance*`.
