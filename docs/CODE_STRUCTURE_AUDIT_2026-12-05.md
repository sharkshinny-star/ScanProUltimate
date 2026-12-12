# Code structure audit and post-1.0 tidy-up plan (T117, R173)

> **2026-12-09 status:** the redo is in the tree: step 1's `ArchitectureRulesTest` and the moves of steps 2 to 11 (8 to 10 partly, as their rows say; for example `model/Models.kt`, `feature/tools/<family>/`, `scanner/ui/`, `core/designsystem/scenes/`). The 2026-12-09 unit suite compiled them and passed (`BUILD_AND_TEST.md`, "Latest results"), so the rows' "awaiting local compile and unit suite" notes are out of date; their scan-bench, screenshot and phone checks are not recorded here. Step 12 is not started. File paths in section 1 are the old ones.
>
> **Earlier, 2026-12-05 status:** steps 2 to 11 were applied, never compiled (no working Gradle in the cloud container), the owner's local compile failed, and they were reverted with `git revert`. Only step 1 (architecture test and baseline) and these docs remain. The plan below is unchanged; redo it one step per session with a compile and the unit suite after each. Note for the redo: step 2b should move the whole of `Models.kt`; step 11 needs the boat file in its own sub-package because of a `HeaderScene` name clash; the importer script must not rewrite the explicit imports of tests that mean the other `HeaderScene`.

Date 2026-12-05. Docs only: nothing was moved or changed. Measured with `wc -l`, `git ls-files` and grep on imports;
nothing was compiled or run. "Candidate" means unverified. Namespace `com.example.scanpro` vs applicationId
`com.scanpro.android`: noted only, renaming is risky (Hilt, Room, WorkManager, manifest, saved data) and is not proposed.

## 1. What was measured

791 Kotlin files (about 168k lines incl. `docs/archive` and `scripts/scan-bench`); 361 unit-test files, 10 instrumented.
Largest packages: `imaging` 64 files, `feature/tools` 55, `scanner` 48, `data` 27.

### Files over 600 lines in `app/src/main` (top, of 28)
| Lines | File | Note |
|---|---|---|
| 5853 | `com/scanpro/ui/header/ScanProBoatChariotAnimations.kt` | Own package `com.scanpro` (the only one outside `com.example.scanpro`); animation data/drawing |
| 3405 | `scanner/CameraScannerScreen.kt` | god screen; 15 commits in 3 days |
| 2238 | `feature/document/DocumentScreen.kt` | god screen; 14 commits in 3 days |
| 1898 | `core/designsystem/HeaderScenes.kt` | decorative scenes inside the design system |
| 1745 | `scanner/ScanReviewScreen.kt` | UI in the scanner package |
| 1744 | `feature/library/LibraryScreen.kt` | |
| 1604 / 1450 / 1327 | `feature/tools/PdfToolsScreen.kt` / `PdfToolsViewModel.kt` / `PageToolPages.kt` | view model is the biggest in the app |
| 1491 / 1396 / 1281 / 1280 | `imaging/PdfToolsEngine.kt` / `OfficeToHtml.kt` / `PdfTextEditor.kt` / `ImageProcessor.kt` | engines, no Compose (good) |
| 1402 | `scanner/DocumentEdgeDetector.kt` | scanner core, 14 commits in 3 days |
| 1182, 1115, 1082, 1046, 977, 911 | `PhonePdfsScreen`, `PdfViewerScreen`, `PdfCropRedactTools`, `EditPdfPanels`, `ConvertToolPages`, `PdfAExportTools` | |

Not god objects: `data/PageEditor.kt` 496, `data/DocumentStore.kt` 473, `imaging/PdfExporter.kt` 308, `DocumentViewModel` 445,
`LibraryViewModel` 355, `AppViewModel` 350. `data/DocumentDatabase.kt` 854 (Room schema, do not touch).

### Dependency direction
| Finding | Evidence | Severity |
|---|---|---|
| `data` has no Compose and no `feature` imports | grep: 0 | good |
| `imaging` has no Compose and no `feature`/`ui` imports, but imports `data` model types (`ScanPage`, `CropQuad`, `PdfQuality`, `OcrWord` ...) while `data` imports `imaging` | 40 import lines (corrected in step 1; the first pass missed them) | medium: package cycle data <-> imaging; fix by moving the pure model types to a `model` package (new step 2b) |
| `imaging` imports `core.ui` (`COPY_BUFFER`, `formatBytes`, `findActivity`) | 9 imports in `HtmlToPdf`, `PdfToolsEngine`, `PdfExporter` | low: UI-named package holds non-UI helpers; move to `core/util` |
| `imaging/PdfCleanupTools.kt` imports `scanner.BlankPage` | upward: imaging depends on scanner | low, move `BlankPage` down |
| `data/PageOrganiser`, `data/DocumentImporter` import `scanner.OpenCvScanProcessor` | data depends on scanner | medium: scanner mixes pipeline and UI |
| `scanner` has 7 Compose files and imports `core.designsystem` and `feature.library.FolderPickerDialog` | mixed package | medium |
| Sibling `feature` imports: `tools` to `document` (`CropEditorDialog`, `DiscardEditsDialog`, `SignaturePadDialog`), `settings` to `feedback`, `document` to `library.withoutHidden` | 7 imports | low: shared dialogs belong in `core/ui` |
| No cycles found at package level beyond the above scanner/data/imaging pair | import grep | |

### Mixed responsibilities
`scanner/` holds both the headless pipeline (edge detector, `OpenCvScanProcessor`, `DocumentMlRuntime`, `BlankPage`) and
7 Compose screens/overlays. `core/designsystem` holds app-specific scenes and tool demos (`HeaderScenes`, `ToolDemosConvert`,
`LoadingAnimations`) next to real components. `ui/` and `core/ui` overlap in name. `feature/tools` (55 files) mixes screens,
view models and dialogs for about 30 tools.

### Duplicates, dead code, resources, tests
- Duplicate helpers: only `formatBytes` found by name (one definition); no duplicate-helper cleanup needed beyond the `core.ui` move.
- Dead-code candidates (unverified): about 40 top-level types referenced in a single file by name, e.g. `CompatScannerSession`,
  `CameraStateWatch`, `FlattenLoad`, `HomeTip`, `HexCell`, `Examples`, `NewThing`, `Art`. Many are legitimately file-local
  (Room rows, Hilt modules, workers); each needs a manual check, including reflection, manifest and tests.
- Resources: 1 string of about 30 in the base `strings.xml` looks unreferenced from code (split string files not scanned);
  drawable/colour check only flagged launcher resources (used through the manifest, false positive). Run Android lint
  `UnusedResources` for a real list.
- `docs/archive/scanning-before-f168/` holds 4 old Kotlin copies (about 6k lines) in the repo: archive only, not built.
- Test layout: unit tests mirror main packages. Exceptions: `ui/screenshots`, `a11y`, `security` have no main package (fine, cross-cutting);
  4 launch/intent tests sit in the root package. `imaging` 105 and `scanner` 56 test files are the safety net for the moves below.

## 2. Target layout (package level; no new Gradle modules now)
```
ui/ (app shell, navigation)  ->  feature/* (screens + view models only)
feature/*  ->  domain/data  ->  imaging, scanner (pipeline only)  ->  core/util, core/text, core/concurrent
core/designsystem = reusable components only; core/ui = shared dialogs/launchers (Compose allowed)
scanner/ui/  = the 7 Compose files (screens, overlays)       scanner/ (rest) = headless pipeline, no Compose
```
Rules: no Compose in `data`, `imaging`, `scanner` (non-ui); `imaging` and `scanner` import nothing from `feature`, `ui`, `core.ui`.
Gradle modules: only `:scanner-core` (pipeline plus imaging, no Android UI) is worth considering later, for build time and a
hard dependency wall, after the package moves and the 2.0 scanner work settle. Not now.

## 3. Plan (one step per session; Sonnet; all steps move/extract only)
Common rule for every step: no logic edits, no signature changes except `import` and `package`; `git pull --rebase` only; no
parallel edits to the same files; afterwards `git diff --diff-filter=D --stat` must list only the files moved (delete + add pair), then
full unit suite + lint. Add scan-bench whenever a `scanner/` or `imaging/` file moves.

| # | Step | Scope (files) | What moves/splits | Tests | Size | Wait? |
|---|---|---|---|---|---|---|
| 1 | Add an architecture test (DONE: in the tree and passing in the 2026-12-09 unit suite; it was reverted once on 2026-12-05 and put back) | `ArchitectureRulesTest` + `test/resources/architecture/baseline.txt` (53 known violations) | Unit test that greps imports to enforce the rules in section 2 with a baseline of today's violations | unit suite | S | none |
| 2b | Move pure model types out of `data` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite and scan-bench) | `ScanPage`, `CropQuad`, `NormalizedPoint`, `PdfQuality`, `PdfPageSize`, `OcrWord`, `OcrScript`, `PageAdjustments`, `PageFilter`, `PageAnnotation`, `AnnotationType`, `StorageSpace`, `MAX_PAGES` | New `model` package; removes the data/imaging cycle and about 40 baseline lines; no Room entity moves | unit + lint | M | check none is a Room entity/converter first |
| 2 | Neutral helpers out of `core.ui` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile and unit suite) | `core/ui/UiUtils.kt` (+9 imports in `imaging`) | `COPY_BUFFER`, `formatBytes`, `findActivity` to `core/util` | unit + lint | S | none |
| 3 | Lower `BlankPage` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite and scan-bench) | `scanner/BlankPage*`, `imaging/PdfCleanupTools.kt` | Move `BlankPage` into `imaging` | unit + scan-bench | S | after scanner work quiet |
| 4 | Shared dialogs to `core/ui` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile and unit suite; feedback sheets and `withoutHidden` deliberately left) | `CropEditorDialog`, `DiscardEditsDialog`, `SignaturePadDialog`, `FolderPickerDialog`, feedback sheets, `withoutHidden` | Move out of sibling features | unit + layout tests + lint | M | `feature/document` is busy |
| 5 | Dead code (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite and lint; resources and `docs/archive` copies still open) | candidates in section 1 | Delete only after per-item grep incl. tests/manifest; lint `UnusedResources`; delete `docs/archive` Kotlin copies only if owner agrees | unit + lint, check `--diff-filter=D` | S-M | none |
| 6 | Split `scanner` into pipeline and `scanner/ui` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite, scan-bench and phone check) | 7 Compose files | Package move; `OpenCvScanProcessor` stays in the pipeline package; `data` then imports only the pipeline package | unit + scan-bench + lint | M | Wait: until `CameraScannerScreen`/`DocumentEdgeDetector` are quiet; phone camera check |
| 7 | Split `feature/tools` (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite and layout tests) | 55 files | Sub-packages per tool family (`pdf`, `image`, `convert`, `sign`) | unit + lint | M | after step 4 |
| 8 | Break up `PdfToolsViewModel` (RE-APPLIED 2026-12-05 as its own step, partial, awaiting local compile and tests; top-level types and helpers moved out; class body still to split, after local verification) | that file + `PdfToolsScreen` | Extract per-tool state holders into new files; the view model keeps its public API | unit + layout tests | L | needs phone check of tool flows |
| 9 | Break up `DocumentScreen` (2238), `LibraryScreen`, `ScanReviewScreen` (RE-APPLIED 2026-12-05 as its own step, partial, awaiting local compile and tests: helper composables split out, main screen functions remain) | each file | Extract private composables into sibling files, same package | unit + Robolectric layout/screenshot tests | L each | Wait: `DocumentScreen` busy; phone check |
| 10 | Break up `CameraScannerScreen` (RE-APPLIED 2026-12-05 as its own step, partial, awaiting local compile, scan-bench and phone camera check: helpers split out, the 2,270-line main function remains) | that file | Extract overlays, permission, controls, state holder | unit + scan-bench + phone check | L | Wait: last, after 1.0 and camera work settles |
| 11 | Design-system scenes (RE-APPLIED 2026-12-05 as its own step, awaiting local compile, unit suite and screenshot tests; boat file in `scenes/header` because of a `HeaderScene` name clash) | `HeaderScenes`, `ToolDemos*`, `LoadingAnimations`, `com/scanpro/ui/header` | Move to `core/designsystem/scenes`; fold the odd `com.scanpro` package into the main one | unit + screenshot tests | S | cosmetic, last |
| 12 | Gradle `:scanner-core` (NOT STARTED: feasibility measured, see section 5) | build files | Only if build time hurts after the above | full build | L | needs owner decision; Room schema (`DocumentDatabase`) and the package/applicationId rename stay out |

## 4. What this will and won't do
Will: fewer lines an agent must read per task (the largest screens cost the most tokens), clearer ownership, enforceable
dependency rules, smaller merge-conflict surface, possibly shorter incremental builds (smaller Kotlin compile units, mainly
after step 12). Won't: change runtime speed, battery or APK size; fix any bug; reduce the unit suite time.

### Runtime-performance candidates (read from code, not measured)
| Candidate | Where | Why it may matter |
|---|---|---|
| Start-up background thread does cache purge, ML warm-up and `runBlocking { hydrationReminders.sync() }` | `ScanProApplication.kt:~70-76` | Off the main thread and low priority, so likely fine; confirm with a start-up trace |
| About 40 `BitmapFactory.decode*` calls without `inSampleSize` on that line | `feature/phonepdfs`, `feature/tools`, `feature/document/DocumentScreen.kt`, `feedback` | Full-size decode of big photos can spike memory; check each for a prior bounds pass |
| `animate*AsState` for preview insets read in a 3405-line composable | `CameraScannerScreen.kt:306, 1672-1673` | State read high in the tree recomposes the large scope; use `graphicsLayer`/lambda reads; no `derivedStateOf` in the big screens |
| One `collectAsState()` left vs 143 `collectAsStateWithLifecycle` | grep | Minor; migrate the single one |

## 5. Step 12 feasibility (measured 2026-12-05, nothing changed)
A `:scanner-core` module (pipeline `scanner` + `imaging`) cannot be cut cleanly yet. What it would pull along:
| Dependency of `scanner` (non-ui) + `imaging` | Size | Needed before the cut |
|---|---|---|
| `core.text` (`AppStrings`, `userError`, exceptions) | 77 imports | move `core/text` to a shared `:core-common` module, or into `:scanner-core` |
| `model` (the step 2b types) | 60 imports | same shared module |
| `core.concurrent`, `core.util`, `core.memory` | 26 + 10 + 1 | same shared module |
| Android resources: 281 distinct `R.string` / `R.plurals` names in 36 files, 6 locales | resources | split the strings into the module, change the `R` import in about 36 files, keep every locale; the largest and riskiest part |
| `intelligence` (`DocumentIntelligenceEngine`, `OcrLayout`) used by `imaging/SmartTitle`, `PdfToTextEngine` | 3 imports | move with it or invert |
| Upward imports from the pipeline into `scanner.ui` | 2: `CaptureAssist.kt` (`CameraScannerScreen`, probably a doc link) and `ScannedCode.kt` (`calendarMillis`) | fix first, trivial |
| Remaining baseline: `data` imports `OpenCvScanProcessor` (2 files) | 2 | `data` would depend on the module: fine, that is the allowed direction |
| Build wiring: Hilt (1 `@Inject` file), `:opencv`, AGP 9 alpha config, R8 keep rules, baseline-profile and macrobenchmark modules, scan-bench source sync paths, unit tests and golden resources (105 + 56 test files) | | all must move with it |
Recommendation: do not start. The package rules from steps 1 to 11 are already enforced by `ArchitectureRulesTest`; a module adds a hard wall but costs a resources split and build wiring that cannot be checked without a working build. First measure: run `./gradlew :app:compileDebugKotlin --profile` before and after the package work (clean and incremental, one edit in `imaging`), and only if incremental compile of `:app` is slow (say over 60 s for a one-line change) do the module in this order: (a) fix the 2 upward imports; (b) create `:core-common` with `core/text`, `core/util`, `core/concurrent`, `core/memory`, `model` and their strings; (c) then `:scanner-core`. Each is its own session with the full unit suite, lint, scan-bench and a phone camera check. Needs an owner decision.
